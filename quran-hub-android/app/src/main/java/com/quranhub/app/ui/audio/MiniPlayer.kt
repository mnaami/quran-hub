package com.quranhub.app.ui.audio

import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import kotlinx.coroutines.launch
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.unit.sp
import com.quranhub.app.R
import com.quranhub.app.audio.PlaybackError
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

/** The ayat of [page], from its first to its last (it may span two surahs), for "repeat this page". */
fun pageRange(page: Int, store: MushafStore): Pair<AyahRef, AyahRef>? {
    val ayahs = pageAyahs(page, store)
    if (ayahs.isEmpty()) return null
    return ayahs.first().ayah to ayahs.last().ayah
}

/** [ayah] has words on [page]. */
fun pageContains(page: Int, store: MushafStore, ayah: AyahRef): Boolean =
    store.page(page)?.lines.orEmpty().any { line ->
        line is com.quranhub.app.data.LayoutLine.Words && line.words.any { it.surah == ayah.surah && it.ayah == ayah.ayah }
    }

/** Debug: `--ez debug.recitationOptions true` (set by MainActivity) opens the options sheet once. */
var debugOpenOptions = false

/** Floating player: what is playing, previous / play-pause / next, stop; tap for options. */
@Composable
fun MiniPlayer(store: MushafStore?, modifier: Modifier = Modifier, onOpenDownloads: ((String) -> Unit)? = null) {
    val ayah = RecitationController.currentAyah ?: return
    val reciter = RecitationController.reciter ?: return
    val locale = LocalConfiguration.current.locales[0]
    var showsOptions by remember { mutableStateOf(debugOpenOptions.also { debugOpenOptions = false }) }

    Surface(
        shape = RoundedCornerShape(32.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = modifier.padding(horizontal = 12.dp).fillMaxWidth(),
    ) {
        Column {
            PlaybackNotice(onDownloads = onOpenDownloads?.let { open -> { open(reciter.id) } })
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clickable { showsOptions = true }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    // The English name on the left and the Arabic name (mushaf calligraphy) on the
                    // right, whatever the UI language.
                    val info = store?.surahs?.firstOrNull { it.number == ayah.surah }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(info?.nameSimple.orEmpty(), style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val speed = RecitationController.speed
                                // Paragraph direction of the UI language, so an Arabic reciter name reads right.
                                CompositionLocalProvider(LocalLayoutDirection provides if (locale.language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr) {
                                    Text(
                                        "${if (locale.language == "ar") "\u200F" else "\u200E"}${stringResource(R.string.ayah_n, ayah.ayah)} · ${reciter.name(locale)}" +
                                            if (speed == 1f) "" else " · " + speedLabel(speed, locale),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            info?.let {
                                com.quranhub.app.ui.SurahCalligraphy(it.number, it.nameArabic, Modifier.padding(start = 8.dp), fontSize = 36.sp)
                            }
                        }
                    }
                }
                // Media controls keep their usual left-to-right order.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { RecitationController.togglePlayPause() }) {
                    if (RecitationController.isBuffering && RecitationController.wantsToPlay) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (RecitationController.wantsToPlay) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            stringResource(if (RecitationController.wantsToPlay) R.string.pause else R.string.play),
                            Modifier.size(30.dp),
                        )
                    }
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

/** Above the controls: no internet / server unreachable / slow connection, with Retry and the offline hint. */
@Composable
private fun PlaybackNotice(onDownloads: (() -> Unit)?) {
    val error = RecitationController.error
    val message = when {
        error == PlaybackError.Offline -> R.string.audio_no_internet
        error == PlaybackError.ServerUnreachable -> R.string.audio_server_unreachable
        error == PlaybackError.Other -> R.string.audio_cant_play
        RecitationController.isSlow -> R.string.audio_slow
        else -> return
    }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(message), style = MaterialTheme.typography.bodySmall,
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f))
            if (error != null) TextButton(onClick = { RecitationController.retry() }) { Text(stringResource(R.string.retry)) }
        }
        if (error == PlaybackError.Offline && onDownloads != null) {
            Text(stringResource(R.string.audio_download_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onDownloads).padding(vertical = 4.dp))
        }
    }
}

/** Same yellow as the iOS system star. */
private val FavoriteStar = Color(0xFFF5B400)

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
    // The ayat of the page the playing ayah is on.
    val pageRange = if (store != null && current != null) store.pageOf(current)?.let { pageRange(it, store) } else null
    val range = options.range
    val isPage = range != null && range == pageRange && options.rangeIsPage
    val isSurah = range != null && !isPage && range.first.surah == range.second.surah && range.first.ayah == 1 &&
        range.second.ayah == count(range.first.surah)
    val isCustom = range != null && !isSurah && !isPage

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recitation), style = MaterialTheme.typography.titleLarge)

            // Only reciters of the mushaf's riwayah, so the audio matches the text.
            Text(
                stringResource(R.string.reciter) + " · " + stringResource(if (riwayah == Riwayah.Warsh) R.string.warsh else R.string.hafs),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
            var favorites by remember { mutableStateOf(Reciters.favorites(context)) }
            val haptics = LocalHapticFeedback.current
            Reciters.favoritesFirst(Reciters.forRiwayah(context, riwayah), favorites) { it.id }.forEach { reciter -> key(reciter.id) {
                val isFavorite = reciter.id in favorites
                Row(
                    Modifier.fillMaxWidth().clickable {
                        Reciters.select(context, reciter)
                        val ayah = RecitationController.currentAyah
                        val wasPlaying = RecitationController.isPlaying
                        if (ayah != null && store != null) {
                            RecitationController.play(context, ayah, reciter, store)
                            if (!wasPlaying) RecitationController.pause()
                        }
                    }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(reciter.name(locale), Modifier.weight(1f))
                    if (reciter.id == RecitationController.reciter?.id) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                    // The star pins the reciter to the top of the list.
                    IconButton({
                        favorites = Reciters.toggleFavorite(context, reciter)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }) {
                        Icon(
                            if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            stringResource(if (isFavorite) R.string.remove_from_favorites else R.string.add_to_favorites),
                            tint = if (isFavorite) FavoriteStar else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                }
            } }
            RecitationController.reciter?.let { Reciters.timings(context, it) }?.untimed?.takeIf { it.isNotEmpty() }?.let {
                Text(stringResource(R.string.reciter_untimed_surahs, it.size), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()

            Header(R.string.speed)
            SpeedControl(RecitationController.speed) { RecitationController.changeSpeed(it) }

            Header(R.string.repeat_each_ayah)
            Chips(REPEATS, options.ayahTimes, { timesLabel(context, it) }) { RecitationController.changeOptions(options.copy(ayahTimes = it)) }

            Header(R.string.repeat_range)
            Row(Modifier.fillMaxWidth().horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(options.range == null, { RecitationController.changeOptions(options.copy(range = null, rangeIsPage = false)) },
                    { Text(stringResource(R.string.off)) })
                if (pageRange != null) {
                    FilterChip(isPage, { RecitationController.changeOptions(options.copy(range = pageRange, rangeIsPage = true)) },
                        { Text(stringResource(R.string.this_page)) })
                }
                FilterChip(
                    isSurah,
                    {
                        current?.let {
                            RecitationController.changeOptions(options.copy(range = AyahRef(it.surah, 1) to AyahRef(it.surah, count(it.surah)), rangeIsPage = false))
                        }
                    },
                    { Text(stringResource(R.string.this_surah)) },
                )
                FilterChip(
                    isCustom,
                    {
                        current?.let {
                            RecitationController.changeOptions(options.copy(range = it to AyahRef(it.surah, minOf(it.ayah + 4, count(it.surah))), rangeIsPage = false))
                        }
                    },
                    { Text(stringResource(R.string.custom)) },
                )
            }
            options.range?.let { range ->
                // From/to steppers only for a custom range (one surah), as on iOS.
                if (isCustom) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.from_ayah, range.first.ayah), Modifier.weight(1f))
                    TextButton({ if (range.first.ayah > 1) RecitationController.changeOptions(options.copy(range = AyahRef(range.first.surah, range.first.ayah - 1) to range.second)) }) { Text("−") }
                    TextButton({ if (range.first.ayah < range.second.ayah) RecitationController.changeOptions(options.copy(range = AyahRef(range.first.surah, range.first.ayah + 1) to range.second)) }) { Text("+") }
                }
                if (isCustom) Row(verticalAlignment = Alignment.CenterVertically) {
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

private const val SPEED_MIN = 0.5f
private const val SPEED_MAX = 2f
private const val SPEED_STEP = 0.01f

/** Rounded to 0.01 and clamped to 0.5–2 (same as iOS). */
fun snapSpeed(value: Float): Float = (Math.round(value * 100) / 100f).coerceIn(SPEED_MIN, SPEED_MAX)

/** Step for the [repeats]-th repeat of a held −/+ button: 0.01, then 0.05 after about 1 s. */
fun nudgeStep(repeats: Int): Float = if (repeats > 10) 0.05f else SPEED_STEP

/** Haptic ticks only at whole tenths, so a drag doesn't buzz on every 0.01. */
fun speedTick(speed: Float): Int = kotlin.math.floor(speed * 10 + 1e-4f).toInt()

/** "1.07×" in the locale's digits, always two decimals. */
fun speedLabel(speed: Float, locale: java.util.Locale): String =
    java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2; minimumFractionDigits = 2 }.format(speed) + "×"

/**
 * Recitation speed: a 0.5×–2× slider in 0.01 steps, −/+ buttons on either side (mirrored in
 * Arabic, repeating while held, disabled at the limits), a detent with a haptic at 1× and a reset.
 */
@Composable
private fun SpeedControl(speed: Float, onChange: (Float) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val current by androidx.compose.runtime.rememberUpdatedState(speed)
    fun set(value: Float) {
        val snapped = snapSpeed(value)
        if (snapped == current) return
        when {
            snapped == 1f -> haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
            speedTick(snapped) != speedTick(current) -> haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
        }
        onChange(snapped)
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(speedLabel(speed, locale), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (speed != 1f) TextButton(onClick = { set(1f) }) { Text(stringResource(R.string.reset_speed)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NudgeButton(Icons.Filled.Remove, stringResource(R.string.slower), enabled = speed > SPEED_MIN) { repeats -> set(current - nudgeStep(repeats)) }
            androidx.compose.material3.Slider(
                value = speed,
                onValueChange = { set(it) },
                valueRange = SPEED_MIN..SPEED_MAX,
                steps = 149,
                modifier = Modifier.weight(1f),
            )
            NudgeButton(Icons.Filled.Add, stringResource(R.string.faster), enabled = speed < SPEED_MAX) { repeats -> set(current + nudgeStep(repeats)) }
        }
    }
}

/** A round −/+ button that steps once on tap and keeps stepping while held. */
@Composable
private fun NudgeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onStep: (repeats: Int) -> Unit) {
    val step by androidx.compose.runtime.rememberUpdatedState(onStep)
    val isEnabled by androidx.compose.runtime.rememberUpdatedState(enabled)
    Surface(
        shape = androidx.compose.foundation.shape.CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(40.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .semantics { contentDescription = label; role = androidx.compose.ui.semantics.Role.Button }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (!isEnabled) return@awaitEachGesture
                    step(0)
                    val repeat = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                        delay(400)
                        var repeats = 1
                        while (isEnabled) { step(repeats++); delay(90) }
                    }
                    waitForUpOrCancellation()
                    repeat.cancel()
                }
            },
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null) }
    }
}
