@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.quranhub.app.ui.reader

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.Riwayah
import com.quranhub.app.ui.SurahCalligraphy
import com.quranhub.app.ui.isArabicUi
import com.quranhub.app.ui.localized
import com.quranhub.app.ui.theme.LocalPageStyle

/**
 * Quick surah index under the reader's top bar (tap the surah name and page line), with the page slider along its
 * bottom edge:
 * the surah list opened at the current surah, and a live preview of the chosen surah's first
 * page; "Open" jumps there. Tapping outside closes it.
 *
 * With [followPage] (the page under the finger on the slider) the index follows the slider:
 * the surah of that page is highlighted and scrolled to the middle of the list, and the preview
 * shows that very page. Tapping a surah in the list takes over until the slider moves again.
 */
@Composable
fun SurahQuickIndex(
    store: MushafStore, pack: DevPack, riwayah: Riwayah, currentSurah: Int,
    onOpen: (page: Int) -> Unit, onDismiss: () -> Unit,
    followPage: Int? = null,
    /** The finger is still on the slider: the dimming steps back so the page stays visible. */
    dragging: Boolean = false,
    /** Any touch on the card (so a lingering card stays open). */
    onTouch: () -> Unit = {},
    /** Along the card's bottom edge: the page slider. */
    footer: (@Composable () -> Unit)? = null,
) {
    val surahs = store.surahs
    val startSurah = followPage?.let { store.surahForPage(it)?.number } ?: currentSurah
    var chosen by remember { mutableIntStateOf(startSurah) }
    /** A page picked on the slider; null when a surah was picked in the list. */
    var pickedPage by remember { mutableStateOf(followPage) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (surahs.indexOfFirst { it.number == startSurah } - 3).coerceAtLeast(0))
    /** The surah the list is moving to. Separate from the page, so a new page in the same surah can't cancel the scroll. */
    var scrollTarget by remember { mutableStateOf<Int?>(null) }
    /** The last tapped row: surah number, time. */
    val lastTap = remember { longArrayOf(0, 0) }
    LaunchedEffect(followPage) {
        val page = followPage ?: return@LaunchedEffect
        pickedPage = page
        val surah = store.surahForPage(page)?.number ?: return@LaunchedEffect
        if (surah != chosen) {
            chosen = surah
            scrollTarget = surah
        }
    }
    LaunchedEffect(scrollTarget) {
        val surah = scrollTarget ?: return@LaunchedEffect
        val index = surahs.indexOfFirst { it.number == surah }
        if (index < 0) return@LaunchedEffect
        val top = (index - 3).coerceAtLeast(0)
        // Glide to a nearby row; when the finger has outrun the list, jump so it never lags.
        if (kotlin.math.abs(top - list.firstVisibleItemIndex) <= 4) list.animateScrollToItem(top)
        else list.scrollToItem(top)
    }
    val chosenInfo = surahs.firstOrNull { it.number == chosen }
    val startPage = pickedPage ?: chosenInfo?.startPage ?: store.pageOfSurah(chosen)
    // While scrubbing fast the preview catches up once the finger slows (a page is costly to lay out).
    var previewPage by remember { mutableStateOf(startPage) }
    LaunchedEffect(startPage) { if (startPage != previewPage) { delay(45); previewPage = startPage } }
    val scrimAlpha by animateFloatAsState(if (dragging) 0.06f else 0.18f, label = "scrim")

    Box(Modifier.fillMaxSize()) {
        // Scrim: a tap outside closes.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrimAlpha))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 3.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(top = 72.dp, start = 12.dp, end = 12.dp).widthIn(max = 520.dp).fillMaxWidth()
                .heightIn(max = if (footer != null) 470.dp else 380.dp)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) onTouch()
                        }
                    }
                },
        ) {
            Column {
            Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(state = list, modifier = Modifier.weight(1f).height(if (footer != null) 320.dp else 360.dp)) {
                    items(surahs, key = { it.number }) { surah ->
                        val selected = surah.number == chosen
                        val rowColor by animateColorAsState(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent, label = "row")
                        Row(
                            Modifier.fillMaxWidth()
                                .background(rowColor, RoundedCornerShape(12.dp))
                                .clickable {
                                    // One tap previews at once; a second tap on the same row opens the surah.
                                    val now = android.os.SystemClock.uptimeMillis()
                                    val isDouble = lastTap[0] == surah.number.toLong() && now - lastTap[1] < 350
                                    lastTap[0] = surah.number.toLong(); lastTap[1] = now
                                    chosen = surah.number; pickedPage = null; scrollTarget = null
                                    if (isDouble) (surah.startPage ?: store.pageOfSurah(surah.number))?.let(onOpen)
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(surah.number.localized(), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
                            Column(Modifier.weight(1f)) {
                                SurahCalligraphy(surah.number, surah.nameArabic, fontSize = 26.sp)
                                if (!isArabicUi()) Text(surah.nameSimple, style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            (surah.startPage ?: store.pageOfSurah(surah.number))?.let {
                                Text(it.localized(), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                // Preview of the chosen surah's first page.
                Column(Modifier.width(132.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val paper = LocalPageStyle.current
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1f / 1.62f)
                            .background(paper.background, RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            // Look only: taps don't reach the page.
                            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
                    ) {
                        Crossfade(previewPage, animationSpec = tween(140), label = "preview") { shownPage ->
                          if (shownPage != null) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                androidx.compose.runtime.key(shownPage) {
                                    MushafPage(page = shownPage, riwayah = riwayah, pack = pack, highlight = null,
                                        bookmarked = emptySet(), onTap = {}, onLongPressAyah = {})
                                }
                            }
                          }
                        }
                    }
                    FilledTonalButton(onClick = { startPage?.let(onOpen) }, enabled = startPage != null,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.open_page, (startPage ?: 1).localized()), maxLines = 1)
                    }
                }
            }
            if (footer != null) {
                androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Box(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp)) { footer() }
            }
            }
        }
    }
}

private fun MushafStore.pageOfSurah(surah: Int): Int? = pageOf(com.quranhub.app.data.AyahRef(surah, 1))
