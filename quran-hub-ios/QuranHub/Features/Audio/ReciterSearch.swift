import Foundation

/// Finds reciters by their Arabic or English name, whatever the UI language. Arabic ignores
/// harakat, hamza seats, tatweel, ة/ه and ى/ي (and alefs); English ignores case, accents, spaces,
/// hyphens and vowels, so "Mohamed", "Muhammad" and "Mohammad" all match. Same rules as
/// Android ReciterSearch.kt.
enum ReciterSearch {
    /// What a reciter is searched by: both names folded three ways.
    struct Key { let latin: String; let skeleton: String; let arabic: String }

    static func key(_ reciter: Reciter) -> Key { key(reciter.nameEn, reciter.nameAr) }

    static func key(_ names: String...) -> Key {
        let all = names.joined(separator: " ")
        let latin = latin(all)
        return Key(latin: latin, skeleton: skeleton(latin), arabic: arabic(all))
    }

    /// Lower-case a–z and digits only, accents removed: "Al-Ḥuṣarī" -> "alhusari".
    static func latin(_ text: String) -> String {
        String(text.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en"))
            .unicodeScalars.filter { ("a"..."z").contains($0) || ("0"..."9").contains($0) }.map(Character.init))
    }

    /// Consonants only, doubled letters once: "muhammad" -> "mhmd". "ou" and "oo" (a long u, as in
    /// Mahmoud) counts as a w, so Mahmoud and Muhammad stay apart.
    static func skeleton(_ latin: String) -> String {
        var out = ""
        for c in latin.replacingOccurrences(of: "ou", with: "w").replacingOccurrences(of: "oo", with: "w") where !"aeiouy".contains(c) && out.last != c { out.append(c) }
        return out
    }

    /// Arabic letters only, normalised, without alefs or spaces: "عبد الرحمن السديس" -> "عبدلرحمنلسديس".
    static func arabic(_ text: String) -> String {
        ArabicNormalizer.searchKey(text).replacingOccurrences(of: " ", with: "")
    }

    /// Each word of `query` is in the name, or the whole query is (typed without its spaces).
    static func matches(_ key: Key, query: String) -> Bool {
        let words = query.split(whereSeparator: { " \t-'’\u{200F}\u{200E}".contains($0) }).map(String.init)
        if words.isEmpty { return true }
        return words.allSatisfy { part(key, $0) } || part(key, query)
    }

    private static func part(_ key: Key, _ text: String) -> Bool {
        let arabic = arabic(text), latin = latin(text)
        if arabic.isEmpty && latin.isEmpty { return true }
        if !arabic.isEmpty && key.arabic.contains(arabic) { return true }
        if latin.isEmpty { return false }
        if key.latin.contains(latin) { return true }
        // Spelling variants; too loose for very short words ("ali" would match every "l").
        let skeleton = skeleton(latin)
        return skeleton.count >= 3 && key.skeleton.contains(skeleton)
    }

    static func filter(_ reciters: [Reciter], query: String) -> [Reciter] {
        query.trimmingCharacters(in: .whitespaces).isEmpty ? reciters : reciters.filter { matches(key($0), query: query) }
    }
}

/// A reciter's name split for display: "Mahmoud Khalil Al-Husary" and "Mujawwad".
struct ReciterTitle: Equatable {
    let name: String
    let style: String?

    /// "Name (Style)" in English and "الاسم - النمط" in Arabic; the riwayah alone (Warsh) is not a style.
    init(_ full: String) {
        let text = full.trimmingCharacters(in: .whitespaces)
        var name = text, style: String?
        if let open = text.lastIndex(of: "("), text.hasSuffix(")") {
            name = String(text[..<open]); style = String(text[text.index(after: open)..<text.index(before: text.endIndex)])
        } else if let dash = text.range(of: " - ") {
            name = String(text[..<dash.lowerBound]); style = String(text[dash.upperBound...])
        }
        self.name = name.trimmingCharacters(in: .whitespaces)
        let s = style?.trimmingCharacters(in: .whitespaces)
        self.style = (s == nil || s!.caseInsensitiveCompare("Warsh") == .orderedSame || s == "ورش") ? nil : s
    }

    init(name: String, style: String?) { self.name = name; self.style = style }
}

extension Reciter {
    func title(_ locale: Locale) -> ReciterTitle { ReciterTitle(name(locale)) }

    /// The name in the other language (Arabic in an English UI, English in an Arabic one), without the style.
    func otherName(_ locale: Locale) -> String {
        ReciterTitle(locale.isArabicUI ? nameEn : nameAr).name
    }
}
