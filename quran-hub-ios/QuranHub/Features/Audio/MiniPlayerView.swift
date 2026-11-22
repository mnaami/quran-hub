import SwiftUI

/// Recitation controls shared by the reader bar, the ayah sheet and the mini player.
enum Recitation {
    /// The reciter chosen for `riwayah` (the first one by default).
    static func reciter(for riwayah: Riwayah) -> Reciter? {
        Reciters.reciter(id: UserDefaults.standard.string(forKey: "audio.reciter.\(riwayah.rawValue)"))
            ?? Reciters.for(riwayah).first
    }

    static func setReciter(_ reciter: Reciter) {
        UserDefaults.standard.set(reciter.id, forKey: "audio.reciter.\(reciter.riwayah.rawValue)")
    }

    /// UserDefaults key of the favourite reciter ids, joined by commas (ids are per riwayah already).
    static let favoritesKey = "audio.favoriteReciters"

    static func favoriteIDs(_ stored: String) -> [String] { stored.split(separator: ",").map(String.init) }

    /// `stored` with `id` added or removed.
    static func toggleFavorite(_ id: String, in stored: String) -> String {
        var ids = favoriteIDs(stored)
        if let index = ids.firstIndex(of: id) { ids.remove(at: index) } else { ids.append(id) }
        return ids.joined(separator: ",")
    }

    /// Favourites first, each group keeping the bundled order.
    static func favoritesFirst<T>(_ items: [T], id: (T) -> String, favorites: Set<String>) -> [T] {
        items.filter { favorites.contains(id($0)) } + items.filter { !favorites.contains(id($0)) }
    }

    /// First ayah that starts on `page` (or continues onto it).
    static func firstAyah(onPage page: Int, store: MushafStore) -> AyahRef? {
        for line in store.page(page)?.lines ?? [] {
            if case .words(let words) = line, let word = words.first {
                return AyahRef(surah: word.surah, ayah: word.ayah)
            }
        }
        return nil
    }

    /// Ayat with words on `page`, in order; `starts` when the ayah's first word is there.
    static func ayahs(onPage page: Int, store: MushafStore) -> [SwipeFollow.PageAyah] {
        var out: [SwipeFollow.PageAyah] = []
        for line in store.page(page)?.lines ?? [] {
            guard case .words(let words) = line else { continue }
            for word in words where word.charType == "word" {
                let ayah = AyahRef(surah: word.surah, ayah: word.ayah)
                if let i = out.firstIndex(where: { $0.ayah == ayah }) {
                    if word.wordIndex == 1 { out[i] = .init(ayah: ayah, starts: true) }
                } else {
                    out.append(.init(ayah: ayah, starts: word.wordIndex == 1))
                }
            }
        }
        return out
    }

    /// The ayat of `page`, from its first to its last (it may span two surahs), for "repeat this page".
    static func pageRange(_ page: Int, store: MushafStore) -> ClosedRange<AyahRef>? {
        let ayahs = ayahs(onPage: page, store: store)
        guard let first = ayahs.first?.ayah, let last = ayahs.last?.ayah else { return nil }
        return first...last
    }

    /// `ayah` has words on `page`.
    static func page(_ page: Int, of store: MushafStore, contains ayah: AyahRef) -> Bool {
        (store.page(page)?.lines ?? []).contains { line in
            if case .words(let words) = line { return words.contains { $0.surah == ayah.surah && $0.ayah == ayah.ayah } }
            return false
        }
    }

    @MainActor
    static func play(from ayah: AyahRef, riwayah: Riwayah) {
        guard let store = Mushaf.store(for: riwayah), let reciter = reciter(for: riwayah) else { return }
        RecitationPlayer.shared.play(from: ayah, reciter: reciter, store: store)
    }
}

/// Floating player bar: what is playing, previous / play-pause / next, options and close.
struct MiniPlayerView: View {
    @State private var player = RecitationPlayer.shared
    /// `-debug.recitationOptions YES` opens the options sheet (screenshots).
    @State private var showsOptions = UserDefaults.standard.bool(forKey: "debug.recitationOptions")
    /// The offline hint opens this reciter's downloads.
    @State private var downloadsFor: Reciter?
    @Environment(\.locale) private var locale

    var body: some View {
        if let ayah = player.currentAyah, let reciter = player.reciter {
            let store = Mushaf.store(for: reciter.riwayah)
            VStack(alignment: .leading, spacing: 2) {
            notice(reciter)
            HStack(spacing: 4) {
                Button { showsOptions = true } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "waveform")
                            .symbolEffect(.variableColor.iterative, isActive: player.isPlaying && !player.isBuffering)
                            .font(.body.weight(.semibold))
                            .foregroundStyle(Color.accentColor)
                            .frame(width: 28)
                        // The English name on the left and the Arabic name (mushaf calligraphy) on the
                        // right, whatever the UI language.
                        let info = store?.surahs.first { $0.number == ayah.surah }
                        HStack(spacing: 8) {
                            VStack(alignment: .leading, spacing: 1) {
                                Text(verbatim: info?.nameSimple ?? "")
                                    .font(.subheadline.weight(.semibold))
                                    .lineLimit(1)
                                // Mark the paragraph direction, so an Arabic reciter name reads right.
                                (Text(verbatim: locale.isArabicUI ? "\u{200F}" : "\u{200E}") + Text("Ayah \(ayah.ayah)")
                                 + Text(verbatim: " · " + reciter.name(locale)
                                        + (player.rate == 1 ? "" : " · " + SpeedControl.label(player.rate, locale: locale))))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 0)
                            if let info {
                                SurahCalligraphy(surah: info.number, name: info.nameArabic, size: 34)
                            }
                        }
                        .environment(\.layoutDirection, .leftToRight)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityHint(Text("Recitation options"))

                // Media controls keep their usual left-to-right order.
                HStack(spacing: 4) {
                Button { player.togglePlayPause() } label: {
                    ZStack {
                        if player.isBuffering && player.wantsToPlay {
                            ProgressView()
                        } else {
                            Image(systemName: player.wantsToPlay ? "pause.fill" : "play.fill")
                                .font(.title3)
                                .contentTransition(.symbolEffect(.replace))
                        }
                    }
                    .frame(width: 40, height: 40)
                }
                .accessibilityLabel(Text(player.wantsToPlay ? "Pause" : "Play"))
                control("xmark", label: "Stop") { withAnimation { player.stop() } }
                    .foregroundStyle(.secondary)
                }
                .environment(\.layoutDirection, .leftToRight)
            }
            }
            .foregroundStyle(.primary)
            .padding(.leading, 14)
            .padding(.trailing, 6)
            .padding(.vertical, 6)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: player.error != nil || player.isSlow ? 22 : 32, style: .continuous))
            .shadow(color: .black.opacity(0.12), radius: 10, y: 3)
            .padding(.horizontal, 12)
            .sheet(isPresented: $showsOptions) {
                RecitationOptionsView()
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
            }
            .sheet(item: $downloadsFor) { reciter in
                NavigationStack {
                    ReciterDownloadsView(reciter: reciter)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) { Button("Done") { downloadsFor = nil } }
                        }
                }
            }
        }
    }

    /// Above the controls: no internet / server unreachable / slow connection, with Retry and the offline hint.
    @ViewBuilder private func notice(_ reciter: Reciter) -> some View {
        let message: LocalizedStringKey? = switch player.error {
        case .offline: "No internet connection"
        case .serverUnreachable: "Can't reach the audio server"
        case .other: "Couldn't play this recitation"
        case nil: player.isSlow ? "Slow connection, buffering…" : nil
        }
        if let message {
            VStack(alignment: .leading, spacing: 2) {
                HStack {
                    Text(message)
                        .font(.caption)
                        .foregroundStyle(player.error != nil ? Color.red : Color.secondary)
                    Spacer(minLength: 4)
                    if player.error != nil {
                        Button("Retry") { player.retry() }
                            .font(.caption.weight(.semibold))
                    }
                }
                if player.error == .offline {
                    Button("Download this surah to listen offline") { downloadsFor = reciter }
                        .font(.caption)
                }
            }
            .padding(.top, 4)
            .padding(.trailing, 8)
        }
    }

    private func control(_ systemImage: String, label: LocalizedStringKey, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.body)
                .frame(width: 36, height: 40)
        }
        .accessibilityLabel(Text(label))
    }
}

/// Reciter, speed, repeat and sleep timer.
struct RecitationOptionsView: View {
    @State private var player = RecitationPlayer.shared
    @Environment(\.locale) private var locale
    @Environment(\.dismiss) private var dismiss

    private static let repeats = [1, 2, 3, 5, 10, RepeatOptions.forever]
    private static let sleepMinutes = [5, 10, 15, 30, 45, 60]

    enum RangeChoice: Hashable { case none, page, surah, custom }

    var body: some View {
        NavigationStack {
            Form {
                if let riwayah = player.riwayah {
                    // Only reciters of the mushaf's riwayah, so the audio matches the text.
                    Section {
                        let favorites = Set(Recitation.favoriteIDs(favoriteIDs))
                        ForEach(Recitation.favoritesFirst(Reciters.for(riwayah), id: \.id, favorites: favorites)) { reciter in
                            reciterRow(reciter, isFavorite: favorites.contains(reciter.id))
                        }
                    } header: {
                        Text("Reciter") + Text(verbatim: " · ") + Text(riwayah.localizedName)
                    } footer: {
                        if let reciter = player.reciter, let timings = Reciters.timings(for: reciter), !timings.untimed.isEmpty {
                            Text("This reciter's timings don't match our ayah numbering in \(timings.untimed.count) surahs: they play whole, without highlighting.")
                        }
                    }
                }
                Section {
                    SpeedControl(rate: Binding(get: { player.rate }, set: { player.rate = $0 }))
                } header: {
                    Text("Speed")
                }
                Section {
                    Picker("Repeat each ayah", selection: Binding(get: { player.options.ayahTimes },
                                                                set: { player.options.ayahTimes = $0 })) {
                        ForEach(Self.repeats, id: \.self) { Text(timesLabel($0)).tag($0) }
                    }
                    Picker("Range", selection: rangeChoice) {
                        Text("Off").tag(RangeChoice.none)
                        if currentPageRange != nil { Text("This page").tag(RangeChoice.page) }
                        Text("This surah").tag(RangeChoice.surah)
                        Text("Custom").tag(RangeChoice.custom)
                    }
                    if let range = player.options.range {
                        if rangeChoice.wrappedValue == .custom {
                            Stepper(value: lowerBinding(range), in: 1...range.upperBound.ayah) {
                                Text("From ayah \(range.lowerBound.ayah)")
                            }
                            Stepper(value: upperBinding(range), in: range.lowerBound.ayah...versesCount(range.lowerBound.surah)) {
                                Text("To ayah \(range.upperBound.ayah)")
                            }
                        }
                        Picker("Repeat range", selection: Binding(get: { player.options.rangeTimes },
                                                                  set: { player.options.rangeTimes = $0 })) {
                            ForEach(Self.repeats, id: \.self) { Text(timesLabel($0)).tag($0) }
                        }
                    }
                } header: {
                    Text("Repeat")
                }
                Section("Sleep timer") {
                    Picker("Stop after", selection: Binding(get: { player.sleepDate == nil ? nil : sleepChoice },
                                                           set: { sleepChoice = $0; player.setSleepTimer(minutes: $0) })) {
                        Text("Off").tag(Int?.none)
                        ForEach(Self.sleepMinutes, id: \.self) { Text("\($0) min").tag(Int?.some($0)) }
                    }
                    if let date = player.sleepDate {
                        Text(timerInterval: Date.now...date, countsDown: true)
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                }
            }
            .navigationTitle("Recitation")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
        }
    }

    @State private var sleepChoice: Int?
    @AppStorage(Recitation.favoritesKey) private var favoriteIDs = ""

    /// Tap the name to choose the reciter; the star pins it to the top of the list.
    private func reciterRow(_ reciter: Reciter, isFavorite: Bool) -> some View {
        HStack(spacing: 14) {
            Button { choose(reciter) } label: {
                HStack {
                    Text(verbatim: reciter.name(locale))
                        .foregroundStyle(.primary)
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if reciter.id == player.reciter?.id {
                        Image(systemName: "checkmark").foregroundStyle(Color.accentColor)
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(reciter.id == player.reciter?.id ? .isSelected : [])
            Button { toggleFavorite(reciter) } label: {
                Image(systemName: isFavorite ? "star.fill" : "star")
                    .foregroundStyle(isFavorite ? Color.yellow : Color.secondary.opacity(0.6))
                    .imageScale(.medium)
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
        withAnimation(.snappy) { favoriteIDs = Recitation.toggleFavorite(reciter.id, in: favoriteIDs) }
    }

    private func timesLabel(_ times: Int) -> LocalizedStringKey {
        times == RepeatOptions.forever ? "Forever" : (times == 1 ? "Once" : "\(times) times")
    }

    private func versesCount(_ surah: Int) -> Int {
        player.riwayah.flatMap { Mushaf.store(for: $0) }?.surahs.first { $0.number == surah }?.versesCount ?? 1
    }

    private var rangeChoice: Binding<RangeChoice> {
        Binding {
            guard let range = player.options.range else { return .none }
            if player.options.rangeIsPage, range == currentPageRange { return .page }
            let surah = range.lowerBound.surah
            if surah == range.upperBound.surah, range.lowerBound.ayah == 1, range.upperBound.ayah == versesCount(surah) { return .surah }
            return .custom
        } set: { choice in
            guard let ayah = player.currentAyah else { return }
            player.options.rangeIsPage = choice == .page
            switch choice {
            case .none: player.options.range = nil
            case .page: player.options.range = currentPageRange
            case .surah:
                player.options.range = AyahRef(surah: ayah.surah, ayah: 1)...AyahRef(surah: ayah.surah, ayah: versesCount(ayah.surah))
            case .custom:
                let end = min(ayah.ayah + 4, versesCount(ayah.surah))
                player.options.range = ayah...AyahRef(surah: ayah.surah, ayah: end)
            }
        }
    }

    /// The ayat of the page the playing ayah is on.
    private var currentPageRange: ClosedRange<AyahRef>? {
        guard let ayah = player.currentAyah, let store = player.riwayah.flatMap({ Mushaf.store(for: $0) }),
              let page = store.page(of: ayah) else { return nil }
        return Recitation.pageRange(page, store: store)
    }

    private func lowerBinding(_ range: ClosedRange<AyahRef>) -> Binding<Int> {
        Binding { range.lowerBound.ayah } set: {
            player.options.range = AyahRef(surah: range.lowerBound.surah, ayah: $0)...range.upperBound
        }
    }

    private func upperBinding(_ range: ClosedRange<AyahRef>) -> Binding<Int> {
        Binding { range.upperBound.ayah } set: {
            player.options.range = range.lowerBound...AyahRef(surah: range.upperBound.surah, ayah: $0)
        }
    }

    private func choose(_ reciter: Reciter) {
        Recitation.setReciter(reciter)
        guard let ayah = player.currentAyah, let store = Mushaf.store(for: reciter.riwayah) else { return }
        let wasPlaying = player.isPlaying
        player.play(from: ayah, reciter: reciter, store: store)
        if !wasPlaying { player.pause() }
    }
}

/// Recitation speed: a 0.5×–2× slider in 0.01 steps with −/+ nudges (holding repeats, and
/// speeds up after about a second), a haptic at 1.00× and every 0.10, and a reset. Applied live.
struct SpeedControl: View {
    @Binding var rate: Float
    @Environment(\.locale) private var locale
    /// Consecutive repeats of a held −/+ button, to speed up after about a second.
    @State private var repeats = 0
    @State private var lastNudge = Date.distantPast

    static let range: ClosedRange<Float> = 0.5...2.0
    static let step: Float = 0.01

    /// "1.07×" in the locale's digits, always two decimals.
    static func label(_ rate: Float, locale: Locale) -> String {
        rate.formatted(.number.precision(.fractionLength(2)).locale(locale)) + "×"
    }

    /// Rounded to the step and clamped.
    static func snap(_ value: Float) -> Float {
        min(max((value * 100).rounded() / 100, range.lowerBound), range.upperBound)
    }

    /// Step for the `repeats`-th repeat of a held button: 0.01, then 0.05 after about 1 s.
    static func nudgeStep(repeats: Int) -> Float { repeats > 10 ? 0.05 : step }

    /// Haptic ticks only at whole tenths, so a drag doesn't buzz on every 0.01.
    static func tick(_ rate: Float) -> Int { Int((rate * 10).rounded(.down)) }

    private func nudge(_ systemImage: String, label: LocalizedStringKey, sign: Float, disabled: Bool) -> some View {
        Button {
            repeats = Date.now.timeIntervalSince(lastNudge) < 0.25 ? repeats + 1 : 0
            lastNudge = .now
            rate = Self.snap(rate + sign * Self.nudgeStep(repeats: repeats))
        } label: {
            Image(systemName: systemImage)
                .font(.body.weight(.semibold))
                .frame(width: 36, height: 36)
                .background(.quaternary, in: Circle())
        }
        .buttonStyle(.borderless)
        .buttonRepeatBehavior(.enabled)
        .disabled(disabled)
        .accessibilityLabel(Text(label))
    }

    var body: some View {
        VStack(spacing: 10) {
            HStack {
                Text(verbatim: Self.label(rate, locale: locale))
                    .font(.title3.weight(.semibold).monospacedDigit())
                    .contentTransition(.numericText(value: Double(rate)))
                    .animation(.snappy, value: rate)
                Spacer()
                if rate != 1 {
                    Button("Reset to 1×") { rate = 1 }
                        .font(.footnote)
                        .buttonStyle(.borderless)
                }
            }
            // Slower on the leading side, faster on the trailing side (mirrored in Arabic,
            // like the slider itself). Holding a button repeats.
            HStack(spacing: 12) {
                nudge("minus", label: "Slower", sign: -1, disabled: rate <= Self.range.lowerBound)
                Slider(value: Binding(get: { Double(rate) }, set: { rate = Self.snap(Float($0)) }),
                       in: Double(Self.range.lowerBound)...Double(Self.range.upperBound))
                nudge("plus", label: "Faster", sign: 1, disabled: rate >= Self.range.upperBound)
            }
        }
        .sensoryFeedback(.impact(weight: .light), trigger: rate == 1) { _, isOne in isOne }
        .sensoryFeedback(.selection, trigger: Self.tick(rate))
    }
}
