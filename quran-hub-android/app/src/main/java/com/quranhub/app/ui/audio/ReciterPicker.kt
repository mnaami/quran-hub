package com.quranhub.app.ui.audio

import com.quranhub.app.ui.reader.KeepUpwardScroll
import com.quranhub.app.ui.reader.sheetHeight
import com.quranhub.app.ui.reader.sheetInsets
import androidx.compose.ui.input.nestedscroll.nestedScroll
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R
import com.quranhub.app.audio.AudioFiles
import com.quranhub.app.audio.RecitationController
import com.quranhub.app.audio.Reciter
import com.quranhub.app.audio.ReciterSearch
import com.quranhub.app.audio.Reciters
import com.quranhub.app.audio.title
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.Riwayah
import com.quranhub.app.ui.settings.Group
import com.quranhub.app.ui.settings.GroupScope
import com.quranhub.app.ui.settings.Header
import com.quranhub.app.ui.settings.Separator
import com.quranhub.app.ui.settings.groupedColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/* The reciter picker: a tall sheet with search (Arabic or English, see ReciterSearch), favourites
   on top and the rest in the bundled order. Used by the recitation options and Settings › Recitation. */

/** Same yellow as the iOS system star. */
internal val FavoriteStar = Color(0xFFF5B400)

/**
 * Saves [reciter] for its riwayah; when that riwayah is playing, the new voice takes over at the
 * same ayah (staying paused if it was paused).
 */
fun chooseReciter(context: Context, reciter: Reciter, store: MushafStore?) {
    Reciters.select(context, reciter)
    val ayah = RecitationController.currentAyah ?: return
    if (RecitationController.riwayah != reciter.riwayah || RecitationController.reciter?.id == reciter.id) return
    val source = store ?: RecitationController.lastStore ?: return
    val wasPlaying = RecitationController.isPlaying
    RecitationController.play(context, ayah, reciter, source)
    if (!wasPlaying) RecitationController.pause()
}

/** The current reciter as one row (avatar, name, style), opening the picker. */
@Composable
fun ReciterSummaryRow(reciter: Reciter?, onClick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (reciter != null) {
            ReciterAvatar(reciter, 44)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val title = reciter.title(locale)
                Text(title.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle(reciter, locale)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Text(stringResource(R.string.reciter), Modifier.weight(1f))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
    }
}

/** The style ("Mujawwad"), if any. Names show only in the app's language. */
fun subtitle(reciter: Reciter, locale: Locale): String? = reciter.title(locale).style

/** A round monogram tinted per reciter, like a contact without a photo. */
@Composable
fun ReciterAvatar(reciter: Reciter, sizeDp: Int) {
    val locale = LocalConfiguration.current.locales[0]
    val (top, bottom) = AVATAR_TINTS[Math.floorMod(reciter.id.removeSuffix("_warsh").hashCode(), AVATAR_TINTS.size)]
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(top, bottom))),
        contentAlignment = Alignment.Center,
    ) {
        Text(monogram(reciter.title(locale).name, locale), color = Color.White, fontWeight = FontWeight.SemiBold,
            fontSize = (sizeDp * 0.38f).sp, maxLines = 1)
    }
}

/** Initials of the first name and the family name ("MA"); in Arabic only the family name's first letter. */
internal fun monogram(name: String, locale: Locale): String {
    val words = name.split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return ""
    fun family(word: String): String {
        val dash = word.indexOf('-')
        val bare = if (dash in 1..3) word.substring(dash + 1) else word
        return if (bare.startsWith("ال") && bare.length > 3) bare.substring(2) else bare
    }
    val last = family(words.last())
    if (locale.language == "ar") return last.take(1)
    val first = words.first().take(1)
    return if (words.size == 1) first.uppercase() else (first + last.take(1)).uppercase()
}

/** Soft gradients (top, bottom), readable with white letters in light and dark. */
private val AVATAR_TINTS = listOf(
    Color(0xFF6FA08A) to Color(0xFF3F7A62),
    Color(0xFFC29A5B) to Color(0xFF9A7236),
    Color(0xFF7D8FC4) to Color(0xFF52659E),
    Color(0xFFB57C8C) to Color(0xFF8A4F5E),
    Color(0xFF5E9DB0) to Color(0xFF357587),
    Color(0xFF9A88BE) to Color(0xFF6E5C96),
    Color(0xFFB0906E) to Color(0xFF85654A),
    Color(0xFF7FA35E) to Color(0xFF587D39),
)

/**
 * Tall sheet listing [riwayah]'s reciters with a search field. Choosing one saves it (see
 * [chooseReciter]) and closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReciterPickerSheet(riwayah: Riwayah, store: MushafStore?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val colors = groupedColors()
    val haptics = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var favorites by remember { mutableStateOf(Reciters.favorites(context)) }
    var selectedId by remember { mutableStateOf(Reciters.selected(context, riwayah)?.id) }
    val all = remember(riwayah) { Reciters.forRiwayah(context, riwayah) }
    val keys = remember(all) { all.associate { it.id to ReciterSearch.key(it) } }
    val downloaded = remember(all) { all.filter { AudioFiles.bytesUsed(context, it) > 0 }.map { it.id }.toSet() }
    val matches = if (query.isBlank()) all else all.filter { ReciterSearch.matches(keys.getValue(it.id), query) }
    val (pinned, rest) = matches.partition { it.id in favorites }

    fun close() = scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = colors.background,
        dragHandle = null, contentWindowInsets = { sheetInsets() }) {
        Column(Modifier.nestedScroll(KeepUpwardScroll).sheetHeight(0.98f).imePadding()) {
            // Grabber, then the title with Done, as an iOS sheet.
            Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(colors.secondary.copy(alpha = 0.4f)))
            }
            Box(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp)) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.reciter), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(if (riwayah == Riwayah.Warsh) R.string.warsh else R.string.hafs),
                        fontSize = 12.sp, color = colors.secondary)
                }
                Text(stringResource(R.string.done), color = MaterialTheme.colorScheme.primary, fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.CenterEnd).clip(RoundedCornerShape(8.dp)).clickable { close() }
                        .padding(horizontal = 4.dp, vertical = 6.dp))
            }
            SearchField(query, { query = it }, colors.switchOff, colors.secondary,
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp))

            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(bottom = 32.dp).animateContentSize(),
            ) {
                if (matches.isEmpty()) {
                    EmptyResults(query, colors.secondary)
                }
                @Composable
                fun GroupScope.Item(reciter: Reciter) = key(reciter.id) {
                    ReciterRow(reciter, reciter.id == selectedId, reciter.id in favorites, reciter.id in downloaded, locale,
                        onChoose = {
                            focus.clearFocus()
                            selectedId = reciter.id
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            chooseReciter(context, reciter, store)
                            // Let the checkmark land before the sheet goes.
                            scope.launch { delay(220); close() }
                        },
                        onStar = {
                            favorites = Reciters.toggleFavorite(context, reciter)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        })
                }
                if (pinned.isNotEmpty()) {
                    Header(R.string.favorites)
                    Group { pinned.forEach { Item(it) } }
                }
                if (rest.isNotEmpty()) {
                    Header(R.string.all_reciters)
                    Group { rest.forEach { Item(it) } }
                    if (pinned.isEmpty() && query.isBlank()) {
                        Text(stringResource(R.string.favorites_hint), fontSize = 13.sp, color = colors.secondary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupScope.ReciterRow(
    reciter: Reciter,
    isSelected: Boolean,
    isFavorite: Boolean,
    isDownloaded: Boolean,
    locale: Locale,
    onChoose: () -> Unit,
    onStar: () -> Unit,
) {
    Separator(68.dp)
    val title = reciter.title(locale)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onChoose)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReciterAvatar(reciter, 40)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title.name, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal)
            val style = subtitle(reciter, locale)
            if (isDownloaded || style != null) Row(verticalAlignment = Alignment.CenterVertically) {
                if (isDownloaded) {
                    Icon(Icons.Filled.DownloadForOffline, stringResource(R.string.reciter_downloaded),
                        tint = groupedColors().secondary, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(style ?: stringResource(R.string.reciter_downloaded), fontSize = 13.sp, color = groupedColors().secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        AnimatedVisibility(isSelected, enter = scaleIn(spring(Spring.DampingRatioMediumBouncy)) + fadeIn(),
            exit = scaleOut() + fadeOut()) {
            Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
        }
        IconButton(onStar) {
            Icon(
                if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                stringResource(if (isFavorite) R.string.remove_from_favorites else R.string.add_to_favorites),
                tint = if (isFavorite) FavoriteStar else groupedColors().secondary.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun EmptyResults(query: String, secondary: Color) {
    Column(Modifier.fillMaxWidth().padding(top = 56.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.Search, null, tint = secondary, modifier = Modifier.size(44.dp))
        Text(stringResource(R.string.no_reciters_match, query.trim()), fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.no_reciters_match_hint), fontSize = 15.sp, color = secondary, textAlign = TextAlign.Center)
    }
}

/** iOS search field: filled rounded box, magnifier, clear button. */
@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, fill: Color, secondary: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(10.dp)).background(fill).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Search, null, tint = secondary, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(stringResource(R.string.search_reciters) + " · " + stringResource(R.string.search_reciters_hint),
                    color = secondary, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(Icons.Filled.Cancel, stringResource(R.string.clear), tint = secondary,
                modifier = Modifier.size(18.dp).clip(CircleShape).clickable { onChange("") })
        }
    }
}
