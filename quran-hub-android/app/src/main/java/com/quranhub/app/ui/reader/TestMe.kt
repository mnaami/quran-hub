package com.quranhub.app.ui.reader

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.MushafStore
import com.quranhub.app.recite.Mistake
import com.quranhub.app.recite.ReciteController
import com.quranhub.app.recite.ReciteController.Status
import com.quranhub.app.recite.RevealStyle

/**
 * Test me: the passage's words are hidden and come back as they are recited. With the microphone the tracker
 * ([ReciteController]) reveals them; in touch mode (Warsh, or no model yet) each tap shows the next word and a
 * long-press marks one "I got this wrong". One session at a time; nothing is stored.
 */
object TestMe {
    enum class Phase { Off, Running, Summary }

    var phase by mutableStateOf(Phase.Off); private set
    /** No microphone: words come back one tap at a time. */
    var touch by mutableStateOf(false); private set
    var ayahs by mutableStateOf<List<AyahRef>>(emptyList()); private set
    /** The passage's words in order and each one's index. */
    var words: List<WordKey> = emptyList(); private set
    var order by mutableStateOf<Map<WordKey, Int>>(emptyMap()); private set
    /** How many of [words] are shown (always the first ones). */
    var revealed by mutableIntStateOf(0); private set
    /** The word shown as a hint for two seconds. */
    var hint by mutableStateOf<WordKey?>(null); private set
    var hints by mutableIntStateOf(0); private set
    /** Touch mode: words the user marked as wrong. */
    val selfMistakes = mutableStateListOf<WordKey>()
    /** Microphone: confirmed mistakes of earlier takes (Review mistakes listens to one run of ayahs at a time). */
    private val earlier = mutableStateListOf<Mistake>()

    private var app: Context? = null
    private var wav: java.io.File? = null
    private var segments = emptyList<Triple<Int, Int, Int>>()
    private var segment = 0
    /** The user pressed Stop: no further takes. */
    private var stopped = false
    private var startedAt = 0L
    private var elapsed = 0L
    private var listenFrom = 0L
    private var listened = 0L
    /** Words recited, fixed when the session ends. */
    var recited by mutableIntStateOf(0); private set

    val running get() = phase == Phase.Running

    /** Starts Test me over [ayahs]; [wav] replaces the microphone (debug). */
    fun start(context: Context, store: MushafStore, ayahs: List<AyahRef>, touch: Boolean, wav: java.io.File? = null) {
        ReciteController.stop(discard = true)
        if (ayahs.isEmpty()) return
        app = context.applicationContext
        this.wav = wav
        this.ayahs = ayahs
        words = TestMePlan.words(ayahs) { store.ayahWords(it).size }
        order = words.withIndex().associate { it.value to it.index }
        revealed = 0; hint = null; hints = 0; recited = 0; heard = null
        selfMistakes.clear(); earlier.clear()
        segments = TestMePlan.segments(ayahs); segment = 0; stopped = false
        startedAt = SystemClock.elapsedRealtime(); elapsed = 0; listened = 0; listenFrom = 0
        this.touch = touch
        phase = Phase.Running
        if (!touch) ReciteController.start(context, segments[0], wav)
    }

    /** Microphone: the last word the tracker locked on inside the expected ayah (see [TestMePlan.accepts]). */
    var heard by mutableStateOf<WordKey?>(null); private set

    /**
     * The tracker moved (microphone). Only the expected ayah counts, so its words show as soon as the tracker
     * considers them, without waiting for it to lock: it hesitates for a while between places that sound alike
     * (الم opens six surahs) and at the start of every take.
     */
    fun onCurrent() {
        if (!running || touch) return
        val word = TestMePlan.firstAccepted(words, revealed, ReciteController.candidates.map(::layoutKey)) ?: return
        heard = word
        revealed = TestMePlan.revealedAfter(order, revealed, word)
    }

    /** The take's status changed (microphone): counts listening time, chains Review takes, ends the session. */
    fun onStatus(status: Status) {
        if (!running || touch) return
        val now = SystemClock.elapsedRealtime()
        if (status == Status.Listening) { if (listenFrom == 0L) listenFrom = now }
        else if (listenFrom != 0L) { listened += now - listenFrom; listenFrom = 0 }
        if (status != Status.Ended) return
        earlier += ReciteController.mistakes.values.filter { it.confirmed }
        if (!stopped && segment + 1 < segments.size) {
            segment++
            app?.let { ReciteController.start(it, segments[segment], wav) }
        } else finish()
    }

    /** The last word of the take being listened to is shown: time to let the checker finish. */
    val takeComplete: Boolean get() {
        val (surah, _, to) = segments.getOrNull(segment) ?: return false
        val last = words.indexOfLast { it.surah == surah && it.ayah == to }
        return last >= 0 && revealed > last
    }

    val complete get() = words.isNotEmpty() && revealed >= words.size

    /** Touch mode: shows the next hidden word. */
    fun revealNext() {
        if (running && revealed < words.size) { revealed++; if (hint != null && order[hint!!]?.let { it < revealed } == true) hint = null }
    }

    /** Shows the next hidden word in grey for a moment; counted as a hint. */
    fun showHint() {
        if (!running) return
        val next = words.getOrNull(revealed) ?: return
        if (hint != next) hints++
        hint = next
    }

    fun clearHint(word: WordKey) { if (hint == word) hint = null }

    fun isHidden(word: WordKey) = order[word]?.let { it >= revealed } == true
    fun isRevealed(word: WordKey) = order[word]?.let { it < revealed } == true

    /** Touch mode: "I got this wrong" on a shown word, or takes it back. */
    fun toggleSelfMistake(word: WordKey) {
        if (!running || !isRevealed(word)) return
        if (!selfMistakes.remove(word)) selfMistakes += word
    }

    /** Stop: the microphone stops and the checker decides what is open; then the summary. */
    fun stop() {
        if (!running) return
        stopped = true
        when {
            touch -> finish()
            ReciteController.status == Status.Listening -> ReciteController.stop()
            ReciteController.status == Status.Finishing -> Unit
            else -> { earlier += ReciteController.mistakes.values.filter { it.confirmed }; ReciteController.stop(discard = true); finish() }
        }
    }

    fun finish() {
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        if (listenFrom != 0L) { listened += now - listenFrom; listenFrom = 0 }
        elapsed = now - startedAt
        recited = revealed
        hint = null
        phase = Phase.Summary
    }

    fun close() {
        if (phase == Phase.Off) return
        if (!touch) ReciteController.stop(discard = true)
        phase = Phase.Off
        order = emptyMap(); words = emptyList(); revealed = 0; hint = null; heard = null
        selfMistakes.clear(); earlier.clear()
    }

    /** Minutes for the summary: listening time with the microphone, elapsed time by touch. */
    val millis get() = if (touch) elapsed else listened

    /** The session's mistakes in mushaf order: (page-layout word, kind) where kind is a Tilawa error class or "self". */
    fun mistakes(): List<Pair<WordKey, String>> {
        val found = if (touch) selfMistakes.map { it to "self" }
        else (earlier + ReciteController.mistakes.values.filter { it.confirmed }).distinctBy { it.id to it.word }
            .map { layoutKey(it.word) to it.errorClass }
        return found.distinctBy { it.first }.sortedWith(compareBy({ it.first.surah }, { it.first.ayah }, { it.first.word }))
    }

    /** What Test me marks on the page: mistakes (and, while listening, the current word). */
    fun marks(store: MushafStore?): Map<WordKey, WordMark> {
        val out = HashMap<WordKey, WordMark>()
        if (!touch) {
            out.putAll(reciteMarks(store, current = heard))
            earlier.forEach { out[layoutKey(it.word)] = WordMark.Mistake }
        }
        selfMistakes.forEach { out[it] = WordMark.Mistake }
        return out
    }

    private fun layoutKey(w: com.quranhub.app.recite.WordRef) = WordKey(w.surah, w.ayah, w.layoutWord)
}

/** What [MushafPage] needs to hide a Test me passage; the lambdas are read while drawing, so only the canvas redraws. */
class HiddenWords(
    val order: Map<WordKey, Int>,
    val style: RevealStyle,
    /** Words shown, fractional while fading in (word i is at alpha shown - i). */
    val shown: () -> Float,
    val hint: () -> WordKey?,
    /** 0..1: the next hidden word pulses gently while the tracker has lost the place. */
    val pulse: () -> Float,
    val next: () -> Int,
)
