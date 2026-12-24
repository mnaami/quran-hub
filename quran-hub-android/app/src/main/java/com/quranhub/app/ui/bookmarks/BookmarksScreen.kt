package com.quranhub.app.ui.bookmarks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.Bookmark
import com.quranhub.app.data.DevPack
import com.quranhub.app.ui.localized
import com.quranhub.app.ui.isArabicUi
import com.quranhub.app.ui.displayName
import android.text.format.DateUtils

/** Bookmarked ayat, newest first. Tap opens the reader at the ayah; swipe deletes. */
@Composable
fun BookmarksScreen(state: AppState, pack: DevPack, bookmarksVersion: Int, modifier: Modifier = Modifier) {
    val bookmarks = remember(bookmarksVersion) { pack.bookmarks.all() }
    Column(modifier.fillMaxSize()) {
        Text(stringResource(R.string.tab_bookmarks), style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp))
        if (bookmarks.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Icon(Icons.Outlined.BookmarkBorder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp))
                Text(stringResource(R.string.bookmarks_empty_title), style = MaterialTheme.typography.titleMedium)
                // Balanced lines: no lone last word.
                Text(stringResource(R.string.bookmarks_empty_body), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.FilledTonalButton(onClick = { state.tab = com.quranhub.app.Tab.Read }) {
                    Text(stringResource(R.string.open_reader))
                }
            }
            return
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(bookmarks, key = { "${it.riwayah}-${it.ayah.surah}-${it.ayah.ayah}" }) { bookmark ->
                val dismiss = rememberSwipeToDismissBoxState()
                LaunchedEffect(dismiss.currentValue) {
                    if (dismiss.currentValue != SwipeToDismissBoxValue.Settled) {
                        pack.bookmarks.remove(bookmark.ayah, bookmark.riwayah)
                    }
                }
                SwipeToDismissBox(
                    state = dismiss,
                    backgroundContent = {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                            contentAlignment = Alignment.CenterEnd) {
                            Icon(Icons.Outlined.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    },
                ) {
                    // The mushaf being read when it has this riwayah, else the one the bookmark was made in.
                    val mushaf = if (state.riwayah == bookmark.riwayah) state.mushaf else bookmark.mushaf
                    val store = pack.store(mushaf)
                    val page = remember(bookmark, mushaf, store) { bookmark.pageIn(mushaf, store) }
                    BookmarkRow(bookmark, page, store) { state.openPage(page, bookmark.ayah, mushaf) }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun BookmarkRow(bookmark: Bookmark, page: Int, store: com.quranhub.app.data.MushafStore?, onClick: () -> Unit) {
    val surah = store?.surahs?.firstOrNull { it.number == bookmark.ayah.surah }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Filled.Bookmark, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text("${surah?.displayName().orEmpty()} ${bookmark.ayah.surah.localized()}:${bookmark.ayah.ayah.localized()}",
                style = MaterialTheme.typography.titleMedium)
            Text(DateUtils.getRelativeTimeSpanString(bookmark.createdAt).toString(),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (!isArabicUi()) Text(surah?.nameArabic.orEmpty(), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.page_n, page), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
