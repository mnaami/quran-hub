package com.quranhub.app.ui.reader

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.TafsirBook
import com.quranhub.app.data.TafsirEntry
import com.quranhub.app.data.TafsirStore
import com.quranhub.app.data.packs.PackManager

/** The tafsir book the reader chose, remembered across launches; every ayah sheet style shares it. */
class TafsirChoice(private val prefs: android.content.SharedPreferences) {
    var bookId by mutableStateOf(prefs.getString("book", null))
        private set
    val book: TafsirBook get() = TafsirBook.book(bookId)
    fun select(book: TafsirBook) {
        bookId = book.id
        prefs.edit { putString("book", book.id) }
    }
}

@Composable
fun rememberTafsirChoice(): TafsirChoice {
    val context = LocalContext.current
    return remember { TafsirChoice(context.getSharedPreferences("tafsir", android.content.Context.MODE_PRIVATE)) }
}

/** [book]'s entry for [ayah], or null until its pack is installed (re-read once it is). */
@Composable
fun rememberTafsirEntry(book: TafsirBook, ayah: AyahRef): TafsirEntry? {
    val context = LocalContext.current
    val packs = remember { PackManager.get(context) }
    val revision = packs.revision
    return remember(book, ayah, revision) { TafsirStore.entry(book, packs.storage.file(book.fileName, "tafsir"), ayah) }
}

/** The ayah before or after [entry]'s group (or [ayah]), crossing into the next or previous surah. */
fun tafsirNext(store: MushafStore?, entry: TafsirEntry?, ayah: AyahRef, direction: Int): AyahRef? {
    val first = entry?.firstAyah ?: ayah.ayah
    val last = entry?.lastAyah ?: ayah.ayah
    val count = { surah: Int -> store?.surahs?.firstOrNull { it.number == surah }?.versesCount ?: 0 }
    if (direction > 0) {
        if (last < count(ayah.surah)) return AyahRef(ayah.surah, last + 1)
        return if (ayah.surah < 114) AyahRef(ayah.surah + 1, 1) else null
    }
    if (first > 1) return AyahRef(ayah.surah, first - 1)
    if (ayah.surah <= 1) return null
    return AyahRef(ayah.surah - 1, maxOf(count(ayah.surah - 1), 1))
}

/** The tafsir of [ayah]: book chips, the text, previous / next ayah (which move [ayah]). */
@Composable
fun TafsirPanel(ayah: AyahRef, store: MushafStore?, onAyahChange: (AyahRef) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val choice = rememberTafsirChoice()
    val book = choice.book
    val packs = remember { PackManager.get(context) }
    val entry = rememberTafsirEntry(book, ayah)
    fun next(direction: Int) = tafsirNext(store, entry, ayah, direction)

    Column(modifier) {
        BookChips(book) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            choice.select(it)
        }
        Spacer(Modifier.padding(top = 10.dp))
        HorizontalDivider()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (entry != null) EntryText(book, entry) else TafsirDownload(book, packs)
        }
        HorizontalDivider()
        AyahStepButtons(
            onNext = { next(1)?.let { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onAyahChange(it) } },
            hasNext = next(1) != null,
            onPrevious = { next(-1)?.let { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onAyahChange(it) } },
            hasPrevious = next(-1) != null,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun BookChips(selected: TafsirBook, onSelect: (TafsirBook) -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        // Lazy and scrolled to the chosen book, so one far along the bar is in view when the sheet opens.
        val chips = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(selected.id) {
            val i = TafsirBook.all.indexOfFirst { it.id == selected.id }
            if (i >= 0) chips.animateScrollToItem((i - 1).coerceAtLeast(0))
        }
        androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth(), state = chips, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(TafsirBook.all.size) { bi -> val book = TafsirBook.all[bi]
                val on = book.id == selected.id
                Text(
                    book.name,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
                    color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), CircleShape)
                        .clickable { onSelect(book) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun EntryText(book: TafsirBook, entry: TafsirEntry) {
    val quote = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    // Paragraphs in a lazy list: Ibn Kathir runs to 100,000 characters for an ayah.
    val paragraphs = remember(entry, quote) { entry.text.split('\n').map { styled(it, quote) } }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxSize(),
            state = remember(book, entry) { androidx.compose.foundation.lazy.LazyListState() },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (entry.isGroup) item {
                Text(stringResource(R.string.ayahs_explained_together, entry.firstAyah, entry.lastAyah),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(paragraphs.size) { i ->
                SelectionContainer {
                    Text(paragraphs[i], style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 30.sp),
                        textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
                }
            }
            item {
                Text("${book.name} · ${book.author}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

/** Quran quotes (inside ﴿ ﴾) in [quote] style. */
internal fun styled(text: String, quote: SpanStyle): AnnotatedString = buildAnnotatedString {
    var rest = text
    while (true) {
        val open = rest.indexOf('﴿')
        val close = if (open >= 0) rest.indexOf('﴾', open) else -1
        if (open < 0 || close < 0) { append(rest); break }
        append(rest.substring(0, open))
        withStyle(quote) { append(rest.substring(open, close + 1)) }
        rest = rest.substring(close + 1)
    }
}

/** Shown until the book's pack is installed. */
@Composable
internal fun TafsirDownload(book: TafsirBook, packs: PackManager) {
    val context = LocalContext.current
    val info = packs.packInfo(book.packId)
    LaunchedEffect(book.packId) { if (info == null) packs.loadManifest() }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(book.name, style = MaterialTheme.typography.titleMedium)
        Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (val state = packs.state(book.packId)) {
            PackManager.State.Queued, PackManager.State.Retrying -> {
                if (!com.quranhub.app.audio.NetworkMonitor.isOnline) {
                    Text(stringResource(R.string.waiting_for_internet), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                } else {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    if (state == PackManager.State.Retrying) Text(stringResource(R.string.retrying),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            is PackManager.State.Downloading -> LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.width(160.dp))
            else -> {
                if (state is PackManager.State.Failed) {
                    Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center)
                }
                when {
                    info != null -> Button(onClick = { packs.download(info.id, priority = true) }) {
                        Text(stringResource(R.string.download_size, Formatter.formatShortFileSize(context, info.size.toLong())))
                    }
                    packs.loading -> CircularProgressIndicator(Modifier.size(28.dp))
                    else -> Text(stringResource(R.string.tafsir_needs_internet), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Previous / next ayah, in the UI's reading direction: in Arabic next is on the left (as the mushaf turns),
 *  in English next is on the right, like every other forward control there. */
@Composable
internal fun AyahStepButtons(onNext: () -> Unit, hasNext: Boolean, onPrevious: () -> Unit, hasPrevious: Boolean,
                             modifier: Modifier = Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (rtl) {
                TextButton(onClick = onNext, enabled = hasNext) { Icon(Icons.Filled.ChevronLeft, null); Text(stringResource(R.string.next_ayah)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onPrevious, enabled = hasPrevious) { Text(stringResource(R.string.previous_ayah)); Icon(Icons.Filled.ChevronRight, null) }
            } else {
                TextButton(onClick = onPrevious, enabled = hasPrevious) { Icon(Icons.Filled.ChevronLeft, null); Text(stringResource(R.string.previous_ayah)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onNext, enabled = hasNext) { Text(stringResource(R.string.next_ayah)); Icon(Icons.Filled.ChevronRight, null) }
            }
        }
    }
}
