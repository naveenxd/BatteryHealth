package `in`.xd.batteryHealth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import kotlin.math.roundToInt

val CardShape = RoundedCornerShape(26.dp)
val BigCardShape = RoundedCornerShape(32.dp)
val PillShape = RoundedCornerShape(999.dp)

/** Iconic Android 16 / M3 Expressive grouped-item corner radii with optional join() flattening. */
fun groupedItemShape(
    index: Int,
    count: Int,
    outer: Dp = 24.dp,
    inner: Dp = 6.dp,
    openTop: Boolean = false,
    openBottom: Boolean = false
): Shape {
    val top = if (openTop) 0.dp else if (count <= 1 || index == 0) outer else inner
    val bottom = if (openBottom) 0.dp else if (count <= 1 || index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = CardShape,
    sharedKey: String? = null,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val scaleMod = if (onClick != null) Modifier.expressivePressScale(interaction) else Modifier
    val clickMod = if (onClick != null) {
        Modifier.clickable(interactionSource = interaction, indication = ripple()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
    } else Modifier
    Surface(
        modifier = modifier
            .sharedCardBounds(sharedKey)
            .then(scaleMod)
            .clip(shape)
            .then(clickMod),
        shape = shape,
        color = color,
        contentColor = contentColor
    ) {
        Column(Modifier.fillMaxWidth().padding(padding), content = content)
    }
}

@Composable
fun AppHero(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    accentGlow: Color = contentColor.copy(alpha = 0.08f),
    ambientCookie: Boolean = true,
    sharedKey: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed && onClick != null) 24.dp else 32.dp, ExpressiveMotion.spatialFast(), label = "hero-corner")
    val heroShape = RoundedCornerShape(corner)
    val scaleMod = if (onClick != null) Modifier.expressivePressScale(interaction, 0.975f) else Modifier
    val brush = Brush.linearGradient(
        colors = listOf(container, androidx.compose.ui.graphics.lerp(container, accentGlow.copy(alpha = 1f), 0.06f))
    )
    val clickMod = if (onClick != null) {
        Modifier.clickable(interactionSource = interaction, indication = ripple()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
    } else Modifier
    val cookiePoly = remember {
        RoundedPolygon.star(
            numVerticesPerRadius = 9,
            radius = 1f,
            innerRadius = 0.89f,
            rounding = CornerRounding(radius = 0.24f)
        )
    }
    val rot = if (ambientCookie) {
        val inf = rememberInfiniteTransition(label = "hero-cookie-rot")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(48_000, easing = LinearEasing)),
            label = "deg"
        ).value
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .sharedCardBounds(sharedKey)
            .then(scaleMod)
            .clip(heroShape)
            .background(brush)
            .border(1.dp, contentColor.copy(alpha = 0.08f), heroShape)
            .then(clickMod),
        shape = heroShape,
        color = Color.Transparent,
        contentColor = contentColor
    ) {
        Box(Modifier.fillMaxWidth()) {
            if (ambientCookie) {
                Canvas(Modifier.matchParentSize()) {
                    val radius = 112.dp.toPx()
                    val cx = size.width - 28.dp.toPx()
                    val cy = 22.dp.toPx()
                    val path = cookiePoly.toPath().asComposePath()
                    val matrix = Matrix().apply {
                        translate(cx, cy)
                        rotateZ(rot)
                        scale(radius, radius)
                    }
                    path.transform(matrix)
                    drawPath(path, color = contentColor.copy(alpha = 0.065f))
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), content = content)
        }
    }
}

@Composable
fun PageHeader(
    title: String,
    kicker: String? = null,
    subtitle: String? = null,
    liveDot: Boolean = false,
    liveColor: Color = batteryColors.healthy,
    action: (@Composable () -> Unit)? = null
) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (kicker != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (liveDot) {
                            PulseDot(color = liveColor, active = true, size = 7.dp)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            kicker.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 1.15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            action?.invoke()
        }
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TonalIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.size(44.dp).expressivePressScale(interaction, 0.9f),
        interactionSource = interaction,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun SectionLabel(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp, start = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
            fontWeight = FontWeight.SemiBold
        )
        if (action != null && onAction != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(PillShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/** Iconic M3 Expressive grouped settings/action card stack with 2.dp gaps & asymmetric corners. */
@Composable
fun GroupedContainer(
    itemCount: Int,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int, shape: Shape) -> Unit
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 0 until itemCount) {
            itemContent(i, groupedItemShape(i, itemCount))
        }
    }
}

@Composable
fun GroupedActionTile(
    title: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    iconBg: Color = MaterialTheme.colorScheme.primaryContainer,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    sharedKey: String? = null,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val scaleMod = if (onClick != null) Modifier.expressivePressScale(interaction, 0.98f) else Modifier
    Row(
        modifier
            .fillMaxWidth()
            .sharedCardBounds(sharedKey)
            .then(scaleMod)
            .clip(shape)
            .background(containerColor)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = ripple()) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Spacer(Modifier.height(1.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (value != null) {
            Spacer(Modifier.width(10.dp))
            Text(value, style = MaterialTheme.typography.labelLarge.tabular(), color = valueColor, textAlign = TextAlign.End, maxLines = 2)
        }
        if (showChevron && onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = scheme.onPrimary,
            checkedTrackColor = scheme.primary,
            checkedBorderColor = scheme.primary,
            checkedIconColor = scheme.primary,
            uncheckedThumbColor = scheme.outline,
            uncheckedTrackColor = scheme.surfaceContainerHighest,
            uncheckedBorderColor = scheme.outline,
            uncheckedIconColor = scheme.surfaceContainerHighest
        ),
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize)
            )
        }
    )
}

@Composable
fun GroupedToggleTile(
    title: String,
    shape: Shape,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    iconBg: Color = MaterialTheme.colorScheme.primaryContainer,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var localChecked by remember(checked) { mutableStateOf(checked) }
    val flip: (Boolean) -> Unit = { next ->
        if (next != localChecked) {
            localChecked = next
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onCheckedChange(next)
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .clickable { flip(!localChecked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Spacer(Modifier.height(1.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailingAction != null) {
            trailingAction()
            Spacer(Modifier.width(4.dp))
        } else {
            Spacer(Modifier.width(10.dp))
        }
        ExpressiveSwitch(checked = localChecked, onCheckedChange = flip)
    }
}

@Composable
fun Pill(
    text: String,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    leadingDot: Color? = null,
    dotActive: Boolean = false,
    icon: ImageVector? = null
) {
    Row(
        Modifier.clip(PillShape).background(container).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingDot != null) {
            PulseDot(color = leadingDot, active = dotActive, size = 6.dp)
            Spacer(Modifier.width(4.dp))
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = content, maxLines = 1)
    }
}

/** Expressive segmented control with spring-sliding active pill indicator. */
@Composable
fun ExpressiveSegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
    pillColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest
) {
    val haptic = LocalHapticFeedback.current
    val safeIdx = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(PillShape)
            .background(containerColor)
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / options.size.coerceAtLeast(1)
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * safeIdx,
            animationSpec = ExpressiveMotion.spatialBouncy(),
            label = "seg-offset"
        )
        Box(
            Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(PillShape)
                .background(pillColor)
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val selected = idx == safeIdx
                val textColor by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = ExpressiveMotion.effectsDefault(),
                    label = "seg-color"
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(PillShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (idx != safeIdx) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun MetricCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    iconVec: ImageVector? = null,
    @androidx.annotation.DrawableRes icon: Int? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    sharedKey: String? = null,
    onClick: (() -> Unit)? = null
) {
    AppCard(
        modifier = modifier,
        color = containerColor,
        sharedKey = sharedKey,
        onClick = onClick,
        padding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                iconVec != null -> {
                    Box(
                        Modifier.size(28.dp).clip(RoundedCornerShape(10.dp)).background(accentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(iconVec, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                icon != null -> {
                    Box(
                        Modifier.size(28.dp).clip(RoundedCornerShape(10.dp)).background(accentColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(icon), contentDescription = null, tint = accentColor, modifier = Modifier.size(15.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                }
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            RollingText(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = GoogleSansDisplay),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            if (unit != null) {
                Spacer(Modifier.width(3.dp))
                Text(unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val base = Modifier.fillMaxWidth()
    val clickMod = if (onClick != null) base.clickable(onClick = onClick) else base
    Row(clickMod.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        if (trailing != null) trailing() else {
            Text(value, style = MaterialTheme.typography.bodyMedium.tabular(), color = valueColor, fontWeight = FontWeight.Medium, textAlign = TextAlign.End, modifier = Modifier.weight(1.2f, fill = false))
        }
    }
}

@Composable
fun DividerLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)))
}

/** M3 Expressive morphing pill button (corners gently tighten on press). */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 14.dp else 26.dp, ExpressiveMotion.spatialFast(), label = "btn-shape")
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.height(52.dp).expressivePressScale(interaction, 0.97f),
        shape = RoundedCornerShape(corner),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 14.dp else 26.dp, ExpressiveMotion.spatialFast(), label = "tbtn-shape")
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.height(52.dp).expressivePressScale(interaction, 0.97f),
        shape = RoundedCornerShape(corner),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SmallTextButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, shape = PillShape, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String? = null, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    var localChecked by remember(checked) { mutableStateOf(checked) }
    val flip: (Boolean) -> Unit = { next ->
        if (next != localChecked) {
            localChecked = next
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onCheckedChange(next)
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable { flip(!localChecked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        ExpressiveSwitch(checked = localChecked, onCheckedChange = flip)
    }
}

@Composable
fun ActionRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    @androidx.annotation.DrawableRes icon: Int? = null,
    iconVec: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = onClick != null
) {
    val haptic = LocalHapticFeedback.current
    val base = Modifier.fillMaxWidth()
    val clickMod = if (onClick != null) base.clickable {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    } else base
    Row(clickMod.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            iconVec != null -> {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(iconVec, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            icon != null -> {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(value, style = MaterialTheme.typography.labelLarge.tabular(), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End)
        }
        if (showChevron) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun RoundIcon(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onPrimaryContainer, bg: Color = MaterialTheme.colorScheme.primaryContainer) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun RoundIcon(@androidx.annotation.DrawableRes icon: Int, tint: Color = MaterialTheme.colorScheme.onPrimaryContainer, bg: Color = MaterialTheme.colorScheme.primaryContainer) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(bg), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** Smooth collapsing LargeFlexibleTopAppBar container for top-level tabs. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveTabPage(
    title: String,
    scrollState: androidx.compose.foundation.ScrollState,
    topAppBarState: TopAppBarState = rememberTopAppBarState(),
    kicker: String? = null,
    liveDot: Boolean = false,
    liveColor: Color = batteryColors.healthy,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state = topAppBarState)
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {
        LargeFlexibleTopAppBar(
            title = {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            subtitle = if (kicker != null) {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (liveDot) {
                            PulseDot(color = liveColor, active = true, size = 6.dp)
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            kicker,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else null,
            actions = {
                if (actions != null) {
                    Box(Modifier.padding(end = 8.dp)) { actions() }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
            ),
            scrollBehavior = scrollBehavior
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = Spacing.md)
                .padding(bottom = Spacing.bottomBarClearance)
                .navigationBarsPadding(),
            content = content
        )
    }
}

/** Smooth collapsing LargeFlexibleTopAppBar sub-screen with predictive back handling. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(onBack = onBack)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
    Column(
        Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) {
        LargeFlexibleTopAppBar(
            title = {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            subtitle = if (subtitle != null) {
                { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else null,
            navigationIcon = {
                Box(Modifier.padding(start = 8.dp)) {
                    TonalIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            },
            actions = { actions?.invoke() },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
            ),
            scrollBehavior = scrollBehavior
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.md)
                .padding(bottom = Spacing.xxl)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    dismissOnSelect: Boolean = true,
    doneLabel: String = "Done"
) {
    val haptic = LocalHapticFeedback.current
    var currentIdx by remember(selectedIndex) { mutableStateOf(selectedIndex) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 4.dp))
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
            Spacer(Modifier.height(12.dp))
            GroupedContainer(options.size) { index, shape ->
                val selected = index == currentIdx
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentIdx = index
                            onSelect(index)
                            if (dismissOnSelect) onDismiss()
                        }
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        options[index],
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                    if (selected) {
                        Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            if (!dismissOnSelect) {
                Spacer(Modifier.height(14.dp))
                PrimaryButton(doneLabel, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun NumberDialog(
    title: String,
    label: String,
    initial: String,
    suffix: String,
    helper: String? = null,
    allowZero: Boolean = false,
    minValue: Int = if (allowZero) 0 else 1,
    maxValue: Int = Int.MAX_VALUE,
    icon: ImageVector? = null,
    presets: List<Int> = emptyList(),
    presetFormat: (Int) -> String = { "$it$suffix" },
    clearLabel: String? = null,
    onClear: (() -> Unit)? = null,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var text by remember { mutableStateOf(initial.takeUnless { allowZero && it == "0" }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    RoundIcon(icon, tint = MaterialTheme.colorScheme.onPrimaryContainer, bg = MaterialTheme.colorScheme.primaryContainer)
                    Spacer(Modifier.width(12.dp))
                }
                Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (helper != null) {
                    Text(helper, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { ch -> ch.isDigit() }.take(6); error = null },
                    label = { Text(label) },
                    suffix = { Text(suffix, style = MaterialTheme.typography.labelLarge.tabular()) },
                    singleLine = true,
                    isError = error != null,
                    shape = RoundedCornerShape(20.dp),
                    textStyle = MaterialTheme.typography.titleLarge.tabular(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (presets.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        presets.forEach { p ->
                            val selected = text.toIntOrNull() == p
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        text = p.toString()
                                        error = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    presetFormat(p),
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                AnimatedVisibility(visible = error != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onClear != null && clearLabel != null) {
                    TextButton(onClick = { onClear(); onDismiss() }, shape = PillShape) {
                        Text(clearLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button(
                    onClick = {
                        val v = text.toIntOrNull()
                        when {
                            v == null && allowZero && onClear == null -> { onConfirm(0); onDismiss() }
                            v == null || v < minValue || v > maxValue -> error = if (maxValue < Int.MAX_VALUE) "Enter $minValue–$maxValue $suffix." else "Enter a valid number."
                            else -> { onConfirm(v); onDismiss() }
                        }
                    },
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) { Text("Save") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, shape = PillShape) { Text("Cancel") } }
    )
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(vertical = 6.dp))
}

@Composable
fun HelpCard(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 6.dp, vertical = 6.dp)
    )
}

@Composable
fun SplitBar(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier, height: Dp = 12.dp) {
    Row(modifier.fillMaxWidth().height(height).clip(PillShape), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        parts.forEach { (fraction, color) ->
            if (fraction > 0.001f) {
                val animWeight by animateFloatAsState(
                    targetValue = fraction.coerceAtLeast(0.03f),
                    animationSpec = ExpressiveMotion.spatialDefault(),
                    label = "split-w"
                )
                Box(Modifier.weight(animWeight).fillMaxHeight().clip(PillShape).background(color))
            }
        }
    }
}

/**
 * AccuBattery-inspired 0%..100% session level range bar:
 * muted full track, soft tinted trail to start, vivid active span across the session.
 */
@Composable
fun SessionRangeBar(
    fromPct: Int,
    toPct: Int,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp
) {
    val lo = minOf(fromPct, toPct).coerceIn(0, 100) / 100f
    val hi = maxOf(fromPct, toPct).coerceIn(0, 100) / 100f
    val animLo by animateFloatAsState(lo, ExpressiveMotion.spatialDefault(), label = "range-lo")
    val animHi by animateFloatAsState(hi, ExpressiveMotion.spatialDefault(), label = "range-hi")
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(height)) {
        val h = size.height
        val w = size.width
        val cr = CornerRadius(h / 2f, h / 2f)
        // Base 0..100 track
        drawRoundRect(trackColor, Offset.Zero, Size(w, h), cr)
        // Soft trail leading up to the session start
        if (animLo > 0.005f) {
            drawRoundRect(color.copy(alpha = 0.22f), Offset.Zero, Size((w * animLo + h * 0.5f).coerceAtMost(w), h), cr)
        }
        // Active session span
        val startX = w * animLo
        val spanW = ((w * animHi) - startX).coerceAtLeast(h)
        drawRoundRect(color, Offset(startX.coerceAtMost(w - spanW), 0f), Size(spanW.coerceAtMost(w), h), cr)
    }
}

/**
 * Thick M3 Expressive split-track slider inspired by ColorOS Enhancer's M3Slider + preset chips below.
 * Features thinning thumb grip (4dp -> 2dp on touch), adaptive inner/outer icon, stop dot & haptic ticks.
 */
@Composable
fun ExpressiveSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    presets: List<Int>,
    format: (Int) -> String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onAccentColor: Color = MaterialTheme.colorScheme.onPrimary,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    onTrackColor: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    val haptic = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf(false) }
    var draft by remember(value) { mutableStateOf(value) }
    val shownValue = if (dragging) draft else value
    val min = range.first
    val max = range.last.coerceAtLeast(min + 1)
    val targetFrac = ((shownValue - min).toFloat() / (max - min)).coerceIn(0f, 1f)
    val smoothFrac by animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = ExpressiveMotion.screenTween(240),
        label = "slider-pos"
    )
    // Instant finger tracking while dragging — zero spring lag!
    val animFrac = if (dragging) targetFrac else smoothFrac
    val gripWidthDp by animateDpAsState(
        targetValue = if (dragging) 2.dp else 4.dp,
        animationSpec = ExpressiveMotion.effectsTween(180),
        label = "slider-grip"
    )

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Surface(
                shape = PillShape,
                color = accentColor.copy(alpha = 0.14f),
                contentColor = accentColor
            ) {
                Text(
                    format(shownValue),
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(shownValue.toFloat(), min.toFloat()..max.toFloat())
                    if (enabled) {
                        setProgress { target ->
                            val clamped = target.roundToInt().coerceIn(min, max)
                            onValueChange(clamped)
                            true
                        }
                    }
                }
                .pointerInput(enabled, min, max) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { pos ->
                        val frac = ((pos.x - 4.dp.toPx()) / (size.width - 8.dp.toPx()).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val picked = (min + (frac * (max - min)).roundToInt()).coerceIn(min, max)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        draft = picked
                        onValueChange(picked)
                    }
                }
                .pointerInput(enabled, min, max) {
                    if (!enabled) return@pointerInput
                    var lastBucket = -1
                    detectHorizontalDragGestures(
                        onDragStart = { pos ->
                            dragging = true
                            val frac = ((pos.x - 4.dp.toPx()) / (size.width - 8.dp.toPx()).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            draft = (min + (frac * (max - min)).roundToInt()).coerceIn(min, max)
                            lastBucket = ((draft - min) * 20) / (max - min)
                        },
                        onDragEnd = {
                            dragging = false
                            onValueChange(draft)
                        },
                        onDragCancel = {
                            dragging = false
                            draft = value
                        }
                    ) { change, _ ->
                        change.consume()
                        val frac = ((change.position.x - 4.dp.toPx()) / (size.width - 8.dp.toPx()).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val next = (min + (frac * (max - min)).roundToInt()).coerceIn(min, max)
                        if (next != draft) {
                            draft = next
                            val bucket = ((next - min) * 20) / (max - min)
                            if (bucket != lastBucket) {
                                lastBucket = bucket
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            val edgePad = 4.dp
            val totalWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() }
            val edgePx = with(androidx.compose.ui.platform.LocalDensity.current) { edgePad.toPx() }
            val thumbX = edgePx + (totalWidthPx - edgePx * 2f) * animFrac
            val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { 5.dp.toPx() }
            val activeEnd = (thumbX - gapPx).coerceAtLeast(0f)
            val iconFitsInside = activeEnd >= with(androidx.compose.ui.platform.LocalDensity.current) { 42.dp.toPx() }

            Canvas(Modifier.fillMaxSize()) {
                val trackH = 36.dp.toPx()
                val topY = (size.height - trackH) / 2f
                val outerR = 14.dp.toPx()
                val innerR = 4.dp.toPx()

                fun drawSplitSegment(left: Float, right: Float, leftR: Float, rightR: Float, color: Color) {
                    val segW = right - left
                    if (segW <= 1f) return
                    val maxR = minOf(segW / 2f, trackH / 2f)
                    val lr = minOf(leftR, maxR)
                    val rr = minOf(rightR, maxR)
                    val path = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = left,
                                top = topY,
                                right = right,
                                bottom = topY + trackH,
                                topLeftCornerRadius = CornerRadius(lr, lr),
                                topRightCornerRadius = CornerRadius(rr, rr),
                                bottomRightCornerRadius = CornerRadius(rr, rr),
                                bottomLeftCornerRadius = CornerRadius(lr, lr)
                            )
                        )
                    }
                    drawPath(path, color)
                }

                // Active filled bar
                drawSplitSegment(0f, activeEnd, outerR, innerR, accentColor)

                // Inactive bar + stop dot
                val inactiveStart = thumbX + gapPx
                if (inactiveStart < size.width - 1f) {
                    drawSplitSegment(inactiveStart, size.width, innerR, outerR, trackColor)
                    val stopX = size.width - 12.dp.toPx()
                    if (stopX - 3.dp.toPx() > inactiveStart + 4.dp.toPx()) {
                        drawCircle(onTrackColor.copy(alpha = 0.72f), radius = 2.4.dp.toPx(), center = Offset(stopX, size.height / 2f))
                    }
                }

                // Thinning vertical pill grip thumb
                val gripW = gripWidthDp.toPx()
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(thumbX - gripW / 2f, 2.dp.toPx()),
                    size = Size(gripW, size.height - 4.dp.toPx()),
                    cornerRadius = CornerRadius(gripW / 2f, gripW / 2f)
                )
            }

            if (icon != null) {
                val iconOffsetDp = with(androidx.compose.ui.platform.LocalDensity.current) {
                    if (iconFitsInside) 10.dp else (thumbX + gapPx + 8.dp.toPx()).toDp()
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (iconFitsInside) onAccentColor else onTrackColor,
                    modifier = Modifier.offset(x = iconOffsetDp).size(18.dp)
                )
            }
        }

        if (presets.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { preset ->
                    val selected = shownValue == preset
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val chipRadius by animateDpAsState(
                        targetValue = when {
                            pressed -> 8.dp
                            selected -> 20.dp
                            else -> 12.dp
                        },
                        animationSpec = ExpressiveMotion.spatialFast(),
                        label = "preset-r-$preset"
                    )
                    val bg by animateColorAsState(
                        if (selected) accentColor else MaterialTheme.colorScheme.surfaceContainerHighest,
                        animationSpec = ExpressiveMotion.effectsDefault(),
                        label = "preset-bg-$preset"
                    )
                    val fg by animateColorAsState(
                        if (selected) onAccentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = ExpressiveMotion.effectsDefault(),
                        label = "preset-fg-$preset"
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(chipRadius))
                            .background(bg)
                            .clickable(interactionSource = interaction, indication = ripple()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                draft = preset
                                onValueChange(preset)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            format(preset),
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Grouped alert toggle card that expands directly underneath with join()-flattened touching corners
 * revealing an ExpressiveSliderRow + quick preset chips when enabled.
 */
@Composable
fun ExpandableAlertTile(
    title: String,
    subtitle: String,
    index: Int,
    count: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    sliderLabel: String,
    value: Int,
    range: IntRange,
    presets: List<Int>,
    format: (Int) -> String,
    onValueChange: (Int) -> Unit,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onAccentColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    val headShape = groupedItemShape(index, count, openBottom = checked)
    val tailShape = groupedItemShape(index, count, openTop = true)
    var localChecked by remember(checked) { mutableStateOf(checked) }
    val flip: (Boolean) -> Unit = { next ->
        localChecked = next
        onCheckedChange(next)
    }
    Column(Modifier.fillMaxWidth()) {
        GroupedToggleTile(
            title = title,
            subtitle = subtitle,
            shape = headShape,
            checked = localChecked,
            onCheckedChange = flip,
            icon = icon,
            iconBg = iconBg,
            iconTint = iconTint
        )
        AnimatedVisibility(
            visible = localChecked,
            enter = expandVertically(ExpressiveMotion.screenTween(280)) + fadeIn(ExpressiveMotion.effectsTween(180)),
            exit = shrinkVertically(ExpressiveMotion.screenTween(220)) + fadeOut(ExpressiveMotion.effectsTween(120))
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(tailShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)
            ) {
                Column {
                    DividerLine()
                    Spacer(Modifier.height(12.dp))
                    ExpressiveSliderRow(
                        label = sliderLabel,
                        value = value,
                        range = range,
                        presets = presets,
                        format = format,
                        onValueChange = onValueChange,
                        icon = icon,
                        accentColor = accentColor,
                        onAccentColor = onAccentColor
                    )
                }
            }
        }
    }
}

/** Pill month selector with prev/next buttons and modal bottom-sheet picker. */
@Composable
fun MonthPickerBar(
    months: List<Pair<Long, String>>, // monthStartMs to detail label ("6 charges")
    selectedMonthMs: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var openSheet by remember { mutableStateOf(false) }
    val idx = months.indexOfFirst { it.first == selectedMonthMs }.coerceAtLeast(0)
    val canEarlier = idx < months.lastIndex
    val canLater = idx > 0
    val current = months.getOrNull(idx) ?: return

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = PillShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .clip(PillShape)
                .clickable { openSheet = true }
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    Calc.fmtMonthYear(current.first),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ExpandMore, contentDescription = "Choose month", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            current.second,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        TonalIconButton(
            Icons.Rounded.ChevronLeft,
            "Earlier month",
            onClick = { if (canEarlier) onSelect(months[idx + 1].first) },
            containerColor = if (canEarlier) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = if (canEarlier) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
        Spacer(Modifier.width(6.dp))
        TonalIconButton(
            Icons.Rounded.ChevronRight,
            "Later month",
            onClick = { if (canLater) onSelect(months[idx - 1].first) },
            containerColor = if (canLater) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = if (canLater) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
    }

    if (openSheet) {
        ChoiceDialog(
            title = "Choose a month",
            options = months.map { "${Calc.fmtMonthYear(it.first)}  ·  ${it.second}" },
            selectedIndex = idx,
            onSelect = { onSelect(months[it].first) },
            onDismiss = { openSheet = false }
        )
    }
}
