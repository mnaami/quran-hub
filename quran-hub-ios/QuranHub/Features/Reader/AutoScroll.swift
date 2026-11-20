import SwiftUI
import QuartzCore

/// Auto-scroll reading: the pages form one vertical strip that drifts up at a speed the reader
/// sets in mushaf lines per minute (each page has 15 lines), so the pace stays the same whatever
/// the screen size or zoom. Same numbers as Android.
enum AutoScroll {
    static let linesPerPage = 15
    static let minSpeed = 2
    static let maxSpeed = 40
    static let defaultSpeed = 8

    /// How far the strip moves each second for a page `pageHeight` tall (any unit).
    static func velocity(pageHeight: CGFloat, linesPerMinute: Int) -> CGFloat {
        pageHeight / CGFloat(linesPerPage) * CGFloat(linesPerMinute) / 60
    }

    /// One step slower (-1) or faster (+1); bigger steps at higher speeds.
    static func step(_ speed: Int, _ direction: Int) -> Int {
        let size = speed + (direction > 0 ? 0 : -1) >= 20 ? 2 : 1
        return min(max(speed + direction * size, minSpeed), maxSpeed)
    }

    /// The page mostly on screen: the top one until it is more than half scrolled away.
    static func pageInView(position: CGFloat, pageHeight: CGFloat) -> Int {
        guard pageHeight > 0 else { return 1 }
        return Int((position / pageHeight + 0.5).rounded(.down)) + 1
    }
}

/// Pinch zoom on mushaf pages.
enum PageZoom {
    static let maxScale: CGFloat = 3

    static func clampScale(_ scale: CGFloat) -> CGFloat { min(max(scale, 1), maxScale) }

    /// Pan offset kept so the zoomed page still covers its box (no empty edges).
    static func clampOffset(_ offset: CGFloat, scale: CGFloat, size: CGFloat) -> CGFloat {
        let limit = size * (scale - 1) / 2
        return min(max(offset, -limit), limit)
    }
}

/// Calls `tick` with the seconds since the previous display frame, once per frame.
@MainActor final class FrameTicker {
    private var link: CADisplayLink?
    private var last: CFTimeInterval = 0
    var tick: (Double) -> Void = { _ in }

    func start() {
        guard link == nil else { return }
        last = 0
        let link = CADisplayLink(target: self, selector: #selector(step))
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    func stop() {
        link?.invalidate()
        link = nil
    }

    @objc private func step(_ link: CADisplayLink) {
        if last > 0 { tick(min(link.timestamp - last, 0.1)) }
        last = link.timestamp
    }
}

/// A page that pinches to zoom (around the fingers) and pans while zoomed. The page is laid out
/// at the zoomed size, so the text is redrawn sharp rather than magnified. `onZoomChange` tells the
/// pager to stop turning pages while zoomed; it zooms back out when it stops being the current page.
struct ZoomablePage<Content: View>: View {
    let isCurrent: Bool
    let onZoomChange: (Bool) -> Void
    @ViewBuilder let content: Content

    @State private var scale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var pinchStart: (scale: CGFloat, offset: CGSize)?
    @State private var panStart: CGSize?

    var body: some View {
        GeometryReader { geo in
            let size = geo.size
            content
                .frame(width: size.width * scale, height: size.height * scale)
                .offset(offset)
                .frame(width: size.width, height: size.height)
                .clipped()
                .contentShape(Rectangle())
                .simultaneousGesture(MagnifyGesture()
                    .onChanged { value in
                        let start = pinchStart ?? (scale, offset)
                        pinchStart = start
                        let new = PageZoom.clampScale(start.scale * value.magnification)
                        // Keep the point under the fingers under the fingers.
                        let ax = (value.startAnchor.x - 0.5) * size.width
                        let ay = (value.startAnchor.y - 0.5) * size.height
                        let ratio = new / start.scale
                        apply(new, CGSize(width: ax - (ax - start.offset.width) * ratio,
                                          height: ay - (ay - start.offset.height) * ratio), size)
                    }
                    .onEnded { _ in
                        pinchStart = nil
                        if scale < 1.05 { withAnimation(.spring(duration: 0.3, bounce: 0)) { apply(1, .zero, size) } }
                    })
                .gesture(DragGesture(minimumDistance: 4)
                    .onChanged { value in
                        guard pinchStart == nil else { return }
                        let start = panStart ?? offset
                        panStart = start
                        apply(scale, CGSize(width: start.width + value.translation.width,
                                            height: start.height + value.translation.height), size)
                    }
                    .onEnded { _ in panStart = nil },
                    including: scale > 1.01 ? .all : .subviews)
        }
        .onChange(of: isCurrent) { _, current in if !current { scale = 1; offset = .zero } }
        .onChange(of: scale > 1.01) { _, zoomed in onZoomChange(zoomed) }
    }

    private func apply(_ newScale: CGFloat, _ newOffset: CGSize, _ size: CGSize) {
        scale = PageZoom.clampScale(newScale)
        offset = CGSize(width: PageZoom.clampOffset(newOffset.width, scale: scale, size: size.width),
                        height: PageZoom.clampOffset(newOffset.height, scale: scale, size: size.height))
    }
}
