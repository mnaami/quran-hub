@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.quranhub.app.ui.reader

import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.flow.drop
import com.quranhub.app.audio.SwipeFollow
import com.quranhub.app.ui.audio.pageAyahs
import kotlinx.coroutines.flow.collectLatest
import com.quranhub.app.audio.RecitationController
import com.quranhub.app.ui.audio.MiniPlayer
import com.quranhub.app.ui.audio.firstAyah
import com.quranhub.app.ui.audio.pageContains
import com.quranhub.app.ui.audio.playFrom
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.navigationBarsPadding
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowUp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.focusRequester
import com.quranhub.app.ui.localized
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.AyahText
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.Mushaf
import com.quranhub.app.data.PageProgress
import com.quranhub.app.data.Riwayah
import com.quranhub.app.ui.theme.LocalPaperColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A long-pressed ayah; [anchorY] is where the finger was, in the reader's pixels (for the Lift menu). */
private data class AyahSelection(val page: Int, val ayah: AyahRef, val anchorY: Float = Float.NaN)

/** Debug: `--es debug.tafsir 2:3` (set by MainActivity) opens that ayah's tafsir once. */
var debugTafsir: AyahRef? = null

/** Debug: `--es debug.ayah 2:148` long-presses that ayah once (opens its ayah sheet). */
var debugAyah: AyahRef? = null

/** Debug: `--es debug.recite 1:1-7` starts Recite and check on that passage; `--es debug.reciteWav f.wav` feeds a WAV instead of the mic. */
var debugRecite: Pair<Triple<Int, Int, Int>, java.io.File?>? = null

/** Debug: `--es debug.testMe 1:1-7 [--ez debug.testMeTouch true] [--es debug.reciteWav f.wav]` starts Test me on that passage. */
var debugTestMe: Triple<Triple<Int, Int, Int>, Boolean, java.io.File?>? = null

/** A practice to start: Test me (words hidden) or Recite and check, over ayahs [from]..[to] of [surah]. */
private data class Practice(val testMe: Boolean, val surah: Int, val from: Int, val to: Int, val turnToStart: Boolean)

/**
 * Full-screen mushaf reader. Pages turn right to left like a printed mushaf
 * whatever the UI language (left-to-right pager with reverseLayout, so page 1
 * is on the right). HorizontalPager is lazy, so launch is instant and opens
 * the saved page. Tap toggles the chrome; long-press selects an ayah.
 */
@Composable
fun ReaderScreen(state: AppState, pack: DevPack, bookmarksVersion: Int, bottomInset: Dp) {
    val mushaf = state.mushaf
    key(mushaf) {
        Reader(state, pack, mushaf, bookmarksVersion, bottomInset)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Reader(state: AppState, pack: DevPack, mushaf: Mushaf, bookmarksVersion: Int, bottomInset: Dp) {
    val riwayah = mushaf.riwayah
    val pagerState = rememberPagerState(initialPage = state.lastPage(mushaf) - 1) { mushaf.pageCount }
    val scope = rememberCoroutineScope()
    var selection by remember { mutableStateOf<AyahSelection?>(null) }
    var flash by remember { mutableStateOf<AyahSelection?>(null) }
    var sheetOpensTafsir by remember { mutableStateOf(false) }
    var autoHide by remember { mutableStateOf<Job?>(null) }
    val store = pack.store(mushaf)
    val progress = remember(store) { store?.let { PageProgress.of(it) } ?: PageProgress(mushaf.pageCount, emptyList()) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { state.pageShown(mushaf, it + 1) }
    }
    // Auto-scroll: the strip opens on the pager's page and the pager comes back on the strip's.
    var autoStartPage by remember { mutableIntStateOf(1) }
    var autoPage by remember { mutableIntStateOf(1) }
    var autoRunning by remember { mutableStateOf(false) }
    fun enterAutoScroll() {
        autoStartPage = pagerState.currentPage + 1
        autoPage = autoStartPage
        autoRunning = true
        state.readerChrome = false
        state.autoScrolling = true
    }
    fun exitAutoScroll() {
        state.autoScrolling = false
        autoRunning = false
        scope.launch { pagerState.scrollToPage(autoPage - 1) }
    }
    androidx.activity.compose.BackHandler(enabled = state.autoScrolling) { exitAutoScroll() }
    // Leaving the reader (another tab) ends auto-scroll.
    DisposableEffect(Unit) { onDispose { state.autoScrolling = false } }
    LaunchedEffect(state.pageRequest?.id) {
        val request = state.pageRequest ?: return@LaunchedEffect
        pagerState.scrollToPage(request.page - 1)
        request.highlight?.let { ayah ->
            val f = AyahSelection(request.page, ayah)
            flash = f
            delay(1800)
            if (flash == f) flash = null
        }
    }

    val context = LocalContext.current
    // Recite and check (Hafs only): the panel is open from Start until Close.
    var reciteOpen by remember { mutableStateOf(false) }
    var reciteNeedsModel by remember { mutableStateOf(false) }
    var reciteNeedsMic by remember { mutableStateOf(false) }
    /** The last Recite and check passage, for Again. */
    var lastCheck by remember { mutableStateOf<Practice?>(null) }
    val hifz = remember { com.quranhub.app.recite.HifzPrefs.get(context) }
    /** The practice sheet is open (the mic button). */
    var practiceSheet by remember { mutableStateOf(false) }
    /** Test me with the microphone for the first time: the explainer first. */
    var explainer by remember { mutableStateOf<Practice?>(null) }
    fun turnTo(p: Practice) {
        if (!p.turnToStart) return
        store?.pageOf(AyahRef(p.surah, p.from))?.let { scope.launch { pagerState.scrollToPage(it - 1) } }
    }
    fun beginRecite(p: Practice) {
        RecitationController.stop()
        TestMe.close()
        state.readerChrome = false
        reciteOpen = true
        lastCheck = p
        turnTo(p)
        // The reader follows as the reciter goes on.
        com.quranhub.app.recite.ReciteController.start(context, Triple(p.surah, p.from, p.to))
    }
    fun beginTestMe(ayahs: List<AyahRef>, touch: Boolean, turn: Boolean = true) {
        val s = store ?: return
        RecitationController.stop()
        com.quranhub.app.recite.ReciteController.stop(discard = true)
        reciteOpen = false
        state.readerChrome = false
        if (turn) ayahs.firstOrNull()?.let { s.pageOf(it) }?.let { scope.launch { pagerState.scrollToPage(it - 1) } }
        TestMe.start(context, s, ayahs, touch)
    }
    fun begin(p: Practice, touch: Boolean = false) =
        if (p.testMe) beginTestMe(TestMePlan.range(p.surah, p.from, p.to), touch, p.turnToStart) else beginRecite(p)
    /** Asked for the microphone for this practice; the answer is read when the reader resumes (see below). */
    var micAsked by remember { mutableStateOf<Practice?>(null) }
    val hostActivity = androidx.activity.compose.LocalActivity.current
    fun micGranted() = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    /** Listening is possible: Hafs, and the model is on the phone. */
    fun canListen() = riwayah == Riwayah.Hafs && com.quranhub.app.recite.ReciteDownloads.get(context).let { it.enabled && it.ready }
    fun withMic(p: Practice) {
        if (micGranted()) { begin(p); return }
        // LocalContext is the app's language/number context, not the Activity: use LocalActivity.
        val activity = hostActivity ?: run { if (p.testMe) begin(p, touch = true) else reciteNeedsMic = true; return }
        micAsked = p
        androidx.core.app.ActivityCompat.requestPermissions(activity, arrayOf(android.Manifest.permission.RECORD_AUDIO), 7)
    }
    fun launch(p: Practice) {
        practiceSheet = false
        when {
            // Warsh, or no model yet: Test me by touch.
            p.testMe && !canListen() -> begin(p, touch = true)
            !p.testMe && !canListen() -> reciteNeedsModel = true
            p.testMe && !hifz.explained -> explainer = p
            else -> withMic(p)
        }
    }
    /** This page: from its first ayah to the end of the surah; or the whole surah. */
    fun practice(testMe: Boolean, wholeSurah: Boolean) {
        val s = store ?: return
        val first = testMeStart(pagerState.currentPage + 1, s, testMe) ?: return
        val last = s.surahs.firstOrNull { it.number == first.surah }?.versesCount ?: return
        launch(Practice(testMe, first.surah, if (wholeSurah) 1 else first.ayah, last, turnToStart = wholeSurah))
    }
    /** The ayah long-press's "Test me from here": that ayah to the end of its surah. */
    fun testMeFrom(ayah: AyahRef) {
        val last = store?.surahs?.firstOrNull { it.number == ayah.surah }?.versesCount ?: return
        launch(Practice(true, ayah.surah, ayah.ayah, last, turnToStart = false))
    }
    fun closeRecite() { com.quranhub.app.recite.ReciteController.stop(discard = true); reciteOpen = false }
    DisposableEffect(Unit) { onDispose { com.quranhub.app.recite.ReciteController.stop(discard = true); TestMe.close() } }
    androidx.activity.compose.BackHandler(enabled = reciteOpen) { closeRecite() }
    androidx.activity.compose.BackHandler(enabled = TestMe.phase != TestMe.Phase.Off) {
        if (TestMe.running) TestMe.stop() else TestMe.close()
    }
    // Follow the reciter onto the next page.
    LaunchedEffect(com.quranhub.app.recite.ReciteController.candidates) { TestMe.onCurrent() }
    LaunchedEffect(com.quranhub.app.recite.ReciteController.current) {
        val word = com.quranhub.app.recite.ReciteController.current ?: return@LaunchedEffect
        val page = store?.pageOf(word.ayahRef) ?: return@LaunchedEffect
        // Test me turns pages only for words it accepted (below), never for a match elsewhere.
        if (reciteOpen && page != pagerState.currentPage + 1 && !pagerState.isScrollInProgress) pagerState.animateScrollToPage(page - 1)
    }
    LaunchedEffect(com.quranhub.app.recite.ReciteController.status) { TestMe.onStatus(com.quranhub.app.recite.ReciteController.status) }
    // Test me: the last word of the take is shown, so let the checker finish (and chain the next Review take);
    // by touch, the summary follows the last word.
    LaunchedEffect(TestMe.revealed, TestMe.running, com.quranhub.app.recite.ReciteController.status, TestMe.selfMistakes.size) {
        if (!TestMe.running) return@LaunchedEffect
        if (TestMe.touch) {
            // A moment to long-press the last words first (each mark starts the wait again).
            if (TestMe.complete) { delay(2500); TestMe.finish() }
        } else if (TestMe.takeComplete && com.quranhub.app.recite.ReciteController.status == com.quranhub.app.recite.ReciteController.Status.Listening) {
            delay(1500)
            com.quranhub.app.recite.ReciteController.stop()
        }
    }
    // Test me (touch or microphone): turn the page when the next word is on the next one.
    LaunchedEffect(TestMe.revealed, TestMe.running) {
        if (!TestMe.running) return@LaunchedEffect
        val s = store ?: return@LaunchedEffect
        val word = TestMe.words.getOrNull(TestMe.revealed) ?: return@LaunchedEffect
        val current = pagerState.currentPage + 1
        if (pageHasWord(s, current, word)) return@LaunchedEffect
        val start = s.pageOf(AyahRef(word.surah, word.ayah)) ?: return@LaunchedEffect
        val page = if (pageHasWord(s, start + 1, word)) start + 1 else start
        if (page != current && !pagerState.isScrollInProgress) pagerState.animateScrollToPage(page - 1)
    }
    // Hidden words fade back in, about 150 ms a word.
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(TestMe.revealed, TestMe.order) {
        val target = TestMe.revealed.toFloat()
        if (target <= shown.value) shown.snapTo(target)
        else shown.animateTo(target, androidx.compose.animation.core.tween(
            TestMePlan.fadeMillis(kotlin.math.ceil(target - shown.value).toInt()), easing = androidx.compose.animation.core.LinearEasing))
    }
    // While the tracker has lost the place, the next hidden word pulses gently.
    val lost = TestMe.running && !TestMe.touch && com.quranhub.app.recite.ReciteController.tracker == "lost" &&
        com.quranhub.app.recite.ReciteController.status == com.quranhub.app.recite.ReciteController.Status.Listening
    val pulse = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(lost) {
        if (!lost) { pulse.animateTo(0f); return@LaunchedEffect }
        while (true) {
            pulse.animateTo(1f, androidx.compose.animation.core.tween(800))
            pulse.animateTo(0.15f, androidx.compose.animation.core.tween(800))
        }
    }
    // A hint shows for two seconds.
    LaunchedEffect(TestMe.hint) { val h = TestMe.hint ?: return@LaunchedEffect; delay(2000); TestMe.clearHint(h) }
    val hiddenWords = remember(TestMe.order, hifz.revealStyle) {
        HiddenWords(TestMe.order, hifz.revealStyle, shown = { shown.value }, hint = { TestMe.hint }, pulse = { pulse.value }, next = { TestMe.revealed })
    }
    LaunchedEffect(store) {
        val (passage, touch, wav) = debugTestMe ?: return@LaunchedEffect
        val s = store?.takeUnless { mushaf.isImages } ?: return@LaunchedEffect
        debugTestMe = null
        s.pageOf(AyahRef(passage.first, passage.second))?.let { pagerState.scrollToPage(it - 1) }
        state.readerChrome = false
        TestMe.start(context, s, TestMePlan.range(passage.first, passage.second, passage.third), touch, wav)
    }
    LaunchedEffect(store) {
        val (passage, wav) = debugRecite ?: return@LaunchedEffect
        val s = store?.takeUnless { mushaf.isImages } ?: return@LaunchedEffect
        debugRecite = null
        s.pageOf(AyahRef(passage.first, passage.second))?.let { pagerState.scrollToPage(it - 1) }
        state.readerChrome = false
        reciteOpen = true
        com.quranhub.app.recite.ReciteController.start(context, passage, wav)
    }
    /** Recitation of this riwayah is on (mini player shown). */
    val reciting = RecitationController.currentAyah != null && RecitationController.riwayah == riwayah
    /** The ayah to highlight and follow; null while a surah without ayah timings plays. */
    val playing = RecitationController.highlightAyah?.takeIf { RecitationController.riwayah == riwayah }
    /** Page the player is turning to while following the recitation (not a user swipe). */
    var autoTurnTarget by remember { mutableStateOf<Int?>(null) }
    /** The user dragged the reader away from the recitation; cleared once it rests on the playing page. */
    var userDetached by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { if (it is DragInteraction.Start) userDetached = true }
    }
    LaunchedEffect(pagerState, store) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
            val ayah = RecitationController.currentAyah
            if (!scrolling && ayah != null && store != null && pageContains(pagerState.currentPage + 1, store, ayah)) userDetached = false
        }
    }
    // Back in the foreground (screen on again): catch up with the recitation.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // Back from the microphone permission prompt.
    LaunchedEffect(resumeTick) {
        val p = micAsked ?: return@LaunchedEffect
        if (resumeTick == 0) return@LaunchedEffect
        micAsked = null
        // No microphone: Test me goes on by touch.
        if (micGranted()) begin(p) else if (p.testMe) begin(p, touch = true) else reciteNeedsMic = true
    }
    // Follow the recitation: turn to the page of the ayah being recited unless the user
    // dragged elsewhere. Explicit, so a page turn interrupted by the screen going off can't
    // leave the reader stuck.
    LaunchedEffect(playing, resumeTick) {
        val ayah = playing ?: return@LaunchedEffect
        val store = store ?: return@LaunchedEffect
        val current = pagerState.currentPage + 1
        if (!SwipeFollow.shouldFollow(pageContains(current, store, ayah), userDetached, pagerState.isScrollInProgress)) return@LaunchedEffect
        store.pageOf(ayah)?.let {
            autoTurnTarget = it
            pagerState.animateScrollToPage(it - 1)
        }
    }
    // Turned to another page while reciting: restart there, 400 ms after the pager settles
    // (one jump for a fast multi-page swipe).
    LaunchedEffect(pagerState, riwayah) {
        // drop(1): the page the reader opens on is not a page turn.
        snapshotFlow { pagerState.settledPage + 1 }.drop(1).collectLatest { page ->
            delay(400)
            val autoTurn = autoTurnTarget == page
            autoTurnTarget = null
            val s = store ?: return@collectLatest
            if (!RecitationController.isActive || RecitationController.riwayah != riwayah) return@collectLatest
            SwipeFollow.restartAyah(pageAyahs(page, s), RecitationController.highlightAyah, state.audioFollowsSwipes, autoTurn)
                ?.let { RecitationController.jump(it); userDetached = false }
        }
    }
    LaunchedEffect(riwayah) {
        if (RecitationController.isActive && RecitationController.riwayah != riwayah) RecitationController.stop()
    }
    // Keep the screen on while reading (Settings › Reading). The reader is only composed on
    // the Read tab; the window flag only matters while it is in front. Re-checked every 30 s
    // for the idle limit; any page change or tap counts as a touch.
    var lastTouch by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pagerState) { snapshotFlow { pagerState.currentPage }.collect { lastTouch = System.currentTimeMillis() } }
    LaunchedEffect(state.readerChrome) { lastTouch = System.currentTimeMillis() }
    // While a recitation plays, the bars get out of the way: 3 s after playback starts (or after
    // the user shows them) the chrome hides and only the audio card stays. Not while scrubbing.
    var scrubbing by remember { mutableStateOf(false) }
    /** The quick surah index under the top bar is open. */
    var quickIndex by remember { mutableStateOf(false) }
    /** The Go to page box (tap the page number at the foot of a page). */
    var goToPage by remember { mutableStateOf(false) }
    /** Touching the page slider opens the quick index, which then follows the finger. */
    var sliderPage by remember { mutableStateOf<Int?>(null) }
    var sliderDragging by remember { mutableStateOf(false) }
    /** After the finger lifts, the index stays a moment, then closes unless it was touched. */
    var indexLinger by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun closeQuickIndex() { indexLinger?.cancel(); quickIndex = false; sliderPage = null }
    // Debug/screenshot: `--ei debug.scrubPreview N` shows the index as if dragging to page N.
    LaunchedEffect(state.debugScrubPreview) {
        state.debugScrubPreview?.let { sliderPage = it; sliderDragging = true; quickIndex = true }
    }
    val recitingNow = RecitationController.isPlaying && RecitationController.riwayah == riwayah
    LaunchedEffect(recitingNow, state.readerChrome, scrubbing, selection, quickIndex) {
        if (recitingNow && state.readerChrome && !scrubbing && selection == null && !quickIndex) {
            delay(3000)
            state.readerChrome = false
        }
    }
    val keepOnView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(state.keepScreenOn, RecitationController.isPlaying, resumeTick, state.autoScrolling && autoRunning, com.quranhub.app.recite.ReciteController.active, TestMe.running) {
        while (true) {
            keepOnView.keepScreenOn = KeepAwake.shouldKeepAwake(
                state.keepScreenOn, readerVisible = true, foreground = true,
                audioPlaying = RecitationController.isPlaying || (state.autoScrolling && autoRunning) ||
                    com.quranhub.app.recite.ReciteController.active || TestMe.running,
                idleMs = System.currentTimeMillis() - lastTouch,
            )
            delay(30_000)
        }
    }
    DisposableEffect(Unit) { onDispose { keepOnView.keepScreenOn = false } }
    // The status bar hides with the chrome (swipe from the edge shows it briefly), and comes
    // back when leaving the reader.
    val view = androidx.compose.ui.platform.LocalView.current
    // Search opens over the reader: it needs the status bar back (else a black band sits above its field).
    val showBars = state.readerChrome || state.showsSearch
    DisposableEffect(showBars) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showBars) controller?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        else controller?.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        onDispose { controller?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars()) }
    }

    val bookmarkedByPage = remember(bookmarksVersion, mushaf, store) {
        pack.bookmarks.all(riwayah).groupBy({ it.pageIn(mushaf, store) }, { it.ayah }).mapValues { it.value.toSet() }
    }

    // Theme changes crossfade the paper.
    val paper by androidx.compose.animation.animateColorAsState(LocalPaperColor.current, label = "paper")
    // Where the last touch went down, so the Lift ayah menu can sit beside the pressed ayah.
    val pressY = remember { floatArrayOf(Float.NaN) }
    Box(Modifier.fillMaxSize().background(paper).pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                    event.changes.firstOrNull()?.let { pressY[0] = it.position.y }
                }
            }
        }
    }) {
        if (state.autoScrolling) {
            AutoScrollReader(
                startPage = autoStartPage, mushaf = mushaf, pack = pack,
                speed = state.autoScrollSpeed, running = autoRunning, held = selection != null,
                bottomInset = bottomInset + if (reciting) 72.dp else 0.dp,
                highlight = { page -> selection?.takeIf { it.page == page }?.ayah ?: playing },
                bookmarked = { bookmarkedByPage[it].orEmpty() },
                onRunningChange = { autoRunning = it; lastTouch = System.currentTimeMillis() },
                onSpeedChange = state::updateAutoScrollSpeed,
                onPageInView = { autoPage = it; state.pageShown(mushaf, it) },
                onLongPressAyah = { page, ayah -> selection = AyahSelection(page, ayah, pressY[0]) },
                onClose = ::exitAutoScroll,
            )
        } else CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            // Settings › Reading › Page turning: sideways (page 1 on the right, like a printed
            // mushaf) or up and down (page 1 at the top, swipe up for the next).
            val pageContent: @Composable androidx.compose.foundation.pager.PagerScope.(Int) -> Unit = { index ->
                val page = index + 1
                val highlight = selection?.takeIf { it.page == page }?.ayah ?: flash?.takeIf { it.page == page }?.ayah ?: playing
                // Keep the page's last line clear of the mini player. In landscape the page is
                // fit to the width and scrolls vertically, so the whole line width stays readable.
                // Pinch zooms this page; it zooms back out once another page is shown.
                val zoom = remember { ZoomState() }
                LaunchedEffect(pagerState.settledPage) { if (pagerState.settledPage != index) zoom.reset() }
                // The bars sit above the gesture area, so the page (and its number) must clear both.
                val gestureArea = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
                val barRoom = when {
                    TestMe.running -> 96.dp + gestureArea
                    reciting -> 68.dp + gestureArea
                    else -> 0.dp
                }
                LandscapeFit(Modifier.fillMaxSize().padding(bottom = barRoom)) {
                    Box(Modifier.fillMaxSize().pinchZoom(zoom, panVertically = true).zoomed(zoom)) {
                        MushafPage(
                            page = page, mushaf = mushaf, pack = pack, highlight = highlight,
                            bookmarked = bookmarkedByPage[page].orEmpty(),
                            onTap = { state.readerChrome = !state.readerChrome },
                            onLongPressAyah = { selection = AyahSelection(page, it, pressY[0]) },
                            wordMarks = when {
                                TestMe.phase != TestMe.Phase.Off -> TestMe.marks(store)
                                reciteOpen -> reciteMarks(store)
                                else -> emptyMap()
                            },
                            hidden = if (TestMe.running) hiddenWords else null,
                            onTapWord = { word ->
                                when {
                                    !TestMe.running || !TestMe.isHidden(word) -> false
                                    TestMe.touch -> { TestMe.revealNext(); true }
                                    else -> { TestMe.showHint(); true }
                                }
                            },
                            onLongPressWord = { word ->
                                if (TestMe.running && TestMe.touch && TestMe.isRevealed(word)) { TestMe.toggleSelfMistake(word); true } else false
                            },
                            onPageNumberTap = { goToPage = true },
                        )
                    }
                }
            }
            if (state.verticalPages) androidx.compose.foundation.pager.VerticalPager(
                state = pagerState, beyondViewportPageCount = 1, key = { it }, modifier = Modifier.fillMaxSize(),
                pageContent = pageContent,
            ) else HorizontalPager(
                state = pagerState, reverseLayout = true, beyondViewportPageCount = 1, key = { it },
                modifier = Modifier.fillMaxSize(), pageContent = pageContent,
            )
        }

        // Paper behind the top bar: no slices of the first lines above, beside or under it.
        val barBottom = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + 74.dp
        AnimatedVisibility(
            visible = state.readerChrome && !state.autoScrolling, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(Modifier.fillMaxWidth().height(barBottom).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(0f to paper, 0.9f to paper, 1f to paper.copy(alpha = 0f))))
        }
        AnimatedVisibility(
            visible = state.readerChrome && !state.autoScrolling,
            enter = ChromeMotion.enter(fromTop = true),
            exit = ChromeMotion.exit(toTop = true),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopBar(pagerState.currentPage + 1, store?.surahForPage(pagerState.currentPage + 1),
                store?.juzForPage(pagerState.currentPage + 1), onSearch = { state.showsSearch = true },
                onAutoScroll = ::enterAutoScroll,
                // Test me and Recite and check work word by word, which page images don't have.
                onRecite = if (mushaf.isImages) null else ({ practiceSheet = true }),
                onSurahTap = { sliderPage = null; quickIndex = true },
                playing = RecitationController.isPlaying && reciting,
                onPlay = {
                    if (RecitationController.isActive && RecitationController.riwayah == riwayah) RecitationController.togglePlayPause()
                    else store?.let { s -> firstAyah(pagerState.currentPage + 1, s)?.let { playFrom(context, it, riwayah, s) } }
                })
        }
                AnimatedVisibility(quickIndex && store != null, enter = fadeIn(), exit = fadeOut()) {
            store?.let { s ->
                SurahQuickIndex(s, pack, mushaf, s.surahForPage(pagerState.currentPage + 1)?.number ?: 1,
                    onOpen = { page -> closeQuickIndex(); scope.launch { pagerState.scrollToPage(page - 1) } },
                    onDismiss = ::closeQuickIndex,
                    followPage = sliderPage, dragging = sliderDragging, currentPage = pagerState.currentPage + 1,
                    onTouch = { indexLinger?.cancel() },
                    footer = {
                        // The page slider lives here now: dragging turns the pages and the list follows.
                        PageProgressBar(
                            previewPage = state.debugScrubPreview,
                            style = state.progressStyle,
                            page = pagerState.currentPage + 1,
                            progress = progress,
                            pack = pack,
                            mushaf = mushaf,
                            onPageChange = { scope.launch { pagerState.scrollToPage(it - 1) } },
                            onScrubbing = { scrubbing = it },
                            showsBubble = false,
                            embedded = true,
                            onScrubPage = { p ->
                                if (p != null) { sliderPage = p; sliderDragging = true } else sliderDragging = false
                            },
                        )
                    })
            }
        }
        TestMeGetReady(Modifier.align(Alignment.Center))
        Column(
            // Narrower on wide screens (landscape), centred.
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset).widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        AnimatedVisibility(
            visible = reciteOpen,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            RecitePanel(store, modifier = Modifier.padding(bottom = 8.dp).navigationBarsPaddingIf(bottomInset == 0.dp),
                onJump = { ayah -> store?.pageOf(ayah)?.let { scope.launch { pagerState.animateScrollToPage(it - 1) } } },
                onAgain = { lastCheck?.let(::beginRecite) },
                onClose = ::closeRecite)
        }
        AnimatedVisibility(
            visible = TestMe.phase != TestMe.Phase.Off,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            val panelModifier = Modifier.padding(bottom = 8.dp).navigationBarsPaddingIf(bottomInset == 0.dp)
            androidx.compose.animation.AnimatedContent(TestMe.phase == TestMe.Phase.Summary, label = "testMe",
                transitionSpec = { fadeIn() togetherWith fadeOut() }) { summary ->
                if (!summary) TestMePanel(onHint = TestMe::showHint, onNext = TestMe::revealNext, onStop = TestMe::stop, modifier = panelModifier)
                else TestMeSummary(store, modifier = panelModifier,
                    onJump = { ayah -> store?.pageOf(ayah)?.let { scope.launch { pagerState.animateScrollToPage(it - 1) } } },
                    onReview = { beginTestMe(TestMePlan.reviewAyahs(TestMe.mistakes().map { it.first }), TestMe.touch) },
                    onAgain = { beginTestMe(TestMe.ayahs, TestMe.touch) },
                    onDone = TestMe::close)
            }
        }
        AnimatedVisibility(
            visible = reciting && !reciteOpen && TestMe.phase == TestMe.Phase.Off,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            MiniPlayer(store, Modifier.padding(bottom = 8.dp), onOpenDownloads = { id ->
                com.quranhub.app.audio.AudioDownloads.pendingReciter = id
                state.tab = com.quranhub.app.Tab.Settings
            })
        }
        }

    androidx.activity.compose.BackHandler(enabled = quickIndex) { closeQuickIndex() }
    if (goToPage) GoToPageDialog(pagerState.currentPage + 1, mushaf.pageCount, onGo = { p -> goToPage = false; scope.launch { pagerState.scrollToPage(p - 1) } },
        onDismiss = { goToPage = false })
    LaunchedEffect(store) {
        val tafsir = debugTafsir
        val ayah = tafsir ?: debugAyah ?: return@LaunchedEffect
        val page = store?.pageOf(ayah) ?: return@LaunchedEffect
        debugTafsir = null
        debugAyah = null
        pagerState.scrollToPage(page - 1)
        sheetOpensTafsir = tafsir != null
        selection = AyahSelection(page, ayah)
    }
    if (reciteNeedsModel || reciteNeedsMic) androidx.compose.material3.AlertDialog(
        onDismissRequest = { reciteNeedsModel = false; reciteNeedsMic = false },
        title = { Text(stringResource(R.string.recite_check)) },
        text = { Text(stringResource(if (reciteNeedsModel) R.string.recite_need_model else R.string.recite_need_mic)) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                if (reciteNeedsModel) { state.settingsTopic = "recite"; state.tab = com.quranhub.app.Tab.Settings }
                reciteNeedsModel = false; reciteNeedsMic = false
            }) { Text(stringResource(if (reciteNeedsModel) R.string.recite_open_settings else R.string.ok)) }
        },
    )
    selection?.let { sel ->
        AyahSheet(sel, mushaf, pack, state.ayahSheetStyle, startOnTafsir = sheetOpensTafsir,
            onTestMe = if (mushaf.isImages) null else ({ ayah -> selection = null; testMeFrom(ayah) }),
            onDismiss = { selection = null; sheetOpensTafsir = false })
    }
    if (practiceSheet) store?.let { s ->
        val page = pagerState.currentPage + 1
        val first = testMeStart(page, s, testMe = true)
        val info = first?.let { f -> s.surahs.firstOrNull { it.number == f.surah } }
        PracticeSheet(riwayah, surahName = info?.let { if (com.quranhub.app.ui.isArabicUi()) it.nameArabic else it.nameSimple }.orEmpty(),
            firstAyah = { testMe -> testMeStart(page, s, testMe)?.ayah ?: 1 }, onStart = ::practice, onDismiss = { practiceSheet = false })
    }
    explainer?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { explainer = null },
            title = { Text(stringResource(R.string.tm_explain_title)) },
            text = { Text(stringResource(R.string.tm_explain_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { explainer = null; hifz.explained = true; withMic(p) }) {
                    Text(stringResource(R.string.tm_explain_ok))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { explainer = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    }
}

@Composable
private fun TopBar(page: Int, surah: com.quranhub.app.data.SurahInfo?, juz: Int?, onSearch: () -> Unit, onAutoScroll: () -> Unit, onRecite: (() -> Unit)?, onSurahTap: () -> Unit, playing: Boolean, onPlay: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        // Ignoring visibility: the status bar hides with the chrome, and the bar must not shift.
        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 640.dp).fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp).height(50.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The English name at the start (English UI), the surah name in the mushaf's calligraphy with
            // the page and juz under it in the middle, actions at the end.
            if (surah != null && !com.quranhub.app.ui.isArabicUi()) {
                Text(surah.nameSimple, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 84.dp))
            }
            // Tap the name or the page line for the quick index (with the page slider).
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onSurahTap).padding(horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    surah?.let { com.quranhub.app.ui.SurahCalligraphy(it.number, it.nameArabic, fontSize = 28.sp) }
                    val pageLine = stringResource(R.string.page_juz_line, page.localized(), (juz ?: 1).localized())
                    Text(if (juz != null) pageLine else stringResource(R.string.page_line, page.localized()),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        // On a 375 dp phone with four actions "Page 23 · Juz 2" lost its number: shrink a step instead.
                        maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                            minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelSmall.fontSize))
                }
            }
            androidx.compose.material3.IconButton(onClick = onPlay, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    stringResource(if (playing) R.string.pause else R.string.play))
            }
            if (onRecite != null) androidx.compose.material3.IconButton(onClick = onRecite, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Mic, stringResource(R.string.practice))
            }
            androidx.compose.material3.IconButton(onClick = onAutoScroll, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
                Icon(Icons.Outlined.KeyboardDoubleArrowUp, stringResource(R.string.auto_scroll))
            }
            androidx.compose.material3.IconButton(onClick = onSearch, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Search, stringResource(R.string.search))
            }
        }
    }
}

/** Go to page: a number from 1 to [pageCount]; Go jumps there. */
@Composable
private fun GoToPageDialog(current: Int, pageCount: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val target = text.toIntOrNull()?.takeIf { it in 1..pageCount }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.go_to_page)) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter { it.isDigit() }.take(3) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.go_to_page_hint, current.localized(), pageCount.localized(), 1.localized())) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Go),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { target?.let(onGo) }),
                isError = text.isNotEmpty() && target == null,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { target?.let(onGo) }, enabled = target != null) { Text(stringResource(R.string.go)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The sheet for a long-pressed ayah, in the style chosen in Settings › Reading › Ayah long-press. */
@Composable
private fun AyahSheet(selection: AyahSelection, mushaf: Mushaf, pack: DevPack, style: AyahSheetStyle, startOnTafsir: Boolean,
                      onTestMe: ((AyahRef) -> Unit)?, onDismiss: () -> Unit) {
    val actions = rememberAyahActions(pack, mushaf, selection.page, selection.ayah)
    actions.onTestMe = onTestMe
    when (style) {
        AyahSheetStyle.Card -> AyahCardSheet(pack, actions, startOnTafsir, onDismiss)
        AyahSheetStyle.Study -> StudySheet(pack, actions, onDismiss)
        AyahSheetStyle.Lift -> LiftMenu(pack, actions, selection.anchorY, startOnTafsir, onDismiss)
    }
}

/**
 * Where "this page" starts: its first ayah (Recite and check, as before). Test me starts at the first ayah that
 * begins on the page, so an ayah carried over from the page before is not hidden there.
 */
private fun testMeStart(page: Int, store: com.quranhub.app.data.MushafStore, testMe: Boolean): AyahRef? {
    val first = store.page(page)?.lines?.firstNotNullOfOrNull { (it as? com.quranhub.app.data.LayoutLine.Words)?.words?.firstOrNull() }
        ?: return firstAyah(page, store)
    val ayah = AyahRef(first.surah, first.ayah)
    if (!testMe || first.wordIndex <= 1) return ayah
    val count = store.surahs.firstOrNull { it.number == ayah.surah }?.versesCount ?: return ayah
    return if (ayah.ayah < count) AyahRef(ayah.surah, ayah.ayah + 1) else ayah
}

/** The page's layout has [word] (Test me by touch turns to it). */
private fun pageHasWord(store: com.quranhub.app.data.MushafStore, page: Int, word: WordKey): Boolean =
    store.page(page)?.lines?.any { line ->
        line is com.quranhub.app.data.LayoutLine.Words && line.words.any { it.surah == word.surah && it.ayah == word.ayah && it.wordIndex == word.word }
    } == true

/** Keeps the floating mini player above the gesture bar when the tab bar is hidden. */
private fun Modifier.navigationBarsPaddingIf(apply: Boolean): Modifier =
    if (apply) this.then(Modifier.navigationBarsPadding()) else this

/** Mushaf pages are about 1 : 1.62. */
private const val PAGE_ASPECT = 1.62f

/**
 * Portrait: the page fills the space. Landscape: the page is laid out at the full width with
 * its normal proportions and scrolls vertically inside the (still horizontal) pager.
 */
@Composable
private fun LandscapeFit(modifier: Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val width = this.maxWidth
        if (width > this.maxHeight) {
            Box(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(width * PAGE_ASPECT)) { content() }
            }
        } else {
            Box(Modifier.fillMaxSize()) { content() }
        }
    }
}
