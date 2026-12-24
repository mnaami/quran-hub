package com.quranhub.app.ui.reader

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.unit.sp
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutLine
import com.quranhub.app.data.PageGeometry
import com.quranhub.app.data.PageLayout
import com.quranhub.app.data.Mushaf
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.ui.downloads.MissingPage
import com.quranhub.app.ui.label
import com.quranhub.app.ui.localized

/**
 * One mushaf page in text mode. Layout comes from [PageGeometry] (shared with
 * hit testing and highlights): words are glyph codes drawn with the page's font
 * (Hafs QPC V2 per-page fonts; Warsh KFGQPC QCF4 fonts, unmodified, with the
 * pack's own surah-name and basmalah glyphs). Long-press selects an ayah; tap toggles chrome.
 * An edition made of page images is drawn by [ImagePage]; it has no words, so [wordMarks] and [hidden] don't apply.
 */
@Composable
fun MushafPage(
    page: Int,
    mushaf: Mushaf,
    pack: DevPack,
    highlight: AyahRef?,
    bookmarked: Set<AyahRef>,
    onTap: () -> Unit,
    onLongPressAyah: (AyahRef) -> Unit,
    modifier: Modifier = Modifier,
    /** Recite and check: the word being recited and the mistakes found. */
    wordMarks: Map<WordKey, WordMark> = emptyMap(),
    /** Test me: the passage's hidden words. */
    hidden: HiddenWords? = null,
    /** A tap on a word (not a marker); true when it was handled, else the tap toggles the chrome. */
    onTapWord: ((WordKey) -> Boolean)? = null,
    /** A long-press on a word; true when handled, else the ayah is selected. */
    onLongPressWord: ((WordKey) -> Boolean)? = null,
    /** A tap on the page number at the foot of the page (the reader's Go to page). */
    onPageNumberTap: (() -> Unit)? = null,
) {
    val label = stringResource(R.string.page_n, page)
    val packs = remember { PackManager.get(pack.context) }
    // Reload when packs are installed or removed.
    val revision = packs.revision
    val store = pack.store(mushaf)
    val layout = remember(page, mushaf, revision) { store?.page(page) }
    val typeface = remember(page, mushaf, revision, layout) { pack.pageTypeface(page, mushaf) }
    val image = remember(page, mushaf, revision) { if (mushaf.isImages) pack.pageImage(page, mushaf) else null }
    Box(modifier.fillMaxSize().semantics { contentDescription = label }) {
        if (store is com.quranhub.app.data.ImagePageStore && image != null) {
            ImagePage(page, store, image, highlight, bookmarked, onTap, onLongPressAyah, onPageNumberTap)
        } else if (layout == null || typeface == null) {
            MissingPage(page, mushaf, packs, Modifier.pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) })
        } else {
            TextPage(layout, mushaf, pack, typeface, highlight, bookmarked, onTap, onLongPressAyah, wordMarks, hidden, onTapWord, onLongPressWord, onPageNumberTap)
        }
    }
}

@Composable
private fun TextPage(
    layout: PageLayout,
    mushaf: Mushaf,
    pack: DevPack,
    typeface: android.graphics.Typeface,
    highlight: AyahRef?,
    bookmarked: Set<AyahRef>,
    onTap: () -> Unit,
    onLongPressAyah: (AyahRef) -> Unit,
    wordMarks: Map<WordKey, WordMark>,
    hidden: HiddenWords?,
    onTapWord: ((WordKey) -> Boolean)?,
    onLongPressWord: ((WordKey) -> Boolean)?,
    onPageNumberTap: (() -> Unit)?,
) {
    val tapWord by androidx.compose.runtime.rememberUpdatedState(onTapWord)
    val longPressWord by androidx.compose.runtime.rememberUpdatedState(onLongPressWord)
    val font = remember(typeface) { FontFamily(typeface) }
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    // Page colours from the page theme (Settings › Appearance › Page).
    val pageStyle = com.quranhub.app.ui.theme.LocalPageStyle.current
    val surahBand = com.quranhub.app.ui.theme.LocalSurahBand.current
    val ink = pageStyle.ink
    val accent = MaterialTheme.colorScheme.primary
    val store = pack.store(mushaf)
    val hafsPage1 = remember { pack.pageTypeface(1) }
    val basmalah = remember { pack.hafs?.basmalahGlyphs.orEmpty() }
    val namesFont = remember { pack.surahNamesTypeface?.let { FontFamily(it) } }

    PageFrame(layout.page, store, onPageNumberTap) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val insetPx = with(density) { 16.dp.toPx() }
            val geometry = remember(layout, widthPx, heightPx, font) {
                // Right to left whatever the app's language: the Muhammadi font has some alefs under digit codes.
                val ref = TextStyle(fontFamily = font, fontSize = with(density) { 100f.toSp() }, textDirection = TextDirection.Rtl)
                val unit = layout.lines.map { line ->
                    (line as? LayoutLine.Words)?.words?.map { w ->
                        measurer.measure(w.glyph, ref).size.width / 100f
                    }.orEmpty()
                }
                PageGeometry(layout, unit, widthPx, heightPx, PageGeometry.Metrics.of(mushaf, horizontalInset = insetPx))
            }
            // Text words measured at the final size, once per page/size.
            // Measures marker glyph ink bounds with the page font.
            val markerInk = remember(geometry, typeface) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface; textSize = geometry.fontSize }
            }
            val wordLayouts = remember(geometry) {
                val style = TextStyle(fontFamily = font, fontSize = with(density) { geometry.fontSize.toSp() }, textDirection = TextDirection.Rtl)
                geometry.placedWords.associate { it to measurer.measure(it.word.glyph, style) }
            }
            // The Muhammadi text's ayah numbers, hizb dots and sajda signs are drawn as in the print, in colour.
            val ownMarkers = geometry.metrics.markerWidth != null
            val numbers = remember(geometry) {
                if (!ownMarkers) emptyMap() else geometry.placedWords.filter { it.word.isMarker }.associateWith {
                    val digits = it.word.ayah.toString()
                    val size = geometry.fontSize * (if (digits.length < 3) 0.36f else 0.29f)
                    measurer.measure(digits, TextStyle(fontSize = with(density) { size.toSp() }, fontWeight = FontWeight.Bold))
                }
            }
            Canvas(
                Modifier.fillMaxSize().pointerInput(geometry) {
                    fun wordKey(x: Float, y: Float) = geometry.wordAt(x, y)?.takeIf { !it.isMarker }
                        ?.let { WordKey(it.surah, it.ayah, it.wordIndex) }
                    detectTapGestures(
                        onTap = { pos ->
                            val handled = tapWord?.let { f -> wordKey(pos.x, pos.y)?.let(f) } == true
                            if (!handled) onTap()
                        },
                        onLongPress = { pos ->
                            if (longPressWord?.let { f -> wordKey(pos.x, pos.y)?.let(f) } == true) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                return@detectTapGestures
                            }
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
                val glyphStroke = Stroke(geometry.fontSize * pageStyle.glyphStroke * (if (ownMarkers) OWN_FONT_STROKE else 1f), join = StrokeJoin.Round)
                // Test me: read here, in the draw phase, so fading words only redraw the canvas.
                val shown = hidden?.shown?.invoke() ?: 0f
                val hintWord = hidden?.hint?.invoke()
                val pulse = hidden?.pulse?.invoke() ?: 0f
                val next = hidden?.next?.invoke() ?: -1
                /** 1 = shown, 0 = hidden; words outside the Test me passage are always shown. */
                fun alphaOf(k: WordKey): Float = hidden?.order?.get(k)?.let { (shown - it).coerceIn(0f, 1f) } ?: 1f
                if (wordMarks.isNotEmpty()) geometry.placedWords.forEach { placed ->
                    val w = placed.word
                    if (w.isMarker) return@forEach
                    if (hidden != null && alphaOf(WordKey(w.surah, w.ayah, w.wordIndex)) < 1f) return@forEach
                    val mark = wordMarks[WordKey(w.surah, w.ayah, w.wordIndex)] ?: return@forEach
                    val r = placed.frame
                    val padY = geometry.lineHeight * 0.08f
                    when (mark) {
                        WordMark.Current -> drawRoundRect(ReciteColors.current, Offset(r.left - 4f, r.top + padY),
                            Size(r.width + 8f, r.height - 2 * padY), CornerRadius(14f))
                        WordMark.Suspected, WordMark.Mistake -> {
                            val c = if (mark == WordMark.Mistake) ReciteColors.mistake else ReciteColors.suspected
                            drawRoundRect(c.copy(alpha = 0.16f), Offset(r.left - 4f, r.top + padY),
                                Size(r.width + 8f, r.height - 2 * padY), CornerRadius(14f))
                            drawLine(c, Offset(r.left, r.bottom - padY), Offset(r.right, r.bottom - padY), strokeWidth = 4f)
                        }
                    }
                }
                wordLayouts.forEach { (placed, text) ->
                    val topLeft = Offset(placed.frame.midX - text.size.width / 2f, placed.frame.midY - text.size.height / 2f)
                    if (ownMarkers) {
                        val signY = topLeft.y + text.firstBaseline - geometry.fontSize * 0.2f
                        numbers[placed]?.let { drawAyahRosette(placed.frame.midX, signY, geometry.fontSize * 0.44f, it, pageStyle.isDark) }
                        if (placed.word.isMarker) return@forEach
                        PrintSigns.of(placed.word)?.let {
                            drawText(text, color = it.color(pageStyle.isDark), topLeft = topLeft, drawStyle = Fill)
                            return@forEach
                        }
                    }
                    if (placed.word.isMarker) {
                        drawMarkerFill(markerInk, placed.word.glyph, topLeft.x, topLeft.y + text.firstBaseline, pageStyle.markerFill)
                    }
                    val key = WordKey(placed.word.surah, placed.word.ayah, placed.word.wordIndex)
                    val wordInk = if (wordMarks.isNotEmpty() && !placed.word.isMarker &&
                        wordMarks[key] == WordMark.Mistake) ReciteColors.mistake else ink
                    val alpha = if (hidden == null || placed.word.isMarker) 1f else alphaOf(key)
                    if (alpha < 1f) {
                        val index = hidden!!.order.getValue(key)
                        if (key == hintWord) {
                            // A hint: the word in light grey, for a moment.
                            drawText(text, color = ink.copy(alpha = 0.32f), topLeft = topLeft, drawStyle = Fill)
                        } else drawConcealed(placed.frame, topLeft.y + text.firstBaseline, geometry.fontSize, 1f - alpha,
                            hidden.style, if (index == next) pulse else 0f, ink)
                    }
                    if (alpha <= 0f) return@forEach
                    val shownInk = if (alpha < 1f) wordInk.copy(alpha = wordInk.alpha * alpha) else wordInk
                    // drawStyle sticks to the cached layout, so set Fill explicitly.
                    drawText(text, color = shownInk, topLeft = topLeft, drawStyle = Fill)
                    // Ayah markers keep their fine line work.
                    if (!placed.word.isMarker) drawText(text, color = shownInk, topLeft = topLeft, drawStyle = glyphStroke)
                }
                geometry.rowRects.zip(geometry.rows).forEachIndexed { index, (rect, row) ->
                    val packGlyph = store?.lineGlyph(layout.page, index + 1)
                    val packFont = packGlyph?.takeIf { it.glyph.isNotEmpty() }?.let { pack.fontTypeface(it.fontFile) }
                    when (row) {
                        is PageGeometry.Row.SurahHeader -> drawSurahHeader(
                            measurer, density, row.surah, store?.surahName(row.surah).orEmpty(), namesFont,
                            rect.left, rect.width, rect.midY, rect.height, geometry.fontSize, ink, pageStyle, surahBand,
                            packFont?.let { it to packGlyph.glyph }, glyphStroke.width,
                        )
                        PageGeometry.Row.Basmalah -> if (packGlyph != null && packFont != null) {
                            drawLineGlyph(packFont, packGlyph.glyph, rect.left + rect.width / 2, rect.midY,
                                geometry.fontSize * 1.25f, rect.width * 0.94f, ink, glyphStroke.width)
                        } else drawBasmalah(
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
    }
}

/** A page's juz and surah line above [content] and its number below. */
@Composable
internal fun PageFrame(page: Int, store: com.quranhub.app.data.MushafStore?, onPageNumberTap: (() -> Unit)?, content: @Composable () -> Unit) {
    val pageStyle = com.quranhub.app.ui.theme.LocalPageStyle.current
    val color = pageStyle.ink.copy(alpha = 0.78f)
    Column(Modifier.fillMaxSize().padding(top = 28.dp, bottom = 8.dp)) {
        PageHeader(juz = store?.juzForPage(page), surah = store?.surahForPage(page), color = color)
        Box(Modifier.weight(1f)) { content() }
        Text(
            text = page.localized(),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)
                .then(if (onPageNumberTap != null) Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onPageNumberTap) else Modifier)
                .border(1.dp, pageStyle.secondary.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 2.dp),
        )
    }
}

/** Juz (right) and surah name (left) above the text, as in a printed mushaf. */
@Composable
private fun PageHeader(juz: Int?, surah: com.quranhub.app.data.SurahInfo?, color: Color) {
    val style = MaterialTheme.typography.labelLarge
    // The page is laid out right to left whatever the UI language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(juz?.let { stringResource(R.string.juz_n, it) }.orEmpty(), style = style, color = color)
            Spacer(Modifier.weight(1f))
            // The surah name in the mushaf's calligraphy, like the top bar and the surah bands.
            surah?.let { com.quranhub.app.ui.SurahCalligraphy(it.number, it.nameArabic, fontSize = 28.sp, color = color) }
        }
    }
}

/**
 * A hidden Test me word: a soft rounded bar as wide as the word, on its letters' body ([RevealStyle.Bars]), or
 * nothing ([RevealStyle.Blank]). [pulse] (0..1) darkens it gently, and shows it even when blank, to point at the
 * next word while the tracker has lost the place. [opacity] fades it out as the word comes back.
 */
private fun DrawScope.drawConcealed(
    frame: com.quranhub.app.data.Box, baseline: Float, fontSize: Float, opacity: Float,
    style: com.quranhub.app.recite.RevealStyle, pulse: Float, ink: Color,
) {
    val dark = ink.luminance() > 0.5f
    val bar = if (dark) Color(0xFFE4DDCC).copy(alpha = 0.13f) else Color(0xFFE4DDCC)
    val color = when {
        style == com.quranhub.app.recite.RevealStyle.Bars -> androidx.compose.ui.graphics.lerp(bar, ink.copy(alpha = bar.alpha), 0.16f * pulse)
        pulse > 0f -> bar.copy(alpha = bar.alpha * pulse)
        else -> return
    }
    val inset = fontSize * 0.05f
    val h = fontSize * 0.36f
    val cy = baseline - fontSize * 0.14f
    val w = (frame.width - 2 * inset).coerceAtLeast(h)
    drawRoundRect(color.copy(alpha = color.alpha * opacity), Offset(frame.midX - w / 2, cy - h / 2), Size(w, h), CornerRadius(h / 2))
}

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

private fun DrawScope.drawSurahHeader(
    measurer: TextMeasurer, density: Density, surah: Int, name: String, namesFont: FontFamily?,
    left: Float, width: Float, midY: Float, rowHeight: Float, fontSize: Float,
    ink: Color, page: com.quranhub.app.ui.theme.PageStyle, band: SurahBandStyle,
    packGlyph: Pair<android.graphics.Typeface, String>? = null, strokeWidth: Float = 0f,
) {
    val h = minOf(rowHeight * 0.92f, fontSize * 1.6f)
    val cartoucheWidth = SurahBand.draw(this, band, left, width, midY, h, page)
    if (packGlyph != null) {
        drawLineGlyph(packGlyph.first, packGlyph.second, left + width / 2, midY, h * 0.78f, cartoucheWidth * 0.86f, ink, strokeWidth)
        return
    }
    val text = if (namesFont != null) {
        measurer.measure(String.format(java.util.Locale.ROOT, "%03d", surah),
            TextStyle(fontFamily = namesFont, fontSize = with(density) { minOf(h * 1.0f, cartoucheWidth * 0.36f).toSp() }))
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

/**
 * One glyph from the pack (KFGQPC surah name or basmalah), its ink centred on
 * ([centerX], [centerY]) and scaled to at most [maxHeight] tall and [maxWidth] wide.
 */
private fun DrawScope.drawLineGlyph(
    typeface: android.graphics.Typeface, glyph: String, centerX: Float, centerY: Float,
    maxHeight: Float, maxWidth: Float, color: Color, strokeWidth: Float,
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface; textSize = 100f }
    val ink = android.graphics.Rect()
    paint.getTextBounds(glyph, 0, glyph.length, ink)
    if (ink.isEmpty) return
    val size = 100f * minOf(maxHeight / ink.height(), maxWidth / ink.width())
    val scale = size / 100f
    paint.apply {
        textSize = size
        this.color = color.toArgb()
        style = Paint.Style.FILL
    }
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawText(glyph, centerX - ink.exactCenterX() * scale, centerY - ink.exactCenterY() * scale, paint)
    }
}

/** The Muhammadi font is drawn heavier than the QPC fonts, so it needs less of the extra outline. */
private const val OWN_FONT_STROKE = 0.4f

/** Signs the Muhammadi mushaf prints in colour. */
private enum class PrintSigns(private val light: Color, private val dark: Color) {
    Hizb(Color(0xFFD32F1F), Color(0xFFE5705F)),
    Sajda(Color(0xFF1F3FBF), Color(0xFF8CA2F0));

    fun color(isDark: Boolean) = if (isDark) dark else light

    companion object {
        fun of(word: com.quranhub.app.data.LayoutWord): PrintSigns? = when {
            word.textUthmani == "۞" -> Hizb
            word.charType == "sajda" -> Sajda
            else -> null
        }
    }
}

/** An ayah number as the Muhammadi mushaf prints it: a gold disc in a ring of dark petals. */
private fun DrawScope.drawAyahRosette(cx: Float, cy: Float, radius: Float, number: androidx.compose.ui.text.TextLayoutResult, isDark: Boolean) {
    val petals = if (isDark) Color(0xFF7C86C4) else Color(0xFF2B2F7E)
    val gold = if (isDark) Color(0xFFC79A3E) else Color(0xFFF2B01E)
    repeat(8) { i ->
        val angle = Math.PI * i / 4
        drawCircle(petals, radius * 0.27f, Offset(cx + (radius * 0.73f * Math.cos(angle)).toFloat(), cy + (radius * 0.73f * Math.sin(angle)).toFloat()))
    }
    drawCircle(petals, radius * 0.8f, Offset(cx, cy))
    drawCircle(gold, radius * 0.72f, Offset(cx, cy))
    drawText(number, color = Color(0xFF1B1B1B), topLeft = Offset(cx - number.size.width / 2f, cy - number.size.height / 2f))
}

/** Small bookmark ribbon in the page margin. */
fun DrawScope.drawRibbon(color: Color, x: Float, y: Float, w: Float, h: Float) {
    drawPath(Path().apply {
        moveTo(x, y); lineTo(x + w, y); lineTo(x + w, y + h); lineTo(x + w / 2, y + h - w / 2); lineTo(x, y + h); close()
    }, color)
}

@Composable
private fun Placeholder(page: Int, mushaf: Mushaf, modifier: Modifier) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(mushaf.label),
            style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.no_page_data), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        Text(page.localized(), style = MaterialTheme.typography.labelMedium)
    }
}
