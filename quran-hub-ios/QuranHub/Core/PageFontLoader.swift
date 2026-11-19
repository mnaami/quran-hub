import CoreText
import Foundation

/// Registers QPC fonts for this process on first use and caches their
/// PostScript names: Hafs per-page fonts (`p{page}.ttf`), the surah-name font and
/// the Warsh QCF4 fonts. Downloaded packs come first, then the app bundle.
enum PageFontLoader {
    private static let lock = NSLock()
    private static var names: [String: String] = [:]
    private static var urls: [String: URL] = [:]
    /// Files looked up and not found, so missing pages don't hit the disk on every redraw.
    private static var missing: Set<String> = []

    /// PostScript name of the font for `page`, registering it if needed.
    /// Nil when neither a downloaded pack nor the bundle has the page's font.
    static func postScriptName(forPage page: Int, bundle: Bundle = .main) -> String? {
        postScriptName(file: "p\(page).ttf", packKind: "fonts", page: page, bundle: bundle)
    }

    /// Surah-name calligraphy (Quran.com `sura_names` v2). The string "%03d" of a
    /// surah number, e.g. "002", renders as that surah's title through a ligature.
    static func surahNamesFont(bundle: Bundle = .main) -> String? {
        postScriptName(file: "sura_names.ttf", packKind: "core", bundle: bundle)
    }

    static func postScriptName(resource: String, bundle: Bundle = .main) -> String? {
        postScriptName(file: "\(resource).ttf", packKind: nil, bundle: bundle)
    }

    /// Forget lookups (after packs are installed or removed). Registered fonts stay registered.
    static func invalidate() {
        lock.lock(); defer { lock.unlock() }
        missing.removeAll()
    }

    /// Unregisters fonts loaded from `directory` (a pack about to be deleted or replaced).
    static func unregister(directory: URL) {
        lock.lock(); defer { lock.unlock() }
        let prefix = directory.standardizedFileURL.path
        for (file, url) in urls where url.standardizedFileURL.path.hasPrefix(prefix) {
            CTFontManagerUnregisterFontsForURL(url as CFURL, .process, nil)
            names[file] = nil
            urls[file] = nil
        }
    }

    static func postScriptName(file: String, packKind: String?, page: Int? = nil, bundle: Bundle = .main) -> String? {
        postScriptName(file: file, packKinds: packKind.map { [$0] } ?? [], page: page, bundle: bundle)
    }

    /// `file` from the first installed pack of one of `packKinds`, else the bundle.
    static func postScriptName(file: String, packKinds: [String], page: Int? = nil, bundle: Bundle = .main) -> String? {
        lock.lock(); defer { lock.unlock() }
        if let name = names[file] { return name }
        if missing.contains(file) { return nil }

        let resource = (file as NSString).deletingPathExtension
        let packURL = packKinds.lazy.compactMap { PackStorage.shared.file(named: file, kind: $0, page: page) }.first
        guard let url = packURL
                ?? bundle.url(forResource: resource, withExtension: "ttf")
                ?? bundle.url(forResource: resource, withExtension: "ttf", subdirectory: "DevPack/fonts")
        else { missing.insert(file); return nil }
        guard let descriptors = CTFontManagerCreateFontDescriptorsFromURL(url as CFURL) as? [CTFontDescriptor],
              let descriptor = descriptors.first,
              let name = CTFontDescriptorCopyAttribute(descriptor, kCTFontNameAttribute) as? String
        else { return nil }

        var error: Unmanaged<CFError>?
        if !CTFontManagerRegisterFontsForURL(url as CFURL, .process, &error) {
            // Already registered (e.g. by an earlier test run in this process) is fine.
            let code = (error?.takeRetainedValue()).map { CFErrorGetCode($0) }
            guard code == CTFontManagerError.alreadyRegistered.rawValue else { return nil }
        }
        names[file] = name
        urls[file] = url
        return name
    }
}
