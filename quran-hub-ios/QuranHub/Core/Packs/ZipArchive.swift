import Compression
import Foundation

/// Minimal zip reader for resource packs: stored and deflated entries, read
/// through the central directory. Packs are flat (files at the zip root).
enum ZipArchive {
    enum Error: Swift.Error, Equatable {
        case notAZip
        case unsupported(String)
        case corrupt(String)
    }

    /// Extracts every entry of `zip` into `directory` (created if needed).
    /// Returns the extracted file names.
    @discardableResult
    static func extract(_ zip: URL, to directory: URL) throws -> [String] {
        let data = try Data(contentsOf: zip, options: .alwaysMapped)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        var names: [String] = []
        for entry in try centralDirectory(data) {
            // Never write outside the target directory.
            let name = (entry.name as NSString).lastPathComponent
            guard !name.isEmpty, !name.hasPrefix("."), name == entry.name else {
                throw Error.unsupported("entry name \(entry.name)")
            }
            let contents = try read(entry, from: data)
            try contents.write(to: directory.appendingPathComponent(name), options: .atomic)
            names.append(name)
        }
        return names
    }

    struct Entry {
        let name: String
        let method: UInt16
        let compressedSize: Int
        let size: Int
        let localHeaderOffset: Int
        let crc32: UInt32
    }

    static func centralDirectory(_ data: Data) throws -> [Entry] {
        // End of central directory record: signature 0x06054b50 near the end.
        let minEOCD = 22
        guard data.count >= minEOCD else { throw Error.notAZip }
        var eocd = -1
        var i = data.count - minEOCD
        let lowest = max(0, data.count - minEOCD - 65_535)
        while i >= lowest {
            if data.u32(i) == 0x0605_4b50 { eocd = i; break }
            i -= 1
        }
        guard eocd >= 0 else { throw Error.notAZip }
        let count = Int(data.u16(eocd + 10))
        var offset = Int(data.u32(eocd + 16))
        var entries: [Entry] = []
        for _ in 0..<count {
            guard offset + 46 <= data.count, data.u32(offset) == 0x0201_4b50 else {
                throw Error.corrupt("central directory")
            }
            let method = data.u16(offset + 10)
            let crc = data.u32(offset + 16)
            let compressed = Int(data.u32(offset + 20))
            let size = Int(data.u32(offset + 24))
            let nameLength = Int(data.u16(offset + 28))
            let extraLength = Int(data.u16(offset + 30))
            let commentLength = Int(data.u16(offset + 32))
            let local = Int(data.u32(offset + 42))
            let nameData = data.subdata(in: offset + 46 ..< offset + 46 + nameLength)
            guard let name = String(data: nameData, encoding: .utf8) else { throw Error.corrupt("name") }
            if !name.hasSuffix("/") {
                entries.append(Entry(name: name, method: method, compressedSize: compressed,
                                     size: size, localHeaderOffset: local, crc32: crc))
            }
            offset += 46 + nameLength + extraLength + commentLength
        }
        return entries
    }

    static func read(_ entry: Entry, from data: Data) throws -> Data {
        let h = entry.localHeaderOffset
        guard h + 30 <= data.count, data.u32(h) == 0x0403_4b50 else { throw Error.corrupt("local header") }
        let start = h + 30 + Int(data.u16(h + 26)) + Int(data.u16(h + 28))
        guard start + entry.compressedSize <= data.count else { throw Error.corrupt("truncated \(entry.name)") }
        let compressed = data.subdata(in: start ..< start + entry.compressedSize)
        let output: Data
        switch entry.method {
        case 0:
            output = compressed
        case 8:
            output = try inflate(compressed, size: entry.size)
        default:
            throw Error.unsupported("compression method \(entry.method)")
        }
        guard output.count == entry.size, CRC32.checksum(output) == entry.crc32 else {
            throw Error.corrupt("checksum \(entry.name)")
        }
        return output
    }

    /// Raw DEFLATE (what zip uses) via Apple's Compression framework.
    private static func inflate(_ input: Data, size: Int) throws -> Data {
        if size == 0 { return Data() }
        var output = Data(count: size)
        let written = output.withUnsafeMutableBytes { out in
            input.withUnsafeBytes { inp in
                compression_decode_buffer(out.bindMemory(to: UInt8.self).baseAddress!, size,
                                          inp.bindMemory(to: UInt8.self).baseAddress!, input.count,
                                          nil, COMPRESSION_ZLIB)
            }
        }
        guard written == size else { throw Error.corrupt("inflate") }
        return output
    }
}

enum CRC32 {
    private static let table: [UInt32] = (0..<256).map { n in
        var c = UInt32(n)
        for _ in 0..<8 { c = (c & 1) != 0 ? 0xEDB8_8320 ^ (c >> 1) : c >> 1 }
        return c
    }

    static func checksum(_ data: Data) -> UInt32 {
        var crc: UInt32 = 0xFFFF_FFFF
        data.withUnsafeBytes { buffer in
            for byte in buffer { crc = table[Int((crc ^ UInt32(byte)) & 0xFF)] ^ (crc >> 8) }
        }
        return crc ^ 0xFFFF_FFFF
    }
}

private extension Data {
    func u16(_ i: Int) -> UInt16 { UInt16(self[startIndex + i]) | UInt16(self[startIndex + i + 1]) << 8 }
    func u32(_ i: Int) -> UInt32 { UInt32(u16(i)) | UInt32(u16(i + 2)) << 16 }
}
