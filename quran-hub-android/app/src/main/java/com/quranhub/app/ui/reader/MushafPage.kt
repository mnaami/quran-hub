package com.quranhub.app.ui.reader

import android.graphics.Paint
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutLine
import com.quranhub.app.data.PageGeometry
import com.quranhub.app.data.PageLayout
import com.quranhub.app.data.Riwayah
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.ui.downloads.MissingPage
import com.quranhub.app.ui.localized

/**
 * One mushaf page in text mode. Layout comes from [PageGeometry] (shared with
 * hit testing and highlights): Hafs words are QPC glyph codes drawn with the
 * page's font; Warsh words are HarfBuzz-shaped glyph ids drawn with the
 * unmodified KFGQPC Warsh font. Long-press selects an ayah; tap toggles chrome.
 */
@Composable
fun MushafPage(
    page: Int,
    riwayah: Riwayah,
    pack: DevPack,
    highlight: AyahRef?,
    bookmarked: Set<AyahRef>,
    onTap: () -> Unit,
    onLongPressAyah: (AyahRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.page_n, page)
    val packs = remember { PackManager.get(pack.context) }
    // Reload when packs are installed or removed.
    val revision = packs.revision
    val store = pack.store(riwayah)
    val layout = remember(page, riwayah, revision) { store?.page(page) }
    val typeface = remember(page, riwayah, revision) {
        if (riwayah == Riwayah.Hafs) pack.pageTypeface(page) else pack.warshTypeface
    }
    Box(modifier.fillMaxSize().semantics { contentDescription = label }) {
        if (layout == null || typeface == null) {
            MissingPage(page, riwayah, packs, Modifier.pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) })
        } else {
            TextPage(layout, riwayah, pack, typeface, highlight, bookmarked, onTap, onLongPressAyah)
        }
    }
}

@Composable
private fun TextPage(
    layout: PageLayout,
    riwayah: Riwayah,
    pack: DevPack,
    typeface: android.graphics.Typeface,
    highlight: AyahRef?,
    bookmarked: Set<AyahRef>,
    onTap: () -> Unit,
    onLongPressAyah: (AyahRef) -> Unit,
) {
    val font = remember(typeface) { FontFamily(typeface) }
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    // Page colours from the page theme (Settings › Appearance › Page).
    val pageStyle = com.quranhub.app.ui.theme.LocalPageStyle.current
    val ink = pageStyle.ink
    val accent = MaterialTheme.colorScheme.primary
    val secondary = pageStyle.secondary
    val store = pack.store(riwayah)
    val hafsPage1 = remember { pack.pageTypeface(1) }
    val basmalah = remember { pack.hafs?.basmalahGlyphs.orEmpty() }
    val namesFont = remember { pack.surahNamesTypeface?.let { FontFamily(it) } }

    Column(Modifier.fillMaxSize().padding(top = 28.dp, bottom = 8.dp)) {
        PageHeader(
            juz = store?.juzForPage(layout.page),
            surahName = store?.surahForPage(layout.page)?.nameArabic,
            color = ink.copy(alpha = 0.78f),
        )
        BoxWithConstraints(Modifier.weight(1f)) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val insetPx = with(density) { 16.dp.toPx() }
            val geometry = remember(layout, widthPx, heightPx, font) {
                val ref = TextStyle(fontFamily = font, fontSize = with(density) { 100f.toSp() })
                val unit = layout.lines.map { line ->
                    (line as? LayoutLine.Words)?.words?.map { w ->
                        w.shaped?.unitWidth ?: (measurer.measure(w.glyph, ref).size.width / 100f)
                    }.orEmpty()
                }
                PageGeometry(layout, unit, widthPx, heightPx, PageGeometry.Metrics(horizontalInset = insetPx))
            }
            // Text words measured at the final size, once per page/size.
            // Measures marker glyph ink bounds (Hafs page font or the Warsh font).
            val markerInk = remember(geometry, typeface) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface; textSize = geometry.fontSize }
            }
            val wordLayouts = remember(geometry) {
                val style = TextStyle(fontFamily = font, fontSize = with(density) { geometry.fontSize.toSp() })
                geometry.placedWords.filter { it.word.shaped == null }.associate { it to measurer.measure(it.word.glyph, style) }
            }
            Canvas(
                Modifier.fillMaxSize().pointerInput(geometry) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onLongPress = { pos ->
                            geometry.ayahAt(pos.x, pos.y)?.let {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressAyah(it)
                            }
                        },
                    )
                },
            ) {
                highlight?.let { ayah ->
                    geometry.highlightRects(ayah).forEach { r ->
                        val padY = geometry.lineHeight * 0.06f
                        drawRoundRect(pageStyle.highlight, Offset(r.left - 6f, r.top + padY),
                            Size(r.width + 12f, r.height - 2 * padY), CornerRadius(18f))
                    }
                }
                val glyphStroke = Stroke(geometry.fontSize * pageStyle.glyphStroke, join = StrokeJoin.Round)
                wordLayouts.forEach { (placed, text) ->
                    val topLeft = Offset(placed.frame.midX - text.size.width / 2f, placed.frame.midY - text.size.height / 2f)
                    if (placed.word.isMarker) {
                        drawMarkerFill(markerInk, placed.word.glyph, topLeft.x, topLeft.y + text.firstBaseline, pageStyle.markerFill)
                    }
                    // drawStyle sticks to the cached layout, so set Fill explicitly.
                    drawText(text, color = ink, topLeft = topLeft, drawStyle = Fill)
                    // Ayah markers keep their fine line work.
                    if (!placed.word.isMarker) drawText(text, color = ink, topLeft = topLeft, drawStyle = glyphStroke)
                }
                drawShapedWords(geometry, pack, ink, glyphStroke.width, pageStyle.markerFill)
                geometry.rowRects.zip(geometry.rows).forEach { (rect, row) ->
                    when (row) {
                        is PageGeometry.Row.SurahHeader -> drawSurahHeader(
                            measurer, density, row.surah, store?.surahName(row.surah).orEmpty(), namesFont,
                            rect.left, rect.width, rect.midY, rect.height, geometry.fontSize, ink, pageStyle.ornament, secondary,
                        )
                        PageGeometry.Row.Basmalah -> drawBasmalah(
                            measurer, density, basmalah, hafsPage1?.let { FontFamily(it) },
                            geometry.fontSize * 0.9f, rect.left, rect.width, rect.midY, ink, glyphStroke,
                        )
                        is PageGeometry.Row.Words -> Unit
                    }
                }
                bookmarked.forEach { ayah ->
                    val row = geometry.markerRow(ayah) ?: return@forEach
                    drawRibbon(accent, row.right + 4f, row.midY - 18f, 14f, 36f)
                }
            }
        }
        Text(
            text = layout.page.localized(),
            style = MaterialTheme.typography.labelMedium,
            color = ink.copy(alpha = 0.78f),
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)
                .border(1.dp, secondary.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 2.dp),
        )
    }
}

/** Juz (right) and surah name (left) above the text, as in a printed mushaf. */
@Composable
private fun PageHeader(juz: Int?, surahName: String?, color: Color) {
    val style = MaterialTheme.typography.labelLarge
    // The page is laid out right to left whatever the UI language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 2.dp)) {
            Text(juz?.let { stringResource(R.string.juz_n, it) }.orEmpty(), style = style, color = color)
            Spacer(Modifier.weight(1f))
            Text(surahName.orEmpty(), style = style, color = color)
        }
    }
}

/** Warsh words: draw HarfBuzz glyph ids directly (API 31+), else lay out the text. */
/**
 * Soft oval inside an ayah-number marker: the glyph's ink box, trimmed to the inner ring.
 * [originX]/[baseline] are where the glyph is drawn.
 */
private fun DrawScope.drawMarkerFill(paint: Paint, glyph: String, originX: Float, baseline: Float, color: Color) {
    val bounds = android.graphics.Rect()
    paint.getTextBounds(glyph, 0, glyph.length, bounds)
    if (bounds.isEmpty) return
    val w = bounds.width() * 0.78f
    val h = bounds.height() * 0.66f
    drawOval(color, Offset(originX + bounds.exactCenterX() - w / 2, baseline + bounds.exactCenterY() - h / 2), Size(w, h))
}

private fun DrawScope.drawShapedWords(geometry: PageGeometry, pack: DevPack, ink: Color, strokeWidth: Float, markerFill: Color) {
    val shaped = geometry.placedWords.filter { it.word.shaped != null }
    if (shaped.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink.toArgb()
        style = Paint.Style.FILL_AND_STROKE
        this.strokeWidth = strokeWidth
        strokeJoin = Paint.Join.ROUND
        textSize = geometry.fontSize
        typeface = pack.warshTypeface
    }
    val metrics = paint.fontMetrics
    val font = pack.warshFont
    drawIntoCanvas { canvas ->
        for (placed in shaped) {
            val glyphs = placed.word.shaped ?: continue
            paint.style = if (placed.word.isMarker) Paint.Style.FILL else Paint.Style.FILL_AND_STROKE
            if (placed.word.isMarker) {
                val baseline = placed.frame.midY - (metrics.ascent + metrics.descent) / 2
                val origin = if (font != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) placed.frame.left
                    else placed.frame.midX - paint.measureText(placed.word.glyph) / 2
                drawMarkerFill(paint, placed.word.glyph, origin, baseline, markerFill)
            }
            val baseline = placed.frame.midY - (metrics.ascent + metrics.descent) / 2
            if (font != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val scale = geometry.fontSize / glyphs.unitsPerEm
                val positions = FloatArray(glyphs.ids.size * 2)
                var pen = placed.frame.left
                for (i in glyphs.ids.indices) {
                    positions[2 * i] = pen + glyphs.dx[i] * scale
                    positions[2 * i + 1] = baseline - glyphs.dy[i] * scale
                    pen += glyphs.advance[i] * scale
                }
                canvas.nativeCanvas.drawGlyphs(glyphs.ids, 0, positions, 0, glyphs.ids.size, font, paint)
            } else {
                // Android's text stack (HarfBuzz) shapes this font correctly too.
                paint.textAlign = Paint.Align.CENTER
                canvas.nativeCanvas.drawText(placed.word.glyph, placed.frame.midX, baseline, paint)
            }
        }
    }
}

private fun DrawScope.drawSurahHeader(
    measurer: TextMeasurer, density: Density, surah: Int, name: String, namesFont: FontFamily?,
    left: Float, width: Float, midY: Float, rowHeight: Float, fontSize: Float,
    ink: Color, accent: Color, secondary: Color,
) {
    val h = minOf(rowHeight * 0.92f, fontSize * 1.6f)
    val top = midY - h / 2
    drawRoundRect(accent, Offset(left, top), Size(width, h), CornerRadius(h / 2))
    drawRoundRect(secondary.copy(alpha = 0.7f), Offset(left, top), Size(width, h), CornerRadius(h / 2), style = Stroke(2.4f))
    drawRoundRect(secondary.copy(alpha = 0.45f), Offset(left + 10f, top + 8f), Size(width - 20f, h - 16f),
        CornerRadius((h - 16f) / 2), style = Stroke(1.2f))
    for (x in listOf(left + h * 0.55f, left + width - h * 0.55f)) {
        val d = h * 0.16f
        drawPath(Path().apply {
            moveTo(x, midY - d); lineTo(x + d, midY); lineTo(x, midY + d); lineTo(x - d, midY); close()
        }, secondary.copy(alpha = 0.6f))
    }
    val text = if (namesFont != null) {
        measurer.measure(String.format(java.util.Locale.ROOT, "%03d", surah),
            TextStyle(fontFamily = namesFont, fontSize = with(density) { minOf(h * 1.25f, width * 0.22f).toSp() }))
    } else {
        measurer.measure("سورة $name", TextStyle(fontSize = with(density) { (h * 0.45f).toSp() },
            fontWeight = FontWeight.SemiBold, textDirection = TextDirection.Rtl))
    }
    drawText(text, color = ink, topLeft = Offset(left + (width - text.size.width) / 2, midY - text.size.height / 2f))
}

private fun DrawScope.drawBasmalah(
    measurer: TextMeasurer, density: Density, glyphs: List<String>, font: FontFamily?,
    sizePx: Float, left: Float, width: Float, midY: Float, color: Color, stroke: Stroke,
) {
    if (font == null || glyphs.isEmpty()) {
        val text = measurer.measure("بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ",
            TextStyle(fontSize = with(density) { (sizePx * 0.65f).toSp() }, textDirection = TextDirection.Rtl))
        drawText(text, color = color, topLeft = Offset(left + (width - text.size.width) / 2, midY - text.size.height / 2f))
        return
    }
    val style = TextStyle(fontFamily = font, fontSize = with(density) { sizePx.toSp() })
    val parts = glyphs.map { measurer.measure(it, style) }
    val gap = sizePx * 0.18f
    var x = left + (width + parts.sumOf { it.size.width } + gap * (parts.size - 1)) / 2
    for (part in parts) { // right to left
        x -= part.size.width
        drawText(part, color = color, topLeft = Offset(x, midY - part.size.height / 2f), drawStyle = Fill)
        drawText(part, color = color, topLeft = Offset(x, midY - part.size.height / 2f), drawStyle = stroke)
        x -= gap
    }
}

/** Small bookmark ribbon in the page margin. */
fun DrawScope.drawRibbon(color: Color, x: Float, y: Float, w: Float, h: Float) {
    drawPath(Path().apply {
        moveTo(x, y); lineTo(x + w, y); lineTo(x + w, y + h); lineTo(x + w / 2, y + h - w / 2); lineTo(x, y + h); close()
    }, color)
}

@Composable
private fun Placeholder(page: Int, riwayah: Riwayah, modifier: Modifier) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(if (riwayah == Riwayah.Hafs) R.string.hafs else R.string.warsh),
            style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.no_page_data), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        Text(page.localized(), style = MaterialTheme.typography.labelMedium)
    }
}
