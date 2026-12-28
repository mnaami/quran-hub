import Foundation

/// One thing the player plays: an ayah, or the basmala recited before a surah's first ayah.
struct RecitationItem: Hashable {
    let ayah: AyahRef
    /// The basmala played before `ayah` (always ayah 1 of a surah other than 1 and 9).
    let isBasmala: Bool

    static func ayah(_ ayah: AyahRef) -> RecitationItem { RecitationItem(ayah: ayah, isBasmala: false) }
}

/// Restart recitation when the reader settles on another page (Settings › Audio).
enum SwipeFollow {
    /// An ayah with words on a page; `starts` when its first word is on that page.
    struct PageAyah: Equatable {
        let ayah: AyahRef
        let starts: Bool
    }

    /// The ayah to restart from after the reader settled on a page showing `onPage`
    /// (in page order), or nil to keep reciting. `autoTurn` is true when the page was
    /// turned by the player following the recitation, never a reason to restart.
    /// Turn the reader to the new playing ayah's page? Yes unless the user dragged the reader
    /// away from the recitation (`userDetached`, cleared once the reader rests on the playing
    /// page again) or is dragging now: a user who swiped elsewhere is never pulled back.
    static func shouldFollow(pageShowsAyah: Bool, userDetached: Bool, userScrolling: Bool) -> Bool {
        !pageShowsAyah && !userDetached && !userScrolling
    }

    static func restartAyah(onPage: [PageAyah], playing: AyahRef?, enabled: Bool, autoTurn: Bool) -> AyahRef? {
        guard enabled, !autoTurn, let playing, !onPage.isEmpty else { return nil }
        if onPage.contains(where: { $0.ayah == playing }) { return nil }
        return (onPage.first { $0.starts } ?? onPage[0]).ayah
    }
}

/// Repeat settings for recitation.
struct RepeatOptions: Hashable, Codable {
    /// Times each ayah is played (`.max` = forever).
    var ayahTimes = 1
    /// The ayat to play; nil = from the start ayah to the end of the mushaf.
    var range: ClosedRange<AyahRef>?
    /// Times the range is played (`.max` = forever). Ignored without a range.
    var rangeTimes = 1
    /// The range was chosen as "this page" (a one-page surah's range is also "this surah").
    var rangeIsPage = false

    static let forever = Int.max
}

/// Where playback is: the item, how many times this ayah has played, and which pass over the range this is.
struct PlaybackPosition: Hashable {
    var item: RecitationItem
    var ayahPlay = 1
    var rangePass = 1
}

/// Decides what plays next: ayah order across surahs, the basmala before each surah,
/// ayah and range repeats. Pure, so it can be tested without audio.
struct PlaybackPlan {
    /// Ayat per surah, index 0 = surah 1 (from the riwayah's own count).
    let versesCount: [Int]
    var options = RepeatOptions()
    /// Play the basmala before ayah 1 of surahs 2–114 except 9.
    var basmala = true
    /// Surahs played as one piece from their ayah 1 (surah files without usable ayah timings).
    var wholeSurahs: Set<Int> = []

    /// First position when starting at `ayah`.
    func start(at ayah: AyahRef, rangePass: Int = 1) -> PlaybackPosition {
        let ayah = wholeSurahs.contains(ayah.surah) ? AyahRef(surah: ayah.surah, ayah: 1) : ayah
        let withBasmala = basmala && ayah.ayah == 1 && ayah.surah != 1 && ayah.surah != 9
        return PlaybackPosition(item: RecitationItem(ayah: ayah, isBasmala: withBasmala), ayahPlay: 1, rangePass: rangePass)
    }

    /// What plays after `position`, or nil at the end.
    func next(after position: PlaybackPosition) -> PlaybackPosition? {
        let ayah = position.item.ayah
        if position.item.isBasmala {
            return PlaybackPosition(item: .ayah(ayah), ayahPlay: 1, rangePass: position.rangePass)
        }
        if position.ayahPlay < options.ayahTimes {
            var repeated = position
            repeated.ayahPlay += 1
            return repeated
        }
        let following = self.following(ayah)
        if let range = options.range, reachedEnd(of: range, at: ayah) || following == nil {
            guard position.rangePass < options.rangeTimes else { return nil }
            return start(at: range.lowerBound, rangePass: position.rangePass + 1)
        }
        return following.map { start(at: $0, rangePass: position.rangePass) }
    }

    /// `ayah` is the range's last ayah, or a whole-played surah holding it (its file just ended).
    private func reachedEnd(of range: ClosedRange<AyahRef>, at ayah: AyahRef) -> Bool {
        ayah >= range.upperBound || (wholeSurahs.contains(ayah.surah) && range.upperBound.surah == ayah.surah)
    }

    /// The ayah before `position` (skipping repeats), staying inside the range.
    func previous(before position: PlaybackPosition) -> PlaybackPosition? {
        let ayah = position.item.ayah
        guard let previous = preceding(ayah) else { return nil }
        if let range = options.range, previous < range.lowerBound { return nil }
        return PlaybackPosition(item: .ayah(previous), ayahPlay: 1, rangePass: position.rangePass)
    }

    func following(_ ayah: AyahRef) -> AyahRef? {
        guard ayah.surah >= 1, ayah.surah <= versesCount.count else { return nil }
        if ayah.ayah < versesCount[ayah.surah - 1], !wholeSurahs.contains(ayah.surah) { return AyahRef(surah: ayah.surah, ayah: ayah.ayah + 1) }
        return ayah.surah < versesCount.count ? AyahRef(surah: ayah.surah + 1, ayah: 1) : nil
    }

    func preceding(_ ayah: AyahRef) -> AyahRef? {
        if ayah.ayah > 1, !wholeSurahs.contains(ayah.surah) { return AyahRef(surah: ayah.surah, ayah: ayah.ayah - 1) }
        guard ayah.surah > 1, ayah.surah - 1 <= versesCount.count else { return nil }
        let surah = ayah.surah - 1
        return AyahRef(surah: surah, ayah: wholeSurahs.contains(surah) ? 1 : versesCount[surah - 1])
    }
}

/// Where each ayah is in a reciter's surah files: [start, end] in ms from the file start
/// (from quran-hub-data/scripts/fetch_timings.py). Surahs in `untimed` (or missing) have no
/// usable timings: they play whole, with no ayah highlighted.
/// `points` (VBR files only, fetch_qua_timings.py): [byte, ms] of an MP3 frame just before each
/// ayah, where the file is opened instead of seeking.
struct SurahTimings: Decodable {
    private let surahs: [String: [[Int]]]
    let untimed: [Int]
    private let points: [String: [[Int]]]?

    init(surahs: [Int: [[Int]]], untimed: [Int] = [], points: [Int: [[Int]]] = [:]) {
        self.points = Dictionary(uniqueKeysWithValues: points.map { (String($0.key), $0.value) })
        self.surahs = Dictionary(uniqueKeysWithValues: surahs.map { (String($0.key), $0.value) })
        self.untimed = untimed
    }

    /// [start, end] ms of each ayah of `surah` (index 0 = ayah 1), or nil if untimed.
    func segments(_ surah: Int) -> [[Int]]? { surahs[String(surah)] }

    /// Where to open a file so that it plays from `ms` (its time at `byte`).
    struct Opening: Equatable {
        let byte: Int64
        let ms: Int
    }

    /// The point of the ayah heard at `ms`; nil when the file can be seeked.
    func opening(_ surah: Int, ms: Int) -> Opening? {
        guard let list = points?[String(surah)], let segments = segments(surah) else { return nil }
        guard ms > 0, let index = segments.lastIndex(where: { $0[0] <= ms }) else { return Opening(byte: 0, ms: 0) }
        return Opening(byte: Int64(list[index][0]), ms: list[index][1])
    }

    func isTimed(_ surah: Int) -> Bool { segments(surah) != nil }

    /// Surahs to play whole.
    var untimedSurahs: Set<Int> { Set((1...114).filter { !isTimed($0) }) }
}

/// Playing ayat out of one file per surah: when to move on, and where to seek. Pure, so it
/// can be tested without audio. The player asks `step` on every time tick and at the file end.
enum SurahFilePlayback {
    enum Step: Equatable {
        /// Keep playing.
        case keep
        /// The next ayah follows on in the file: just move the position (gapless).
        case advance(PlaybackPosition)
        /// Seek in the same file (ayah repeat, range repeat).
        case seek(PlaybackPosition, ms: Int)
        /// Open another surah's file at `ms`.
        case load(PlaybackPosition, ms: Int)
        /// End of the plan.
        case end
    }

    /// Where `position` starts in its file. A surah's first ayah starts at 0 so the basmala
    /// before it is heard; repeats of it start at the ayah itself.
    static func startMs(_ position: PlaybackPosition, timings: SurahTimings) -> Int {
        let ayah = position.item.ayah
        guard let segments = timings.segments(ayah.surah), ayah.ayah >= 1, ayah.ayah <= segments.count else { return 0 }
        if ayah.ayah == 1 && position.ayahPlay == 1 { return 0 }
        return segments[ayah.ayah - 1][0]
    }

    /// Where `position` ends, or nil to play to the end of the file.
    static func endMs(_ position: PlaybackPosition, timings: SurahTimings) -> Int? {
        let ayah = position.item.ayah
        guard let segments = timings.segments(ayah.surah), ayah.ayah >= 1, ayah.ayah <= segments.count else { return nil }
        // The last ayah runs to the end of the file (its timed end can be a little early).
        return ayah.ayah == segments.count ? nil : segments[ayah.ayah - 1][1]
    }

    /// The ayah of `surah` heard at `ms`, or nil when untimed.
    static func ayah(at ms: Int, surah: Int, timings: SurahTimings) -> Int? {
        guard let segments = timings.segments(surah), !segments.isEmpty else { return nil }
        return (segments.lastIndex { $0[0] <= ms } ?? 0) + 1
    }

    static func step(_ position: PlaybackPosition, timeMs: Int, fileEnded: Bool, plan: PlaybackPlan, timings: SurahTimings) -> Step {
        if !fileEnded {
            guard let end = endMs(position, timings: timings), timeMs >= end else { return .keep }
        }
        guard let next = plan.next(after: position) else { return .end }
        let current = position.item.ayah
        let ayah = next.item.ayah
        if ayah.surah == current.surah && !fileEnded {
            if next.ayahPlay == 1 && ayah.ayah == current.ayah + 1 { return .advance(next) }
            return .seek(next, ms: startMs(next, timings: timings))
        }
        return .load(next, ms: startMs(next, timings: timings))
    }
}
