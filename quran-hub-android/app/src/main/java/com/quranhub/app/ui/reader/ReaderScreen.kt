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
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Search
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

private data class AyahSelection(val page: Int, val ayah: AyahRef)

/** Debug: `--es debug.tafsir 2:3` (set by MainActivity) opens that ayah's tafsir once. */
var debugTafsir: AyahRef? = null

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
    val keepOnView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(state.keepScreenOn, RecitationController.isPlaying, resumeTick, state.autoScrolling && autoRunning) {
        while (true) {
            keepOnView.keepScreenOn = KeepAwake.shouldKeepAwake(
                state.keepScreenOn, readerVisible = true, foreground = true,
                audioPlaying = RecitationController.isPlaying || (state.autoScrolling && autoRunning), idleMs = System.currentTimeMillis() - lastTouch,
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
    Box(Modifier.fillMaxSize().background(paper)) {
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
                onLongPressAyah = { page, ayah -> selection = AyahSelection(page, ayah) },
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
                            onLongPressAyah = { selection = AyahSelection(page, it) },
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
                playing = RecitationController.isPlaying && reciting,
                onPlay = {
                    if (RecitationController.isActive && RecitationController.riwayah == riwayah) RecitationController.togglePlayPause()
                    else store?.let { s -> firstAyah(pagerState.currentPage + 1, s)?.let { playFrom(context, it, riwayah, s) } }
                })
        }
        Column(
            // Narrower on wide screens (landscape), centred.
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset).widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        AnimatedVisibility(
            visible = reciting,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            MiniPlayer(store, Modifier.padding(bottom = 8.dp))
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
                onScrubbing = { scrubbing ->
                    autoHide?.cancel()
                    if (!scrubbing) autoHide = scope.launch { delay(2500); state.readerChrome = false }
                },
            )
            }
        }
        }
    }

    LaunchedEffect(store) {
        val ayah = debugTafsir ?: return@LaunchedEffect
        val page = store?.pageOf(ayah) ?: return@LaunchedEffect
        debugTafsir = null
        pagerState.scrollToPage(page - 1)
        sheetOpensTafsir = true
        selection = AyahSelection(page, ayah)
    }
    selection?.let { sel ->
        AyahSheet(sel, riwayah, pack, startOnTafsir = sheetOpensTafsir,
            onDismiss = { selection = null; sheetOpensTafsir = false })
    }
}

@Composable
private fun TopBar(page: Int, surah: com.quranhub.app.data.SurahInfo?, juz: Int?, onSearch: () -> Unit, onAutoScroll: () -> Unit, playing: Boolean, onPlay: () -> Unit) {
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
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                surah?.let { com.quranhub.app.ui.SurahCalligraphy(it.number, it.nameArabic, fontSize = 36.sp) }
            }
            androidx.compose.material3.IconButton(onClick = onPlay, modifier = Modifier.padding(start = 4.dp).size(32.dp)) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    stringResource(if (playing) R.string.pause else R.string.play))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AyahSheet(selection: AyahSelection, riwayah: Riwayah, pack: DevPack, startOnTafsir: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val store = pack.store(riwayah)
    // The shown ayah: the tafsir's next / previous buttons move it.
    var ayah by remember { mutableStateOf(selection.ayah) }
    // Tafsir text uses Hafs ayah numbers; Warsh numbering differs, so Warsh has none yet.
    val offersTafsir = riwayah == Riwayah.Hafs
    var onTafsir by remember { mutableStateOf(startOnTafsir && offersTafsir) }
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = onTafsir)
    val scope = rememberCoroutineScope()
    val words = remember(ayah, riwayah) { store?.ayahWords(ayah).orEmpty() }
    val text = AyahText.copyText(words, ayah, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
    var isBookmarked by remember(ayah) { mutableStateOf(pack.bookmarks.isBookmarked(ayah, riwayah)) }
    var copied by remember(ayah) { mutableStateOf(false) }
    val shareTitle = stringResource(R.string.share)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)
                .then(if (onTafsir) Modifier.fillMaxHeight(0.92f) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text("سورة ${store?.surahName(ayah.surah).orEmpty()}", style = MaterialTheme.typography.titleLarge)
            }
            Text(stringResource(R.string.ayah_n, ayah.ayah), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (offersTafsir) {
                androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to R.string.actions, true to R.string.tafsir).forEachIndexed { i, (tafsir, label) ->
                        SegmentedButton(
                            selected = onTafsir == tafsir,
                            onClick = {
                                onTafsir = tafsir
                                if (tafsir) scope.launch { sheetState.expand() }
                            },
                            shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, 2),
                            icon = {},
                        ) { Text(stringResource(label)) }
                    }
                }
            }
            if (onTafsir) {
                TafsirPanel(ayah, store, onAyahChange = { ayah = it }, modifier = Modifier.weight(1f))
                return@Column
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Text(words.joinToString(" "), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SheetAction(R.string.play_from_here, { Icon(Icons.Filled.PlayArrow, null) }, Modifier.weight(1f)) {
                    playFrom(context, ayah, riwayah, store)
                    onDismiss()
                }
                SheetAction(
                    if (copied) R.string.copied else R.string.copy,
                    { Icon(if (copied) Icons.Filled.Check else Icons.Outlined.ContentCopy, null) },
                    Modifier.weight(1f),
                ) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("ayah", text))
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    copied = true
                }
                SheetAction(R.string.share, { Icon(Icons.Outlined.Share, null) }, Modifier.weight(1f)) {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
                    context.startActivity(Intent.createChooser(send, shareTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                SheetAction(
                    if (isBookmarked) R.string.remove_bookmark else R.string.bookmark,
                    { Icon(if (isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, null) },
                    Modifier.weight(1f),
                ) {
                    isBookmarked = pack.bookmarks.toggle(ayah, selection.page, riwayah)
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
            }
        }
    }
}

@Composable
private fun SheetAction(label: Int, icon: @Composable () -> Unit, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, shape = RoundedCornerShape(16.dp), modifier = modifier.height(72.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            icon()
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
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
