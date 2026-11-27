import Foundation

/// A download size in one unit everywhere: MB (one decimal under 10 MB), GB from 1000 MB.
/// ByteCountFormatter's .file style mixed "895 KB" with "1.2 MB" in the same list.
enum FileSize {
    static func string(_ bytes: Int64) -> String {
        let formatter = ByteCountFormatter()
        formatter.countStyle = .decimal
        formatter.allowedUnits = bytes >= 1_000_000_000 ? [.useGB] : [.useMB]
        formatter.isAdaptive = true
        return formatter.string(fromByteCount: max(bytes, 100_000))
    }
}
