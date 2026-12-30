package `in`.xd.batteryHealth

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private var pendingWidgetRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifications.createChannels(applicationContext)
        AppRepo.get(applicationContext)
        handleIncomingIntent(intent)
        setContent {
            AppRoot(
                pendingRoute = pendingWidgetRoute,
                onConsumeRoute = { pendingWidgetRoute = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(Notifications.EXTRA_OPEN_UPDATE, false) == true) {
            intent.removeExtra(Notifications.EXTRA_OPEN_UPDATE)
            if (AppUpdater.lastCheckedInfo != null) {
                AppUpdater.showSheet = true
            } else {
                AppUpdater.pendingForceSheet = true
            }
        }
        val widgetRoute = intent?.getStringExtra(EXTRA_OPEN_ROUTE)
        if (!widgetRoute.isNullOrBlank()) {
            intent.removeExtra(EXTRA_OPEN_ROUTE)
            pendingWidgetRoute = widgetRoute
        }
    }

    override fun onResume() {
        super.onResume()
        AppUpdater.onHostResume()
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
    Charge("Charge", Icons.Rounded.Bolt, Icons.Outlined.Bolt),
    Drain("Drain", Icons.AutoMirrored.Rounded.TrendingDown, Icons.AutoMirrored.Outlined.TrendingDown),
    History("History", Icons.Rounded.History, Icons.Outlined.History)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppRoot(pendingRoute: String? = null, onConsumeRoute: () -> Unit = {}) {
    val context = LocalContext.current
    val repo = remember { AppRepo.get(context) }
    // Observe only lightweight themeVersion at the root so toggles/sliders never recompose the entire app shell.
    val themeVer = repo.themeVersion
    val themeMode = remember(themeVer) { repo.prefs.themeMode }
    val dynamicColor = remember(themeVer) { repo.prefs.dynamicColor }
    val amoledDark = remember(themeVer) { repo.prefs.amoledDark }
    val accentPreset = remember(themeVer) { repo.prefs.accentPreset }
    val fontStyle = remember(themeVer) { repo.prefs.fontStyle }
    val setupDone = remember(repo.prefsVersion, repo.uiVersion) { repo.prefs.setupDone }
    val healthScroll = rememberScrollState()
    val chargeScroll = rememberScrollState()
    val drainScroll = rememberScrollState()
    val historyScroll = rememberScrollState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycleOwner, repo, setupDone) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (setupDone) {
                    scope.launch { runCatching { AppUpdater.checkOnOpen(context, repo.prefs) } }
                }
                Lifecycle.Event.ON_RESUME -> repo.tick()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(setupDone) {
        if (setupDone) {
            val curVer = AppUpdater.currentVersion(context)
            if (repo.prefs.lastSeenVersion != curVer) {
                AppUpdater.showWhatsNewSheet = true
            }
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
        accentPreset = accentPreset,
        fontStyle = fontStyle
    ) {
        var routeStackStr by rememberSaveable { mutableStateOf("") }
        var tabHistoryStr by rememberSaveable { mutableStateOf("") }
        var tabIndex by rememberSaveable { mutableIntStateOf(0) }
        var historyFilter by rememberSaveable { mutableIntStateOf(0) }
        val routeStack = remember(routeStackStr) { routeStackStr.split("\n").filter { it.isNotEmpty() } }
        val tabHistory = remember(tabHistoryStr) { tabHistoryStr.split("\n").filter { it.isNotEmpty() } }
        val currentRoute = routeStack.lastOrNull()

        val pushTabHistory: (Int, Int) -> Unit = { prevTab, prevFilter ->
            val entry = "$prevTab:$prevFilter"
            val next = (if (tabHistory.lastOrNull() == entry) tabHistory else tabHistory + entry).takeLast(12)
            tabHistoryStr = next.joinToString("\n")
        }
        val switchTab: (Int, Int?) -> Unit = { nextTab, nextFilter ->
            val targetFilter = nextFilter ?: historyFilter
            if (nextTab != tabIndex || (nextFilter != null && targetFilter != historyFilter)) {
                if (nextTab == MainTab.Health.ordinal && nextFilter == null) {
                    tabHistoryStr = ""
                } else {
                    pushTabHistory(tabIndex, historyFilter)
                }
                tabIndex = nextTab
                historyFilter = targetFilter
            }
        }
        val popTabBack: () -> Unit = {
            if (tabHistory.isNotEmpty()) {
                val prev = tabHistory.last().split(":")
                tabHistoryStr = tabHistory.dropLast(1).joinToString("\n")
                tabIndex = prev.getOrNull(0)?.toIntOrNull()?.coerceIn(0, MainTab.entries.lastIndex) ?: 0
                historyFilter = prev.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 3) ?: 0
            } else {
                tabIndex = MainTab.Health.ordinal
            }
        }
        val pushRoute: (String) -> Unit = { target ->
            if (routeStack.lastOrNull() != target) {
                routeStackStr = (routeStack + target).joinToString("\n")
            }
        }
        val popRoute: () -> Unit = {
            if (routeStack.isNotEmpty()) {
                routeStackStr = routeStack.dropLast(1).joinToString("\n")
            }
        }
        val openRoute: (String) -> Unit = { target ->
            when (target) {
                "tab_health" -> {
                    routeStackStr = ""
                    if (tabIndex != MainTab.Health.ordinal) pushTabHistory(tabIndex, historyFilter)
                    tabIndex = MainTab.Health.ordinal
                }
                "tab_charging" -> { routeStackStr = ""; switchTab(MainTab.Charge.ordinal, null) }
                "tab_usage", "tab_discharging" -> { routeStackStr = ""; switchTab(MainTab.Drain.ordinal, null) }
                "tab_history" -> { routeStackStr = ""; switchTab(MainTab.History.ordinal, null) }
                "charge_history" -> { routeStackStr = ""; switchTab(MainTab.History.ordinal, 1) }
                "use_history" -> { routeStackStr = ""; switchTab(MainTab.History.ordinal, 2) }
                "night_history" -> { routeStackStr = ""; switchTab(MainTab.History.ordinal, 3) }
                else -> pushRoute(target)
            }
        }
        LaunchedEffect(pendingRoute, setupDone) {
            if (setupDone && !pendingRoute.isNullOrBlank()) {
                openRoute(pendingRoute)
                onConsumeRoute()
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
                        currentRoute != null -> "sub:${routeStack.size}:$currentRoute"
                        else -> "__shell__"
                    }
                    AnimatedContent(
                        targetState = destKey,
                        transitionSpec = {
                            fun depth(k: String): Int = if (!k.startsWith("sub:")) 0 else k.removePrefix("sub:").substringBefore(":").toIntOrNull() ?: 1
                            val initDepth = depth(initialState)
                            val targetDepth = depth(targetState)
                            when {
                                targetDepth > initDepth -> (slideInHorizontally(ExpressiveMotion.spatialDefault()) { it / 5 } +
                                    scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.96f) +
                                    fadeIn(tween(220)))
                                    .togetherWith(
                                        scaleOut(ExpressiveMotion.spatialFast(), targetScale = 0.96f) +
                                            fadeOut(tween(150))
                                    )
                                targetDepth < initDepth -> (scaleIn(ExpressiveMotion.spatialDefault(), initialScale = 0.97f) +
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
                                    repo.prefs.lastSeenVersion = AppUpdater.currentVersion(context)
                                    routeStackStr = ""
                                    tabHistoryStr = ""
                                    tabIndex = MainTab.Health.ordinal
                                    repo.notifyPrefs()
                                })
                                key.startsWith("sub:") -> RouteHost(
                                    route = key.removePrefix("sub:").substringAfter(":"),
                                    repo = repo,
                                    close = popRoute,
                                    open = openRoute
                                )
                                else -> MainShell(
                                    repo = repo,
                                    open = openRoute,
                                    tabIndex = tabIndex,
                                    canGoBack = tabHistory.isNotEmpty() || tabIndex != MainTab.Health.ordinal,
                                    onBack = popTabBack,
                                    onTab = { switchTab(it, null) },
                                    historyFilter = historyFilter,
                                    onHistoryFilter = { historyFilter = it },
                                    scrollStates = listOf(healthScroll, chargeScroll, drainScroll, historyScroll)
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
                            .padding(horizontal = 24.dp, vertical = if (currentRoute == null) 96.dp else 28.dp),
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
                when {
                    AppUpdater.showSheet -> UpdateBottomSheet(repo, onOpenChangelog = { openRoute("whats_new") })
                    AppUpdater.showWhatsNewSheet && setupDone -> WhatsNewSheet(repo, onOpenChangelog = { openRoute("whats_new") })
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
    canGoBack: Boolean,
    onBack: () -> Unit,
    onTab: (Int) -> Unit,
    historyFilter: Int,
    onHistoryFilter: (Int) -> Unit,
    scrollStates: List<ScrollState>
) {
    BackHandler(enabled = canGoBack, onBack = onBack)
    val scope = rememberCoroutineScope()
    val selectedIndex = tabIndex.coerceIn(0, MainTab.entries.size - 1)
    val isCharging = repo.snapshot.charging && !repo.snapshot.full
    val showLabels = remember(repo.prefsVersion) { repo.prefs.showNavLabels }
    val onReselect: (Int) -> Unit = { idx ->
        scrollStates.getOrNull(idx)?.let { s ->
            if (s.value > 0) scope.launch { runCatching { s.animateScrollTo(0) } }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 600.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                FloatingExpressiveNavRail(
                    selectedIndex = selectedIndex,
                    isCharging = isCharging,
                    showLabels = showLabels,
                    onSelect = onTab,
                    onReselect = onReselect,
                    onOpenSettings = { open("settings") },
                    modifier = Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .fillMaxHeight()
                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    CompositionLocalProvider(LocalHasNavRail provides true) {
                        TabContent(repo, selectedIndex, historyFilter, onHistoryFilter, scrollStates, open)
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                TabContent(repo, selectedIndex, historyFilter, onHistoryFilter, scrollStates, open)
                FloatingExpressiveNavBar(
                    selectedIndex = selectedIndex,
                    isCharging = isCharging,
                    showLabels = showLabels,
                    onSelect = onTab,
                    onReselect = onReselect,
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
    historyFilter: Int,
    onHistoryFilter: (Int) -> Unit,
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
            MainTab.Charge -> ChargeScreen(repo, open, scrollStates[1])
            MainTab.Drain -> DrainScreen(repo, open, scrollStates[2])
            MainTab.History -> HistoryScreen(repo, historyFilter, onHistoryFilter, open, scrollStates[3])
        }
    }
}

/** Floating vertical M3 Expressive capsule rail for tablets & wide screens, matching the phone bottom bar. */
@Composable
private fun FloatingExpressiveNavRail(
    selectedIndex: Int,
    isCharging: Boolean,
    showLabels: Boolean,
    onSelect: (Int) -> Unit,
    onReselect: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val railShape = RoundedCornerShape(32.dp)
    val railWidth by animateDpAsState(
        targetValue = if (showLabels) 80.dp else 64.dp,
        animationSpec = ExpressiveMotion.spatialDefault(),
        label = "nav-rail-w"
    )
    Column(
        modifier
            .width(railWidth)
            .shadow(
                elevation = 10.dp,
                shape = railShape,
                ambientColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f),
                spotColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f)
            )
            .clip(railShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), railShape)
            .padding(vertical = 14.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (selectedIndex == 0) onReselect(0) else onSelect(0)
                }
        ) {
            ExpressiveShapeBadge(
                shape = PolarShape.Cookie,
                bgColor = MaterialTheme.colorScheme.primaryContainer,
                fgColor = MaterialTheme.colorScheme.onPrimaryContainer,
                size = 40.dp,
                icon = Icons.Rounded.Bolt,
                iconFraction = 0.52f
            )
        }

        Spacer(Modifier.weight(1f))

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MainTab.entries.forEachIndexed { idx, tab ->
                val selected = idx == selectedIndex
                val pillBg by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = ExpressiveMotion.effectsDefault(),
                    label = "rail-pill-$idx"
                )
                val iconTint by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = ExpressiveMotion.effectsDefault(),
                    label = "rail-icon-$idx"
                )
                val iconScale by animateFloatAsState(
                    if (selected) 1.08f else 1f,
                    animationSpec = ExpressiveMotion.spatialBouncy(),
                    label = "rail-scale-$idx"
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (idx != selectedIndex) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            } else {
                                onReselect(idx)
                            }
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .width(if (showLabels) 52.dp else 44.dp)
                            .height(if (showLabels) 34.dp else 44.dp)
                            .clip(PillShape)
                            .background(pillBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Box {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = iconTint,
                                modifier = Modifier.size(22.dp).graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                            )
                            if (tab == MainTab.Charge && isCharging) {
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
                    }
                    if (showLabels) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenSettings()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Iconic floating M3 Expressive capsule bottom navigation bar with spring sliding pill indicator and hold-and-drag scrubbing. */
@Composable
private fun FloatingExpressiveNavBar(
    selectedIndex: Int,
    isCharging: Boolean,
    showLabels: Boolean,
    onSelect: (Int) -> Unit,
    onReselect: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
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
    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    var isDragging by remember { mutableStateOf(false) }
    var dragTargetIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragFrac by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    val pillIndex = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            dragTargetIndex = selectedIndex
            pillIndex.animateTo(selectedIndex.toFloat(), ExpressiveMotion.spatialBouncy())
        }
    }
    val pillScale by animateFloatAsState(
        targetValue = if (isDragging) 1.05f else 1f,
        animationSpec = ExpressiveMotion.spatialBouncy(),
        label = "nav-pill-scale"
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
        val itemWidthPx = with(density) { itemWidth.toPx() }.coerceAtLeast(1f)
        val activeIndex = if (isDragging) dragTargetIndex else selectedIndex

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(count, itemWidthPx) {
                    val maxIndex = (count - 1).toFloat()
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val pos = ((startOffset.x - itemWidthPx / 2f) / itemWidthPx).coerceIn(0f, maxIndex)
                            val hovered = pos.roundToInt().coerceIn(0, count - 1)
                            dragFrac = pos
                            dragTargetIndex = hovered
                            scope.launch { pillIndex.snapTo(pos) }
                            if (hovered != latestSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val nextPos = (dragFrac + dragAmount / itemWidthPx).coerceIn(0f, maxIndex)
                            val hovered = nextPos.roundToInt().coerceIn(0, count - 1)
                            dragFrac = nextPos
                            scope.launch { pillIndex.snapTo(nextPos) }
                            if (hovered != dragTargetIndex) {
                                dragTargetIndex = hovered
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragEnd = {
                            val target = dragTargetIndex
                            isDragging = false
                            if (target != latestSelected) {
                                latestOnSelect(target)
                            } else {
                                scope.launch {
                                    pillIndex.animateTo(latestSelected.toFloat(), ExpressiveMotion.spatialBouncy())
                                }
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            dragTargetIndex = latestSelected
                            scope.launch {
                                pillIndex.animateTo(latestSelected.toFloat(), ExpressiveMotion.spatialBouncy())
                            }
                        }
                    )
                }
        ) {
            Box(
                Modifier
                    .offset { IntOffset((pillIndex.value * itemWidthPx).toInt(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .clip(PillShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            )
            Row(Modifier.fillMaxSize()) {
                MainTab.entries.forEachIndexed { idx, tab ->
                    val selected = idx == activeIndex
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
                                if (idx != selectedIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                } else {
                                    onReselect(idx)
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
                            if (tab == MainTab.Charge && isCharging) {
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
        route == "compare_charges" -> CompareChargesScreen(repo, close)
        parts[0] == "session" -> SessionDetailScreen(repo, parts.getOrNull(1)?.toLongOrNull() ?: 0L, close)
        route == "battery_use" -> TopBatteryUseScreen(repo, close, open)
        route == "use_history" -> BatteryUseHistoryScreen(repo, close, open)
        route == "screen_history" -> ScreenOnHistoryScreen(repo, close, open)
        parts[0] == "discharge" -> DischargeDetailScreen(repo, parts.getOrNull(1)?.toLongOrNull() ?: 0L, close, open)
        route == "capacity_test" -> CapacityTestScreen(repo, close)
        route == "life_test" -> LifeTestScreen(repo, close)
        route == "advanced" -> AdvancedScreen(repo, close, open)
        route == "settings" -> SettingsScreen(repo, close, open)
        route == "info" -> InfoScreen(repo, close, open)
        route == "settings_monitor" -> MonitorSettingsScreen(repo, close, open)
        route == "settings_calibration" -> CalibrationSettingsScreen(repo, close)
        route == "settings_monitoring" -> MonitoringHubScreen(repo, close, open)
        route == "settings_widgets" -> WidgetsHelpScreen(close)
        route == "settings_feedback" -> FeedbackScreen(repo, close)
        route == "settings_diagnostics" -> DiagnosticsScreen(repo, close, open)
        route == "settings_about" -> AboutScreen(repo, close, open)
        route == "whats_new" -> WhatsNewScreen(repo, close)
        route == "settings_info" -> PhoneInfoScreen(repo, close)
        route == "settings_maintenance" -> MaintenanceScreen(repo, close)
        route == "methodology" -> MethodologyScreen(close)
        else -> LaunchedEffect(Unit) { close() }
    }
}
