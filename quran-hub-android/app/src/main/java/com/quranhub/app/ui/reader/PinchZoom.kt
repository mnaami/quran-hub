package com.quranhub.app.ui.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged

/** Zoom of a mushaf page (or of the auto-scroll strip): scale 1…[PageZoom.MAX] and a pan offset. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offsetX by mutableFloatStateOf(0f)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set
    val isZoomed get() = scale > 1.01f

    fun reset() { scale = 1f; offsetX = 0f; offsetY = 0f }

    internal fun apply(newScale: Float, x: Float, y: Float, width: Float, height: Float, panVertically: Boolean) {
        scale = PageZoom.clampScale(newScale)
        offsetX = PageZoom.clampOffset(x, scale, width)
        offsetY = if (panVertically) PageZoom.clampOffset(y, scale, height) else 0f
    }
}

/** Draws the content at the zoom of [state] (crisp: text is redrawn at the new scale). */
fun Modifier.zoomed(state: ZoomState): Modifier = graphicsLayer {
    scaleX = state.scale
    scaleY = state.scale
    translationX = state.offsetX
    translationY = state.offsetY
}

/**
 * Two fingers pinch to zoom around the fingers. While zoomed, one finger pans: both ways for a
 * page ([panVertically]; the pager can't turn until zoomed out), sideways only for the
 * auto-scroll strip, whose list keeps scrolling vertically under the finger. Pinching back
 * below 1× snaps to the plain page. Taps and long presses still reach the page.
 */
fun Modifier.pinchZoom(state: ZoomState, panVertically: Boolean): Modifier = pointerInput(state, panVertically) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val fingers = event.changes.count { it.pressed }
            val moved = event.changes.any { it.positionChanged() }
            if (moved && (fingers >= 2 || state.isZoomed)) {
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val center = Offset(w / 2, h / 2)
                val zoom = if (fingers >= 2) event.calculateZoom() else 1f
                val pan = event.calculatePan()
                val centroid = event.calculateCentroid(useCurrent = true).takeIf { it.isSpecified() } ?: center
                val old = state.scale
                val new = PageZoom.clampScale(old * zoom)
                // Keep the point under the fingers under the fingers.
                val ratio = new / old
                val x = centroid.x + pan.x - center.x - (centroid.x - center.x - state.offsetX) * ratio
                val y = centroid.y + pan.y - center.y - (centroid.y - center.y - state.offsetY) * ratio
                state.apply(new, x, y, w, h, panVertically)
                if (fingers >= 2 || panVertically) event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (state.scale < 1.05f) state.reset()
    }
}

private fun Offset.isSpecified() = x.isFinite() && y.isFinite()
