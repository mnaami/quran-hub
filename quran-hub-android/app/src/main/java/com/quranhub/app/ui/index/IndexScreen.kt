package com.quranhub.app.ui.index

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.Digits
import com.quranhub.app.data.JuzInfo
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.SurahInfo
import com.quranhub.app.ui.localized
import com.quranhub.app.ui.isArabicUi
import com.quranhub.app.ui.displayName
import java.text.Normalizer

/** Index colours: iOS fills for the controls, a muted gold for the number stars. */
private class IndexColors(val fill: Color, val selected: Color, val separator: Color, val secondary: Color, val star: Color)

@Composable
private fun indexColors(): IndexColors =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        IndexColors(Color(0x3D767680), Color(0xFF636366), Color(0x73545458), Color(0xFF8D8D93), Color(0xFFD2B377))
    } else {
        IndexColors(Color(0x1F767680), Color.White, Color(0x2E3C3C43), Color(0xFF8A8A8E), Color(0xFF8A6A2F))
    }

/**
 * Surah index from the layout DB, with search by number or name. Tap opens the reader.
 * Surah names are drawn in the mushaf's surah-header calligraphy (sura_names.ttf),
 * numbers sit in an eight-point star; controls are drawn like iOS, as in Settings.
 */
@Composable
fun IndexScreen(state: AppState, store: MushafStore?, modifier: Modifier = Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var showsJuz by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val namesFont = remember { DevPack.get(context).surahNamesTypeface?.let { FontFamily(it) } }
    val colors = indexColors()
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tab_index), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { state.showsSearch = true }) {
                Icon(Icons.Outlined.Search, stringResource(R.string.search))
            }
        }
        if (store == null || store.surahs.isEmpty()) {
            Text(stringResource(R.string.index_unavailable), modifier = Modifier.padding(16.dp))
            return
        }
        if (store.juz.isNotEmpty()) {
            Segmented(listOf(stringResource(R.string.surahs), stringResource(R.string.juz)), if (showsJuz) 1 else 0, colors,
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { showsJuz = it == 1 }
        }
        if (showsJuz) {
            LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
                items(store.juz, key = { it.number }) { juz ->
                    JuzRow(juz, store.surahs.firstOrNull { it.number == juz.start.surah }, colors) { state.openPage(juz.startPage) }
                }
            }
            return
        }
        SearchField(query, { query = it }, stringResource(R.string.search_hint), colors,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        val surahs = remember(query, store) { SurahSearch.filter(store.surahs, query) }
        LazyColumn(Modifier.fillMaxSize()) {
            items(surahs, key = { it.number }) { surah ->
                SurahRow(surah, namesFont, colors) { surah.startPage?.let(state::openPage) }
            }
        }
    }
}

/** iOS segmented control: a grey track with the selected segment on a raised pill. */
@Composable
private fun Segmented(labels: List<String>, selected: Int, colors: IndexColors, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(colors.fill).padding(2.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(30.dp)
                    .then(if (on) Modifier.shadow(2.dp, RoundedCornerShape(7.dp)).background(colors.selected, RoundedCornerShape(7.dp)) else Modifier)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

/** iOS search field: a filled rounded box with a magnifier and a clear button. */
@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, colors: IndexColors, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(10.dp)).background(colors.fill).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Search, null, tint = colors.secondary, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = colors.secondary, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(Icons.Filled.Cancel, stringResource(R.string.clear), tint = colors.secondary,
                modifier = Modifier.size(18.dp).clickable { onChange("") })
        }
    }
}

/** The number inside an eight-point star (two overlapping squares), as on mushaf index pages. */
@Composable
private fun StarBadge(number: Int, colors: IndexColors) {
    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(36.dp)) {
            val side = size.minDimension * 0.66f
            val topLeft = Offset((size.width - side) / 2, (size.height - side) / 2)
            val stroke = Stroke(width = 1.2.dp.toPx())
            drawRoundRect(colors.star, topLeft, Size(side, side), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
            rotate(45f) {
                drawRoundRect(colors.star, topLeft, Size(side, side), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
            }
        }
        Text(number.localized(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Hairline under a row, inset to where the row's text starts (iOS list separator). */
@Composable
private fun Separator(colors: IndexColors) {
    Box(Modifier.fillMaxWidth().padding(start = 64.dp).height(0.5.dp).background(colors.separator))
}

@Composable
private fun SurahRow(surah: SurahInfo, namesFont: FontFamily?, colors: IndexColors, onClick: () -> Unit) {
    val arabicUi = isArabicUi()
    Column(Modifier.fillMaxWidth().clickable(enabled = surah.startPage != null, onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StarBadge(surah.number, colors)
            val place = stringResource(if (surah.isMadani) R.string.madani else R.string.makki)
            val ayat = pluralStringResource(R.plurals.ayat_count, surah.versesCount, surah.versesCount)
            if (arabicUi) {
                // Arabic UI: only the Arabic name.
                Column(Modifier.weight(1f)) {
                    SurahCalligraphy(surah, namesFont)
                    Text("$place · $ayat", style = MaterialTheme.typography.bodySmall, color = colors.secondary)
                }
                // Labelled like the English rows ("صفحة ٥٠"), so it doesn't read as a stray number at the edge.
                surah.startPage?.let {
                    Text(stringResource(R.string.page_n, it), style = MaterialTheme.typography.bodySmall, color = colors.secondary)
                }
            } else {
                // Other languages: the transliterated name on the left, the Arabic on the right.
                Column(Modifier.weight(1f)) {
                    Text(surah.nameSimple, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$place · $ayat", style = MaterialTheme.typography.bodySmall, color = colors.secondary, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    SurahCalligraphy(surah, namesFont)
                    surah.startPage?.let {
                        Text(stringResource(R.string.page_n, it), style = MaterialTheme.typography.bodySmall, color = colors.secondary)
                    }
                }
            }
        }
        Separator(colors)
    }
}

/** The surah's title in the mushaf calligraphy: the font turns "001".."114" into it. */
@Composable
private fun SurahCalligraphy(surah: SurahInfo, namesFont: FontFamily?) {
    if (namesFont != null) {
        Text(String.format(java.util.Locale.ROOT, "%03d", surah.number), fontFamily = namesFont,
            fontSize = 34.sp, lineHeight = 40.sp, maxLines = 1,
            modifier = Modifier.semantics { contentDescription = surah.nameArabic })
    } else {
        Text(surah.nameArabic, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun JuzRow(juz: JuzInfo, surah: SurahInfo?, colors: IndexColors, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StarBadge(juz.number, colors)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.juz_n, juz.number), style = MaterialTheme.typography.titleMedium)
                surah?.let {
                    Text("${it.displayName()} ${juz.start.surah.localized()}:${juz.start.ayah.localized()}",
                        style = MaterialTheme.typography.bodySmall, color = colors.secondary)
                }
            }
            Text(stringResource(R.string.page_n, juz.startPage), style = MaterialTheme.typography.bodySmall, color = colors.secondary)
        }
        Separator(colors)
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
