@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.quranhub.app.ui.reader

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
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.AyahText
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutStore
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

/**
 * Full-screen mushaf reader. Pages turn right to left like a printed mushaf
 * whatever the UI language (left-to-right pager with reverseLayout, so page 1
 * is on the right). HorizontalPager is lazy, so launch is instant and opens
 * the saved page. Tap toggles the chrome; long-press selects an ayah.
 */
@Composable
fun ReaderScreen(state: AppState, pack: DevPack, bookmarksVersion: Int, bottomInset: Dp) {
    val riwayah = state.riwayah
    key(riwayah) {
        Reader(state, pack, riwayah, bookmarksVersion, bottomInset)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Reader(state: AppState, pack: DevPack, riwayah: Riwayah, bookmarksVersion: Int, bottomInset: Dp) {
    val pagerState = rememberPagerState(initialPage = state.lastPage(riwayah) - 1) { LayoutStore.PAGE_COUNT }
    val scope = rememberCoroutineScope()
    var selection by remember { mutableStateOf<AyahSelection?>(null) }
    var flash by remember { mutableStateOf<AyahSelection?>(null) }
    var sheetOpensTafsir by remember { mutableStateOf(false) }
    var autoHide by remember { mutableStateOf<Job?>(null) }
    val store = pack.store(riwayah)
    val progress = remember(store) { store?.let { PageProgress.of(it) } ?: PageProgress(LayoutStore.PAGE_COUNT, emptyList()) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { state.pageShown(riwayah, it + 1) }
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
    var recitePage by remember { mutableIntStateOf(1) }
    fun beginRecite(page: Int) {
        val s = store ?: return
        val first = firstAyah(page, s) ?: return
        val last = s.surahs.firstOrNull { it.number == first.surah }?.versesCount ?: return
        RecitationController.stop()
        state.readerChrome = false
        reciteOpen = true
        // From the page's first ayah to the end of its surah; the reader follows as the reciter goes on.
        com.quranhub.app.recite.ReciteController.start(context, Triple(first.surah, first.ayah, last))
    }
    /** Asked for the microphone; the answer is read when the reader resumes (see below). */
    var micAsked by remember { mutableStateOf(false) }
    val hostActivity = androidx.activity.compose.LocalActivity.current
    fun micGranted() = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    fun recite() {
        recitePage = pagerState.currentPage + 1
        if (!com.quranhub.app.recite.ReciteDownloads.get(context).let { it.enabled && it.ready }) { reciteNeedsModel = true; return }
        if (micGranted()) { beginRecite(recitePage); return }
        // LocalContext is the app's language/number context, not the Activity: use LocalActivity.
        val activity = hostActivity ?: run { reciteNeedsMic = true; return }
        micAsked = true
        androidx.core.app.ActivityCompat.requestPermissions(activity, arrayOf(android.Manifest.permission.RECORD_AUDIO), 7)
    }
    fun closeRecite() { com.quranhub.app.recite.ReciteController.stop(discard = true); reciteOpen = false }
    DisposableEffect(Unit) { onDispose { com.quranhub.app.recite.ReciteController.stop(discard = true) } }
    androidx.activity.compose.BackHandler(enabled = reciteOpen) { closeRecite() }
    // Follow the reciter onto the next page.
    LaunchedEffect(com.quranhub.app.recite.ReciteController.current) {
        val word = com.quranhub.app.recite.ReciteController.current ?: return@LaunchedEffect
        val page = store?.pageOf(word.ayahRef) ?: return@LaunchedEffect
        if (reciteOpen && page != pagerState.currentPage + 1 && !pagerState.isScrollInProgress) pagerState.animateScrollToPage(page - 1)
    }
    LaunchedEffect(store) {
        val (passage, wav) = debugRecite ?: return@LaunchedEffect
        val s = store ?: return@LaunchedEffect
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
        if (!micAsked || resumeTick == 0) return@LaunchedEffect
        micAsked = false
        if (micGranted()) beginRecite(recitePage) else reciteNeedsMic = true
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
    LaunchedEffect(state.keepScreenOn, RecitationController.isPlaying, resumeTick, state.autoScrolling && autoRunning, com.quranhub.app.recite.ReciteController.active) {
        while (true) {
            keepOnView.keepScreenOn = KeepAwake.shouldKeepAwake(
                state.keepScreenOn, readerVisible = true, foreground = true,
                audioPlaying = RecitationController.isPlaying || (state.autoScrolling && autoRunning) || com.quranhub.app.recite.ReciteController.active,
                idleMs = System.currentTimeMillis() - lastTouch,
            )
            delay(30_000)
        }
    }
    DisposableEffect(Unit) { onDispose { keepOnView.keepScreenOn = false } }
    // The status bar hides with the chrome (swipe from the edge shows it briefly), and comes
    // back when leaving the reader.
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(state.readerChrome) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (state.readerChrome) controller?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        else controller?.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        onDispose { controller?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars()) }
    }

    val bookmarkedByPage = remember(bookmarksVersion, riwayah) {
        pack.bookmarks.all(riwayah).groupBy({ it.page }, { it.ayah }).mapValues { it.value.toSet() }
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
                startPage = autoStartPage, riwayah = riwayah, pack = pack,
                speed = state.autoScrollSpeed, running = autoRunning, held = selection != null,
                bottomInset = bottomInset + if (reciting) 72.dp else 0.dp,
                highlight = { page -> selection?.takeIf { it.page == page }?.ayah ?: playing },
                bookmarked = { bookmarkedByPage[it].orEmpty() },
                onRunningChange = { autoRunning = it; lastTouch = System.currentTimeMillis() },
                onSpeedChange = state::updateAutoScrollSpeed,
                onPageInView = { autoPage = it; state.pageShown(riwayah, it) },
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
                LandscapeFit(Modifier.fillMaxSize().padding(bottom = if (reciting) 72.dp else 0.dp)) {
                    Box(Modifier.fillMaxSize().pinchZoom(zoom, panVertically = true).zoomed(zoom)) {
                        MushafPage(
                            page = page, riwayah = riwayah, pack = pack, highlight = highlight,
                            bookmarked = bookmarkedByPage[page].orEmpty(),
                            onTap = { state.readerChrome = !state.readerChrome },
                            onLongPressAyah = { selection = AyahSelection(page, it, pressY[0]) },
                            wordMarks = if (reciteOpen) reciteMarks(store) else emptyMap(),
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

        AnimatedVisibility(
            visible = state.readerChrome && !state.autoScrolling,
            enter = ChromeMotion.enter(fromTop = true),
            exit = ChromeMotion.exit(toTop = true),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopBar(pagerState.currentPage + 1, store?.surahForPage(pagerState.currentPage + 1),
                store?.juzForPage(pagerState.currentPage + 1), onSearch = { state.showsSearch = true },
                onAutoScroll = ::enterAutoScroll,
                onRecite = if (riwayah == Riwayah.Hafs) ::recite else null,
                onSurahTap = { sliderPage = null; quickIndex = true },
                playing = RecitationController.isPlaying && reciting,
                onPlay = {
                    if (RecitationController.isActive && RecitationController.riwayah == riwayah) RecitationController.togglePlayPause()
                    else store?.let { s -> firstAyah(pagerState.currentPage + 1, s)?.let { playFrom(context, it, riwayah, s) } }
                })
        }
        // Under the bottom bar, so the slider stays usable (and undimmed) while the index is open.
        AnimatedVisibility(quickIndex && store != null, enter = fadeIn(), exit = fadeOut()) {
            store?.let { s ->
                SurahQuickIndex(s, pack, riwayah, s.surahForPage(pagerState.currentPage + 1)?.number ?: 1,
                    onOpen = { page -> closeQuickIndex(); scope.launch { pagerState.scrollToPage(page - 1) } },
                    onDismiss = ::closeQuickIndex,
                    followPage = sliderPage, dragging = sliderDragging,
                    onTouch = { indexLinger?.cancel() })
            }
        }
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
                onAgain = { beginRecite(pagerState.currentPage + 1) },
                onClose = ::closeRecite)
        }
        AnimatedVisibility(
            visible = reciting && !reciteOpen,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            MiniPlayer(store, Modifier.padding(bottom = 8.dp), onOpenDownloads = { id ->
                com.quranhub.app.audio.AudioDownloads.pendingReciter = id
                state.tab = com.quranhub.app.Tab.Settings
            })
        }
        AnimatedVisibility(
            visible = state.readerChrome && !state.autoScrolling,
            enter = ChromeMotion.enter(fromTop = false),
            exit = ChromeMotion.exit(toTop = false),
        ) {
            SwipeDownToDismiss(onDismiss = { autoHide?.cancel(); state.readerChrome = false }) {
            PageProgressBar(
                previewPage = state.debugScrubPreview,
                style = state.progressStyle,
                page = pagerState.currentPage + 1,
                progress = progress,
                pack = pack,
                riwayah = riwayah,
                onPageChange = { scope.launch { pagerState.scrollToPage(it - 1) } },
                onScrubbing = { isScrubbing ->
                    scrubbing = isScrubbing
                    autoHide?.cancel()
                    // The chrome stays while the quick index is open.
                    if (!isScrubbing) autoHide = scope.launch { delay(2500); if (!quickIndex) state.readerChrome = false }
                },
                showsBubble = store == null,
                onScrubPage = { p ->
                    if (p != null) {
                        indexLinger?.cancel()
                        sliderPage = p
                        sliderDragging = true
                        quickIndex = true
                    } else {
                        sliderDragging = false
                        indexLinger = scope.launch { delay(2200); closeQuickIndex() }
                    }
                },
            )
            }
        }
        }

    androidx.activity.compose.BackHandler(enabled = quickIndex) { closeQuickIndex() }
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
        AyahSheet(sel, riwayah, pack, state.ayahSheetStyle, startOnTafsir = sheetOpensTafsir,
            onDismiss = { selection = null; sheetOpensTafsir = false })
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
            Modifier.padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp).height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Juz (and the English name in the English UI) at the start, the surah name in the
            // mushaf's calligraphy in the middle, actions at the end.
            Column(Modifier.widthIn(min = 64.dp)) {
                if (surah != null && !com.quranhub.app.ui.isArabicUi()) {
                    Text(surah.nameSimple, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                juz?.let {
                    Text(stringResource(R.string.juz_n, it), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            // Tap the name for the quick surah index.
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                surah?.let {
                    com.quranhub.app.ui.SurahCalligraphy(it.number, it.nameArabic,
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onSurahTap).padding(horizontal = 8.dp),
                        fontSize = 36.sp)
                }
            }
            androidx.compose.material3.IconButton(onClick = onPlay, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    stringResource(if (playing) R.string.pause else R.string.play))
            }
            if (onRecite != null) androidx.compose.material3.IconButton(onClick = onRecite, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Mic, stringResource(R.string.recite_start))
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

/** The sheet for a long-pressed ayah, in the style chosen in Settings › Reading › Ayah long-press. */
@Composable
private fun AyahSheet(selection: AyahSelection, riwayah: Riwayah, pack: DevPack, style: AyahSheetStyle, startOnTafsir: Boolean, onDismiss: () -> Unit) {
    val actions = rememberAyahActions(pack, riwayah, selection.page, selection.ayah)
    when (style) {
        AyahSheetStyle.Card -> AyahCardSheet(pack, actions, startOnTafsir, onDismiss)
        AyahSheetStyle.Study -> StudySheet(pack, actions, onDismiss)
        AyahSheetStyle.Lift -> LiftMenu(pack, actions, selection.anchorY, startOnTafsir, onDismiss)
    }
}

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
