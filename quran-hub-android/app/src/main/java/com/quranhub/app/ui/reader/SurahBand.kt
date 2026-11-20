package com.quranhub.app.ui.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * The ornamental band at the start of a surah: a framed panel with a pointed cartouche in the
 * middle for the name, and a row of eight-point stars (the index's star motif) on each side.
 * Our own geometric design, drawn in the page's colours; iOS draws the same (SurahBand.swift).
 */
object SurahBand {
    /** Width of the middle cartouche for a band [width] wide and [h] tall. */
    fun cartoucheWidth(width: Float, h: Float) = minOf(width * 0.5f, h * 5.4f)

    /** Draws the band in [style] centred on [midY]; returns the room for the name (cartouche width). */
    fun draw(scope: DrawScope, style: SurahBandStyle, left: Float, width: Float, midY: Float, h: Float,
             page: com.quranhub.app.ui.theme.PageStyle): Float = when (style) {
        SurahBandStyle.Stars -> drawStars(scope, left, width, midY, h, page.ornament, page.headerFrame, page.headerRose, page.background)
        SurahBandStyle.Lattice -> drawLattice(scope, left, width, midY, h, page)
        SurahBandStyle.Simple -> drawSimple(scope, left, width, midY, h, page)
    }

    /** Green frame, pointed cartouche, rose eight-point stars. */
    private fun drawStars(scope: DrawScope, left: Float, width: Float, midY: Float, h: Float,
             fill: Color, frame: Color, rose: Color, paper: Color): Float = with(scope) {
        val top = midY - h / 2
        val line = maxOf(1.5f, h * 0.032f)
        val cx = left + width / 2

        // Outer panel: tinted, a firm frame and a fine inner rule.
        drawRect(fill, Offset(left, top), Size(width, h))
        drawRect(frame, Offset(left, top), Size(width, h), style = Stroke(line))
        val inset = h * 0.1f
        drawRect(frame.copy(alpha = 0.55f), Offset(left + inset, top + inset), Size(width - 2 * inset, h - 2 * inset),
            style = Stroke(line * 0.5f))
        // Small rose diamonds at the inner corners.
        for (x in listOf(left + inset, left + width - inset)) for (y in listOf(top + inset, top + h - inset)) {
            diamond(x, y, h * 0.07f, rose)
        }

        // Side panels: a centre rule with eight-point stars along it.
        val cw = cartoucheWidth(width, h)
        val panelStart = left + inset + h * 0.32f
        val panelEnd = cx - cw / 2 - h * 0.3f
        if (panelEnd > panelStart) {
            val step = h * 0.62f
            val count = maxOf(1, floor((panelEnd - panelStart) / step).toInt())
            val used = (count - 1) * step
            for (side in listOf(-1f, 1f)) {
                val a = cx + side * (cw / 2 + h * 0.3f)
                val b = cx + side * (width / 2 - inset - h * 0.32f)
                drawLine(frame.copy(alpha = 0.45f), Offset(minOf(a, b), midY), Offset(maxOf(a, b), midY), line * 0.6f)
                val first = (panelStart + panelEnd) / 2 - used / 2
                for (i in 0 until count) {
                    val x = first + i * step
                    val px = if (side < 0) x else 2 * cx - x
                    star(px, midY, h * 0.2f, rose, frame, line * 0.55f, paper)
                }
            }
        }

        // The cartouche: straight top and bottom, pointed ends drawn with soft curves.
        val ch = h * 0.4f
        val e = h * 0.6f
        val cartouche = Path().apply {
            moveTo(cx - cw / 2 + e, midY - ch)
            lineTo(cx + cw / 2 - e, midY - ch)
            cubicTo(cx + cw / 2 - e * 0.35f, midY - ch, cx + cw / 2 - e * 0.15f, midY - ch * 0.35f, cx + cw / 2, midY)
            cubicTo(cx + cw / 2 - e * 0.15f, midY + ch * 0.35f, cx + cw / 2 - e * 0.35f, midY + ch, cx + cw / 2 - e, midY + ch)
            lineTo(cx - cw / 2 + e, midY + ch)
            cubicTo(cx - cw / 2 + e * 0.35f, midY + ch, cx - cw / 2 + e * 0.15f, midY + ch * 0.35f, cx - cw / 2, midY)
            cubicTo(cx - cw / 2 + e * 0.15f, midY - ch * 0.35f, cx - cw / 2 + e * 0.35f, midY - ch, cx - cw / 2 + e, midY - ch)
            close()
        }
        drawPath(cartouche, paper)
        drawPath(cartouche, fill)
        drawPath(cartouche, frame, style = Stroke(line * 1.2f))
        // Inner rose rule.
        val inner = Path().apply { addPath(cartouche) }
        val k = 0.82f
        inner.transform(androidx.compose.ui.graphics.Matrix().apply {
            translate(cx, midY); scale(1f - (1f - k) * h / cw, k); translate(-cx, -midY)
        })
        drawPath(inner, rose, style = Stroke(line * 0.6f))
        // Knobs at the tips.
        for (side in listOf(-1f, 1f)) drawCircle(rose, h * 0.065f, Offset(cx + side * (cw / 2 + h * 0.1f), midY))
        cw
    }

    /** Gold rounded frame, a chain of diamonds on each side, an oval cartouche between two rosettes. */
    private fun drawLattice(scope: DrawScope, left: Float, width: Float, midY: Float, h: Float,
                            page: com.quranhub.app.ui.theme.PageStyle): Float = with(scope) {
        val gold = if (page.isDark) Color(0xFFD6B566) else Color(0xFFA8822F)
        val teal = if (page.isDark) Color(0xFF7FB7CC) else Color(0xFF2D6E86)
        val top = midY - h / 2
        val line = maxOf(1.5f, h * 0.032f)
        val cx = left + width / 2
        val corner = androidx.compose.ui.geometry.CornerRadius(h * 0.2f)
        drawRoundRect(page.ornament, Offset(left, top), Size(width, h), corner)
        drawRoundRect(gold, Offset(left, top), Size(width, h), corner, style = Stroke(line))
        val inset = h * 0.1f
        drawRoundRect(gold.copy(alpha = 0.5f), Offset(left + inset, top + inset), Size(width - 2 * inset, h - 2 * inset),
            androidx.compose.ui.geometry.CornerRadius(h * 0.12f), style = Stroke(line * 0.5f))

        val cw = cartoucheWidth(width, h)
        val rosetteGap = h * 0.42f
        // Diamond chains between the frame and the rosettes.
        val dw = h * 0.46f
        val dh = h * 0.52f
        for (side in listOf(-1f, 1f)) {
            val inner = cx + side * (cw / 2 + rosetteGap + h * 0.22f)
            val outer = cx + side * (width / 2 - inset - h * 0.18f)
            val span = kotlin.math.abs(outer - inner)
            val count = floor(span / dw).toInt()
            val start = minOf(inner, outer) + (span - count * dw) / 2
            for (i in 0 until count) {
                val x = start + i * dw + dw / 2
                val p = Path().apply {
                    moveTo(x, midY - dh / 2); lineTo(x + dw / 2, midY); lineTo(x, midY + dh / 2); lineTo(x - dw / 2, midY); close()
                }
                if (i % 2 == 0) drawPath(p, teal.copy(alpha = 0.22f))
                drawPath(p, gold, style = Stroke(line * 0.6f))
                drawCircle(if (i % 2 == 0) gold else teal, h * 0.045f, Offset(x, midY))
            }
        }
        // Oval cartouche.
        val ch = h * 0.38f
        val rect = androidx.compose.ui.geometry.Rect(cx - cw / 2, midY - ch, cx + cw / 2, midY + ch)
        drawRoundRect(page.background, rect.topLeft, rect.size, androidx.compose.ui.geometry.CornerRadius(ch))
        drawRoundRect(gold, rect.topLeft, rect.size, androidx.compose.ui.geometry.CornerRadius(ch), style = Stroke(line * 1.2f))
        val k = h * 0.07f
        drawRoundRect(teal.copy(alpha = 0.7f), Offset(rect.left + k, rect.top + k), Size(rect.width - 2 * k, rect.height - 2 * k),
            androidx.compose.ui.geometry.CornerRadius(ch - k), style = Stroke(line * 0.5f))
        // Rosettes: eight petals round a gold centre.
        for (side in listOf(-1f, 1f)) {
            val c = Offset(cx + side * (cw / 2 + rosetteGap / 2 + h * 0.04f), midY)
            val r = h * 0.17f
            for (i in 0 until 8) {
                val a = Math.PI / 4 * i
                drawCircle(teal, r * 0.42f, Offset(c.x + (r * 0.62f * cos(a)).toFloat(), c.y + (r * 0.62f * sin(a)).toFloat()))
            }
            drawCircle(page.background, r * 0.5f, c)
            drawCircle(gold, r * 0.34f, c)
        }
        cw
    }

    /** The quiet original: a rounded frame with pointed ends and two small diamonds. */
    private fun drawSimple(scope: DrawScope, left: Float, width: Float, midY: Float, h: Float,
                           page: com.quranhub.app.ui.theme.PageStyle): Float = with(scope) {
        val top = midY - h / 2
        val point = h * 0.35f
        fun frame(l: Float, t: Float, w: Float, hh: Float) = Path().apply {
            val r = l + w; val b = t + hh; val m = t + hh / 2
            moveTo(l + point, t); lineTo(r - point, t)
            quadraticTo(r - point * 0.15f, t, r, m); quadraticTo(r - point * 0.15f, b, r - point, b)
            lineTo(l + point, b)
            quadraticTo(l + point * 0.15f, b, l, m); quadraticTo(l + point * 0.15f, t, l + point, t); close()
        }
        val outer = frame(left, top, width, h)
        drawPath(outer, page.ornament)
        drawPath(outer, page.secondary.copy(alpha = 0.7f), style = Stroke(2.4f))
        drawPath(frame(left + 10f, top + 8f, width - 20f, h - 16f), page.secondary.copy(alpha = 0.45f), style = Stroke(1.2f))
        for (x in listOf(left + h * 0.55f, left + width - h * 0.55f)) diamond(x, midY, h * 0.16f, page.secondary.copy(alpha = 0.6f))
        width * 0.55f
    }

    private fun DrawScope.diamond(x: Float, y: Float, r: Float, color: Color) {
        drawPath(Path().apply { moveTo(x, y - r); lineTo(x + r, y); lineTo(x, y + r); lineTo(x - r, y); close() }, color)
    }

    /** Eight-point star: two overlapping squares, rose with a fine frame-coloured outline and a paper dot. */
    private fun DrawScope.star(x: Float, y: Float, r: Float, rose: Color, frame: Color, stroke: Float, paper: Color) {
        val path = Path()
        for (i in 0 until 16) {
            val angle = Math.PI / 8 * i - Math.PI / 2
            val radius = if (i % 2 == 0) r else r * 0.72f
            val px = x + (radius * cos(angle)).toFloat()
            val py = y + (radius * sin(angle)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        drawPath(path, rose)
        drawPath(path, frame, style = Stroke(stroke))
        drawCircle(paper, r * 0.26f, Offset(x, y))
    }
}

/** Settings › Appearance › Surah headers. */
enum class SurahBandStyle { Stars, Lattice, Simple }
