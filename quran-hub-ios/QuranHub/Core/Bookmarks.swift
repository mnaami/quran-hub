import Foundation
import SwiftData

/// A bookmarked ayah. Stored with SwiftData.
@Model
final class Bookmark {
    var surah: Int
    var ayah: Int
    var page: Int
    /// `Riwayah.rawValue`; stored as a string so new riwayat don't need a migration.
    var riwayah: String
    var createdAt: Date

    init(ayah: AyahRef, page: Int, riwayah: Riwayah, createdAt: Date = .now) {
        self.surah = ayah.surah
        self.ayah = ayah.ayah
        self.page = page
        self.riwayah = riwayah.rawValue
        self.createdAt = createdAt
    }

    var ayahRef: AyahRef { AyahRef(surah: surah, ayah: ayah) }
}

/// Bookmark operations over a SwiftData context.
@MainActor
struct BookmarkStore {
    let context: ModelContext

    /// All bookmarks for `riwayah`, newest first.
    func all(riwayah: Riwayah) throws -> [Bookmark] {
        let key = riwayah.rawValue
        let descriptor = FetchDescriptor<Bookmark>(
            predicate: #Predicate { $0.riwayah == key },
            sortBy: [SortDescriptor(\.createdAt, order: .reverse)])
        return try context.fetch(descriptor)
    }

    func find(_ ayah: AyahRef, riwayah: Riwayah) throws -> Bookmark? {
        let (surah, number, key) = (ayah.surah, ayah.ayah, riwayah.rawValue)
        var descriptor = FetchDescriptor<Bookmark>(
            predicate: #Predicate { $0.surah == surah && $0.ayah == number && $0.riwayah == key })
        descriptor.fetchLimit = 1
        return try context.fetch(descriptor).first
    }

    func isBookmarked(_ ayah: AyahRef, riwayah: Riwayah) -> Bool {
        (try? find(ayah, riwayah: riwayah)) != nil
    }

    @discardableResult
    func add(_ ayah: AyahRef, page: Int, riwayah: Riwayah, at date: Date = .now) throws -> Bookmark {
        if let existing = try find(ayah, riwayah: riwayah) { return existing }
        let bookmark = Bookmark(ayah: ayah, page: page, riwayah: riwayah, createdAt: date)
        context.insert(bookmark)
        try context.save()
        return bookmark
    }

    func remove(_ ayah: AyahRef, riwayah: Riwayah) throws {
        if let existing = try find(ayah, riwayah: riwayah) {
            context.delete(existing)
            try context.save()
        }
    }

    /// Adds or removes; returns whether the ayah is bookmarked afterwards.
    @discardableResult
    func toggle(_ ayah: AyahRef, page: Int, riwayah: Riwayah) throws -> Bool {
        if try find(ayah, riwayah: riwayah) != nil {
            try remove(ayah, riwayah: riwayah)
            return false
        }
        try add(ayah, page: page, riwayah: riwayah)
        return true
    }
}

/// Text put on the pasteboard / share sheet for an ayah.
enum AyahText {
    /// "<Uthmani words> [surah:ayah]", e.g. "ٱلْحَمْدُ لِلَّهِ رَبِّ ٱلْعَـٰلَمِينَ [1:2]".
    /// The reference follows Settings › Numbers via `locale` ("[٢:٦]" or "[2:6]").
    static func copyText(words: [String], ayah: AyahRef, locale: Locale = Locale(identifier: "en")) -> String {
        let text = words.joined(separator: " ")
        let reference = "[\(Digits.format(ayah.surah, locale: locale)):\(Digits.format(ayah.ayah, locale: locale))]"
        return text.isEmpty ? reference : "\(text) \(reference)"
    }
}
