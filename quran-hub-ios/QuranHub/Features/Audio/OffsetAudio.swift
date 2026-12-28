import AVFoundation

/// Plays a file from a byte as if it began there. Used for VBR surah files, which AVPlayer can only
/// seek in roughly: an MP3 played from a frame keeps exact time. AVPlayer asks this loader for
/// bytes of the shortened file and gets them from disk or with HTTP ranges.
/// Same role as Android OffsetDataSource.
final class OffsetAudio: NSObject, AVAssetResourceLoaderDelegate {
    private static let scheme = "quranhub-audio"
    private static var ownerKey: UInt8 = 0
    /// About 17 s of audio.
    private static let chunk: Int64 = 256 * 1024
    /// AVPlayer asks for everything to the file's end and takes it as fast as it comes. After the
    /// first chunks, stream one chunk every few seconds (3x speed) so mobile data isn't spent on
    /// audio nobody hears.
    private static let burst = 3
    private static let pace = Duration.seconds(5)

    private let source: URL
    private let offset: Int64
    private let queue = DispatchQueue(label: "quranhub.offset-audio")
    private var tasks: [ObjectIdentifier: Task<Void, Never>] = [:]

    private init(source: URL, offset: Int64) {
        self.source = source
        self.offset = offset
    }

    static func asset(_ source: URL, offset: Int64) -> AVURLAsset {
        guard offset > 0 else { return AVURLAsset(url: source) }
        let loader = OffsetAudio(source: source, offset: offset)
        let asset = AVURLAsset(url: URL(string: "\(scheme)://\(offset)/\(source.lastPathComponent)")!)
        asset.resourceLoader.setDelegate(loader, queue: loader.queue)
        // The resource loader holds its delegate weakly.
        objc_setAssociatedObject(asset, &ownerKey, loader, .OBJC_ASSOCIATION_RETAIN)
        return asset
    }

    deinit { tasks.values.forEach { $0.cancel() } }

    func resourceLoader(_ loader: AVAssetResourceLoader,
                        shouldWaitForLoadingOfRequestedResource request: AVAssetResourceLoadingRequest) -> Bool {
        let source = source, offset = offset, queue = queue
        let id = ObjectIdentifier(request)
        tasks[id] = Task { [weak self] in
            do {
                try await Self.serve(request, source: source, offset: offset, queue: queue)
                queue.async { if !request.isCancelled { request.finishLoading() } }
            } catch {
                queue.async { if !request.isCancelled { request.finishLoading(with: error) } }
            }
            queue.async { self?.tasks[id] = nil }
        }
        return true
    }

    func resourceLoader(_ loader: AVAssetResourceLoader, didCancel request: AVAssetResourceLoadingRequest) {
        tasks.removeValue(forKey: ObjectIdentifier(request))?.cancel()
    }

    private static func serve(_ request: AVAssetResourceLoadingRequest, source: URL, offset: Int64, queue: DispatchQueue) async throws {
        var position = request.dataRequest?.requestedOffset ?? 0
        var end = position + Int64(request.dataRequest?.requestedLength ?? 2)
        let toEnd = request.dataRequest?.requestsAllDataToEndOfResource == true
        var served = 0
        repeat {
            if toEnd, !source.isFileURL, served >= burst { try await Task.sleep(for: pace) }
            try Task.checkCancellation()
            let wanted = toEnd ? chunk : min(chunk, end - position)
            let (data, total) = try await read(source, from: offset + position, count: wanted)
            let length = total - offset
            if toEnd { end = length } else { end = min(end, length) }
            queue.sync {
                guard !request.isCancelled else { return }
                if let info = request.contentInformationRequest, info.contentLength == 0 {
                    info.contentType = AVFileType.mp3.rawValue
                    info.contentLength = length
                    info.isByteRangeAccessSupported = true
                }
                request.dataRequest?.respond(with: data)
            }
            guard !data.isEmpty else { return }
            position += Int64(data.count)
            served += 1
        } while position < end
    }

    /// `count` bytes of `source` (fewer at its end) and its whole size.
    static func read(_ source: URL, from start: Int64, count: Int64) async throws -> (Data, total: Int64) {
        if source.isFileURL {
            let file = try FileHandle(forReadingFrom: source)
            defer { try? file.close() }
            let total = Int64(try file.seekToEnd())
            try file.seek(toOffset: UInt64(start))
            return (try file.read(upToCount: Int(count)) ?? Data(), total)
        }
        var request = URLRequest(url: source, timeoutInterval: 20)
        request.setValue("bytes=\(start)-\(start + count - 1)", forHTTPHeaderField: "Range")
        let (data, response) = try await URLSession.shared.data(for: request)
        // "Content-Range: bytes 0-99/12345"; a server that ignores ranges can't be used.
        guard let http = response as? HTTPURLResponse, http.statusCode == 206,
              let total = http.value(forHTTPHeaderField: "Content-Range")?.split(separator: "/").last.flatMap({ Int64($0) }) else {
            throw URLError(.resourceUnavailable)
        }
        return (data, total)
    }
}
