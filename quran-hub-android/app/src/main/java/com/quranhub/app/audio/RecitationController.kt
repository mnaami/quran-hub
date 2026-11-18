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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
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
 * Ayah-by-ayah recitation. The ExoPlayer playlist holds the current item and the next
 * one, so the next ayah is buffered before the current one ends (gapless). [PlaybackService]
 * publishes [sessionPlayer] in a MediaSession for the notification and lock screen.
 * State is Compose state, read directly by the UI.
 */
object RecitationController {
    var reciter by mutableStateOf<Reciter?>(null); private set
    var position by mutableStateOf<PlaybackPosition?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var isBuffering by mutableStateOf(false); private set
    var lastError by mutableStateOf<String?>(null); private set
    var options by mutableStateOf(RepeatOptions()); private set
    var speed by mutableStateOf(1f); private set
    /** When the sleep timer stops playback (epoch millis), or null. */
    var sleepAt by mutableStateOf<Long?>(null); private set

    val currentAyah: AyahRef? get() = position?.item?.ayah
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
            override fun pause() = this@RecitationController.pause()
        }
    }

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
        speed = appContext.getSharedPreferences("audio", Context.MODE_PRIVATE).getFloat("speed", 1f)
    }

    private fun exo(): ExoPlayer = player ?: ExoPlayer.Builder(appContext)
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
                override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
                override fun onPlaybackStateChanged(state: Int) {
                    isBuffering = state == Player.STATE_BUFFERING
                    if (state == Player.STATE_ENDED) stop()
                }
                override fun onPlayerError(error: PlaybackException) {
                    lastError = error.errorCodeName
                    isPlaying = false
                }
            })
            player = exo
        }

    /** Start reciting at [ayah] with [reciter]; [store] gives the riwayah's ayah counts and surah names. */
    fun play(context: Context, from: AyahRef, reciter: Reciter, store: MushafStore) {
        init(context)
        this.reciter = reciter
        surahName = { store.surahName(it) }
        plan = PlaybackPlan(store.surahs.sortedBy { it.number }.map { it.versesCount }, options, basmala = reciter.basmalaFile != null)
        lastError = null
        connectSession()
        load(plan!!.start(from))
        resume()
    }

    fun resume() {
        if (position == null) return
        exo().apply { setPlaybackSpeed(speed); prepare(); play() }
    }

    fun pause() { player?.pause() }

    fun togglePlayPause() = if (isPlaying) pause() else resume()

    fun stop() {
        player?.run { stop(); clearMediaItems() }
        queued.clear()
        position = null
        isPlaying = false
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
        if (exo.currentPosition > 3000) return exo.seekTo(0)
        val previous = plan.previous(current) ?: return exo.seekTo(0)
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
        refill()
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
        val exo = exo()
        queued.clear()
        position = start
        exo.setMediaItems(listOf(mediaItem(start)))
        queued += start
        refill()
        exo.prepare()
    }

    /** Keep exactly one item queued after the current one. */
    private fun refill() {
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

    private fun mediaItem(position: PlaybackPosition): MediaItem {
        val reciter = reciter!!
        val ayah = position.item.ayah
        val title = "${surahName(ayah.surah).orEmpty()} · ${ayah.surah}:${ayah.ayah}"
        return MediaItem.Builder()
            .setUri(AudioFiles.uri(appContext, reciter, position.item))
            .setMediaId("${reciter.id}/${reciter.fileName(position.item)}/${position.ayahPlay}/${position.rangePass}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(reciter.name(Locale.getDefault()))
                    .setAlbumTitle("Quran Hub")
                    .build()
            )
            .build()
    }

    /** Binding a controller starts [PlaybackService], which shows the media notification. */
    private fun connectSession() {
        if (controller != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({ controller = runCatching { future.get() }.getOrNull() }, { it.run() })
    }
}
