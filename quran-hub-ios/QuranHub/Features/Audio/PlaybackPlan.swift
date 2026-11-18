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

    /// First position when starting at `ayah`.
    func start(at ayah: AyahRef, rangePass: Int = 1) -> PlaybackPosition {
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
        if let range = options.range, ayah >= range.upperBound || following == nil {
            guard position.rangePass < options.rangeTimes else { return nil }
            return start(at: range.lowerBound, rangePass: position.rangePass + 1)
        }
        return following.map { start(at: $0, rangePass: position.rangePass) }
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
        if ayah.ayah < versesCount[ayah.surah - 1] { return AyahRef(surah: ayah.surah, ayah: ayah.ayah + 1) }
        return ayah.surah < versesCount.count ? AyahRef(surah: ayah.surah + 1, ayah: 1) : nil
    }

    func preceding(_ ayah: AyahRef) -> AyahRef? {
        if ayah.ayah > 1 { return AyahRef(surah: ayah.surah, ayah: ayah.ayah - 1) }
        guard ayah.surah > 1, ayah.surah - 1 <= versesCount.count else { return nil }
        return AyahRef(surah: ayah.surah - 1, ayah: versesCount[ayah.surah - 2])
    }
}
