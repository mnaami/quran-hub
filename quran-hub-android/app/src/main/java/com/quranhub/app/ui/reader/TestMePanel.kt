package com.quranhub.app.ui.reader

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.verticalScroll
import android.text.format.Formatter
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.Riwayah
import com.quranhub.app.recite.HifzPrefs
import com.quranhub.app.recite.ReciteController
import com.quranhub.app.recite.ReciteController.Status
import com.quranhub.app.recite.ReciteDownloads
import com.quranhub.app.ui.localized

/**
 * The reader's mic button: Test me (words hidden) or Recite and check (words visible), over this page (from its
 * first ayah to the end of the surah) or the whole surah. Offers the listening model when it is missing; Test me
 * then works by touch.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PracticeSheet(
    riwayah: Riwayah,
    surahName: String,
    /** Where "this page" starts for Test me (true) or Recite and check. */
    firstAyah: (testMe: Boolean) -> Int,
    onStart: (testMe: Boolean, wholeSurah: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val downloads = remember { ReciteDownloads.get(context) }
    val hifz = remember { HifzPrefs.get(context) }
    val hafs = riwayah == Riwayah.Hafs
    val listening = hafs && downloads.enabled && downloads.ready
    var testMe by remember { mutableStateOf(hifz.lastTestMe || !hafs) }
    var wholeSurah by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { sheetInsets() }) {
        // Scrolls in landscape, where Start would be cut off.
        Column(Modifier.fillMaxWidth().sheetMaxHeight().nestedScroll(KeepUpwardScroll).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.practice), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp))
            ModeCard(Icons.Outlined.VisibilityOff, stringResource(R.string.test_me), stringResource(R.string.test_me_sub),
                selected = testMe, enabled = true) { testMe = true }
            ModeCard(Icons.Outlined.Mic, stringResource(R.string.recite_check), stringResource(R.string.recite_check_sub),
                selected = !testMe, enabled = hafs) { testMe = false }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(3.dp)) {
                Pill(stringResource(R.string.practice_this_page), !wholeSurah) { wholeSurah = false }
                Pill(stringResource(R.string.practice_this_surah), wholeSurah) { wholeSurah = true }
            }
            Text(stringResource(R.string.practice_range, (if (wholeSurah) 1 else firstAyah(testMe)).localized(), surahName),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp))

            if (!hafs) Note(stringResource(R.string.practice_warsh))
            else if (!listening) ModelOffer(downloads)

            Button(onClick = { hifz.rememberMode(testMe); onStart(testMe, wholeSurah) }, enabled = testMe || listening,
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp)) {
                Text(stringResource(R.string.practice_start), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ModeCard(icon: ImageVector, title: String, subtitle: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val border by animateColorAsState(if (selected) primary else MaterialTheme.colorScheme.outlineVariant, label = "mode")
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(18.dp),
        color = if (selected) primary.copy(alpha = 0.07f) else Color.Transparent,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (enabled) primary else MaterialTheme.colorScheme.outline, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = primary, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent, label = "pill")
    Box(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(vertical = 9.dp),
        contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp))
}

/** The listening model is missing (Hafs): download it here; Test me works by touch meanwhile. */
@Composable
private fun ModelOffer(d: ReciteDownloads) {
    val context = LocalContext.current
    val size = com.quranhub.app.ui.fileSize(context, d.files.sumOf { it.bytes })
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(12.dp)) {
        when (val s = d.state) {
            is ReciteDownloads.State.Downloading, ReciteDownloads.State.Queued -> {
                val fraction = (s as? ReciteDownloads.State.Downloading)?.fraction ?: 0f
                Text(stringResource(R.string.practice_downloading, "${(fraction * 100).toInt().localized()}%"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.practice_model_missing, size), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { if (d.enabled) d.downloadMissing() else d.enable() }) {
                    Text(stringResource(if (s is ReciteDownloads.State.Failed) R.string.try_again else R.string.recite_download))
                }
            }
        }
    }
}

/**
 * Test me with the microphone: while the model and engine load, a card in the middle of the page says to wait
 * (a microphone with rings spreading out); once listening starts it turns to "Start reciting" for a moment.
 */
@Composable
internal fun TestMeGetReady(modifier: Modifier = Modifier) {
    val status = ReciteController.status
    val loading = TestMe.running && !TestMe.touch && status == Status.Loading
    var go by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var wasLoading by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(loading, status) {
        if (loading) { wasLoading = true; go = false; return@LaunchedEffect }
        if (wasLoading && TestMe.running && status == Status.Listening) {
            wasLoading = false; go = true
            kotlinx.coroutines.delay(1400)
        }
        wasLoading = false; go = false
    }
    androidx.compose.animation.AnimatedVisibility(loading || go, modifier,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.9f),
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(targetScale = 0.9f)) {
        val accent by animateColorAsState(if (go) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary, label = "ready")
        val rings = androidx.compose.animation.core.rememberInfiniteTransition(label = "rings")
        val t by rings.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.LinearEasing)), label = "t")
        Surface(shape = RoundedCornerShape(28.dp), tonalElevation = 3.dp, shadowElevation = 8.dp) {
            Column(Modifier.padding(horizontal = 28.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(96.dp).drawBehind {
                    // Two rings spreading out from the microphone, half a cycle apart.
                    for (k in 0..1) {
                        val f = (t + k * 0.5f) % 1f
                        drawCircle(accent.copy(alpha = 0.35f * (1f - f)), radius = size.minDimension / 2 * (0.5f + 0.5f * f))
                    }
                }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(52.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
                        Icon(if (go) Icons.Filled.CheckCircle else Icons.Outlined.Mic, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
                Text(stringResource(if (go) R.string.tm_go else R.string.recite_loading), fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                if (!go) Text(stringResource(R.string.tm_ready_wait), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** The bar shown during Test me: where the reciter is, words so far, Hint (and Next by touch), Stop. */
@Composable
internal fun TestMePanel(onHint: () -> Unit, onNext: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val status = ReciteController.status
    val touch = TestMe.touch
    val mistakes = TestMe.mistakes().size
    Surface(shape = RoundedCornerShape(24.dp), tonalElevation = 3.dp, shadowElevation = 6.dp,
        modifier = modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                touch -> Icon(Icons.Outlined.TouchApp, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                status == Status.Loading || status == Status.Finishing -> CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp)
                status == Status.Listening -> ListeningDot(ReciteController.level)
                else -> Icon(Icons.Outlined.Mic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(statusLine(touch, status), fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val parts = buildList {
                    add(stringResource(R.string.tm_progress, TestMe.revealed.localized(), TestMe.words.size.localized()))
                    if (mistakes > 0) add(mistakeCount(mistakes))
                    if (TestMe.hints > 0) add(stringResource(R.string.tm_hints_count, TestMe.hints.localized()))
                }
                Text(if (touch && TestMe.revealed == 0) stringResource(R.string.tm_touch_sub) else parts.joinToString(" · "),
                    fontSize = 13.sp, maxLines = 2, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.IconButton(onClick = onHint, enabled = !TestMe.complete) {
                Icon(Icons.Outlined.Lightbulb, stringResource(R.string.tm_hint), tint = MaterialTheme.colorScheme.primary)
            }
            if (touch) TextButton(onClick = onNext, enabled = !TestMe.complete) { Text(stringResource(R.string.tm_next)) }
            if (status != Status.Finishing || touch) FilledTonalButton(onClick = onStop, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
                Icon(Icons.Filled.Stop, stringResource(R.string.recite_stop), Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun statusLine(touch: Boolean, status: Status): String = when {
    touch -> stringResource(R.string.tm_touch_status)
    status == Status.Loading -> stringResource(R.string.recite_loading)
    status == Status.Finishing -> stringResource(R.string.recite_finishing)
    status is Status.Error -> stringResource(R.string.recite_error, status.message)
    // Only the expected ayah is listened for: show the ayah of the last word heard there.
    ReciteController.tracker == "lost" -> stringResource(R.string.recite_lost)
    else -> TestMe.heard?.let { stringResource(R.string.recite_following, it.ayah.localized()) }
        ?: stringResource(R.string.recite_listening)
}

@Composable
private fun mistakeCount(n: Int): String = if (n == 1) stringResource(R.string.recite_one_mistake)
else stringResource(R.string.recite_mistakes, n.localized())

/** A small dot that swells with the input level. */
@Composable
private fun ListeningDot(db: Float) {
    val f = ((db + 60f) / 50f).coerceIn(0f, 1f)
    val c = MaterialTheme.colorScheme.primary
    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size((12 + 14 * f).dp).background(c.copy(alpha = 0.16f + 0.28f * f), CircleShape))
        Box(Modifier.size(9.dp).background(c, CircleShape))
    }
}

/**
 * The end of a Test me session: the passage, minutes, words, mistakes and hints, the mistakes (tap one to see it),
 * and Review mistakes / Again / Done.
 */
@Composable
internal fun TestMeSummary(
    store: MushafStore?,
    onJump: (AyahRef) -> Unit,
    onReview: () -> Unit,
    onAgain: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mistakes = TestMe.mistakes()
    Surface(shape = RoundedCornerShape(28.dp), tonalElevation = 3.dp, shadowElevation = 8.dp,
        modifier = modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(stringResource(R.string.tm_summary_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(passageLabel(store, TestMe.ayahs), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
                Stat(minutes(TestMe.millis), stringResource(R.string.tm_minutes))
                Stat(TestMe.recited.localized(), stringResource(R.string.tm_words))
                Stat(mistakes.size.localized(), stringResource(R.string.tm_mistakes),
                    if (mistakes.isEmpty()) null else ReciteColors.mistake)
                Stat(TestMe.hints.localized(), stringResource(R.string.tm_hints))
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            if (mistakes.isEmpty()) {
                Text(stringResource(R.string.tm_no_mistakes), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
            } else LazyColumn(Modifier.heightIn(max = 200.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(mistakes, key = { "${it.first}" }) { (word, kind) ->
                    SummaryMistakeRow(word, kind, store) { onJump(AyahRef(word.surah, word.ayah)) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (mistakes.isNotEmpty()) Button(onClick = onReview, shape = RoundedCornerShape(14.dp)) {
                    Text(stringResource(R.string.tm_review), maxLines = 1)
                }
                OutlinedButton(onClick = onAgain, shape = RoundedCornerShape(14.dp)) { Text(stringResource(R.string.recite_again), maxLines = 1) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDone) { Text(stringResource(R.string.recite_done)) }
            }
            if (!TestMe.touch) Text(stringResource(R.string.tm_not_recorded), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(value: String, label: String, color: Color? = null) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium,
            color = color ?: MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SummaryMistakeRow(word: WordKey, kind: String, store: MushafStore?, onClick: () -> Unit) {
    val text = remember(word, store) { store?.ayahWords(AyahRef(word.surah, word.ayah))?.getOrNull(word.word - 1) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(ReciteColors.mistake, CircleShape))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(stringResource(if (kind == "self") R.string.tm_self_mistake else className(kind)), fontSize = 15.sp)
            Text(stringResource(R.string.recite_ayah_word, "${word.surah.localized()}:${word.ayah.localized()}", word.word.localized()),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (text != null) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Text(text, fontSize = 20.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** "Al-Baqarah 1–20", or each surah's range when a review spans several. */
@Composable
private fun passageLabel(store: MushafStore?, ayahs: List<AyahRef>): String {
    val arabic = com.quranhub.app.ui.isArabicUi()
    val parts = mutableListOf<String>()
    for ((surah, list) in ayahs.groupBy { it.surah }) {
        val info = store?.surahs?.firstOrNull { it.number == surah }
        val name = if (arabic) info?.nameArabic ?: "" else info?.nameSimple ?: surah.toString()
        val from = list.minOf { it.ayah }.localized()
        val to = list.maxOf { it.ayah }.localized()
        parts += "$name ${if (from == to) from else "$from–$to"}".trim()
    }
    return parts.joinToString(" · ")
}

@Composable
private fun minutes(ms: Long): String {
    val m = ms / 60_000.0
    return when {
        ms < 30_000 -> "<${1.localized()}"
        m < 10 -> {
            val tenths = Math.round(m * 10).toInt()
            val whole = (tenths / 10).localized()
            "$whole${if (whole.any { it in '٠'..'٩' }) "٫" else "."}${(tenths % 10).localized()}"
        }
        else -> Math.round(m).toInt().localized()
    }
}
