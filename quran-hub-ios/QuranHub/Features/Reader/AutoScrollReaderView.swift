import SwiftUI

/// Auto-scroll reading: the pages as one vertical strip drifting up at the speed set in
/// Settings (lines a minute). Each page is as tall as the screen in portrait, so starting looks
/// like the paged reader setting off; in landscape pages are full width. Tap pauses or resumes;
/// dragging moves the strip by hand and it carries on from there; pinch zooms, and the pace in
/// lines stays the same.
struct AutoScrollReaderView: View {
    let startPage: Int
    let riwayah: Riwayah
    @Binding var running: Bool
    /// A sheet is open over the strip: hold still.
    let held: Bool
    let bottomInset: CGFloat
    let highlight: (Int) -> AyahRef?
    let onPageInView: (Int) -> Void
    let onLongPressAyah: (Int, AyahRef) -> Void
    let onClose: () -> Void

    @Environment(AppSettings.self) private var settings
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Top of the screen in the strip, in unzoomed points (page n starts at (n - 1) × page height).
    @State private var position: CGFloat = 0
    @State private var pageHeight: CGFloat = 0
    @State private var viewport: CGSize = .zero
    @State private var zoom: CGFloat = 1
    @State private var offsetX: CGFloat = 0
    @State private var dragStart: (position: CGFloat, x: CGFloat)?
    @State private var pinchStart: CGFloat?
    @State private var isHeld = false
    @State private var ticker = FrameTicker()
    @State private var controlsShown = true
    @State private var hideControls: Task<Void, Never>?
    @State private var lastLongPress = Date.distantPast

    var body: some View {
        GeometryReader { geo in
            let size = geo.size
            let height = size.width > size.height ? size.width * 1.62 : size.height
            let first = max(1, Int(position / max(height, 1)) + 1)
            ZStack(alignment: .topLeading) {
                ForEach(first...min(riwayah.pageCount, first + 1), id: \.self) { number in
                    stripPage(number, width: size.width * zoom, height: height * zoom)
                        .offset(x: (size.width - size.width * zoom) / 2 + offsetX,
                                y: (CGFloat(number - 1) * height - position) * zoom)
                }
            }
            .frame(width: size.width, height: size.height, alignment: .topLeading)
            // Offsets below assume left-to-right placement; pages lay out their own text.
            .environment(\.layoutDirection, .leftToRight)
            .clipped()
            .contentShape(Rectangle())
            .gesture(drag)
            .simultaneousGesture(magnify)
            .onTapGesture {
                guard Date.now.timeIntervalSince(lastLongPress) > 1 else { return }
                running.toggle()
            }
            .onAppear {
                pageHeight = height
                viewport = size
                position = CGFloat(startPage - 1) * height
            }
            .onChange(of: size) { _, new in
                // Rotation: keep the same place on the page.
                let fraction = pageHeight > 0 ? position / pageHeight : 0
                pageHeight = new.width > new.height ? new.width * 1.62 : new.height
                viewport = new
                position = clamp(fraction * pageHeight)
                offsetX = PageZoom.clampOffset(offsetX, scale: zoom, size: new.width)
            }
        }
        // Full bleed like the pager; the controls below stay inside the safe area.
        .ignoresSafeArea()
        .overlay(alignment: .bottom) {
            if controlsShown {
                AutoScrollControls(speed: settings.autoScrollSpeed, running: running,
                                   onToggle: { running.toggle(); showControls() },
                                   onSlower: { settings.autoScrollSpeed = AutoScroll.step(settings.autoScrollSpeed, -1); showControls() },
                                   onFaster: { settings.autoScrollSpeed = AutoScroll.step(settings.autoScrollSpeed, 1); showControls() },
                                   onClose: onClose)
                    .padding(.bottom, bottomInset + 16)
                    .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }
        }
        .onChange(of: running, initial: true) { _, _ in showControls() }
        .onChange(of: held, initial: true) { _, new in isHeld = new }
        .onChange(of: AutoScroll.pageInView(position: position, pageHeight: pageHeight)) { _, page in
            onPageInView(page)
        }
        .onAppear {
            ticker.tick = { seconds in advance(by: seconds) }
            ticker.start()
        }
        .onDisappear { ticker.stop(); hideControls?.cancel() }
    }

    private func stripPage(_ number: Int, width: CGFloat, height: CGFloat) -> some View {
        MushafPageView(pageNumber: number, riwayah: riwayah, mode: settings.mode,
                       highlight: highlight(number),
                       onLongPressAyah: { ayah in
                           lastLongPress = .now
                           UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                           onLongPressAyah(number, ayah)
                       })
            .frame(width: width, height: height)
            // A hairline where one page meets the next.
            .overlay(alignment: .bottom) {
                if number < riwayah.pageCount {
                    Rectangle().fill(.primary.opacity(0.1)).frame(width: width * 0.6, height: 1)
                }
            }
    }

    /// One display frame of drift. Stops while a finger is on the strip, a sheet is open, or at the end.
    private func advance(by seconds: Double) {
        guard running, !isHeld, dragStart == nil, pinchStart == nil, pageHeight > 0 else { return }
        let step = AutoScroll.velocity(pageHeight: pageHeight, linesPerMinute: settings.autoScrollSpeed) * seconds / zoom
        let next = clamp(position + step)
        if next <= position { running = false; return } // end of the mushaf
        position = next
    }

    private var maxPosition: CGFloat {
        max(0, CGFloat(riwayah.pageCount) * pageHeight - viewport.height / zoom)
    }

    private func clamp(_ value: CGFloat) -> CGFloat { min(max(value, 0), maxPosition) }

    private var drag: some Gesture {
        DragGesture(minimumDistance: 8)
            .onChanged { value in
                guard pinchStart == nil else { return }
                let start = dragStart ?? (position, offsetX)
                dragStart = start
                position = clamp(start.position - value.translation.height / zoom)
                offsetX = PageZoom.clampOffset(start.x + value.translation.width, scale: zoom, size: viewport.width)
            }
            .onEnded { value in
                dragStart = nil
                // A flick carries on a little when paused (while running the drift takes over).
                guard !running else { return }
                let extra = (value.predictedEndTranslation.height - value.translation.height) / zoom
                withAnimation(.easeOut(duration: 0.45)) { position = clamp(position - extra) }
            }
    }

    private var magnify: some Gesture {
        MagnifyGesture()
            .onChanged { value in
                let start = pinchStart ?? zoom
                pinchStart = start
                setZoom(start * value.magnification)
            }
            .onEnded { _ in
                pinchStart = nil
                if zoom < 1.05 { withAnimation(.spring(duration: 0.3, bounce: 0)) { setZoom(1) } }
            }
    }

    /// Zoom about the middle of the screen.
    private func setZoom(_ value: CGFloat) {
        let new = PageZoom.clampScale(value)
        let middle = position + viewport.height / 2 / zoom
        offsetX = PageZoom.clampOffset(offsetX * new / zoom, scale: new, size: viewport.width)
        zoom = new
        position = clamp(middle - viewport.height / 2 / new)
    }

    /// Controls show while paused, and for a moment after each touch while running.
    private func showControls() {
        hideControls?.cancel()
        withAnimation(.spring(duration: 0.35, bounce: 0)) { controlsShown = true }
        guard running else { return }
        hideControls = Task {
            try? await Task.sleep(for: .seconds(2.5))
            guard !Task.isCancelled else { return }
            withAnimation(.spring(duration: 0.35, bounce: 0)) { controlsShown = false }
        }
    }
}

private struct AutoScrollControls: View {
    let speed: Int
    let running: Bool
    let onToggle: () -> Void
    let onSlower: () -> Void
    let onFaster: () -> Void
    let onClose: () -> Void

    var body: some View {
        HStack(spacing: 4) {
            Button(action: onClose) { Image(systemName: "xmark").frame(width: 40, height: 40) }
                .accessibilityLabel(Text("Stop auto-scroll"))
            Button(action: onSlower) { Image(systemName: "minus").frame(width: 40, height: 40) }
                .disabled(speed <= AutoScroll.minSpeed)
                .accessibilityLabel(Text("Slower"))
            VStack(spacing: 0) {
                Text(speed, format: .number)
                    .font(.headline.monospacedDigit())
                    .contentTransition(.numericText(value: Double(speed)))
                    .animation(.snappy, value: speed)
                Text("lines/min").font(.caption2).foregroundStyle(.secondary)
            }
            .frame(minWidth: 72)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text("\(speed) lines a minute"))
            Button(action: onFaster) { Image(systemName: "plus").frame(width: 40, height: 40) }
                .disabled(speed >= AutoScroll.maxSpeed)
                .accessibilityLabel(Text("Faster"))
            Button(action: onToggle) {
                Image(systemName: running ? "pause.fill" : "play.fill")
                    .contentTransition(.symbolEffect(.replace))
                    .foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background(Color.accentColor, in: Circle())
            }
            .padding(.leading, 4)
            .accessibilityLabel(Text(running ? "Pause" : "Play"))
        }
        .font(.body.weight(.medium))
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(.regularMaterial, in: Capsule())
        .shadow(color: .black.opacity(0.12), radius: 10, y: 4)
    }
}
