package com.quranhub.app.ui.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.ImagePageGeometry
import com.quranhub.app.data.ImagePageStore
import com.quranhub.app.ui.theme.LocalPageStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** A mushaf page that is a picture ([file]), with the same touch, highlight and bookmark behaviour as a text page. */
@Composable
internal fun ImagePage(
    page: Int,
    store: ImagePageStore,
    file: File,
    highlight: AyahRef?,
    bookmarked: Set<AyahRef>,
    onTap: () -> Unit,
    onLongPressAyah: (AyahRef) -> Unit,
    onPageNumberTap: (() -> Unit)?,
) {
    val pageStyle = LocalPageStyle.current
    val accent = MaterialTheme.colorScheme.primary
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    PageFrame(page, store, onPageNumberTap) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val insetPx = with(density) { 10.dp.toPx() }
            val bitmap by produceState(PageImages.cached(file), file, widthPx) {
                if (value == null) value = withContext(Dispatchers.IO) { PageImages.load(file, widthPx.roundToInt()) }
            }
            val shown = bitmap
            val aspect = if (shown == null) DEFAULT_ASPECT else shown.width.toFloat() / shown.height
            val geometry = remember(page, store, aspect, widthPx, heightPx) {
                ImagePageGeometry(store.segments(page), aspect, widthPx, heightPx, insetPx)
            }
            val filter = remember(pageStyle) { if (pageStyle.isDark) darkInk(pageStyle.ink) else null }
            Canvas(Modifier.fillMaxSize().pointerInput(geometry) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { pos ->
                        geometry.ayahAt(pos.x, pos.y)?.let {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPressAyah(it)
                        }
                    },
                )
            }) {
                val at = geometry.image
                // The pictures are opaque, black on white, so they are blended onto the paper: multiplied on light
                // pages, and on dark ones turned light on black and screened. The paper is drawn here first, as the
                // page may sit in a layer of its own.
                drawRect(pageStyle.background, Offset(at.left, at.top), Size(at.width, at.height))
                highlight?.let { ayah ->
                    geometry.highlightRects(ayah).forEach { r ->
                        val padY = r.height * 0.03f
                        drawRoundRect(pageStyle.highlight, Offset(r.left, r.top + padY), Size(r.width, r.height - 2 * padY), CornerRadius(18f))
                    }
                }
                // Some pictures have a stray scan line along an edge: leave the outermost pixels out (the ornate
                // pages 1 and 2 are framed right up to the edge).
                val trim = if (page <= 2) 0 else 2
                val scale = if (shown == null) 1f else at.width / shown.width
                if (shown != null) drawImage(
                    shown.asImageBitmap(), srcOffset = IntOffset(trim, trim),
                    srcSize = IntSize(shown.width - 2 * trim, shown.height - 2 * trim),
                    dstOffset = IntOffset((at.left + trim * scale).roundToInt(), (at.top + trim * scale).roundToInt()),
                    dstSize = IntSize((at.width - 2 * trim * scale).roundToInt(), (at.height - 2 * trim * scale).roundToInt()),
                    colorFilter = filter, blendMode = if (pageStyle.isDark) BlendMode.Screen else BlendMode.Multiply, filterQuality = FilterQuality.High,
                )
                bookmarked.forEach { ayah ->
                    val row = geometry.markerRow(ayah) ?: return@forEach
                    drawRibbon(accent, minOf(row.right + 2f, size.width - 14f), row.midY - 18f, 14f, 36f)
                }
            }
        }
    }
}

/** Width / height of most page pictures, until the real one is known. */
private const val DEFAULT_ASPECT = 850f / 1245f

/**
 * Dark pages: lightness is turned round but hues stay (invert, then rotate the hue by half a turn), so black
 * text becomes the theme's own [ink], white becomes black, and the ayah markers stay gold.
 */
private fun darkInk(ink: Color): ColorFilter {
    val hue = arrayOf(floatArrayOf(-0.574f, 1.430f, 0.144f), floatArrayOf(0.426f, 0.430f, 0.144f), floatArrayOf(0.426f, 1.430f, -0.856f))
    val scale = floatArrayOf(ink.red, ink.green, ink.blue)
    val m = FloatArray(20)
    for (row in 0..2) {
        for (column in 0..2) m[row * 5 + column] = -hue[row][column] * scale[row]
        m[row * 5 + 4] = 255f * scale[row]
    }
    m[18] = 1f
    return ColorFilter.colorMatrix(ColorMatrix(m))
}

/** Page pictures decoded off the main thread; the last few stay in memory. */
internal object PageImages {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    // A new version of a pack keeps the file names, so the time is part of the key.
    private fun key(file: File) = "${file.path}@${file.lastModified()}"

    fun cached(file: File): Bitmap? = cache.get(key(file))

    fun load(file: File, targetWidth: Int): Bitmap? =
        cached(file) ?: decode(file, targetWidth)?.also { cache.put(key(file), it) }

    /** The dark parts of a page as an alpha mask, for a thumbnail drawn in the ink colour. */
    fun inkMask(file: File, targetWidth: Int): Bitmap? {
        val page = decode(file, targetWidth) ?: return null
        val mask = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint().apply {
            // alpha = 255 - lightness
            colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, -0.3f, -0.59f, -0.11f, 0f, 255f))
        }
        android.graphics.Canvas(mask).drawBitmap(page, 0f, 0f, paint)
        return mask.extractAlpha()
    }

    /** Decoded no larger than needed to fill [targetWidth] pixels. */
    fun decode(file: File, targetWidth: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        if (options.outWidth <= 0) return null
        var sample = 1
        while (options.outWidth / (sample * 2) >= targetWidth) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
