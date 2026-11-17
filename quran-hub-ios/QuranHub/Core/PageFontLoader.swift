import CoreText
import Foundation

/// Registers bundled QPC fonts for this process on first use and caches their
/// PostScript names: per-page fonts (`p{page}.ttf`) and the surah-name font.
enum PageFontLoader {
    private static let lock = NSLock()
    private static var names: [String: String] = [:]

    /// PostScript name of the font for `page`, registering it if needed.
    /// Nil when the bundle has no font for the page.
    static func postScriptName(forPage page: Int, bundle: Bundle = .main) -> String? {
        postScriptName(resource: "p\(page)", bundle: bundle)
    }

    /// Surah-name calligraphy (Quran.com `sura_names` v2). The string "%03d" of a
    /// surah number, e.g. "002", renders as that surah's title through a ligature.
    static func surahNamesFont(bundle: Bundle = .main) -> String? {
        postScriptName(resource: "sura_names", bundle: bundle)
    }

    static func postScriptName(resource: String, bundle: Bundle = .main) -> String? {
        lock.lock(); defer { lock.unlock() }
        if let name = names[resource] { return name }

        guard let url = bundle.url(forResource: resource, withExtension: "ttf")
                ?? bundle.url(forResource: resource, withExtension: "ttf", subdirectory: "DevPack/fonts"),
              let descriptors = CTFontManagerCreateFontDescriptorsFromURL(url as CFURL) as? [CTFontDescriptor],
              let descriptor = descriptors.first,
              let name = CTFontDescriptorCopyAttribute(descriptor, kCTFontNameAttribute) as? String
        else { return nil }

        var error: Unmanaged<CFError>?
        if !CTFontManagerRegisterFontsForURL(url as CFURL, .process, &error) {
            // Already registered (e.g. by an earlier test run in this process) is fine.
            let code = (error?.takeRetainedValue()).map { CFErrorGetCode($0) }
            guard code == CTFontManagerError.alreadyRegistered.rawValue else { return nil }
        }
        names[resource] = name
        return name
    }
}
