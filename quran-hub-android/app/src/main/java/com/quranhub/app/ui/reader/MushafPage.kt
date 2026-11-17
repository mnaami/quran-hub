package com.quranhub.app.ui.reader

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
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
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutLine
import com.quranhub.app.data.LayoutStore
import com.quranhub.app.data.PageLayout

/**
 * One mushaf page in Hafs text mode: each line's QPC glyphs drawn with the
 * page's font, all lines at one size (the largest that fits the widest line),
 * right to left, justified on regular pages and centred on pages 1-2.
 * Falls back to a placeholder when the dev pack has no data for the page.
 */
@Composable
fun MushafPage(page: Int, pack: DevPack, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.page_n, page)
    val layout = remember(page) { pack.store?.page(page) }
    val typeface = remember(page) { pack.pageTypeface(page) }
    Box(modifier.fillMaxSize().semantics { contentDescription = label }) {
        if (layout == null || typeface == null) {
            Placeholder(page)
        } else {
            val page1 = remember { pack.pageTypeface(1) }
            TextPage(
                layout = layout,
                font = FontFamily(typeface),
                basmalahFont = page1?.let { FontFamily(it) },
                basmalah = pack.store?.basmalahGlyphs.orEmpty(),
            )
        }
    }
}

@Composable
private fun TextPage(layout: PageLayout, font: FontFamily, basmalahFont: FontFamily?, basmalah: List<String>) {
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val density = LocalDensity.current
    val ink = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant

    Column(Modifier.fillMaxSize().padding(top = 28.dp, bottom = 8.dp)) {
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val geometry = remember(layout, widthPx, heightPx, font) {
                PageGeometry.compute(layout, widthPx, heightPx, density, measurer, font)
            }
            Canvas(Modifier.fillMaxSize()) {
                geometry.rows.forEach { row ->
                    when (val line = row.line) {
                        is LayoutLine.Words -> row.words.forEach { word ->
                            drawText(word.layout, color = ink, topLeft = Offset(word.x, row.midY - word.layout.size.height / 2f))
                        }
                        is LayoutLine.SurahHeader -> {
                            val h = minOf(row.height * 0.9f, geometry.fontPx * 1.6f)
                            val top = row.midY - h / 2
                            drawRoundRect(accent.copy(alpha = 0.08f), Offset(0f, top), Size(widthPx, h), CornerRadius(h / 2))
                            drawRoundRect(secondary.copy(alpha = 0.7f), Offset(0f, top), Size(widthPx, h), CornerRadius(h / 2), style = Stroke(2f))
                            val text = measurer.measure(
                                "سورة ${line.name}",
                                TextStyle(fontSize = with(density) { (h * 0.45f).toSp() }, fontWeight = FontWeight.SemiBold,
                                    textDirection = TextDirection.Rtl),
                            )
                            drawText(text, color = ink, topLeft = Offset((widthPx - text.size.width) / 2, row.midY - text.size.height / 2f))
                        }
                        LayoutLine.Basmalah -> drawBasmalah(this, measurer, density, basmalah, basmalahFont,
                            geometry.fontPx * 0.9f, widthPx, row.midY, ink)
                    }
                }
            }
        }
        Text(
            text = layout.page.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = secondary,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
        )
    }
}

private fun drawBasmalah(
    scope: androidx.compose.ui.graphics.drawscope.DrawScope, measurer: TextMeasurer, density: Density,
    glyphs: List<String>, font: FontFamily?, sizePx: Float, width: Float, midY: Float, color: Color,
) = with(scope) {
    if (font == null || glyphs.isEmpty()) {
        val text = measurer.measure("بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ",
            TextStyle(fontSize = with(density) { (sizePx * 0.65f).toSp() }, textDirection = TextDirection.Rtl))
        drawText(text, color = color, topLeft = Offset((width - text.size.width) / 2, midY - text.size.height / 2f))
        return@with
    }
    val style = TextStyle(fontFamily = font, fontSize = with(density) { sizePx.toSp() })
    val parts = glyphs.map { measurer.measure(it, style) }
    val gap = sizePx * 0.18f
    val total = parts.sumOf { it.size.width } + gap * (parts.size - 1)
    var x = (width + total) / 2
    for (part in parts) { // right to left
        x -= part.size.width
        drawText(part, color = color, topLeft = Offset(x, midY - part.size.height / 2f))
        x -= gap
    }
}

/** Where every word goes. Mirrors the iOS PageGeometry. */
private class PageGeometry(val fontPx: Float, val rows: List<Row>) {
    class Word(val x: Float, val layout: TextLayoutResult)
    class Row(val line: LayoutLine, val midY: Float, val height: Float, val words: List<Word>)

    companion object {
        private const val WORD_GAP = 0.12f
        private const val MAX_FONT_TO_ROW = 0.62f

        fun compute(
            layout: PageLayout, width: Float, height: Float, density: Density,
            measurer: TextMeasurer, font: FontFamily,
        ): PageGeometry {
            val opening = layout.page <= 2
            val rowCount = if (opening) layout.lines.size + 4 else LayoutStore.LINES_PER_PAGE
            val rowHeight = height / rowCount
            fun style(px: Float) = TextStyle(fontFamily = font, fontSize = with(density) { px.toSp() })

            // Widths at 100 px, scaled linearly to find the size that fits the widest line.
            val ref = style(100f)
            val unit = layout.lines.map { line ->
                if (line is LayoutLine.Words) line.words.map { measurer.measure(it.glyph, ref).size.width / 100f } else emptyList()
            }
            val fits = unit.filter { it.isNotEmpty() }.map { w -> width / (w.sum() + WORD_GAP * (w.size - 1)) }
            val fontPx = minOf(fits.minOrNull() ?: rowHeight, rowHeight * MAX_FONT_TO_ROW)
            val final = style(fontPx)

            val blockHeight = rowHeight * layout.lines.size
            val top = (height - blockHeight) / 2
            val rows = layout.lines.mapIndexed { index, line ->
                val midY = top + rowHeight * (index + 0.5f)
                val words = if (line is LayoutLine.Words) {
                    val measured = line.words.map { measurer.measure(it.glyph, final) }
                    val natural = measured.sumOf { it.size.width }.toFloat()
                    val minGap = fontPx * WORD_GAP
                    val gaps = maxOf(measured.size - 1, 1)
                    val spacing = if (opening) minGap else maxOf((width - natural) / gaps, minGap)
                    val total = natural + spacing * (measured.size - 1)
                    var x = (width + total) / 2 // first word at the right
                    measured.map { m ->
                        x -= m.size.width
                        Word(x, m).also { x -= spacing }
                    }
                } else emptyList()
                Row(line, midY, rowHeight, words)
            }
            return PageGeometry(fontPx, rows)
        }
    }
}

@Composable
private fun Placeholder(page: Int) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.hafs), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.no_page_data), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        Text(page.toString(), style = MaterialTheme.typography.labelMedium)
    }
}
