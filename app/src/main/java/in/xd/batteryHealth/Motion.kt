package `in`.xd.batteryHealth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Tuned Material 3 Expressive spring physics specs & exact cubic-bezier curves. */
object ExpressiveMotion {
    val FastSpatialEasing = CubicBezierEasing(0.42f, 1.67f, 0.21f, 0.9f)
    val SpatialEasing = CubicBezierEasing(0.38f, 1.21f, 0.22f, 1.0f)
    val ScreenEasing = CubicBezierEasing(0.27f, 1.06f, 0.18f, 1.0f)
    val EffectsEasing = CubicBezierEasing(0.34f, 0.8f, 0.34f, 1.0f)

    const val EffectsMs = 200
    const val FastSpatialMs = 350
    const val SpatialMs = 500

    fun <T> spatialFast() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = 620f
    )

    fun <T> spatialDefault() = spring<T>(
        dampingRatio = 0.76f,
        stiffness = 380f
    )

    fun <T> spatialBouncy() = spring<T>(
        dampingRatio = 0.62f,
        stiffness = 440f
    )

    fun <T> effectsDefault() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 900f
    )

    fun <T> screenTween(durationMs: Int = 420) = tween<T>(durationMs, easing = ScreenEasing)
    fun <T> effectsTween(durationMs: Int = EffectsMs) = tween<T>(durationMs, easing = EffectsEasing)
}

private val NUMBER_TOKEN_REGEX = Regex("[0-9.,+\\-–]+")

/** Replaces numbers with `#` so ticking digits don't re-trigger full text crossfades. */
fun wordingKey(text: String): String = text.replace(NUMBER_TOKEN_REGEX, "#")

/**
 * Crossfades smoothly ONLY when the wording structure changes; live digit updates
 * swap immediately in place with tabular numerals to eliminate distracting flicker.
 */
@Composable
fun StableSwapText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = 2
) {
    AnimatedContent(
        targetState = text,
        contentKey = { wordingKey(it) },
        modifier = modifier,
        transitionSpec = {
            fadeIn(ExpressiveMotion.effectsTween(220))
                .togetherWith(fadeOut(ExpressiveMotion.effectsTween(140)))
                .using(SizeTransform(clip = false))
        },
        label = "stable-swap"
    ) { value ->
        Text(
            text = value,
            style = style.tabular(),
            color = color,
            fontWeight = fontWeight,
            maxLines = maxLines
        )
    }
}

/** Smooth scale-squish micro-interaction bound to a MutableInteractionSource. */
@Composable
fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.968f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = if (pressed) ExpressiveMotion.spatialFast() else ExpressiveMotion.spatialBouncy(),
        label = "press-scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Lightweight staggered entrance animation (runs once per mount, fast & crisp). */
fun Modifier.staggeredEnter(index: Int, offsetYPx: Float = 36f): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (index > 0) delay((index.coerceAtMost(8) * 32L))
        progress.animateTo(1f, ExpressiveMotion.spatialDefault())
    }
    this.graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * offsetYPx
    }
}

/** Optional SharedTransition sharedBounds wrapper — safe even outside SharedTransitionLayout. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCardBounds(key: String?): Modifier {
    if (key == null) return this
    val shared = LocalSharedTransitionScope.current ?: return this
    val vis = LocalAnimatedVisibilityScope.current ?: return this
    return with(shared) {
        this@sharedCardBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = vis,
            boundsTransform = { _, _ -> ExpressiveMotion.spatialDefault() },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds
        )
    }
}

/** Smooth rolling transition when displayed metric strings change. */
@Composable
fun RollingText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1
) {
    AnimatedContent(
        targetState = text,
        modifier = modifier,
        transitionSpec = {
            val rising = targetState.length >= initialState.length && targetState >= initialState
            val inSlide = if (rising) { h: Int -> h / 2 } else { h: Int -> -h / 2 }
            val outSlide = if (rising) { h: Int -> -h / 2 } else { h: Int -> h / 2 }
            (slideInVertically(ExpressiveMotion.spatialDefault(), inSlide) + fadeIn(tween(180)))
                .togetherWith(slideOutVertically(ExpressiveMotion.spatialFast(), outSlide) + fadeOut(tween(120)))
                .using(SizeTransform(clip = false))
        },
        label = "rolling-text"
    ) { value ->
        Text(
            text = value,
            style = style.tabular(),
            color = color,
            fontWeight = fontWeight,
            maxLines = maxLines
        )
    }
}

/** Per-character rolling odometer digits for hero battery health % / level / watts. */
@Composable
fun RollingDigits(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null
) {
    Row(modifier = modifier) {
        text.forEachIndexed { idx, ch ->
            // Use reversed position key so ones/tens stay anchored cleanly
            val slotKey = text.length - idx
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    val up = targetState >= initialState
                    (slideInVertically(ExpressiveMotion.spatialBouncy()) { if (up) it / 2 else -it / 2 } + fadeIn(tween(160)))
                        .togetherWith(slideOutVertically(ExpressiveMotion.spatialFast()) { if (up) -it / 2 else it / 2 } + fadeOut(tween(110)))
                        .using(SizeTransform(clip = false))
                },
                label = "digit-$slotKey"
            ) { c ->
                Text(
                    text = c.toString(),
                    style = style.tabular(),
                    color = color,
                    fontWeight = fontWeight,
                    maxLines = 1
                )
            }
        }
    }
}

/** Subtle breathing status dot for live charging / monitoring / active tests. */
@Composable
fun PulseDot(
    color: Color,
    active: Boolean = true,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    if (!active) {
        Box(modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.7f)))
        return
    }
    val inf = rememberInfiniteTransition(label = "pulse-dot")
    val pulse by inf.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse-scale"
    )
    val glowAlpha by inf.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse-alpha"
    )
    Box(modifier.size(size * 1.9f), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Box(
            Modifier
                .size(size)
                .scale(pulse)
                .clip(CircleShape)
                .background(color.copy(alpha = glowAlpha))
        )
        Box(Modifier.size(size * 0.85f).clip(CircleShape).background(color))
    }
}
