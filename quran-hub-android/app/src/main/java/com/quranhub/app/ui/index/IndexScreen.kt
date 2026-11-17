package com.quranhub.app.ui.index

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quranhub.app.AppState
import com.quranhub.app.R
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.quranhub.app.data.Digits
import com.quranhub.app.data.JuzInfo
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.SurahInfo
import com.quranhub.app.ui.localized
import com.quranhub.app.ui.isArabicUi
import com.quranhub.app.ui.displayName
import java.text.Normalizer

/** Surah index from the layout DB, with search by number or name. Tap opens the reader. */
@Composable
fun IndexScreen(state: AppState, store: MushafStore?, modifier: Modifier = Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var showsJuz by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tab_index), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            androidx.compose.material3.IconButton(onClick = { state.showsSearch = true }) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Search, stringResource(R.string.search))
            }
        }
        if (store == null || store.surahs.isEmpty()) {
            Text(stringResource(R.string.index_unavailable), modifier = Modifier.padding(16.dp))
            return
        }
        if (store.juz.isNotEmpty()) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                SegmentedButton(selected = !showsJuz, onClick = { showsJuz = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.surahs)) }
                SegmentedButton(selected = showsJuz, onClick = { showsJuz = true },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.juz)) }
            }
        }
        if (showsJuz) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(store.juz, key = { it.number }) { juz ->
                    JuzRow(juz, store.surahs.firstOrNull { it.number == juz.start.surah }) { state.openPage(juz.startPage) }
                    HorizontalDivider()
                }
            }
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
                Text(surah.number.localized(), style = MaterialTheme.typography.labelMedium)
            }
        }
        val arabicUi = isArabicUi()
        Column(Modifier.weight(1f)) {
            // Arabic UI: the Arabic name is the title and the transliteration is hidden.
            Text(if (arabicUi) surah.nameArabic else surah.nameSimple,
                style = if (arabicUi) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
            val place = stringResource(if (surah.isMadani) R.string.madani else R.string.makki)
            val ayat = pluralStringResource(R.plurals.ayat_count, surah.versesCount, surah.versesCount)
            Text(
                if (arabicUi) "$place · $ayat" else "${surah.translatedName} · $place · $ayat",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            if (!arabicUi) Text(surah.nameArabic, style = MaterialTheme.typography.titleLarge)
            surah.startPage?.let {
                Text(stringResource(R.string.page_n, it), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun JuzRow(juz: JuzInfo, surah: SurahInfo?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(shape = CircleShape, tonalElevation = 2.dp, modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(juz.number.localized(), style = MaterialTheme.typography.labelMedium)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.juz_n, juz.number), style = MaterialTheme.typography.titleMedium)
            surah?.let {
                Text("${it.displayName()} ${juz.start.surah.localized()}:${juz.start.ayah.localized()}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(stringResource(R.string.page_n, juz.startPage), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Search by number or by Arabic / transliterated / English name (same rules as iOS). */
object SurahSearch {
    fun filter(surahs: List<SurahInfo>, query: String): List<SurahInfo> {
        val q = key(query)
        if (q.isEmpty()) return surahs
        Digits.parse(q)?.let { n -> return surahs.filter { it.number == n } }
        return surahs.filter { s -> listOf(s.nameArabic, s.nameSimple, s.translatedName).any { key(it).contains(q) } }
    }

    fun key(text: String): String =
        Normalizer.normalize(Digits.westernize(text).lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace('ة', 'ه').replace('ٱ', 'ا').replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .filter { it.isLetterOrDigit() }
}
