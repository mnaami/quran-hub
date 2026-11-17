package com.quranhub.app.ui.index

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.LayoutStore
import com.quranhub.app.data.SurahInfo
import java.text.Normalizer

/** Surah index from the layout DB, with search by number or name. Tap opens the reader. */
@Composable
fun IndexScreen(state: AppState, store: LayoutStore?, modifier: Modifier = Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.tab_index),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
        )
        if (store == null || store.surahs.isEmpty()) {
            Text(stringResource(R.string.index_unavailable), modifier = Modifier.padding(16.dp))
            return
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        val surahs = remember(query, store) { SurahSearch.filter(store.surahs, query) }
        LazyColumn(Modifier.fillMaxSize()) {
            items(surahs, key = { it.number }) { surah ->
                SurahRow(surah) { surah.startPage?.let(state::openPage) }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun SurahRow(surah: SurahInfo, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = surah.startPage != null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = CircleShape, tonalElevation = 2.dp, modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(surah.number.toString(), style = MaterialTheme.typography.labelMedium)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(surah.nameSimple, style = MaterialTheme.typography.titleMedium)
            val place = stringResource(if (surah.isMadani) R.string.madani else R.string.makki)
            Text(
                "${surah.translatedName} · $place · ${stringResource(R.string.ayat_count, surah.versesCount)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(surah.nameArabic, style = MaterialTheme.typography.titleLarge)
            surah.startPage?.let {
                Text(stringResource(R.string.page_n, it), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Search by number or by Arabic / transliterated / English name (same rules as iOS). */
object SurahSearch {
    fun filter(surahs: List<SurahInfo>, query: String): List<SurahInfo> {
        val q = key(query)
        if (q.isEmpty()) return surahs
        q.toIntOrNull()?.let { n -> return surahs.filter { it.number == n } }
        return surahs.filter { s -> listOf(s.nameArabic, s.nameSimple, s.translatedName).any { key(it).contains(q) } }
    }

    fun key(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace('ة', 'ه').replace('ٱ', 'ا').replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .filter { it.isLetterOrDigit() }
}
