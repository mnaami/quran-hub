import SwiftUI

/// Drag a floating card down to dismiss it: it follows the finger (fading a little),
/// and past 40% of its height or after a quick downward flick it is dismissed;
/// otherwise it springs back. Horizontal drags (the page slider) are left alone.
struct SwipeDownToDismiss: ViewModifier {
    /// While true (e.g. scrubbing the slider) the card doesn't move.
    var isLocked = false
    let onDismiss: () -> Void

    @State private var offset: CGFloat = 0
    @State private var height: CGFloat = 120
    /// Decided on the first movement: true = vertical drag (dismiss), false = horizontal (ignore).
    @State private var vertical: Bool?

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .top) {
                Capsule()
                    .fill(.secondary.opacity(0.45))
                    .frame(width: 36, height: 5)
                    .padding(.top, 6)
                    .accessibilityHidden(true)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = max($0, 1) }
            .offset(y: offset)
            .opacity(1 - min(offset / height, 1) * 0.4)
            .simultaneousGesture(
                DragGesture(minimumDistance: 10)
                    .onChanged { value in
                        if vertical == nil {
                            vertical = abs(value.translation.height) > abs(value.translation.width)
                        }
                        guard vertical == true, !isLocked else { return }
                        offset = max(0, value.translation.height)
                    }
                    .onEnded { value in
                        defer { vertical = nil }
                        guard vertical == true, !isLocked else { return }
                        let flick = value.predictedEndTranslation.height - value.translation.height > 120
                        if offset > height * 0.4 || (flick && offset > 10) {
                            withAnimation(.spring(duration: 0.3)) { offset = height + 40 }
                            onDismiss()
                            Task {
                                try? await Task.sleep(for: .milliseconds(350))
                                offset = 0
                            }
                        } else {
                            withAnimation(.spring(duration: 0.35, bounce: 0.3)) { offset = 0 }
                        }
                    }
            )
    }
}

extension View {
    func swipeDownToDismiss(isLocked: Bool = false, onDismiss: @escaping () -> Void) -> some View {
        modifier(SwipeDownToDismiss(isLocked: isLocked, onDismiss: onDismiss))
    }
}
