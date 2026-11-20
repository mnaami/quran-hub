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

    /** Draws the band centred on [midY]; returns the cartouche width (room for the name). */
    fun draw(scope: DrawScope, left: Float, width: Float, midY: Float, h: Float,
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
