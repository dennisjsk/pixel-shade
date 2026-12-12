package dev.pixelshade.panel

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private const val DISMISS_FRACTION = 0.4f
private const val FLING_VELOCITY = 1500f
private const val LOCKED_RESISTANCE = 0.2f
private const val CLEAR_DURATION = 250
private const val RESTORE_DELAY = 1000L

@Composable
fun Dismissible(
    isDismissible: Boolean,
    onDismissed: () -> Unit,
    modifier: Modifier = Modifier,
    clearRequest: Int = 0,
    clearDelay: Long = 0,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentOnDismissed by rememberUpdatedState(onDismissed)
    var width by remember { mutableFloatStateOf(1f) }

    suspend fun slideOut(direction: Float) {
        offset.animateTo(direction * width, tween(CLEAR_DURATION))
        currentOnDismissed()
        delay(RESTORE_DELAY)
        offset.animateTo(0f, spring())
    }

    LaunchedEffect(clearRequest) {
        if (clearRequest > 0 && isDismissible) {
            delay(clearDelay)
            offset.animateTo(width, tween(CLEAR_DURATION))
        }
    }

    Box(
        modifier
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    val resisted = if (isDismissible) delta else delta * LOCKED_RESISTANCE
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo(offset.value + resisted) }
                },
                onDragStopped = { velocity ->
                    val isPastThreshold = abs(offset.value) > width * DISMISS_FRACTION
                    val isFlung = abs(velocity) > FLING_VELOCITY && sign(velocity) == sign(offset.value)
                    if (isDismissible && (isPastThreshold || isFlung)) {
                        slideOut(sign(offset.value))
                    } else {
                        offset.animateTo(0f, spring())
                    }
                },
            )
            .graphicsLayer {
                translationX = offset.value
                alpha = 1f - (abs(offset.value) / width).coerceIn(0f, 1f)
            },
    ) {
        content()
    }
}
