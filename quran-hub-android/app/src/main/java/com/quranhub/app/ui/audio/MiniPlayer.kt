package com.quranhub.app.ui.audio

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quranhub.app.R
import com.quranhub.app.audio.RecitationController
import com.quranhub.app.audio.Reciters
import com.quranhub.app.audio.RepeatOptions
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.Riwayah
import com.quranhub.app.ui.localized
import kotlinx.coroutines.delay

/** Start reciting from [ayah] with the reciter chosen for [riwayah]. */
fun playFrom(context: Context, ayah: AyahRef, riwayah: Riwayah, store: MushafStore?) {
    val reciter = Reciters.selected(context, riwayah) ?: return
    RecitationController.play(context, ayah, reciter, store ?: return)
}

/** First ayah with words on [page]. */
fun firstAyah(page: Int, store: MushafStore): AyahRef? =
    store.page(page)?.lines?.firstNotNullOfOrNull { line ->
        (line as? com.quranhub.app.data.LayoutLine.Words)?.words?.firstOrNull()?.let { AyahRef(it.surah, it.ayah) }
    }

/** Ayat with words on [page], in order; `starts` when the ayah's first word is there. */
fun pageAyahs(page: Int, store: MushafStore): List<com.quranhub.app.audio.SwipeFollow.PageAyah> {
    val out = LinkedHashMap<AyahRef, Boolean>()
    store.page(page)?.lines.orEmpty().filterIsInstance<com.quranhub.app.data.LayoutLine.Words>().forEach { line ->
        line.words.filter { it.charType == "word" }.forEach { w ->
            val ayah = AyahRef(w.surah, w.ayah)
            out[ayah] = (out[ayah] ?: false) || w.wordIndex == 1
        }
    }
    return out.map { (ayah, starts) -> com.quranhub.app.audio.SwipeFollow.PageAyah(ayah, starts) }
}

/** [ayah] has words on [page]. */
fun pageContains(page: Int, store: MushafStore, ayah: AyahRef): Boolean =
    store.page(page)?.lines.orEmpty().any { line ->
        line is com.quranhub.app.data.LayoutLine.Words && line.words.any { it.surah == ayah.surah && it.ayah == ayah.ayah }
    }

/** Floating player: what is playing, previous / play-pause / next, stop; tap for options. */
@Composable
fun MiniPlayer(store: MushafStore?, modifier: Modifier = Modifier) {
    val ayah = RecitationController.currentAyah ?: return
    val reciter = RecitationController.reciter ?: return
    val locale = LocalConfiguration.current.locales[0]
    var showsOptions by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(32.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = modifier.padding(horizontal = 12.dp).fillMaxWidth(),
    ) {
        run {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clickable { showsOptions = true }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        // Mark the paragraph direction, or the Arabic surah name flips the English line.
                        Text("${if (locale.language == "ar") "\u200F" else "\u200E"}${store?.surahName(ayah.surah).orEmpty()} · ${stringResource(R.string.ayah_n, ayah.ayah)}",
                            style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(reciter.name(locale), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // Media controls keep their usual left-to-right order.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { RecitationController.previous() }) {
                    Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous_ayah))
                }
                IconButton(onClick = { RecitationController.togglePlayPause() }) {
                    if (RecitationController.isBuffering && RecitationController.isPlaying) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (RecitationController.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            stringResource(if (RecitationController.isPlaying) R.string.pause else R.string.play),
                            Modifier.size(30.dp),
                        )
                    }
                }
                IconButton(onClick = { RecitationController.next() }) {
                    Icon(Icons.Filled.SkipNext, stringResource(R.string.next_ayah))
                }
                IconButton(onClick = { RecitationController.stop() }) {
                    Icon(Icons.Filled.Close, stringResource(R.string.stop), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                } }
            }
        }
    }
    if (showsOptions) RecitationOptionsSheet(store, onDismiss = { showsOptions = false })
}

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f)
private val REPEATS = listOf(1, 2, 3, 5, 10, RepeatOptions.FOREVER)
private val SLEEP_MINUTES = listOf(5, 10, 15, 30, 45, 60)

/** Reciter, speed, repeat and sleep timer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecitationOptionsSheet(store: MushafStore?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val riwayah = RecitationController.riwayah ?: return
    val options = RecitationController.options
    val current = RecitationController.currentAyah
    fun count(surah: Int) = store?.surahs?.firstOrNull { it.number == surah }?.versesCount ?: 1

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recitation), style = MaterialTheme.typography.titleLarge)

            Header(R.string.reciter)
            Reciters.forRiwayah(context, riwayah).forEach { reciter ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        Reciters.select(context, reciter)
                        val ayah = RecitationController.currentAyah
                        val wasPlaying = RecitationController.isPlaying
                        if (ayah != null && store != null) {
                            RecitationController.play(context, ayah, reciter, store)
                            if (!wasPlaying) RecitationController.pause()
                        }
                    }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(reciter.name(locale), Modifier.weight(1f))
                    if (reciter.id == RecitationController.reciter?.id) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            HorizontalDivider()

            Header(R.string.speed)
            Chips(SPEEDS, RecitationController.speed, { "${if (it % 1f == 0f) it.toInt() else it}×" }) { RecitationController.changeSpeed(it) }

            Header(R.string.repeat_each_ayah)
            Chips(REPEATS, options.ayahTimes, { timesLabel(context, it) }) { RecitationController.changeOptions(options.copy(ayahTimes = it)) }

            Header(R.string.repeat_range)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(options.range == null, { RecitationController.changeOptions(options.copy(range = null)) },
                    { Text(stringResource(R.string.off)) })
                FilterChip(
                    options.range != null && current != null && options.range.first == AyahRef(current.surah, 1) &&
                        options.range.second == AyahRef(current.surah, count(current.surah)),
                    {
                        current?.let {
                            RecitationController.changeOptions(options.copy(range = AyahRef(it.surah, 1) to AyahRef(it.surah, count(it.surah))))
                        }
                    },
                    { Text(stringResource(R.string.this_surah)) },
                )
                FilterChip(
                    options.range != null && current != null && !(options.range.first.ayah == 1 && options.range.second.ayah == count(current.surah)),
                    {
                        current?.let {
                            RecitationController.changeOptions(options.copy(range = it to AyahRef(it.surah, minOf(it.ayah + 4, count(it.surah)))))
                        }
                    },
                    { Text(stringResource(R.string.custom)) },
                )
            }
            options.range?.let { range ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.from_ayah, range.first.ayah), Modifier.weight(1f))
                    TextButton({ if (range.first.ayah > 1) RecitationController.changeOptions(options.copy(range = AyahRef(range.first.surah, range.first.ayah - 1) to range.second)) }) { Text("−") }
                    TextButton({ if (range.first.ayah < range.second.ayah) RecitationController.changeOptions(options.copy(range = AyahRef(range.first.surah, range.first.ayah + 1) to range.second)) }) { Text("+") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.to_ayah, range.second.ayah), Modifier.weight(1f))
                    TextButton({ if (range.second.ayah > range.first.ayah) RecitationController.changeOptions(options.copy(range = range.first to AyahRef(range.second.surah, range.second.ayah - 1))) }) { Text("−") }
                    TextButton({ if (range.second.ayah < count(range.second.surah)) RecitationController.changeOptions(options.copy(range = range.first to AyahRef(range.second.surah, range.second.ayah + 1))) }) { Text("+") }
                }
                Chips(REPEATS, options.rangeTimes, { timesLabel(context, it) }) { RecitationController.changeOptions(options.copy(rangeTimes = it)) }
            }

            Header(R.string.sleep_timer)
            val sleepAt = RecitationController.sleepAt
            Chips(listOf<Int?>(null) + SLEEP_MINUTES, if (sleepAt == null) null else -1,
                { if (it == null) context.getString(R.string.off) else context.getString(R.string.n_min, it) }) {
                RecitationController.setSleepTimer(it)
            }
            if (sleepAt != null) {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(sleepAt) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
                val left = ((sleepAt - now) / 1000).coerceAtLeast(0)
                Text(stringResource(R.string.stops_in, "%d:%02d".format(left / 60, left % 60)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun timesLabel(context: Context, times: Int) = when (times) {
    RepeatOptions.FOREVER -> context.getString(R.string.forever)
    1 -> context.getString(R.string.once)
    else -> context.resources.getQuantityString(R.plurals.n_times, times, times)
}

@Composable
private fun Header(text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun <T> Chips(values: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { value -> FilterChip(value == selected, { onSelect(value) }, { Text(label(value)) }) }
    }
}

@Composable
private fun Modifier.horizontalScrollCompat(): Modifier =
    this.then(Modifier.horizontalScroll(rememberScrollState()))
