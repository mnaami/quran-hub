package com.quranhub.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.MushafStore
import com.quranhub.app.recite.Mistake
import com.quranhub.app.recite.ReciteController
import com.quranhub.app.recite.ReciteController.Status
import com.quranhub.app.recite.WordRef
import com.quranhub.app.ui.localized

/** How a word on the page is marked during Recite and check. */
enum class WordMark { Current, Suspected, Mistake }

/** Page-layout word address: surah, ayah, word (QPC numbering, 1-based). */
data class WordKey(val surah: Int, val ayah: Int, val word: Int)

object ReciteColors {
    val mistake = Color(0xFFC62828)
    val suspected = Color(0xFFE0A100)
    val current = Color(0x332E7D32)
}

/** The marks Recite and check puts on the page: the word being recited ([current]) and each mistake. */
fun reciteMarks(store: MushafStore?, current: WordKey? = ReciteController.current?.key()): Map<WordKey, WordMark> {
    val out = HashMap<WordKey, WordMark>()
    if (ReciteController.status == Status.Listening) {
        current?.let { out[it] = WordMark.Current }
    }
    ReciteController.mistakes.values.forEach { m ->
        // A skipped passage is marked from its first word to the end of that ayah.
        val last = if (m.errorClass == "skipped_passage") store?.ayahWords(m.word.ayahRef)?.size ?: m.word.layoutWord else m.word.layoutWord
        for (w in m.word.layoutWord..maxOf(last, m.word.layoutWord)) {
            val k = WordKey(m.word.surah, m.word.ayah, w)
            if (m.confirmed) out[k] = WordMark.Mistake else if (out[k] != WordMark.Mistake) out[k] = WordMark.Suspected
        }
    }
    return out
}

internal fun WordRef.key() = WordKey(surah, ayah, layoutWord)

/**
 * The bar shown while reciting (state, level, mistakes so far, Stop) and, once the take ends, the list of mistakes
 * (tap one to see it on its page).
 */
@Composable
fun RecitePanel(store: MushafStore?, onJump: (AyahRef) -> Unit, onAgain: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val status = ReciteController.status
    val mistakes = ReciteController.mistakes.values.filter { it.confirmed }
        .sortedWith(compareBy({ it.word.surah }, { it.word.ayah }, { it.word.word }))
    Surface(
        shape = RoundedCornerShape(24.dp), tonalElevation = 3.dp, shadowElevation = 6.dp,
        modifier = modifier.padding(horizontal = 12.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (status) {
                    Status.Loading, Status.Finishing -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    Status.Listening -> LevelDot(ReciteController.level)
                    else -> Icon(Icons.Filled.Mic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(statusText(status), fontWeight = FontWeight.SemiBold, maxLines = 2)
                    if (status != Status.Loading) Text(countText(mistakes.size), fontSize = 13.sp,
                        color = if (mistakes.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else ReciteColors.mistake)
                }
                when (status) {
                    Status.Listening, Status.Loading -> FilledTonalButton(onClick = {
                        if (status == Status.Loading) { ReciteController.stop(discard = true); onClose() } else ReciteController.stop()
                    }) {
                        Icon(Icons.Filled.Stop, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.recite_stop), Modifier.padding(start = 6.dp))
                    }
                    Status.Finishing -> Unit
                    else -> Row {
                        TextButton(onClick = onAgain) { Text(stringResource(R.string.recite_again)) }
                        TextButton(onClick = onClose) { Text(stringResource(R.string.recite_close)) }
                    }
                }
            }
            if (status == Status.Ended && mistakes.isNotEmpty()) {
                LazyColumn(Modifier.heightIn(max = 220.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(mistakes, key = { it.id }) { m -> MistakeRow(m, store) { onJump(m.word.ayahRef) } }
                }
            }
        }
    }
}

@Composable
private fun MistakeRow(m: Mistake, store: MushafStore?, onClick: () -> Unit) {
    val words = remember(m.word.ayahRef, store) { store?.ayahWords(m.word.ayahRef).orEmpty() }
    val text = words.getOrNull(m.word.layoutWord - 1)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(ReciteColors.mistake, CircleShape))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(stringResource(className(m.errorClass)), fontSize = 15.sp)
            Text(stringResource(R.string.recite_ayah_word, "${m.word.surah.localized()}:${m.word.ayah.localized()}", m.word.layoutWord.localized()),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (text != null) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Text(text, fontSize = 20.sp, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** A mic dot that swells with the input level. */
@Composable
private fun LevelDot(db: Float) {
    val f = ((db + 60f) / 50f).coerceIn(0f, 1f)
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size((14 + 14 * f).dp).background(ReciteColors.mistake.copy(alpha = 0.18f + 0.3f * f), CircleShape))
        Box(Modifier.size(10.dp).background(ReciteColors.mistake, CircleShape))
    }
}

@Composable
private fun statusText(status: Status): String = when (status) {
    Status.Loading -> stringResource(R.string.recite_loading)
    Status.Listening -> when (ReciteController.tracker) {
        "locked" -> ReciteController.current?.let { stringResource(R.string.recite_following, it.ayah.localized()) }
            ?: stringResource(R.string.recite_listening)
        "lost" -> stringResource(R.string.recite_lost)
        else -> stringResource(R.string.recite_listening)
    }
    Status.Finishing -> stringResource(R.string.recite_finishing)
    Status.Ended -> stringResource(R.string.recite_done)
    is Status.Error -> stringResource(R.string.recite_error, status.message)
    Status.Idle -> stringResource(R.string.recite_check)
}

@Composable
private fun countText(n: Int): String = when (n) {
    0 -> stringResource(R.string.recite_no_mistakes)
    1 -> stringResource(R.string.recite_one_mistake)
    else -> stringResource(R.string.recite_mistakes, n.localized())
}

internal fun className(c: String) = when (c) {
    "wrong_word" -> R.string.recite_wrong_word
    "omitted_word" -> R.string.recite_omitted_word
    "added_word" -> R.string.recite_added_word
    else -> R.string.recite_skipped_passage
}

