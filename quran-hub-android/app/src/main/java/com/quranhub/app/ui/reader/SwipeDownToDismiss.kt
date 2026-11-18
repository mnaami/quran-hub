package com.quranhub.app.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Drag a floating card down to dismiss it: it follows the finger (fading a little), and
 * past 40% of its height or after a quick downward fling it is dismissed; otherwise it
 * springs back. Only vertical drags are taken, so the page slider still scrubs.
 */
@Composable
fun SwipeDownToDismiss(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val offset = remember { Animatable(0f) }
    var height by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)

    Box(
        modifier
            .onSizeChanged { height = maxOf(it.height, 1) }
            .graphicsLayer {
                translationY = offset.value
                alpha = 1f - (offset.value / height).coerceIn(0f, 1f) * 0.4f
            }
            .pointerInput(Unit) {
                val velocity = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { velocity.resetTracking() },
                    onVerticalDrag = { change, dy ->
                        velocity.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        scope.launch { offset.snapTo((offset.value + dy).coerceAtLeast(0f)) }
                    },
                    onDragEnd = {
                        val fling = velocity.calculateVelocity().y > 1200f
                        scope.launch {
                            if (offset.value > height * 0.4f || (fling && offset.value > 10f)) {
                                offset.animateTo(height + 120f, spring(stiffness = Spring.StiffnessMediumLow))
                                dismiss()
                                offset.snapTo(0f)
                            } else {
                                offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                )
            },
    ) {
        content()
        // Grabber: shows the card can be swiped away.
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(width = 36.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(2.dp)),
        )
    }
}
