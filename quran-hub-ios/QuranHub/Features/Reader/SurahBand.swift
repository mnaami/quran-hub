import SwiftUI

/// The ornamental band at the start of a surah: a framed panel with a pointed cartouche in the
/// middle for the name, and a row of eight-point stars (the index's star motif) on each side.
/// Our own geometric design, drawn in the page's colours; Android draws the same (SurahBand.kt).
enum SurahBand {
    /// Width of the middle cartouche for a band `width` wide and `h` tall.
    static func cartoucheWidth(_ width: CGFloat, _ h: CGFloat) -> CGFloat { min(width * 0.5, h * 5.4) }

    /// Draws the band in `frame`; returns the cartouche width (room for the name).
    @discardableResult
    static func draw(in frame: CGRect, style: PageStyle, context: inout GraphicsContext) -> CGFloat {
        let h = frame.height, midY = frame.midY, cx = frame.midX
        let line = max(0.75, h * 0.032)
        let fill = style.ornament, frameColor = style.headerFrame, rose = style.headerRose, paper = style.background

        context.fill(Path(frame), with: .color(fill))
        context.stroke(Path(frame), with: .color(frameColor), lineWidth: line)
        let inset = h * 0.1
        let inner = frame.insetBy(dx: inset, dy: inset)
        context.stroke(Path(inner), with: .color(frameColor.opacity(0.55)), lineWidth: line * 0.5)
        for x in [inner.minX, inner.maxX] { for y in [inner.minY, inner.maxY] {
            context.fill(diamond(CGPoint(x: x, y: y), h * 0.07), with: .color(rose))
        } }

        let cw = cartoucheWidth(frame.width, h)
        let panelStart = frame.minX + inset + h * 0.32
        let panelEnd = cx - cw / 2 - h * 0.3
        if panelEnd > panelStart {
            let step = h * 0.62
            let count = max(1, Int(((panelEnd - panelStart) / step).rounded(.down)))
            let used = CGFloat(count - 1) * step
            let first = (panelStart + panelEnd) / 2 - used / 2
            for side: CGFloat in [-1, 1] {
                let a = cx + side * (cw / 2 + h * 0.3), b = cx + side * (frame.width / 2 - inset - h * 0.32)
                var rule = Path()
                rule.move(to: CGPoint(x: min(a, b), y: midY)); rule.addLine(to: CGPoint(x: max(a, b), y: midY))
                context.stroke(rule, with: .color(frameColor.opacity(0.45)), lineWidth: line * 0.6)
                for i in 0..<count {
                    let x = first + CGFloat(i) * step
                    let center = CGPoint(x: side < 0 ? x : 2 * cx - x, y: midY)
                    let s = star(center, h * 0.2)
                    context.fill(s, with: .color(rose))
                    context.stroke(s, with: .color(frameColor), lineWidth: line * 0.55)
                    context.fill(Path(ellipseIn: CGRect(x: center.x - h * 0.052, y: midY - h * 0.052, width: h * 0.104, height: h * 0.104)),
                                 with: .color(paper))
                }
            }
        }

        let cartouche = cartouchePath(cx: cx, midY: midY, width: cw, h: h)
        context.fill(cartouche, with: .color(paper))
        context.fill(cartouche, with: .color(fill))
        context.stroke(cartouche, with: .color(frameColor), lineWidth: line * 1.2)
        let k: CGFloat = 0.82
        let innerCartouche = cartouche.applying(CGAffineTransform(translationX: cx, y: midY)
            .scaledBy(x: 1 - (1 - k) * h / cw, y: k).translatedBy(x: -cx, y: -midY))
        context.stroke(innerCartouche, with: .color(rose), lineWidth: line * 0.6)
        for side: CGFloat in [-1, 1] {
            let r = h * 0.065, x = cx + side * (cw / 2 + h * 0.1)
            context.fill(Path(ellipseIn: CGRect(x: x - r, y: midY - r, width: 2 * r, height: 2 * r)), with: .color(rose))
        }
        return cw
    }

    private static func cartouchePath(cx: CGFloat, midY: CGFloat, width cw: CGFloat, h: CGFloat) -> Path {
        let ch = h * 0.4, e = h * 0.6, l = cx - cw / 2, r = cx + cw / 2
        var p = Path()
        p.move(to: CGPoint(x: l + e, y: midY - ch))
        p.addLine(to: CGPoint(x: r - e, y: midY - ch))
        p.addCurve(to: CGPoint(x: r, y: midY), control1: CGPoint(x: r - e * 0.35, y: midY - ch), control2: CGPoint(x: r - e * 0.15, y: midY - ch * 0.35))
        p.addCurve(to: CGPoint(x: r - e, y: midY + ch), control1: CGPoint(x: r - e * 0.15, y: midY + ch * 0.35), control2: CGPoint(x: r - e * 0.35, y: midY + ch))
        p.addLine(to: CGPoint(x: l + e, y: midY + ch))
        p.addCurve(to: CGPoint(x: l, y: midY), control1: CGPoint(x: l + e * 0.35, y: midY + ch), control2: CGPoint(x: l + e * 0.15, y: midY + ch * 0.35))
        p.addCurve(to: CGPoint(x: l + e, y: midY - ch), control1: CGPoint(x: l + e * 0.15, y: midY - ch * 0.35), control2: CGPoint(x: l + e * 0.35, y: midY - ch))
        p.closeSubpath()
        return p
    }

    private static func diamond(_ c: CGPoint, _ r: CGFloat) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: c.x, y: c.y - r)); p.addLine(to: CGPoint(x: c.x + r, y: c.y))
        p.addLine(to: CGPoint(x: c.x, y: c.y + r)); p.addLine(to: CGPoint(x: c.x - r, y: c.y))
        p.closeSubpath()
        return p
    }

    /// Eight-point star.
    private static func star(_ c: CGPoint, _ r: CGFloat) -> Path {
        var p = Path()
        for i in 0..<16 {
            let angle = Double.pi / 8 * Double(i) - Double.pi / 2
            let radius = i % 2 == 0 ? r : r * 0.72
            let pt = CGPoint(x: c.x + radius * cos(angle), y: c.y + radius * sin(angle))
            if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) }
        }
        p.closeSubpath()
        return p
    }
}
