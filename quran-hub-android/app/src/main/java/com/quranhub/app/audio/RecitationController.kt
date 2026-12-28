package com.quranhub.app.audio

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.quranhub.app.data.DownloadSettings
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.Riwayah
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Ayah-by-ayah recitation. Per-ayah reciters: the ExoPlayer playlist holds the current item
 * and the next one, so the next ayah is buffered before the current one ends (gapless).
 * Surah-file reciters: one item per surah; a 40 ms tick follows the ayat with [SurahTimings]
 * (see [SurahFilePlayback]), repeats and jumps seek. [PlaybackService]
 * publishes [sessionPlayer] in a MediaSession for the notification and lock screen.
 * State is Compose state, read directly by the UI.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object RecitationController {
    var reciter by mutableStateOf<Reciter?>(null); private set
    private var positionState = mutableStateOf<PlaybackPosition?>(null)
    var position: PlaybackPosition?
        get() = positionState.value
        private set(value) {
            val old = positionState.value
            positionState.value = value
            // The player left a file: if all of it was fetched, keep it with the downloads.
            reciter?.let { r ->
                KeepPlayed.leftFile(old?.let { r.fileName(it.item) }, value?.let { r.fileName(it.item) })
                    ?.let { AudioCache.keep(appContext, r, it) }
            }
            if (com.quranhub.app.BuildConfig.DEBUG && value != null &&
                (value.item.ayah != old?.item?.ayah || value.ayahPlay != old.ayahPlay)) {
                android.util.Log.d("Recitation", "${value.item.ayah.surah}:${value.item.ayah.ayah} play ${value.ayahPlay} at ${nowMs()} ms")
            }
        }
    var isPlaying by mutableStateOf(false); private set
    var isBuffering by mutableStateOf(false); private set
    /** Why playback stopped, until it plays again. */
    var error by mutableStateOf<PlaybackError?>(null); private set
    /** Buffering for more than [SLOW_AFTER_MS]. */
    var isSlow by mutableStateOf(false); private set
    /** The reader wants sound: stays true while buffering or waiting for the network, false after a pause. */
    var wantsToPlay by mutableStateOf(false); private set
    var options by mutableStateOf(RepeatOptions()); private set
    var speed by mutableStateOf(1f); private set
    /** When the sleep timer stops playback (epoch millis), or null. */
    var sleepAt by mutableStateOf<Long?>(null); private set

    val currentAyah: AyahRef? get() = position?.item?.ayah
    /** The ayah to highlight and follow: null while a surah without ayah timings plays. */
    val highlightAyah: AyahRef? get() = currentAyah?.takeIf { ayah -> timings?.isTimed(ayah.surah) != false }
    val isActive: Boolean get() = position != null
    val riwayah: Riwayah? get() = reciter?.riwayah

    private lateinit var appContext: Context
    private var player: ExoPlayer? = null
    private var plan: PlaybackPlan? = null
    /** Positions of the playlist items, index-aligned with the player's media items. */
    private val queued = mutableListOf<PlaybackPosition>()
    private var surahName: (Int) -> String? = { null }
    private var controller: MediaController? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var sleepJob: Job? = null
    /** Surah-file reciters: their timings (Compose state, so highlighting re-reads it) and the loaded surah. */
    private var timings by mutableStateOf<SurahTimings?>(null)
    private var loadedSurah: Int? = null
    /** Time in the surah's file where the loaded item begins: 0, or the point a VBR file was opened at. */
    private var itemStartMs = 0L
    private var tickJob: Job? = null
    private var slowJob: Job? = null
    private var retryJob: Job? = null
    /** Automatic retries since audio last played (the network is up but the server isn't answering). */
    private var retries = 0
    private var networkWatch: Job? = null
    /** Surah whose successor was already asked for. */
    private var prefetchedAfter: Int? = null

    /** The player wrapped so the notification's next / previous follow the recitation plan. */
    val sessionPlayer: Player by lazy {
        object : ForwardingPlayer(exo()) {
            override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build()
            override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
            override fun seekToNext() = next()
            override fun seekToNextMediaItem() = next()
            override fun seekToPrevious() = previous()
            override fun seekToPreviousMediaItem() = previous()
            override fun play() = resume()
            // An item opened inside its file: show and seek in the whole file's time.
            override fun getCurrentPosition() = itemStartMs + super.getCurrentPosition()
            override fun getContentPosition() = itemStartMs + super.getContentPosition()
            override fun getBufferedPosition() = itemStartMs + super.getBufferedPosition()
            override fun getContentBufferedPosition() = itemStartMs + super.getContentBufferedPosition()
            override fun getDuration() = fileDurationMs() ?: super.getDuration()
            override fun getContentDuration() = fileDurationMs() ?: super.getContentDuration()
            override fun seekTo(positionMs: Long) { if (!openAt(positionMs)) super.seekTo(positionMs) }
            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                if (!openAt(positionMs)) super.seekTo(mediaItemIndex, positionMs)
            }
            override fun pause() = this@RecitationController.pause()
        }
    }

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
        speed = appContext.getSharedPreferences("audio", Context.MODE_PRIVATE).getFloat("speed", 1f)
        NetworkMonitor.start(appContext)
        DownloadSettings.load(appContext)
        if (networkWatch == null) networkWatch = scope.launch {
            NetworkMonitor.online.collect { online -> if (online) onBackOnline() }
        }
    }

    private fun exo(): ExoPlayer = player ?: ExoPlayer.Builder(appContext)
        // Surah files are CBR MP3s without a Xing/VBRI seek table: without this they can't seek.
        .setMediaSourceFactory(
            // Streams go through AudioCache, so a repeat never fetches a file twice.
            DefaultMediaSourceFactory(
                OffsetDataSource.Factory(AudioCache.dataSourceFactory(appContext)),
                DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true),
            )
        )
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true) // headphones unplugged: pause
        .build().also { exo ->
            exo.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) advance()
                }
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (playing) { error = null; retries = 0 }
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    wantsToPlay = playWhenReady
                    if (!playWhenReady) retryJob?.cancel()
                    watchSlow()
                }
                override fun onPlaybackStateChanged(state: Int) {
                    isBuffering = state == Player.STATE_BUFFERING
                    watchSlow()
                    if (state == Player.STATE_ENDED) {
                        if (timings != null) surahStep(fileEnded = true) else stop()
                    }
                }
                override fun onPlayerError(error: PlaybackException) {
                    val kind = PlaybackErrors.kind(error.errorCode, NetworkMonitor.isOnline)
                    this@RecitationController.error = kind
                    isPlaying = false
                    isBuffering = false
                    watchSlow()
                    // Online but the server didn't answer: try again a few times. Offline: onBackOnline.
                    if (kind == PlaybackError.ServerUnreachable && retries < MAX_AUTO_RETRIES) {
                        retries++
                        retryJob?.cancel()
                        retryJob = scope.launch {
                            delay(RETRY_DELAY_MS * retries)
                            if (wantsToPlay && this@RecitationController.error != null) retry()
                        }
                    }
                }
            })
            player = exo
        }

    /** Store of the last [play], so a reciter chosen in Settings can take over the playing ayah. */
    var lastStore: MushafStore? = null
        private set

    /** Start reciting at [ayah] with [reciter]; [store] gives the riwayah's ayah counts and surah names. */
    fun play(context: Context, from: AyahRef, reciter: Reciter, store: MushafStore) {
        init(context)
        // Another reciter: the file playing until now belongs to the old one.
        if (reciter != this.reciter) position?.let { this.reciter?.let { r -> AudioCache.keep(appContext, r, r.fileName(it.item)) } }
        this.reciter = reciter
        lastStore = store
        surahName = { store.surahName(it) }
        timings = Reciters.timings(context, reciter)
        loadedSurah = null
        plan = PlaybackPlan(
            store.surahs.sortedBy { it.number }.map { it.versesCount }, options,
            basmala = reciter.basmalaFile != null && !reciter.surahFiles,
            wholeSurahs = if (reciter.surahFiles) timings?.untimedSurahs ?: (1..114).toSet() else emptySet(),
        )
        startTicks()
        error = null
        retries = 0
        prefetchedAfter = null
        connectSession()
        load(plan!!.start(from))
        resume()
        prefetchRange()
    }

    fun resume() {
        if (position == null) return
        error = null
        wantsToPlay = true
        // After an error, prepare() would seek inside the item, which a VBR file can't do: open it again.
        if (exo().playbackState == Player.STATE_IDLE) position?.let { if (isOpenedAtPoints(it)) loadSurahFile(it, nowMs()) }
        exo().apply { setPlaybackSpeed(speed); prepare(); play() }
    }

    /** After an error: prepare again at the same item and position, and play. */
    fun retry() {
        retryJob?.cancel()
        resume()
    }

    fun pause() {
        wantsToPlay = false
        retryJob?.cancel()
        player?.pause()
    }

    fun togglePlayPause() = if (wantsToPlay) pause() else resume()

    private fun onBackOnline() {
        if (position != null && wantsToPlay && PlaybackErrors.isNetwork(error)) {
            retries = 0
            retry()
        }
    }

    /** Says "slow connection" once audio has been loading for a while. */
    private fun watchSlow() {
        val waiting = isBuffering && wantsToPlay
        if (!waiting) {
            slowJob?.cancel()
            slowJob = null
            isSlow = false
        } else if (slowJob == null) {
            slowJob = scope.launch {
                delay(SLOW_AFTER_MS)
                isSlow = true
            }
        }
    }

    fun stop() {
        player?.run { pause(); stop(); clearMediaItems() }
        queued.clear()
        loadedSurah = null
        position = null
        isPlaying = false
        wantsToPlay = false
        error = null
        retryJob?.cancel()
        watchSlow()
        AudioCache.cancelPrefetch()
        cancelSleepTimer()
        controller?.release()
        controller = null
    }

    fun next() {
        val plan = plan ?: return
        val current = position ?: return
        val skipped = if (current.item.isBasmala) current else current.copy(ayahPlay = maxOf(current.ayahPlay, options.ayahTimes))
        val next = plan.next(skipped) ?: return
        val wasPlaying = isPlaying
        load(next)
        if (wasPlaying) resume()
    }

    fun previous() {
        val plan = plan ?: return
        val current = position ?: return
        val exo = player ?: return
        val start = timings?.let { SurahFilePlayback.startMs(current, it) } ?: 0L
        val previous = plan.previous(current)
        if (nowMs() - start > 3000 || previous == null) {
            if (isOpenedAtPoints(current)) loadSurahFile(current, start) else exo.seekTo(start)
            return
        }
        val wasPlaying = isPlaying
        load(previous)
        if (wasPlaying) resume()
    }

    /** Jump to [to] keeping reciter, speed and repeats; a range without it is cleared. Paused stays paused. */
    fun jump(to: AyahRef) {
        if (plan == null) return
        options.range?.let { (from, until) -> if (to < from || to > until) changeOptions(options.copy(range = null)) }
        val plan = plan ?: return
        val wasPlaying = isPlaying
        load(plan.start(to))
        if (wasPlaying) resume()
    }

    fun changeSpeed(value: Float) {
        speed = value
        appContext.getSharedPreferences("audio", Context.MODE_PRIVATE).edit().putFloat("speed", value).apply()
        player?.setPlaybackSpeed(value)
    }

    fun changeOptions(value: RepeatOptions) {
        options = value
        plan = plan?.copy(options = value)
        prefetchedAfter = null
        refill()
        prefetchRange()
    }

    fun setSleepTimer(minutes: Int?) {
        cancelSleepTimer()
        if (minutes == null) return
        sleepAt = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            pause()
            sleepAt = null
        }
    }

    private fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        sleepAt = null
    }

    // Queue

    private fun load(start: PlaybackPosition) {
        error = null
        timings?.let { return loadSurahFile(start, SurahFilePlayback.startMs(start, it)) }
        val exo = exo()
        queued.clear()
        position = start
        itemStartMs = 0
        exo.setMediaItems(listOf(mediaItem(start)))
        queued += start
        refill()
        exo.prepare()
    }

    /** Keep exactly one item queued after the current one. Not for surah files. */
    private fun refill() {
        if (timings != null) return
        val exo = player ?: return
        val current = queued.firstOrNull() ?: return
        while (queued.size > 1) {
            queued.removeAt(queued.lastIndex)
            exo.removeMediaItem(exo.mediaItemCount - 1)
        }
        val reciter = reciter ?: return
        var next = plan?.next(current)
        // Two of our ayat in one file (see Reciter.fileMap): play the file once.
        while (next != null && next.ayahPlay == 1 && !next.item.isBasmala && !current.item.isBasmala &&
            reciter.fileName(next.item) == reciter.fileName(current.item)) next = plan?.next(next)
        next?.let {
            queued += it
            exo.addMediaItem(mediaItem(it))
        }
        prefetchAhead(current)
    }

    // Fetching ahead (into AudioCache)

    /** Per-ayah reciters: the next few ayat. */
    private fun prefetchAhead(current: PlaybackPosition) {
        val plan = plan ?: return
        val reciter = reciter ?: return
        if (repeatRangeCovered(plan)) return
        val files = Prefetch.aheadFiles(plan, current) { reciter.fileName(it) }
        AudioCache.prefetch(appContext, files.map { AudioFiles.uri(appContext, reciter, it) }, reciter.takeIf { KeepPlayed.keepsFetchedAhead(it.surahFiles) })
    }

    /** Surah files: start on the next surah near the end of this one, if the plan goes there. */
    private fun prefetchNextSurah(current: PlaybackPosition) {
        val exo = player ?: return
        val plan = plan ?: return
        val reciter = reciter ?: return
        val surah = current.item.ayah.surah
        // A repeat range is already being fetched whole: don't replace that request.
        if (prefetchedAfter == surah || (fileDurationMs() ?: exo.duration) <= 0 || repeatRangeCovered(plan)) return
        val next = Prefetch.nextSurah(plan, current, nowMs().toDouble() / (fileDurationMs() ?: exo.duration)) ?: return
        prefetchedAfter = surah
        val name = reciter.fileName(RecitationItem(com.quranhub.app.data.AyahRef(next, 1)))
        AudioCache.prefetch(appContext, listOf(AudioFiles.uri(appContext, reciter, name)), reciter.takeIf { KeepPlayed.keepsFetchedAhead(it.surahFiles) })
    }

    /** A repeat range is fetched whole, so its repeats never need the network. */
    private fun repeatRangeCovered(plan: PlaybackPlan): Boolean =
        plan.options.range != null && !(DownloadSettings.wifiOnly && NetworkMonitor.isExpensive)

    private fun prefetchRange() {
        val plan = plan ?: return
        val reciter = reciter ?: return
        val range = plan.options.range ?: return
        if (!repeatRangeCovered(plan)) return
        // Surah files are large: only the first few of a long range.
        val limit = if (reciter.surahFiles) 3 else Prefetch.RANGE_FILE_LIMIT
        val files = Prefetch.rangeFiles(plan, range, limit) { reciter.fileName(it) }
        AudioCache.prefetch(appContext, files.map { AudioFiles.uri(appContext, reciter, it) }, reciter.takeIf { KeepPlayed.keepsFetchedAhead(it.surahFiles) })
    }

    /** The player moved on to the queued item by itself. */
    private fun advance() {
        val exo = player ?: return
        if (queued.isEmpty()) return
        queued.removeAt(0)
        // Drop the finished item so the queued one is at index 0.
        if (exo.currentMediaItemIndex > 0) exo.removeMediaItems(0, exo.currentMediaItemIndex)
        position = queued.firstOrNull()
        refill()
    }

    // Surah files

    /** Playback time in the current file (0 without one). */
    private fun nowMs() = itemStartMs + (player?.currentPosition ?: 0L)

    /** The surah at [position] is a VBR file, opened at an ayah's byte instead of seeking. */
    private fun isOpenedAtPoints(position: PlaybackPosition) = timings?.opening(position.item.ayah.surah, 0) != null

    /** Length of a VBR surah file from its timings (the player only guesses it); null for other files. */
    private fun fileDurationMs(): Long? {
        val current = position?.takeIf { isOpenedAtPoints(it) } ?: return null
        return timings?.segments(current.item.ayah.surah)?.lastOrNull()?.get(1)?.toLong()
    }

    /** Notification seek bar in a VBR file: go to the ayah heard at [ms]. False = seek normally. */
    private fun openAt(ms: Long): Boolean {
        val surah = position?.takeIf { isOpenedAtPoints(it) }?.item?.ayah?.surah ?: return false
        val index = timings?.segments(surah)?.indexOfLast { it[0] <= ms } ?: return false
        jump(AyahRef(surah, maxOf(index, 0) + 1))
        return true
    }

    /** Play [position] from [ms] in its surah's file, opening the file if another one is loaded. */
    private fun loadSurahFile(position: PlaybackPosition, ms: Long) {
        val exo = exo()
        this.position = position
        val surah = position.item.ayah.surah
        val opening = timings?.opening(surah, ms)
        itemStartMs = opening?.ms ?: 0L
        if (opening != null) {
            queued.clear()
            exo.setMediaItem(mediaItem(position, opening.byte), 0L)
            exo.prepare()
            loadedSurah = surah
        } else if (loadedSurah != surah || exo.mediaItemCount == 0) {
            queued.clear()
            exo.setMediaItem(mediaItem(position), ms)
            exo.prepare()
            loadedSurah = surah
        } else {
            exo.seekTo(ms)
            // After an error the player is idle: a seek alone wouldn't load anything.
            if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
        }
    }

    private fun startTicks() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (true) {
                delay(40)
                if (timings != null && position != null && isPlaying) {
                    surahStep(fileEnded = false)
                    position?.let { prefetchNextSurah(it) }
                }
            }
        }
    }

    /** Move the position on as the file plays (several ayat at once after a stall). */
    private fun surahStep(fileEnded: Boolean) {
        val timings = timings ?: return
        val plan = plan ?: return
        val exo = player ?: return
        var ended = fileEnded
        repeat(300) {
            val current = position ?: return
            when (val step = SurahFilePlayback.step(current, nowMs(), ended, plan, timings)) {
                SurahFilePlayback.Step.Keep -> return
                is SurahFilePlayback.Step.Advance -> position = step.position
                is SurahFilePlayback.Step.Seek -> {
                    if (isOpenedAtPoints(step.position)) loadSurahFile(step.position, step.ms)
                    else {
                        position = step.position
                        exo.seekTo(step.ms)
                    }
                    return
                }
                is SurahFilePlayback.Step.Load -> {
                    if (ended) loadedSurah = null
                    loadSurahFile(step.position, step.ms)
                    exo.play()
                    return
                }
                SurahFilePlayback.Step.End -> {
                    stop()
                    return
                }
            }
            ended = false
        }
    }

    private fun mediaItem(position: PlaybackPosition, fromByte: Long = 0): MediaItem {
        val reciter = reciter!!
        val ayah = position.item.ayah
        // A surah file plays many ayat under one item: name the surah only.
        val title = if (reciter.surahFiles) surahName(ayah.surah).orEmpty()
        else "${surahName(ayah.surah).orEmpty()} · ${ayah.surah}:${ayah.ayah}"
        return MediaItem.Builder()
            .setUri(AudioOffset.uri(AudioFiles.uri(appContext, reciter, position.item), fromByte))
            .setMediaId(
                if (reciter.surahFiles) "${reciter.id}/${reciter.fileName(position.item)}"
                else "${reciter.id}/${reciter.fileName(position.item)}/${position.ayahPlay}/${position.rangePass}"
            )
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(reciter.name(Locale.getDefault()))
                    .setAlbumTitle("Quran Hub")
                    .build()
            )
            .build()
    }

    private const val SLOW_AFTER_MS = 8_000L
    private const val RETRY_DELAY_MS = 4_000L
    private const val MAX_AUTO_RETRIES = 3

    /** Binding a controller starts [PlaybackService], which shows the media notification. */
    private fun connectSession() {
        if (controller != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({ controller = runCatching { future.get() }.getOrNull() }, { it.run() })
    }
}
