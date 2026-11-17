import SwiftUI

/// Full-bleed mushaf reader. Pages turn right to left, like a printed mushaf,
/// whatever the UI language. A single tap shows or hides the chrome.
struct ReaderView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(Router.self) private var router
    @State private var page: Int = 1
    @State private var showsChrome = false

    var body: some View {
        let riwayah = settings.riwayah

        TabView(selection: $page) {
            ForEach(1...riwayah.pageCount, id: \.self) { number in
                MushafPageView(pageNumber: number, riwayah: riwayah, mode: settings.mode)
                    .tag(number)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
        // A mushaf always pages right to left.
        .environment(\.layoutDirection, .rightToLeft)
        .background(PaperBackground(theme: settings.theme))
        .ignoresSafeArea(edges: .top)
        .contentShape(Rectangle())
        .onTapGesture {
            withAnimation(.easeInOut(duration: 0.2)) { showsChrome.toggle() }
        }
        .overlay(alignment: .bottom) {
            if showsChrome {
                ReaderChrome(page: page, riwayah: riwayah)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .task(id: riwayah) {
            page = settings.currentPage(for: riwayah)
        }
        .onChange(of: page) { _, newValue in
            settings.lastPage[riwayah] = newValue
        }
        .onChange(of: router.pageRequest) { _, request in
            if let request { page = min(max(request.page, 1), riwayah.pageCount) }
        }
        .toolbar(showsChrome ? .visible : .hidden, for: .tabBar)
        .statusBarHidden(!showsChrome)
    }
}

private struct ReaderChrome: View {
    let page: Int
    let riwayah: Riwayah

    var body: some View {
        HStack {
            Text(riwayah.localizedName)
            Spacer()
            Text("Page \(page)")
                .monospacedDigit()
        }
        .font(.subheadline)
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .background(.regularMaterial, in: Capsule())
        .padding(.horizontal, 16)
        .padding(.bottom, 8)
    }
}

struct PaperBackground: View {
    let theme: AppSettings.Theme
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        switch theme {
        case .sepia:
            Color(red: 0.98, green: 0.95, blue: 0.88).ignoresSafeArea()
        default:
            (colorScheme == .dark ? Color.black : Color(red: 1.0, green: 0.996, blue: 0.98))
                .ignoresSafeArea()
        }
    }
}

#Preview {
    ReaderView().environment(AppSettings()).environment(Router())
}
