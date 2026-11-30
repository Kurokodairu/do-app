package dev.jsvendsli.doq.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

data class SwipeAction(
    val label: String,
    @DrawableRes val icon: Int,
    val background: Color,
    val content: Color,
    val onSwipe: () -> Unit,
)

enum class Haptic { ARM, DISARM, CONFIRM }

/** Uses the newer gesture haptics on Android 14+ (Nothing OS has good ones), simpler ticks before that. */
fun View.haptic(kind: Haptic) {
    val constant = when (kind) {
        Haptic.ARM -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.CLOCK_TICK
        Haptic.DISARM -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE else HapticFeedbackConstants.CLOCK_TICK
        Haptic.CONFIRM -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    }
    performHapticFeedback(constant)
}

/**
 * A row you can swipe right ([start]) or left ([end]).
 *
 * - A rounded pill grows out from the edge and follows your finger.
 * - Past the threshold the pill fills with the action's colour, the icon pops, the label slides
 *   in and the phone ticks. Pull back and it disarms with a softer tick.
 * - Let go while armed (or flick fast) and the card flies off, then the action runs.
 *   Let go early and it springs back. Swiping a side with no action only gives a little.
 * - TalkBack gets both actions as custom actions, so nothing depends on the gesture.
 */
@Composable
fun SwipeRow(
    start: SwipeAction?,
    end: SwipeAction?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = LocalDo.current
    val view = LocalView.current
    val density = LocalDensity.current

    var width by remember { mutableFloatStateOf(0f) }
    var offset by remember { mutableFloatStateOf(0f) }
    var raw by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val minThreshold = with(density) { 88.dp.toPx() }
    val deadZone = with(density) { 20.dp.toPx() }
    val gap = with(density) { 6.dp.toPx() }
    val threshold = maxOf(width * 0.3f, minThreshold)

    fun actionFor(x: Float) = when {
        x > 0f -> start
        x < 0f -> end
        else -> null
    }

    /** Finger position → card position: free up to the threshold, rubbery after, stiff where there's no action. */
    fun resist(x: Float): Float {
        val a = abs(x)
        if (actionFor(x) == null) return x.sign * minOf(a * 0.12f, deadZone)
        return if (a <= threshold) x else x.sign * (threshold + (a - threshold) * 0.45f)
    }

    val dragState = rememberDraggableState { delta ->
        raw += delta
        offset = resist(raw)
        val nowArmed = actionFor(raw) != null && abs(raw) >= threshold
        if (nowArmed != armed) {
            armed = nowArmed
            view.haptic(if (nowArmed) Haptic.ARM else Haptic.DISARM)
        }
    }

    val action = actionFor(offset)
    val active = armed || busy
    val progress = if (threshold > 0f) (abs(offset) / threshold).coerceIn(0f, 1f) else 0f

    val pillColor by animateColorAsState(
        targetValue = when {
            action == null -> Color.Transparent
            active -> action.background
            else -> c.card
        },
        animationSpec = tween(140),
        label = "pill",
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            action == null -> Color.Transparent
            active -> action.content
            else -> action.background
        },
        animationSpec = tween(140),
        label = "icon",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (active) 1.15f else 0.55f + 0.4f * progress,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 650f),
        label = "iconScale",
    )

    Box(modifier.onSizeChanged { width = it.width.toFloat() }) {
        // ---- The pill behind the card
        if (action != null && abs(offset) > 1f) {
            val pillWidth = with(density) { (abs(offset) - gap).coerceAtLeast(0f).toDp() }
            val fromStart = offset > 0f
            Row(
                modifier = Modifier
                    .align(if (fromStart) Alignment.CenterStart else Alignment.CenterEnd)
                    .width(pillWidth)
                    .fillMaxHeight()
                    .clip(CardShape)
                    .background(pillColor)
                    .padding(horizontal = 18.dp),
                horizontalArrangement = if (fromStart) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!fromStart) {
                    AnimatedVisibility(
                        visible = active,
                        enter = fadeIn(tween(120)) + expandHorizontally(expandFrom = Alignment.End),
                        exit = fadeOut(tween(90)) + shrinkHorizontally(shrinkTowards = Alignment.End),
                    ) {
                        Row {
                            Text(action.label, color = action.content, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                }
                Box(Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale }) {
                    DoIcon(action.icon, iconTint, size = 20)
                }
                if (fromStart) {
                    AnimatedVisibility(
                        visible = active,
                        enter = fadeIn(tween(120)) + expandHorizontally(expandFrom = Alignment.Start),
                        exit = fadeOut(tween(90)) + shrinkHorizontally(shrinkTowards = Alignment.Start),
                    ) {
                        Row {
                            Spacer(Modifier.width(8.dp))
                            Text(action.label, color = action.content, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        // ---- The card
        Box(
            Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .graphicsLayer {
                    // Lifts a little while you drag it.
                    shadowElevation = progress * 6.dp.toPx()
                    shape = CardShape
                    clip = false
                }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = !busy,
                    onDragStarted = { raw = offset },
                    onDragStopped = { velocity ->
                        val target = actionFor(raw)
                        val flicked = abs(velocity) > 2200f && velocity.sign == raw.sign && abs(raw) > threshold * 0.35f
                        if (target != null && (armed || flicked)) {
                            busy = true
                            if (!armed) view.haptic(Haptic.ARM)
                            view.haptic(Haptic.CONFIRM)
                            val out = raw.sign * (width + gap)
                            animate(offset, out, animationSpec = tween(180, easing = FastOutLinearInEasing)) { v, _ -> offset = v }
                            target.onSwipe()
                            // If the item left the list this row is gone and the coroutine is cancelled.
                            // If it's still here (e.g. it only changed section), slide it back in.
                            delay(380)
                            animate(offset, 0f, animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> offset = v }
                            busy = false
                        } else {
                            animate(
                                offset, 0f, initialVelocity = velocity,
                                animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
                            ) { v, _ -> offset = v }
                        }
                        armed = false
                        raw = 0f
                    },
                )
                .semantics {
                    customActions = listOfNotNull(
                        start?.let { CustomAccessibilityAction(it.label) { it.onSwipe(); true } },
                        end?.let { CustomAccessibilityAction(it.label) { it.onSwipe(); true } },
                    )
                },
        ) {
            content()
        }
    }
}
