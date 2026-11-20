import SwiftUI

/// The ornamental band at the start of a surah: a framed panel with a pointed cartouche in the
/// middle for the name, and a row of eight-point stars (the index's star motif) on each side.
/// Our own geometric design, drawn in the page's colours; Android draws the same (SurahBand.kt).
enum SurahBand {
    /// Width of the middle cartouche for a band `width` wide and `h` tall.
    static func cartoucheWidth(_ width: CGFloat, _ h: CGFloat) -> CGFloat { min(width * 0.5, h * 5.4) }

    /// Draws the band in `frame` in the chosen design; returns the room for the name.
    @discardableResult
    static func draw(_ design: SurahBandStyle, in frame: CGRect, style: PageStyle, context: inout GraphicsContext) -> CGFloat {
        switch design {
        case .stars: drawStars(in: frame, style: style, context: &context)
        case .lattice: drawLattice(in: frame, style: style, context: &context)
        case .simple: drawSimple(in: frame, style: style, context: &context)
        }
    }

    /// Green frame, pointed cartouche, rose eight-point stars.
    private static func drawStars(in frame: CGRect, style: PageStyle, context: inout GraphicsContext) -> CGFloat {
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

    /// Gold rounded frame, a chain of diamonds on each side, an oval cartouche between two rosettes.
    private static func drawLattice(in frame: CGRect, style: PageStyle, context: inout GraphicsContext) -> CGFloat {
        let h = frame.height, midY = frame.midY, cx = frame.midX
        let line = max(0.75, h * 0.032)
        let gold = style.isDark ? Color(red: 0.839, green: 0.710, blue: 0.400) : Color(red: 0.659, green: 0.510, blue: 0.184)
        let teal = style.isDark ? Color(red: 0.498, green: 0.718, blue: 0.800) : Color(red: 0.176, green: 0.431, blue: 0.525)
        let outer = Path(roundedRect: frame, cornerRadius: h * 0.2)
        context.fill(outer, with: .color(style.ornament))
        context.stroke(outer, with: .color(gold), lineWidth: line)
        let inset = h * 0.1
        context.stroke(Path(roundedRect: frame.insetBy(dx: inset, dy: inset), cornerRadius: h * 0.12),
                       with: .color(gold.opacity(0.5)), lineWidth: line * 0.5)

        let cw = cartoucheWidth(frame.width, h)
        let rosetteGap = h * 0.42
        let dw = h * 0.46, dh = h * 0.52
        for side: CGFloat in [-1, 1] {
            let inner = cx + side * (cw / 2 + rosetteGap + h * 0.22)
            let outerX = cx + side * (frame.width / 2 - inset - h * 0.18)
            let span = abs(outerX - inner)
            let count = Int((span / dw).rounded(.down))
            let start = min(inner, outerX) + (span - CGFloat(count) * dw) / 2
            for i in 0..<max(count, 0) {
                let x = start + CGFloat(i) * dw + dw / 2
                var p = Path()
                p.move(to: CGPoint(x: x, y: midY - dh / 2)); p.addLine(to: CGPoint(x: x + dw / 2, y: midY))
                p.addLine(to: CGPoint(x: x, y: midY + dh / 2)); p.addLine(to: CGPoint(x: x - dw / 2, y: midY))
                p.closeSubpath()
                if i % 2 == 0 { context.fill(p, with: .color(teal.opacity(0.22))) }
                context.stroke(p, with: .color(gold), lineWidth: line * 0.6)
                let r = h * 0.045
                context.fill(Path(ellipseIn: CGRect(x: x - r, y: midY - r, width: 2 * r, height: 2 * r)),
                             with: .color(i % 2 == 0 ? gold : teal))
            }
        }
        let ch = h * 0.38
        let rect = CGRect(x: cx - cw / 2, y: midY - ch, width: cw, height: 2 * ch)
        let cartouche = Path(roundedRect: rect, cornerRadius: ch)
        context.fill(cartouche, with: .color(style.background))
        context.stroke(cartouche, with: .color(gold), lineWidth: line * 1.2)
        let k = h * 0.07
        context.stroke(Path(roundedRect: rect.insetBy(dx: k, dy: k), cornerRadius: ch - k), with: .color(teal.opacity(0.7)), lineWidth: line * 0.5)
        for side: CGFloat in [-1, 1] {
            let c = CGPoint(x: cx + side * (cw / 2 + rosetteGap / 2 + h * 0.04), y: midY)
            let r = h * 0.17
            for i in 0..<8 {
                let a = Double.pi / 4 * Double(i)
                let pr = r * 0.42
                let pc = CGPoint(x: c.x + r * 0.62 * cos(a), y: c.y + r * 0.62 * sin(a))
                context.fill(Path(ellipseIn: CGRect(x: pc.x - pr, y: pc.y - pr, width: 2 * pr, height: 2 * pr)), with: .color(teal))
            }
            context.fill(Path(ellipseIn: CGRect(x: c.x - r * 0.5, y: c.y - r * 0.5, width: r, height: r)), with: .color(style.background))
            context.fill(Path(ellipseIn: CGRect(x: c.x - r * 0.34, y: c.y - r * 0.34, width: r * 0.68, height: r * 0.68)), with: .color(gold))
        }
        return cw
    }

    /// The quiet original: a rounded frame with pointed ends and two small diamonds.
    private static func drawSimple(in frame: CGRect, style: PageStyle, context: inout GraphicsContext) -> CGFloat {
        let h = frame.height
        func shape(_ rect: CGRect) -> Path {
            let point = h * 0.35
            var path = Path()
            path.move(to: CGPoint(x: rect.minX + point, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.maxX - point, y: rect.minY))
            path.addQuadCurve(to: CGPoint(x: rect.maxX, y: rect.midY), control: CGPoint(x: rect.maxX - point * 0.15, y: rect.minY))
            path.addQuadCurve(to: CGPoint(x: rect.maxX - point, y: rect.maxY), control: CGPoint(x: rect.maxX - point * 0.15, y: rect.maxY))
            path.addLine(to: CGPoint(x: rect.minX + point, y: rect.maxY))
            path.addQuadCurve(to: CGPoint(x: rect.minX, y: rect.midY), control: CGPoint(x: rect.minX + point * 0.15, y: rect.maxY))
            path.addQuadCurve(to: CGPoint(x: rect.minX + point, y: rect.minY), control: CGPoint(x: rect.minX + point * 0.15, y: rect.minY))
            path.closeSubpath()
            return path
        }
        context.fill(shape(frame), with: .color(style.ornament))
        context.stroke(shape(frame), with: .color(style.secondary.opacity(0.7)), lineWidth: 1.2)
        context.stroke(shape(frame.insetBy(dx: 5, dy: 4)), with: .color(style.secondary.opacity(0.45)), lineWidth: 0.6)
        for x in [frame.minX + h * 0.55, frame.maxX - h * 0.55] {
            context.fill(diamond(CGPoint(x: x, y: frame.midY), h * 0.16), with: .color(style.secondary.opacity(0.6)))
        }
        return frame.width * 0.55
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

/// Settings › Appearance › Surah headers.
enum SurahBandStyle: String, CaseIterable, Identifiable {
    case stars, lattice, simple
    var id: String { rawValue }
    var localizedName: LocalizedStringKey {
        switch self {
        case .stars: "Stars"
        case .lattice: "Lattice"
        case .simple: "Simple"
        }
    }
}

private struct SurahBandKey: EnvironmentKey { static let defaultValue = SurahBandStyle.stars }

extension EnvironmentValues {
    var surahBand: SurahBandStyle {
        get { self[SurahBandKey.self] }
        set { self[SurahBandKey.self] = newValue }
    }
}

/// One surah-header style as it looks on the page (Al-Fatihah), for the settings picker.
struct SurahBandPreview: View {
    let design: SurahBandStyle
    let style: PageStyle

    var body: some View {
        ZStack {
            Canvas { context, size in
                SurahBand.draw(design, in: CGRect(origin: .zero, size: size), style: style, context: &context)
            }
            .frame(height: 40)
            SurahCalligraphy(surah: 1, name: "الفاتحة", size: 30)
                .foregroundStyle(style.inkColor)
        }
        .padding(8)
        .background(style.background, in: RoundedRectangle(cornerRadius: 10))
        .environment(\.layoutDirection, .leftToRight)
    }
}
