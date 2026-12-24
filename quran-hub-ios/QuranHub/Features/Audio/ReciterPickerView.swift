import SwiftUI

/// The reciter list of one riwayah, with search (Arabic or English, see `ReciterSearch`),
/// favourites on top and the rest in the bundled order. Pushed from the recitation options
/// and from Settings › Recitation; choosing a reciter goes back.
struct ReciterPickerView: View {
    let riwayah: Riwayah

    @State private var player = RecitationPlayer.shared
    @Environment(\.locale) private var locale
    @Environment(\.dismiss) private var dismiss
    @AppStorage(Recitation.favoritesKey) private var favoriteIDs = Recitation.defaultHafs
    @State private var query = ""
    @State private var selectedID: String?
    @State private var chosen = 0

    var body: some View {
        let all = Reciters.for(riwayah)
        let favorites = Set(Recitation.favoriteIDs(favoriteIDs))
        let matches = ReciterSearch.filter(all, query: query)
        let pinned = matches.filter { favorites.contains($0.id) }
        let rest = matches.filter { !favorites.contains($0.id) }
        let current = selectedID ?? Recitation.reciter(for: riwayah)?.id
        List {
            if !pinned.isEmpty {
                Section("Favorites") {
                    ForEach(pinned) { row($0, isFavorite: true, isSelected: $0.id == current) }
                }
            }
            if !rest.isEmpty {
                Section {
                    ForEach(rest) { row($0, isFavorite: false, isSelected: $0.id == current) }
                } header: {
                    Text("All reciters")
                } footer: {
                    if pinned.isEmpty && query.isEmpty { Text("Tap the star to pin a reciter here.") }
                }
            }
        }
        .overlay {
            if matches.isEmpty {
                ContentUnavailableView {
                    Label("No reciters match “\(query.trimmingCharacters(in: .whitespaces))”", systemImage: "magnifyingglass")
                } description: {
                    Text("Try part of the name, in Arabic or English.")
                }
            }
        }
        .animation(.snappy, value: favoriteIDs)
        .animation(.snappy, value: query)
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                    prompt: Text("Arabic or English name"))
        .autocorrectionDisabled()
        .textInputAutocapitalization(.never)
        .sensoryFeedback(.selection, trigger: chosen)
        .navigationTitle("Reciter")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                VStack(spacing: 0) {
                    Text("Reciter").font(.headline)
                    Text(riwayah.localizedName).font(.caption2).foregroundStyle(.secondary)
                }
            }
        }
    }

    private func row(_ reciter: Reciter, isFavorite: Bool, isSelected: Bool) -> some View {
        HStack(spacing: 12) {
            Button { choose(reciter) } label: {
                HStack(spacing: 12) {
                    ReciterAvatar(reciter: reciter, size: 40)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: reciter.title(locale).name)
                            .fontWeight(isSelected ? .semibold : .regular)
                            .lineLimit(1)
                        ReciterSubtitle(reciter: reciter)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    if isSelected {
                        Image(systemName: "checkmark")
                            .fontWeight(.semibold)
                            .foregroundStyle(Color.accentColor)
                            .transition(.scale.combined(with: .opacity))
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(isSelected ? .isSelected : [])
            Button { toggleFavorite(reciter) } label: {
                Image(systemName: isFavorite ? "star.fill" : "star")
                    .foregroundStyle(isFavorite ? Color.yellow : Color.secondary.opacity(0.6))
                    .contentTransition(.symbolEffect(.replace))
            }
            .buttonStyle(.borderless)
            .sensoryFeedback(.selection, trigger: isFavorite)
            .accessibilityLabel(Text(isFavorite ? "Remove from favorites" : "Add to favorites"))
        }
        .swipeActions(edge: .trailing) {
            Button { toggleFavorite(reciter) } label: {
                Label(isFavorite ? "Unfavorite" : "Favorite", systemImage: isFavorite ? "star.slash" : "star")
            }
            .tint(.yellow)
        }
    }

    private func toggleFavorite(_ reciter: Reciter) {
        favoriteIDs = Recitation.toggleFavorite(reciter.id, in: favoriteIDs)
    }

    private func choose(_ reciter: Reciter) {
        withAnimation(.snappy) { selectedID = reciter.id }
        chosen += 1
        Recitation.choose(reciter)
        // Let the checkmark land before going back.
        Task { try? await Task.sleep(for: .milliseconds(220)); dismiss() }
    }
}

extension Recitation {
    /// Saves `reciter` for its riwayah; when that riwayah is playing, the new voice takes over
    /// at the same ayah (staying paused if it was paused).
    @MainActor static func choose(_ reciter: Reciter) {
        setReciter(reciter)
        let player = RecitationPlayer.shared
        guard player.riwayah == reciter.riwayah, player.reciter?.id != reciter.id,
              let ayah = player.currentAyah, let store = Mushaf.store(for: reciter.riwayah) else { return }
        let wasPlaying = player.isPlaying
        player.play(from: ayah, reciter: reciter, store: store)
        if !wasPlaying { player.pause() }
    }
}

/// The current reciter as one row (avatar, name, style), for a NavigationLink to the picker.
struct ReciterSummary: View {
    let reciter: Reciter?
    @Environment(\.locale) private var locale

    var body: some View {
        if let reciter {
            HStack(spacing: 12) {
                ReciterAvatar(reciter: reciter, size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: reciter.title(locale).name).font(.headline).lineLimit(1)
                    ReciterSubtitle(reciter: reciter)
                }
            }
            .padding(.vertical, 2)
        } else {
            Text("Reciter")
        }
    }
}

/// The style ("Mujawwad"), plus a mark when the reciter has audio on the phone. Names show
/// only in the app's language.
struct ReciterSubtitle: View {
    let reciter: Reciter
    @Environment(\.locale) private var locale

    var body: some View {
        let style = reciter.title(locale).style
        let downloaded = AudioFiles.bytesUsed(reciter) > 0
        if style != nil || downloaded {
            HStack(spacing: 3) {
                if downloaded {
                    Image(systemName: "arrow.down.circle.fill").imageScale(.small)
                        .accessibilityHidden(true)
                }
                if let style { Text(verbatim: style).lineLimit(1) } else { Text("Downloaded") }
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
        }
    }
}

/// A round monogram tinted per reciter, like a contact without a photo.
struct ReciterAvatar: View {
    let reciter: Reciter
    let size: CGFloat
    @Environment(\.locale) private var locale

    /// Soft gradients (top, bottom), readable with white letters in light and dark. Same as Android.
    private static let tints: [(UInt32, UInt32)] = [
        (0x6FA08A, 0x3F7A62), (0xC29A5B, 0x9A7236), (0x7D8FC4, 0x52659E), (0xB57C8C, 0x8A4F5E),
        (0x5E9DB0, 0x357587), (0x9A88BE, 0x6E5C96), (0xB0906E, 0x85654A), (0x7FA35E, 0x587D39),
    ]

    /// Java's String.hashCode, so a reciter gets the same colour on both apps.
    static func tintIndex(_ id: String) -> Int {
        var hash: Int32 = 0
        for unit in id.utf16 { hash = hash &* 31 &+ Int32(unit) }
        let n = Int32(tints.count)
        return Int(((hash % n) + n) % n)
    }

    /// Initials of the first name and the family name ("MA"); in Arabic only the family name's first letter.
    static func monogram(_ name: String, arabic: Bool) -> String {
        let words = name.split(separator: " ").map(String.init)
        guard let firstWord = words.first, let lastWord = words.last else { return "" }
        func family(_ word: String) -> String {
            var bare = word
            if let dash = word.firstIndex(of: "-"), (1...3).contains(word.distance(from: word.startIndex, to: dash)) {
                bare = String(word[word.index(after: dash)...])
            }
            if bare.hasPrefix("ال") && bare.count > 3 { bare = String(bare.dropFirst(2)) }
            return bare
        }
        let last = family(lastWord)
        if arabic { return String(last.prefix(1)) }
        return words.count == 1 ? firstWord.prefix(1).uppercased() : (firstWord.prefix(1) + last.prefix(1)).uppercased()
    }

    var body: some View {
        let (top, bottom) = Self.tints[Self.tintIndex(reciter.id.hasSuffix("_warsh") ? String(reciter.id.dropLast(6)) : reciter.id)]
        Circle()
            .fill(LinearGradient(colors: [Color(hex: top), Color(hex: bottom)], startPoint: .top, endPoint: .bottom))
            .frame(width: size, height: size)
            .overlay {
                Text(verbatim: Self.monogram(reciter.title(locale).name, arabic: locale.isArabicUI))
                    .font(.system(size: size * 0.38, weight: .semibold))
                    .foregroundStyle(.white)
            }
            .accessibilityHidden(true)
    }
}

private extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}
