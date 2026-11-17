import CoreText
import Foundation

/// Registers per-page QPC fonts (`p{page}.ttf`) for this process on first use.
enum PageFontLoader {
    private static let lock = NSLock()
    private static var names: [Int: String] = [:]

    /// PostScript name of the font for `page`, registering it if needed.
    /// Nil when the bundle has no font for the page.
    static func postScriptName(forPage page: Int, bundle: Bundle = .main) -> String? {
        lock.lock(); defer { lock.unlock() }
        if let name = names[page] { return name }

        guard let url = bundle.url(forResource: "p\(page)", withExtension: "ttf")
                ?? bundle.url(forResource: "p\(page)", withExtension: "ttf", subdirectory: "DevPack/fonts"),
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
        names[page] = name
        return name
    }
}
