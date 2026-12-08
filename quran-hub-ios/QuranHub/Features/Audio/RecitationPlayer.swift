import AVFoundation
import MediaPlayer
import Observation
import UIKit

/// Ayah-by-ayah recitation. Per-ayah reciters: an AVQueuePlayer holds the current item and
/// the next one, so the next ayah is buffered before the current one ends. Surah-file
/// reciters: one item per surah, ayat are followed with a time observer and `SurahTimings`
/// (see `SurahFilePlayback`); repeats and jumps seek. Lock screen and
/// Control Center controls go through MPNowPlayingInfoCenter / MPRemoteCommandCenter.
@MainActor
@Observable
final class RecitationPlayer {
    static let shared = RecitationPlayer()

    private(set) var reciter: Reciter?
    private(set) var riwayah: Riwayah?
    /// What is playing (or paused); nil when stopped.
    private(set) var position: PlaybackPosition? {
        didSet {
            // The player left a file: if all of it was fetched, keep it with the downloads.
            if let reciter, let file = KeepPlayed.leftFile(old: oldValue.map { reciter.fileName($0.item) },
                                                           new: position.map { reciter.fileName($0.item) }) {
                AudioStreamCache.keepAndNotify(reciter, file: file)
            }
            #if DEBUG
            if let ayah = position?.item.ayah, ayah != oldValue?.item.ayah || position?.ayahPlay != oldValue?.ayahPlay {
                print("[recitation] \(ayah.surah):\(ayah.ayah) play \(position?.ayahPlay ?? 0) at \(currentMs) ms")
            }
            #endif
        }
    }
    private(set) var isPlaying = false
    /// The player is waiting for audio (streaming).
    private(set) var isBuffering = false
    /// Why playback stopped, until it plays again.
    private(set) var error: PlaybackError?
    /// Buffering for more than `slowAfter` seconds.
    private(set) var isSlow = false
    /// The reader wants sound: stays true while buffering or waiting for the network, false after a pause.
    private(set) var wantsToPlay = false
    var rate: Float = UserDefaults.standard.object(forKey: "audio.rate") as? Float ?? 1 {
        didSet {
            UserDefaults.standard.set(rate, forKey: "audio.rate")
            player.defaultRate = rate
            if isPlaying { player.rate = rate }
            updateNowPlaying()
        }
    }
    var options = RepeatOptions() {
        didSet {
            plan?.options = options
            prefetchedAfter = nil
            refillQueue()
            prefetchRange()
        }
    }
    /// When the sleep timer stops playback.
    private(set) var sleepDate: Date?

    /// The ayah being recited (also during its basmala).
    var currentAyah: AyahRef? { position?.item.ayah }
    /// The ayah to highlight and follow: nil while a surah without ayah timings plays.
    var highlightAyah: AyahRef? {
        guard let ayah = currentAyah else { return nil }
        if let timings, !timings.isTimed(ayah.surah) { return nil }
        return ayah
    }
    var isActive: Bool { position != nil }

    private let player = AVQueuePlayer()
    private var plan: PlaybackPlan?
    /// Queued player items and the positions they play.
    private var queued: [(item: AVPlayerItem, position: PlaybackPosition)] = []
    private var surahName: (Int) -> String? = { _ in nil }
    private var observers: [NSObjectProtocol] = []
    private var statusObservation: NSKeyValueObservation?
    private var sleepTask: Task<Void, Never>?
    /// Surah-file reciters: their timings, the surah whose file is loaded, and whether a seek is pending
    /// (time ticks during a seek still report the old time).
    private var timings: SurahTimings?
    private var loadedSurah: Int?
    private var seeking = false
    private var timeObserver: Any?
    private var itemStatusObservation: NSKeyValueObservation?
    /// Every player item's status, so a failed load is noticed (the end-of-item notice isn't sent for it).
    private var failureObservations: [ObjectIdentifier: NSKeyValueObservation] = [:]
    private var slowTask: Task<Void, Never>?
    private var retryTask: Task<Void, Never>?
    /// Automatic retries since audio last played (the network is up but the server isn't answering).
    private var retries = 0
    /// Surah files: where playback last was, to continue after a failure.
    private var lastMs: Int?
    /// Surah files: the item of the loaded surah (a failed item can leave the player's queue).
    private var surahItem: AVPlayerItem?
    /// Surah whose successor was already asked for.
    private var prefetchedAfter: Int?
    /// Surah files: the surah listened to and for how long, and whether its download was asked for.
    private var listenedSurah: Int?
    private var listenedMs = 0
    private var surahDownloadAsked = false
    private static let slowAfter = 8
    private static let retryDelay = 4
    private static let maxAutoRetries = 3

    private init() {
        player.automaticallyWaitsToMinimizeStalling = true
        player.defaultRate = rate
        statusObservation = player.observe(\.timeControlStatus) { [weak self] player, _ in
            let status = player.timeControlStatus
            Task { @MainActor in self?.timeControlChanged(status) }
        }
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: AVPlayerItem.didPlayToEndTimeNotification, object: nil, queue: .main) { [weak self] note in
            let item = note.object as? AVPlayerItem
            MainActor.assumeIsolated { self?.itemFinished(item) }
        })
        observers.append(center.addObserver(forName: AVPlayerItem.failedToPlayToEndTimeNotification, object: nil, queue: .main) { [weak self] note in
            let error = note.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error
            let item = note.object as? AVPlayerItem
            MainActor.assumeIsolated { self?.itemFailed(item, error: error) }
        })
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            let info = note.userInfo
            MainActor.assumeIsolated { self?.handleInterruption(info) }
        })
        observers.append(center.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            let reason = (note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt).flatMap(AVAudioSession.RouteChangeReason.init)
            // Headphones unplugged: pause, as Music does.
            if reason == .oldDeviceUnavailable { MainActor.assumeIsolated { self?.pause() } }
        })
        setUpRemoteCommands()
        NetworkMonitor.shared.onReconnect { [weak self] in self?.backOnline() }
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 25), queue: .main) { [weak self] time in
            MainActor.assumeIsolated { self?.timeTick(time) }
        }
    }

    // MARK: Control

    /// Start reciting at `ayah` with `reciter`. `store` gives the riwayah's ayah counts and surah names.
    func play(from ayah: AyahRef, reciter: Reciter, store: MushafStore) {
        // Another reciter: the file playing until now belongs to the old one.
        if let old = self.reciter, old.id != reciter.id, let position {
            AudioStreamCache.keepAndNotify(old, file: old.fileName(position.item))
        }
        self.reciter = reciter
        riwayah = reciter.riwayah
        surahName = { [weak store] in store?.surahName($0) }
        var plan = PlaybackPlan(versesCount: store.surahs.sorted { $0.number < $1.number }.map(\.versesCount))
        plan.options = options
        plan.basmala = reciter.basmalaFile != nil && reciter.mode == .ayah
        timings = Reciters.timings(for: reciter)
        if reciter.mode == .surah { plan.wholeSurahs = timings?.untimedSurahs ?? Set(1...114) }
        loadedSurah = nil
        self.plan = plan
        error = nil
        retries = 0
        prefetchedAfter = nil
        listenedSurah = nil
        lastMs = nil
        activateSession()
        load(plan.start(at: ayah))
        resume()
        prefetchRange()
    }

    func resume() {
        guard position != nil else { return }
        // After a failure the item is dead: load it again at the same place.
        if error != nil { return retry() }
        activateSession()
        player.playImmediately(atRate: rate)
        isPlaying = true
        wantsToPlay = true
        updateNowPlaying()
    }

    /// After an error: load the same ayah (surah files: the same time) again and play.
    func retry() {
        retryTask?.cancel()
        guard let position else { return }
        error = nil
        if let timings, let reciter {
            loadedSurah = nil
            loadSurahFile(position, ms: lastMs ?? SurahFilePlayback.startMs(position, timings: timings), reciter: reciter)
        } else {
            load(position)
        }
        resume()
    }

    func pause() {
        retryTask?.cancel()
        player.pause()
        isPlaying = false
        wantsToPlay = false
        watchSlow()
        updateNowPlaying()
    }

    func togglePlayPause() { wantsToPlay ? pause() : resume() }

    func stop() {
        retryTask?.cancel()
        player.pause()
        player.removeAllItems()
        failureObservations = [:]
        surahItem = nil
        AudioStreamCache.shared.cancelAll()
        queued = []
        loadedSurah = nil
        position = nil
        isPlaying = false
        wantsToPlay = false
        error = nil
        lastMs = nil
        isBuffering = false
        watchSlow()
        cancelSleepTimer()
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    func next() {
        guard let plan, let position, let next = plan.next(after: skippingRepeats(position)) else { return }
        load(next)
        if wantsToPlay { player.playImmediately(atRate: rate) }
    }

    func previous() {
        guard let plan, let position else { return }
        // Restart the ayah if it has been playing a while, like a music player.
        let start = timings.map { SurahFilePlayback.startMs(position, timings: $0) } ?? 0
        if currentMs - start > 3000 {
            seek(ms: start)
            return
        }
        guard let previous = plan.previous(before: position) else { return seek(ms: start) }
        load(previous)
        if wantsToPlay { player.playImmediately(atRate: rate) }
    }

    /// Jump to `ayah` keeping the reciter, speed and repeats; a range that doesn't
    /// contain it is cleared. Paused playback stays paused.
    func jump(to ayah: AyahRef) {
        guard plan != nil else { return }
        if let range = options.range, !range.contains(ayah) { options.range = nil }
        guard let plan else { return }
        let wasPlaying = wantsToPlay
        load(plan.start(at: ayah))
        if wasPlaying { resume() }
    }

    // MARK: Network

    private func timeControlChanged(_ status: AVPlayer.TimeControlStatus) {
        isBuffering = status == .waitingToPlayAtSpecifiedRate && error == nil
        if status == .playing {
            error = nil
            retries = 0
        }
        watchSlow()
    }

    /// Says "slow connection" once audio has been loading for a while.
    private func watchSlow() {
        guard isBuffering, wantsToPlay else {
            slowTask?.cancel()
            slowTask = nil
            isSlow = false
            return
        }
        guard slowTask == nil else { return }
        slowTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(Self.slowAfter))
            guard !Task.isCancelled else { return }
            self?.isSlow = true
        }
    }

    private func watchFailure(of item: AVPlayerItem) {
        let live = Set(player.items().map(ObjectIdentifier.init))
        failureObservations = failureObservations.filter { live.contains($0.key) }
        failureObservations[ObjectIdentifier(item)] = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            guard item.status == .failed else { return }
            let error = item.error
            Task { @MainActor in self?.itemFailed(item, error: error) }
        }
    }

    private func itemFailed(_ item: AVPlayerItem?, error failure: Error?) {
        guard let item else { return }
        // A failed item can already be out of the player's queue, so go by our own records.
        let isCurrent = item === player.currentItem || item === queued.first?.item || item === surahItem
        guard isCurrent else {
            // The queued next ayah failed early: drop it, `itemFinished` loads it again at its turn.
            if queued.contains(where: { $0.item === item }) {
                player.remove(item)
                queued.removeAll { $0.item === item }
            }
            return
        }
        let kind = PlaybackErrors.kind(failure, isOnline: NetworkMonitor.shared.isOnline)
        error = kind
        player.pause()
        isPlaying = false
        isBuffering = false
        watchSlow()
        updateNowPlaying()
        // Online but the server didn't answer: try again a few times. Offline: `backOnline`.
        guard kind == .serverUnreachable, retries < Self.maxAutoRetries else { return }
        retries += 1
        let wait = Self.retryDelay * retries
        retryTask?.cancel()
        retryTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(wait))
            guard !Task.isCancelled, let self, self.wantsToPlay, self.error != nil else { return }
            self.retry()
        }
    }

    private func backOnline() {
        guard position != nil, wantsToPlay, error?.isNetwork == true else { return }
        retries = 0
        retry()
    }

    // MARK: Fetching ahead (into AudioStreamCache)

    /// A repeat range is fetched whole, so its repeats never need the network.
    private var repeatRangeCovered: Bool {
        plan?.options.range != nil && !(DownloadSettings.wifiOnly && NetworkMonitor.shared.isExpensive)
    }

    private func prefetchRange() {
        guard let plan, let reciter, let range = plan.options.range, repeatRangeCovered else { return }
        // Surah files are large: only the first few of a long range.
        let limit = reciter.mode == .surah ? 3 : Prefetch.rangeFileLimit
        AudioStreamCache.shared.request(reciter, files: Prefetch.rangeFiles(plan: plan, range: range, limit: limit) { reciter.fileName($0) })
    }

    /// Per-ayah reciters: this ayah and the next few.
    private func prefetchAhead(_ current: PlaybackPosition) {
        guard let plan, let reciter, !repeatRangeCovered else { return }
        let ahead = Prefetch.aheadFiles(plan: plan, from: current) { reciter.fileName($0) }
        AudioStreamCache.shared.request(reciter, files: (keepsCurrentFile ? [reciter.fileName(current.item)] : []) + ahead)
    }

    /// Surah files: keep this file when it will be heard again or data is free, and start on the
    /// next surah near the end of this one, if the plan goes there.
    private func prefetchSurahFiles(_ current: PlaybackPosition, fraction: Double) {
        guard let plan, let reciter, !repeatRangeCovered else { return }
        let surah = current.item.ayah.surah
        guard prefetchedAfter != surah, let next = Prefetch.nextSurah(plan: plan, position: current, fraction: fraction) else { return }
        prefetchedAfter = surah
        var files = [reciter.fileName(.ayah(AyahRef(surah: next, ayah: 1)))]
        if keepsCurrentFile { files.insert(reciter.fileName(current.item), at: 0) }
        AudioStreamCache.shared.request(reciter, files: files)
    }

    /// Fetching the file being streamed costs its size twice: on a costly network only for repeats.
    private var keepsCurrentFile: Bool {
        !NetworkMonitor.shared.isExpensive || options.ayahTimes > 1 || options.range != nil
    }

    // MARK: Sleep timer

    func setSleepTimer(minutes: Int?) {
        cancelSleepTimer()
        guard let minutes else { return }
        let date = Date.now.addingTimeInterval(TimeInterval(minutes * 60))
        sleepDate = date
        sleepTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(minutes * 60))
            guard !Task.isCancelled else { return }
            self?.pause()
            self?.sleepDate = nil
        }
    }

    private func cancelSleepTimer() {
        sleepTask?.cancel()
        sleepTask = nil
        sleepDate = nil
    }

    // MARK: Queue

    /// A position with its repeats used up, so "next" moves to the next ayah.
    private func skippingRepeats(_ position: PlaybackPosition) -> PlaybackPosition {
        var position = position
        if !position.item.isBasmala { position.ayahPlay = max(position.ayahPlay, options.ayahTimes) }
        return position
    }

    private func load(_ position: PlaybackPosition) {
        error = nil
        if let timings, let reciter {
            loadSurahFile(position, ms: SurahFilePlayback.startMs(position, timings: timings), reciter: reciter)
            return
        }
        player.removeAllItems()
        queued = []
        self.position = position
        enqueue(position)
        refillQueue()
        updateNowPlaying()
    }

    /// Keep exactly one item queued after the current one (pre-buffered). Not for surah files.
    private func refillQueue() {
        guard timings == nil, let plan, let current = queued.first, let reciter else { return }
        while queued.count > 1 { player.remove(queued.removeLast().item) }
        var next = plan.next(after: current.position)
        // Two of our ayat in one file (see Reciter.fileMap): play the file once.
        while let n = next, n.ayahPlay == 1, !n.item.isBasmala, !current.position.item.isBasmala,
              reciter.fileName(n.item) == reciter.fileName(current.position.item) {
            next = plan.next(after: n)
        }
        if let next { enqueue(next) }
        prefetchAhead(current.position)
    }

    /// What follows `position` in the queue's terms (two of our ayat in one file play once).
    private func nextQueued(after position: PlaybackPosition) -> PlaybackPosition? {
        guard let plan, let reciter else { return nil }
        var next = plan.next(after: position)
        while let n = next, n.ayahPlay == 1, !n.item.isBasmala, !position.item.isBasmala,
              reciter.fileName(n.item) == reciter.fileName(position.item) {
            next = plan.next(after: n)
        }
        return next
    }

    private func enqueue(_ position: PlaybackPosition) {
        guard let reciter else { return }
        let item = AVPlayerItem(url: AudioFiles.url(reciter, item: position.item))
        item.audioTimePitchAlgorithm = .timeDomain // speech: keep pitch at other speeds
        item.preferredForwardBufferDuration = 10
        player.insert(item, after: nil)
        watchFailure(of: item)
        queued.append((item, position))
    }

    private func itemFinished(_ item: AVPlayerItem?) {
        if timings != nil {
            if let item, item === player.currentItem { surahStep(fileEnded: true) }
            return
        }
        guard let item, let index = queued.firstIndex(where: { $0.item === item }) else { return }
        let finished = queued[index].position
        queued.removeFirst(index + 1)
        if let next = queued.first {
            position = next.position
            refillQueue()
            updateNowPlaying()
        } else if let next = nextQueued(after: finished) {
            // The queued item had failed and was dropped: load it now.
            load(next)
            if wantsToPlay { player.playImmediately(atRate: rate) }
        } else {
            // End of the plan.
            stop()
        }
    }

    // MARK: Surah files

    /// Play `position` from `ms` in its surah's file, opening the file if another one is loaded.
    private func loadSurahFile(_ position: PlaybackPosition, ms: Int, reciter: Reciter) {
        self.position = position
        error = nil
        let surah = position.item.ayah.surah
        if loadedSurah != surah || player.currentItem == nil || player.currentItem?.status == .failed {
            player.removeAllItems()
            queued = []
            let item = AVPlayerItem(url: AudioFiles.url(reciter, item: position.item))
            item.audioTimePitchAlgorithm = .timeDomain
            item.preferredForwardBufferDuration = 30
            player.insert(item, after: nil)
            watchFailure(of: item)
            surahItem = item
            loadedSurah = surah
            lastMs = ms
            // Repeats replay this file: keep a copy from the first pass.
            if keepsCurrentFile, !repeatRangeCovered, !item.isLocalFile { AudioStreamCache.shared.request(reciter, files: [reciter.fileName(position.item)]) }
            if ms > 0 {
                // A new item can't seek until it is ready to play.
                seeking = true
                itemStatusObservation = item.observe(\.status, options: [.initial, .new]) { [weak self] item, _ in
                    guard item.status != .unknown else { return }
                    Task { @MainActor in
                        guard let self, item === self.player.currentItem else { return }
                        self.itemStatusObservation = nil
                        if item.status == .readyToPlay { self.seek(ms: ms) } else { self.seeking = false }
                    }
                }
            } else {
                itemStatusObservation = nil
                seeking = false
            }
        } else {
            seek(ms: ms)
        }
        updateNowPlaying()
    }

    /// Playback time of the current item in ms (0 without one).
    private var currentMs: Int {
        let seconds = player.currentTime().seconds
        return seconds.isFinite ? Int(seconds * 1000) : 0
    }

    private func seek(ms: Int) {
        seeking = true
        player.seek(to: CMTime(value: CMTimeValue(ms), timescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
            MainActor.assumeIsolated { self?.seeking = false }
        }
    }

    private func timeTick(_ time: CMTime) {
        guard timings != nil, position != nil, !seeking, time.isNumeric else { return }
        if player.timeControlStatus == .playing, time.seconds.isFinite { lastMs = Int(time.seconds * 1000) }
        surahStep(fileEnded: false)
        if let position, let duration = player.currentItem?.duration.seconds, duration.isFinite, duration > 0 {
            prefetchSurahFiles(position, fraction: time.seconds / duration)
        }
        if let position, player.timeControlStatus == .playing { keepListenedSurah(position, tickMs: 40) }
    }

    /// Surah files with "Keep played audio": the player streams only a little ahead, so the file
    /// would be whole only near the surah's end. Once it has been listened to a little, it is
    /// downloaded whole (a Downloads job: follows the Wi-Fi-only setting, needs free space).
    private func keepListenedSurah(_ current: PlaybackPosition, tickMs: Int) {
        guard let reciter, let plan else { return }
        let surah = current.item.ayah.surah
        if listenedSurah != surah {
            listenedSurah = surah
            listenedMs = 0
            surahDownloadAsked = false
        }
        listenedMs += tickMs
        guard KeepPlayed.shouldDownloadSurah(enabled: DownloadSettings.keepPlayed, surahFiles: reciter.mode == .surah,
                                             listenedMs: listenedMs, alreadyAsked: surahDownloadAsked) else { return }
        surahDownloadAsked = true
        guard surah >= 1, surah <= plan.versesCount.count else { return }
        let count = plan.versesCount[surah - 1]
        let downloads = AudioDownloads.shared
        guard !downloads.isDownloaded(reciter, surah: surah, count: count),
              StorageCheck.hasRoom(needed: 0, free: StorageCheck.freeBytes) else { return }
        downloads.download(reciter, surahs: [(surah: surah, count: count)], label: surah)
    }

    /// A repeat inside a streamed file: move to the kept copy once it is there, instead of fetching again.
    private func movedToCachedCopy(_ position: PlaybackPosition, ms: Int, reciter: Reciter) -> Bool {
        guard player.currentItem?.isLocalFile == false,
              AudioStreamCache.cachedURL(reciterID: reciter.id, file: reciter.fileName(position.item)) != nil else { return false }
        loadedSurah = nil
        loadSurahFile(position, ms: ms, reciter: reciter)
        if wantsToPlay { player.playImmediately(atRate: rate) }
        return true
    }

    /// Move the position on as the file plays (several ayat at once after a stall).
    private func surahStep(fileEnded: Bool) {
        guard let timings, let plan, let reciter else { return }
        var fileEnded = fileEnded
        for _ in 0..<300 {
            guard let position else { return }
            let ms = currentMs
            switch SurahFilePlayback.step(position, timeMs: ms, fileEnded: fileEnded, plan: plan, timings: timings) {
            case .keep:
                return
            case .advance(let next):
                self.position = next
                updateNowPlaying()
            case .seek(let next, let ms):
                self.position = next
                if !movedToCachedCopy(next, ms: ms, reciter: reciter) { seek(ms: ms) }
                updateNowPlaying()
                return
            case .load(let next, let ms):
                if fileEnded { loadedSurah = nil }
                loadSurahFile(next, ms: ms, reciter: reciter)
                if wantsToPlay { player.playImmediately(atRate: rate) }
                return
            case .end:
                stop()
                return
            }
            fileEnded = false
        }
    }

    // MARK: System integration

    private func activateSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio, policy: .longFormAudio)
        try? session.setActive(true)
    }

    private func handleInterruption(_ info: [AnyHashable: Any]?) {
        guard let raw = info?[AVAudioSessionInterruptionTypeKey] as? UInt,
              let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
        switch type {
        case .began:
            isPlaying = false
            wantsToPlay = false
            watchSlow()
            updateNowPlaying()
        case .ended:
            let options = (info?[AVAudioSessionInterruptionOptionKey] as? UInt).map(AVAudioSession.InterruptionOptions.init)
            if options?.contains(.shouldResume) == true { resume() }
        @unknown default: break
        }
    }

    private func setUpRemoteCommands() {
        let commands = MPRemoteCommandCenter.shared()
        commands.playCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.resume() }
            return .success
        }
        commands.pauseCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.pause() }
            return .success
        }
        commands.togglePlayPauseCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.togglePlayPause() }
            return .success
        }
        commands.nextTrackCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.next() }
            return .success
        }
        commands.previousTrackCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.previous() }
            return .success
        }
        commands.changePlaybackPositionCommand.isEnabled = false
    }

    private func updateNowPlaying() {
        guard let position, let reciter else { return }
        let ayah = position.item.ayah
        let surah = surahName(ayah.surah) ?? ""
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [
            MPMediaItemPropertyTitle: "\(surah) · \(ayah.surah):\(ayah.ayah)",
            MPMediaItemPropertyArtist: reciter.name(.current),
            MPMediaItemPropertyAlbumTitle: "Quran Hub",
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? Double(rate) : 0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate: Double(rate),
        ]
        MPNowPlayingInfoCenter.default().playbackState = isPlaying ? .playing : .paused
    }
}

private extension AVPlayerItem {
    /// Plays from disk (a download or the stream cache).
    var isLocalFile: Bool { (asset as? AVURLAsset)?.url.isFileURL == true }
}
