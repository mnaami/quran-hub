package com.quranhub.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutStore
import com.quranhub.app.ui.theme.LocalPaperColor

/**
 * Full-screen mushaf reader. Pages turn right to left like a printed mushaf
 * whatever the UI language: the pager is laid out left to right with
 * reverseLayout, so page 1 is on the right. A tap shows or hides the page bar.
 */
@Composable
fun ReaderScreen(state: AppState, pack: DevPack, modifier: Modifier = Modifier) {
    val pagerState = rememberPagerState(initialPage = state.lastPage - 1) { LayoutStore.PAGE_COUNT }
    var showsChrome by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { state.pageShown(it + 1) }
    }
    LaunchedEffect(state.requestId) {
        if (state.requestId > 0) pagerState.scrollToPage(state.requestedPage - 1)
    }

    Box(
        modifier
            .fillMaxSize()
            .background(LocalPaperColor.current)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                showsChrome = !showsChrome
            },
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            HorizontalPager(
                state = pagerState,
                reverseLayout = true,
                beyondViewportPageCount = 1,
                key = { it },
                modifier = Modifier.fillMaxSize(),
            ) { index ->
                MushafPage(page = index + 1, pack = pack)
            }
        }
        if (showsChrome) {
            val page = pagerState.currentPage + 1
            val store = pack.store
            Surface(
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 3.dp,
                shadowElevation = 4.dp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            ) {
                val surah = store?.surahForPage(page)?.nameArabic.orEmpty()
                val juz = store?.juzForPage(page)
                Text(
                    text = listOfNotNull(
                        surah.ifEmpty { null },
                        juz?.let { stringResource(R.string.juz_n, it) },
                        stringResource(R.string.page_of, page, LayoutStore.PAGE_COUNT),
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
    }
}
