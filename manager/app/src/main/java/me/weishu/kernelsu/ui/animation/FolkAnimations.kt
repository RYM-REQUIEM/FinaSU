package me.weishu.kernelsu.ui.animation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.weishu.kernelsu.ui.theme.FolkMotion

/**
 * Named transitions, so the same kind of change reads the same wherever it happens. The timings
 * themselves live in [FolkMotion]; what is kept here is how they are combined.
 */
object FolkTransitions {

    /** How far a control shrinks while it leaves its slot, and grows back on the way in. */
    private const val SlotScale = 0.7f

    /**
     * A control taking up, or giving back, room in a row of controls. The slot resizes so the
     * controls beside it slide over instead of jumping, while the control itself scales and fades.
     */
    val SlotEnter: EnterTransition = fadeIn(FolkMotion.SlotFade) +
        scaleIn(initialScale = SlotScale, animationSpec = FolkMotion.SlotScale) +
        expandHorizontally(animationSpec = FolkMotion.SlotSize, expandFrom = Alignment.End)

    val SlotExit: ExitTransition = fadeOut(FolkMotion.SlotFade) +
        scaleOut(targetScale = SlotScale, animationSpec = FolkMotion.SlotScale) +
        shrinkHorizontally(animationSpec = FolkMotion.SlotSize, shrinkTowards = Alignment.End)
}

/**
 * Shows [content] as a slot that opens and closes around it, rather than appearing and vanishing in
 * place. Meant for a control that comes and goes among its neighbours — an app bar action, a chip, a
 * trailing button.
 */
@Composable
fun FolkAnimatedSlot(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enter: EnterTransition = FolkTransitions.SlotEnter,
    exit: ExitTransition = FolkTransitions.SlotExit,
    label: String = "FolkAnimatedSlot",
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = enter,
        exit = exit,
        label = label,
        content = content,
    )
}

/**
 * Breathing radar-style live indicator dot for active kernel subsystems
 * (KernelSU, VPNHide, NoMount VFS, FolkZygisk).
 */
@Composable
fun FolkLivePulseDot(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp,
) {
    val transition = rememberInfiniteTransition(label = "FolkLivePulseDot")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (active) 2.15f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseScale",
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = if (active) 0.45f else 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseAlpha",
    )
    Box(
        modifier = modifier.size(dotSize * 2.2f),
        contentAlignment = Alignment.Center,
    ) {
        if (active) {
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        alpha = pulseAlpha
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
        Box(
            modifier = Modifier
                .size(dotSize)
                .clip(CircleShape)
                .background(if (active) color else color.copy(alpha = 0.35f)),
        )
    }
}

/**
 * Smooth spring staggered entrance for dashboard cards and settings sections.
 */
@Composable
fun FolkStaggeredReveal(
    index: Int,
    modifier: Modifier = Modifier,
    stepDelayMs: Long = 35L,
    content: @Composable () -> Unit,
) {
    var revealed by remember(index) { mutableStateOf(false) }
    LaunchedEffect(index) {
        if (index > 0) delay((index.coerceAtMost(8)) * stepDelayMs)
        revealed = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "staggerAlpha",
    )
    val offsetY by animateDpAsState(
        targetValue = if (revealed) 0.dp else 14.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 360f),
        label = "staggerOffsetY",
    )
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            translationY = offsetY.toPx()
        },
    ) {
        content()
    }
}

/** Spring-smoothed progress fraction for rings and metric bars. */
@Composable
fun rememberSmoothProgress(target: Float, label: String = "SmoothProgress"): Float {
    val animated by animateFloatAsState(
        targetValue = target.coerceIn(0f, 1f),
        animationSpec = FolkMotion.smoothSpring(),
        label = label,
    )
    return animated
}
