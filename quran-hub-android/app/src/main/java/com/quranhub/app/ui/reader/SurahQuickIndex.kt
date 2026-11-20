@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.quranhub.app.ui.reader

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
 * Quick surah index under the reader's top bar (tap the surah name): the surah list opened at
 * the current surah, and a live preview of the chosen surah's first page; "Open" jumps there.
 * Tapping outside closes it.
 */
@Composable
fun SurahQuickIndex(
    store: MushafStore, pack: DevPack, riwayah: Riwayah, currentSurah: Int,
    onOpen: (page: Int) -> Unit, onDismiss: () -> Unit,
) {
    val surahs = store.surahs
    var chosen by remember { mutableIntStateOf(currentSurah) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (surahs.indexOfFirst { it.number == currentSurah } - 2).coerceAtLeast(0))
    val chosenInfo = surahs.firstOrNull { it.number == chosen }
    val startPage = chosenInfo?.startPage ?: store.pageOfSurah(chosen)

    Box(Modifier.fillMaxSize()) {
        // Scrim: a tap outside closes.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 3.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(top = 72.dp, start = 12.dp, end = 12.dp).widthIn(max = 520.dp).fillMaxWidth()
                .heightIn(max = 380.dp),
        ) {
            Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(state = list, modifier = Modifier.weight(1f).height(360.dp)) {
                    items(surahs, key = { it.number }) { surah ->
                        val selected = surah.number == chosen
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
                                    RoundedCornerShape(12.dp))
                                .clickable { chosen = surah.number }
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
                        if (startPage != null) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                androidx.compose.runtime.key(startPage) {
                                    MushafPage(page = startPage, riwayah = riwayah, pack = pack, highlight = null,
                                        bookmarked = emptySet(), onTap = {}, onLongPressAyah = {})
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
        }
    }
}

private fun MushafStore.pageOfSurah(surah: Int): Int? = pageOf(com.quranhub.app.data.AyahRef(surah, 1))
