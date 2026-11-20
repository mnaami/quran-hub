import SwiftUI

/// Quick surah index under the reader's top bar (tap the surah name): the surah list opened at
/// the current surah, and a live preview of the chosen surah's first page; "Open" jumps there.
/// Tapping outside closes it.
struct SurahQuickIndex: View {
    let riwayah: Riwayah
    let currentSurah: Int
    let onOpen: (Int) -> Void
    let onDismiss: () -> Void

    @Environment(AppSettings.self) private var settings
    @Environment(\.locale) private var locale
    @Environment(\.pageStyle) private var pageStyle
    @State private var chosen: Int?

    var body: some View {
        let store = Mushaf.store(for: riwayah)
        let surahs = store?.surahs ?? []
        let selected = chosen ?? currentSurah
        let startPage = surahs.first { $0.number == selected }?.startPage
            ?? store?.page(of: AyahRef(surah: selected, ayah: 1))

        ZStack(alignment: .top) {
            Color.black.opacity(0.18).ignoresSafeArea()
                .contentShape(Rectangle())
                .onTapGesture(perform: onDismiss)
            HStack(alignment: .top, spacing: 10) {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(spacing: 2) {
                            ForEach(surahs, id: \.number) { surah in
                                row(surah, selected: surah.number == selected, store: store)
                                    .id(surah.number)
                            }
                        }
                    }
                    .onAppear { proxy.scrollTo(max(currentSurah - 2, 1), anchor: .top) }
                }
                VStack(spacing: 8) {
                    if let startPage {
                        // Laid out at phone size, then scaled down, so it looks like the real page.
                        MushafPageView(pageNumber: startPage, riwayah: riwayah, mode: settings.mode)
                            .id(startPage)
                            .frame(width: 390, height: 632)
                            .scaleEffect(120 / 390)
                            .frame(width: 120, height: 194)
                            .background(pageStyle.background)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .overlay(RoundedRectangle(cornerRadius: 8).stroke(.separator))
                            .allowsHitTesting(false)
                    }
                    Button { if let startPage { onOpen(startPage) } } label: {
                        Text("Open p. \(startPage ?? 1)").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .disabled(startPage == nil)
                }
                .frame(width: 120)
            }
            .padding(10)
            .frame(maxWidth: 520, maxHeight: 380)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 24))
            .shadow(color: .black.opacity(0.15), radius: 16, y: 6)
            .padding(.horizontal, 12)
            .padding(.top, 64)
        }
    }

    private func row(_ surah: SurahInfo, selected: Bool, store: MushafStore?) -> some View {
        Button { chosen = surah.number } label: {
            HStack(spacing: 8) {
                Text(surah.number, format: .number).font(.caption).foregroundStyle(Color(uiColor: .secondaryLabel)).frame(width: 26)
                VStack(alignment: .leading, spacing: 0) {
                    SurahCalligraphy(surah: surah.number, name: surah.nameArabic, size: 26)
                    if !locale.isArabicUI {
                        Text(verbatim: surah.nameSimple).font(.caption2).foregroundStyle(Color(uiColor: .secondaryLabel)).lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                if let page = surah.startPage ?? store?.page(of: AyahRef(surah: surah.number, ayah: 1)) {
                    Text(page, format: .number).font(.caption).foregroundStyle(Color(uiColor: .secondaryLabel))
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 4)
            .background(selected ? Color.accentColor.opacity(0.12) : .clear, in: RoundedRectangle(cornerRadius: 12))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
