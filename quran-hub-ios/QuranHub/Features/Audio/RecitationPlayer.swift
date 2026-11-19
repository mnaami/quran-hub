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
    private(set) var lastError: String?
    var rate: Float = UserDefaults.standard.object(forKey: "audio.rate") as? Float ?? 1 {
        didSet {
            UserDefaults.standard.set(rate, forKey: "audio.rate")
            player.defaultRate = rate
            if isPlaying { player.rate = rate }
            updateNowPlaying()
        }
    }
    var options = RepeatOptions() { didSet { plan?.options = options; refillQueue() } }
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

    private init() {
        player.automaticallyWaitsToMinimizeStalling = true
        player.defaultRate = rate
        statusObservation = player.observe(\.timeControlStatus) { [weak self] player, _ in
            let status = player.timeControlStatus
            Task { @MainActor in self?.isBuffering = status == .waitingToPlayAtSpecifiedRate }
        }
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: AVPlayerItem.didPlayToEndTimeNotification, object: nil, queue: .main) { [weak self] note in
            let item = note.object as? AVPlayerItem
            MainActor.assumeIsolated { self?.itemFinished(item) }
        })
        observers.append(center.addObserver(forName: AVPlayerItem.failedToPlayToEndTimeNotification, object: nil, queue: .main) { [weak self] note in
            let error = (note.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error)?.localizedDescription
            MainActor.assumeIsolated {
                self?.lastError = error
                self?.pause()
            }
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
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 25), queue: .main) { [weak self] time in
            MainActor.assumeIsolated { self?.timeTick(time) }
        }
    }

    // MARK: Control

    /// Start reciting at `ayah` with `reciter`. `store` gives the riwayah's ayah counts and surah names.
    func play(from ayah: AyahRef, reciter: Reciter, store: MushafStore) {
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
        lastError = nil
        activateSession()
        load(plan.start(at: ayah))
        resume()
    }

    func resume() {
        guard position != nil else { return }
        activateSession()
        player.playImmediately(atRate: rate)
        isPlaying = true
        updateNowPlaying()
    }

    func pause() {
        player.pause()
        isPlaying = false
        updateNowPlaying()
    }

    func togglePlayPause() { isPlaying ? pause() : resume() }

    func stop() {
        player.pause()
        player.removeAllItems()
        queued = []
        loadedSurah = nil
        position = nil
        isPlaying = false
        cancelSleepTimer()
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    func next() {
        guard let plan, let position, let next = plan.next(after: skippingRepeats(position)) else { return }
        load(next)
        if isPlaying { player.playImmediately(atRate: rate) }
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
        if isPlaying { player.playImmediately(atRate: rate) }
    }

    /// Jump to `ayah` keeping the reciter, speed and repeats; a range that doesn't
    /// contain it is cleared. Paused playback stays paused.
    func jump(to ayah: AyahRef) {
        guard plan != nil else { return }
        if let range = options.range, !range.contains(ayah) { options.range = nil }
        guard let plan else { return }
        let wasPlaying = isPlaying
        load(plan.start(at: ayah))
        if wasPlaying { resume() }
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
    }

    private func enqueue(_ position: PlaybackPosition) {
        guard let reciter else { return }
        let item = AVPlayerItem(url: AudioFiles.url(reciter, item: position.item))
        item.audioTimePitchAlgorithm = .timeDomain // speech: keep pitch at other speeds
        item.preferredForwardBufferDuration = 10
        player.insert(item, after: nil)
        queued.append((item, position))
    }

    private func itemFinished(_ item: AVPlayerItem?) {
        if timings != nil {
            if let item, item === player.currentItem { surahStep(fileEnded: true) }
            return
        }
        guard let item, let index = queued.firstIndex(where: { $0.item === item }) else { return }
        queued.removeFirst(index + 1)
        if let next = queued.first {
            position = next.position
            refillQueue()
            updateNowPlaying()
        } else {
            // End of the plan.
            stop()
        }
    }

    // MARK: Surah files

    /// Play `position` from `ms` in its surah's file, opening the file if another one is loaded.
    private func loadSurahFile(_ position: PlaybackPosition, ms: Int, reciter: Reciter) {
        self.position = position
        let surah = position.item.ayah.surah
        if loadedSurah != surah || player.currentItem == nil {
            player.removeAllItems()
            queued = []
            let item = AVPlayerItem(url: AudioFiles.url(reciter, item: position.item))
            item.audioTimePitchAlgorithm = .timeDomain
            item.preferredForwardBufferDuration = 30
            player.insert(item, after: nil)
            loadedSurah = surah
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
        surahStep(fileEnded: false)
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
                seek(ms: ms)
                updateNowPlaying()
                return
            case .load(let next, let ms):
                if fileEnded { loadedSurah = nil }
                loadSurahFile(next, ms: ms, reciter: reciter)
                if isPlaying { player.playImmediately(atRate: rate) }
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
