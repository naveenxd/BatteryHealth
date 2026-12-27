package `in`.xd.batteryHealth

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifications.createChannels(applicationContext)
        AppRepo.get(applicationContext)
        setContent { AppRoot() }
    }

    override fun onResume() {
        super.onResume()
        val repo = AppRepo.get(applicationContext)
        repo.tick()
        if (repo.prefs.monitor) {
            runCatching { MonitorJob.schedule(applicationContext) }
            runCatching { MonitorJob.startMonitor(applicationContext) }
        }
        runCatching { WidgetUpdater.updateAll(applicationContext) }
    }
}

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    Health("Health", Icons.Rounded.Favorite, Icons.Outlined.FavoriteBorder),
    Usage("Usage", Icons.Rounded.Bolt, Icons.Outlined.Bolt),
    Info("Info", Icons.Rounded.Memory, Icons.Outlined.Memory),
    Settings("Settings", Icons.Rounded.Tune, Icons.Outlined.Tune)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppRoot() {
    val context = LocalContext.current
    val repo = remember { AppRepo.get(context) }
    // Observe only lightweight themeVersion at the root so toggles/sliders never recompose the entire app shell.
    val themeVer = repo.themeVersion
    val themeMode = remember(themeVer) { repo.prefs.themeMode }
    val dynamicColor = remember(themeVer) { repo.prefs.dynamicColor }
    val amoledDark = remember(themeVer) { repo.prefs.amoledDark }
    val accentPreset = remember(themeVer) { repo.prefs.accentPreset }
    val setupDone = remember(repo.prefsVersion, repo.uiVersion) { repo.prefs.setupDone }
    val healthScroll = rememberScrollState()
    val usageScroll = rememberScrollState()
    val infoScroll = rememberScrollState()
    val settingsScroll = rememberScrollState()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, repo) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) repo.tick()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(repo, setupDone) {
        if (setupDone) {
            runCatching { AppUpdater.maybeAutoCheck(context, repo.prefs) }
        }
    }
    LaunchedEffect(repo) {
        while (true) {
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                runCatching { repo.tick() }
            }
            delay(5000L)
        }
    }

    BatteryTheme(
        themeMode = themeMode,
        dynamicColor = dynamicColor,
        amoledDark = amoledDark,
        accentPreset = accentPreset
    ) {
        var route by rememberSaveable { mutableStateOf<String?>(null) }
        var tabIndex by rememberSaveable { mutableIntStateOf(0) }
        var usageSegment by rememberSaveable { mutableIntStateOf(0) }

        val openRoute: (String) -> Unit = { target ->
            when (target) {
                "tab_health" -> { route = null; tabIndex = MainTab.Health.ordinal }
                "tab_usage" -> { route = null; tabIndex = MainTab.Usage.ordinal }
                "tab_charging" -> { route = null; tabIndex = MainTab.Usage.ordinal; usageSegment = 1 }
                "tab_discharging" -> { route = null; tabIndex = MainTab.Usage.ordinal; usageSegment = 2 }
                else -> route = target
            }
        }

        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground
                ) {
                Box(Modifier.fillMaxSize()) {
                    val destKey = when {
                        !setupDone -> "__setup__"
                        route != null -> "sub:$route"
                        else -> "__shell__"
                    }
                    AnimatedContent(
                        targetState = destKey,
                        transitionSpec = {
                            val enteringSub = targetState.startsWith("sub:")
                            val leavingSub = initialState.startsWith("sub:")
                            when {
                                enteringSub -> (slideInHorizontally(ExpressiveMotion.spatialDefault()) { it / 5 } +
                                    scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.96f) +
                                    fadeIn(tween(220)))
                                    .togetherWith(
                                        scaleOut(ExpressiveMotion.spatialFast(), targetScale = 0.96f) +
                                            fadeOut(tween(150))
                                    )
                                leavingSub -> (scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.97f) +
                                    fadeIn(tween(220)))
                                    .togetherWith(
                                        slideOutHorizontally(ExpressiveMotion.spatialFast()) { it / 4 } +
                                            fadeOut(tween(160))
                                    )
                                else -> fadeIn(tween(280)).togetherWith(fadeOut(tween(200)))
                            }
                        },
                        label = "root-nav"
                    ) { key ->
                        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
                            when {
                                key == "__setup__" -> SetupFlow(repo, onDone = {
                                    repo.prefs.setupDone = true
                                    repo.prefs.setupStep = 0
                                    route = null
                                    tabIndex = MainTab.Health.ordinal
                                    repo.notifyPrefs()
                                })
                                key.startsWith("sub:") -> RouteHost(
                                    route = key.removePrefix("sub:"),
                                    repo = repo,
                                    close = { route = null },
                                    open = openRoute
                                )
                                else -> MainShell(
                                    repo = repo,
                                    open = openRoute,
                                    tabIndex = tabIndex,
                                    onTab = { tabIndex = it },
                                    usageSegment = usageSegment,
                                    onUsageSegment = { usageSegment = it },
                                    scrollStates = listOf(healthScroll, usageScroll, infoScroll, settingsScroll)
                                )
                            }
                        }
                    }

                    // Animated snackbar pill
                    val notice = repo.notice
                    androidx.compose.animation.AnimatedVisibility(
                        visible = notice != null,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = if (route == null) 96.dp else 28.dp),
                        enter = fadeIn(tween(160)) + scaleIn(ExpressiveMotion.spatialBouncy(), initialScale = 0.88f),
                        exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.9f)
                    ) {
                        if (notice != null) {
                            LaunchedEffect(notice) {
                                delay(3000L)
                                repo.clearNotice()
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.inverseSurface,
                                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                                tonalElevation = 6.dp,
                                shadowElevation = 10.dp
                            ) {
                                Text(
                                    notice,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (AppUpdater.showSheet) {
                    UpdateBottomSheet(repo)
                }
                }
            }
        }
    }
}

@Composable
private fun MainShell(
    repo: AppRepo,
    open: (String) -> Unit,
    tabIndex: Int,
    onTab: (Int) -> Unit,
    usageSegment: Int,
    onUsageSegment: (Int) -> Unit,
    scrollStates: List<ScrollState>
) {
    val selectedIndex = tabIndex.coerceIn(0, MainTab.entries.size - 1)
    val isCharging = repo.snapshot.charging && !repo.snapshot.full
    val showLabels = remember(repo.prefsVersion) { repo.prefs.showNavLabels }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 600.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.statusBarsPadding().navigationBarsPadding()
                ) {
                    Spacer(Modifier.height(16.dp))
                    MainTab.entries.forEachIndexed { index, t ->
                        val selected = index == selectedIndex
                        NavigationRailItem(
                            selected = selected,
                            onClick = { onTab(index) },
                            icon = {
                                Box {
                                    Icon(if (selected) t.selectedIcon else t.unselectedIcon, contentDescription = t.label)
                                    if (t == MainTab.Usage && isCharging) {
                                        Box(
                                            Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp)
                                                .size(7.dp).clip(CircleShape).background(batteryColors.charging)
                                        )
                                    }
                                }
                            },
                            label = if (showLabels) {
                                { Text(t.label, style = MaterialTheme.typography.labelMedium) }
                            } else null,
                            alwaysShowLabel = showLabels,
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    TabContent(repo, selectedIndex, usageSegment, onUsageSegment, scrollStates, open)
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                TabContent(repo, selectedIndex, usageSegment, onUsageSegment, scrollStates, open)
                // Soft status-bar scrim so scrolled content fades cleanly under system clock/icons
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background,
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                FloatingExpressiveNavBar(
                    selectedIndex = selectedIndex,
                    isCharging = isCharging,
                    showLabels = showLabels,
                    onSelect = onTab,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun TabContent(
    repo: AppRepo,
    selectedIndex: Int,
    usageSegment: Int,
    onUsageSegment: (Int) -> Unit,
    scrollStates: List<ScrollState>,
    open: (String) -> Unit
) {
    AnimatedContent(
        targetState = selectedIndex,
        transitionSpec = {
            val forward = targetState > initialState
            (slideInHorizontally(ExpressiveMotion.spatialDefault()) { w -> if (forward) w / 7 else -w / 7 } + fadeIn(tween(200)))
                .togetherWith(slideOutHorizontally(ExpressiveMotion.spatialFast()) { w -> if (forward) -w / 9 else w / 9 } + fadeOut(tween(130)))
        },
        label = "tab-switch"
    ) { index ->
        when (MainTab.entries[index]) {
            MainTab.Health -> HealthScreen(repo, open, scrollStates[0])
            MainTab.Usage -> UsageScreen(repo, usageSegment, onUsageSegment, open, scrollStates[1])
            MainTab.Info -> InfoScreen(repo, open, scrollStates[2])
            MainTab.Settings -> SettingsScreen(repo, open, scrollStates[3])
        }
    }
}

/** Iconic floating M3 Expressive capsule bottom navigation bar with spring sliding pill indicator. */
@Composable
private fun FloatingExpressiveNavBar(
    selectedIndex: Int,
    isCharging: Boolean,
    showLabels: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(36.dp)
    val barHeight by animateDpAsState(
        targetValue = if (showLabels) 68.dp else 58.dp,
        animationSpec = ExpressiveMotion.spatialDefault(),
        label = "nav-bar-h"
    )
    val iconSize by animateDpAsState(
        targetValue = if (showLabels) 22.dp else 25.dp,
        animationSpec = ExpressiveMotion.spatialDefault(),
        label = "nav-icon-sz"
    )
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(barHeight)
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f),
                spotColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape)
            .padding(6.dp)
    ) {
        val count = MainTab.entries.size
        val itemWidth = maxWidth / count
        val pillOffset by animateDpAsState(
            targetValue = itemWidth * selectedIndex,
            animationSpec = ExpressiveMotion.spatialBouncy(),
            label = "nav-pill-offset"
        )
        Box(
            Modifier
                .offset(x = pillOffset)
                .width(itemWidth)
                .fillMaxHeight()
                .clip(PillShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
        )
        Row(Modifier.fillMaxSize()) {
            MainTab.entries.forEachIndexed { idx, tab ->
                val selected = idx == selectedIndex
                val contentColor by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = ExpressiveMotion.effectsDefault(),
                    label = "nav-color"
                )
                val iconScale by animateFloatAsState(
                    if (selected) 1.08f else 1f,
                    animationSpec = ExpressiveMotion.spatialBouncy(),
                    label = "nav-icon-scale"
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(PillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(iconSize).graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                        )
                        if (tab == MainTab.Usage && isCharging) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 5.dp, y = (-2).dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(batteryColors.charging)
                            )
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showLabels,
                        enter = fadeIn(ExpressiveMotion.effectsTween(160)) + androidx.compose.animation.expandVertically(ExpressiveMotion.spatialFast()),
                        exit = fadeOut(ExpressiveMotion.effectsTween(100)) + androidx.compose.animation.shrinkVertically(ExpressiveMotion.spatialFast())
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteHost(route: String, repo: AppRepo, close: () -> Unit, open: (String) -> Unit) {
    val parts = route.split(":")
    when {
        route == "how" -> HowMeasuredScreen(repo, close, open)
        route == "history" -> HealthHistoryScreen(repo, close, open)
        route == "readings" -> ReadingsScreen(repo, close)
        route == "care" -> CareScreen(repo, close)
        route == "wear" -> WearScreen(repo, close)
        route == "temperature" -> TemperatureScreen(repo, close)
        route == "overnight" -> OvernightScreen(repo, close)
        route == "share" -> ShareHealthScreen(repo, close)
        route == "charge_history" -> ChargeHistoryScreen(repo, close, open)
        parts[0] == "session" -> SessionDetailScreen(repo, parts.getOrNull(1)?.toLongOrNull() ?: 0L, close)
        route == "battery_use" -> TopBatteryUseScreen(repo, close, open)
        route == "use_history" -> BatteryUseHistoryScreen(repo, close, open)
        route == "screen_history" -> ScreenOnHistoryScreen(repo, close, open)
        parts[0] == "discharge" -> DischargeDetailScreen(repo, parts.getOrNull(1)?.toLongOrNull() ?: 0L, close, open)
        route == "capacity_test" -> CapacityTestScreen(repo, close)
        route == "life_test" -> LifeTestScreen(repo, close)
        route == "advanced" -> AdvancedScreen(repo, close, open)
        route == "settings_monitor" -> MonitorSettingsScreen(repo, close, open)
        route == "settings_calibration" -> CalibrationSettingsScreen(repo, close)
        route == "settings_monitoring" -> MonitoringHubScreen(repo, close, open)
        route == "settings_widgets" -> WidgetsHelpScreen(close)
        route == "settings_feedback" -> FeedbackScreen(repo, close)
        route == "settings_diagnostics" -> DiagnosticsScreen(repo, close, open)
        route == "settings_about" -> AboutScreen(repo, close, open)
        route == "settings_info" -> PhoneInfoScreen(repo, close)
        route == "settings_maintenance" -> MaintenanceScreen(repo, close)
        route == "methodology" -> MethodologyScreen(close)
        else -> LaunchedEffect(Unit) { close() }
    }
}
