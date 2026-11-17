import Foundation

/// Arabic normalisation for search. Same rules as
/// quran-hub-data/scripts/arabic_normalize.py (shared test vectors).
enum ArabicNormalizer {
    private static let alefs: Set<Character> = ["آ", "أ", "إ", "ٱ", "ٲ", "ٳ", "ٵ"]
    private static let map: [Character: Character] = ["ى": "ي", "ة": "ه", "ؤ": "و", "ئ": "ي", "ی": "ي", "ک": "ك"]

    private static func dropped(_ v: UInt32) -> Bool {
        (0x0610...0x061A).contains(v) || (0x064B...0x065F).contains(v) || v == 0x0670
            || (0x06D6...0x06ED).contains(v) || (0x08D3...0x08FF).contains(v) || v == 0x0640 || v == 0x0621
    }

    private static func letter(_ v: UInt32) -> Bool {
        (0x0620...0x064A).contains(v) || (0x066E...0x06D3).contains(v) || v == 0x06D5
    }

    static func normalize(_ text: String) -> String {
        var out = ""
        for scalar in text.unicodeScalars {
            let v = scalar.value
            if dropped(v) { continue }
            let ch = Character(scalar)
            if alefs.contains(ch) { out.append("ا") }
            else if let mapped = map[ch] { out.append(mapped) }
            else if letter(v) { out.append(ch) }
            else { out.append(" ") }
        }
        return out.split(separator: " ").joined(separator: " ")
    }

    /// Alef-less word skeletons: what the FTS index stores and queries use.
    static func searchKey(_ text: String) -> String {
        normalize(text).split(separator: " ")
            .map { $0.replacingOccurrences(of: "ا", with: "") }
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }
}

struct SearchHit: Hashable, Identifiable {
    let ayah: AyahRef
    let page: Int
    /// Uthmani text without the ayah number.
    let text: String
    /// Per word of `text`: search key of its everyday spelling, "_" when the same ("+" joins words).
    var alt: String = ""
    var id: AyahRef { ayah }
}

/// Builds FTS4 queries and finds which words of a hit matched.
enum QuranSearch {
    /// Prefixes a word may carry in the text (و ف ب ل ك and pairs), tried as alternatives.
    static let clitics = ["", "و", "ف", "ب", "ل", "ك", "وب", "ول", "وك", "فب", "فل", "فك"]

    /// Search keys of the query words. A standalone "يا" joins the next word, as the
    /// mushaf writes it (يا أيها -> يأيها); alone it would match every word starting with ي.
    static func terms(_ query: String) -> [String] {
        var terms: [String] = []
        var vocative = false
        for word in ArabicNormalizer.searchKey(query).split(separator: " ").map(String.init) {
            if vocative {
                terms.append("ي" + word)
                vocative = false
            } else if word == "ي" {
                vocative = true
            } else {
                terms.append(word)
            }
        }
        if vocative { terms.append("ي") }
        return terms
    }

    /// Every term must match, as a word prefix, with optional clitics. Nil when there is nothing to search.
    static func ftsQuery(_ query: String) -> String? {
        let terms = terms(query)
        guard !terms.isEmpty else { return nil }
        return terms.map { term in
            "(" + clitics.map { "\($0)\(term)*" }.joined(separator: " OR ") + ")"
        }.joined(separator: " ")
    }

    /// Indexes of words in `text` that match one of the query terms (for highlighting).
    /// A word matches in its Uthmani or its everyday spelling (`alt`, see SearchHit).
    static func matchedWords(in text: String, alt: String = "", query: String) -> Set<Int> {
        let terms = terms(query)
        let alts = alt.split(separator: " ", omittingEmptySubsequences: false)
        var result: Set<Int> = []
        for (i, word) in text.split(separator: " ").enumerated() {
            var keys = [ArabicNormalizer.searchKey(String(word))]
            if i < alts.count, alts[i] != "_" { keys += alts[i].split(separator: "+").map(String.init) }
            if keys.contains(where: { key in terms.contains { term in clitics.contains { key.hasPrefix($0 + term) } } }) {
                result.insert(i)
            }
        }
        return result
    }
}

/// "Go to" suggestions parsed from the search text: surah:ayah, page, juz, surah number or name.
enum QuickJump: Hashable, Identifiable {
    case ayah(AyahRef, page: Int)
    case page(Int)
    case juz(Int, page: Int)
    case surah(SurahInfo)

    var id: String {
        switch self {
        case .ayah(let a, _): return "a\(a.surah):\(a.ayah)"
        case .page(let p): return "p\(p)"
        case .juz(let j, _): return "j\(j)"
        case .surah(let s): return "s\(s.number)"
        }
    }

    var targetPage: Int? {
        switch self {
        case .ayah(_, let p), .page(let p), .juz(_, let p): return p
        case .surah(let s): return s.startPage
        }
    }

    static func parse(_ raw: String, store: MushafStore) -> [QuickJump] {
        let text = Digits.westernized(raw).trimmingCharacters(in: .whitespaces).lowercased()
        guard !text.isEmpty else { return [] }
        let numbers = text.split(whereSeparator: { !$0.isNumber }).compactMap { Int($0) }
        let words = text.split(whereSeparator: { $0.isNumber || $0 == " " || $0 == ":" }).map(String.init)
        let pageWords: Set<String> = ["page", "p", "صفحة", "صفحه", "ص", "الصفحة"]
        let juzWords: Set<String> = ["juz", "j", "جزء", "الجزء", "ج"]
        var jumps: [QuickJump] = []

        // 2:255, ٢:٢٥٥, 2/255, "2 255"
        if numbers.count == 2, words.isEmpty || text.contains(":") || text.contains("/"),
           let surah = store.surahs.first(where: { $0.number == numbers[0] }), (1...surah.versesCount).contains(numbers[1]) {
            let ayah = AyahRef(surah: numbers[0], ayah: numbers[1])
            if let page = store.page(of: ayah) { jumps.append(.ayah(ayah, page: page)) }
        }
        if numbers.count == 1, let n = numbers.first {
            let explicitPage = words.contains(where: pageWords.contains)
            let explicitJuz = words.contains(where: juzWords.contains)
            if explicitPage || words.isEmpty, (1...604).contains(n) { jumps.append(.page(n)) }
            if explicitJuz || words.isEmpty, let juz = store.juz.first(where: { $0.number == n }) {
                jumps.append(.juz(n, page: juz.startPage))
            }
            if words.isEmpty, let surah = store.surahs.first(where: { $0.number == n }) { jumps.insert(.surah(surah), at: 0) }
        }
        if numbers.isEmpty {
            jumps += SurahSearch.filter(store.surahs, query: raw).prefix(3).map { .surah($0) }
        }
        return jumps
    }
}
