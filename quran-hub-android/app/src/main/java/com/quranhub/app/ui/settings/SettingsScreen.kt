package com.quranhub.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quranhub.app.AppState
import com.quranhub.app.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.quranhub.app.ProgressStyle
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.ui.downloads.DownloadsScreen
import com.quranhub.app.ThemeChoice
import com.quranhub.app.data.DigitStyle
import com.quranhub.app.data.Riwayah

@Composable
fun SettingsScreen(state: AppState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val packs = remember { PackManager.get(context) }
    var showsDownloads by rememberSaveable { mutableStateOf(false) }
    if (showsDownloads) {
        DownloadsScreen(packs, onBack = { showsDownloads = false }, modifier = modifier)
        return
    }
    var showsSources by rememberSaveable { mutableStateOf(false) }
    if (showsSources) {
        SourcesScreen(onBack = { showsSources = false }, modifier = modifier)
        return
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        Section(R.string.mushaf)
        Choices(listOf(Riwayah.Hafs to R.string.hafs, Riwayah.Warsh to R.string.warsh), state.riwayah, state::updateRiwayah)
        if (state.riwayah == Riwayah.Warsh) {
            KfgqpcCredit(Modifier.padding(top = 4.dp))
        }
        Row(
            Modifier.fillMaxWidth().clickable { showsDownloads = true }.padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.CloudDownload, null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.downloads), modifier = Modifier.weight(1f).padding(start = 16.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Section(R.string.reading)
        Row(
            Modifier.fillMaxWidth().clickable { state.updateKeepScreenOn(!state.keepScreenOn) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.keep_screen_on), Modifier.weight(1f))
            androidx.compose.material3.Switch(state.keepScreenOn, state::updateKeepScreenOn)
        }
        Text(stringResource(R.string.keep_screen_on_footer), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.fillMaxWidth().clickable { state.updateLockPortrait(!state.lockPortrait) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.lock_portrait), Modifier.weight(1f))
            androidx.compose.material3.Switch(state.lockPortrait, state::updateLockPortrait)
        }
        Section(R.string.audio)
        Row(
            Modifier.fillMaxWidth().clickable { state.updateAudioFollowsSwipes(!state.audioFollowsSwipes) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.follow_page_swipe), Modifier.weight(1f))
            androidx.compose.material3.Switch(state.audioFollowsSwipes, state::updateAudioFollowsSwipes)
        }
        Text(stringResource(R.string.follow_page_swipe_footer), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Section(R.string.theme)
        Choices(listOf(ThemeChoice.System to R.string.theme_system, ThemeChoice.Light to R.string.theme_light,
            ThemeChoice.Dark to R.string.theme_dark), state.theme, state::updateTheme)
        Text(stringResource(R.string.page_theme), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
        PageThemeSwatches(state.pageTheme, state::updatePageTheme)
        Section(R.string.numbers)
        Choices(listOf(DigitStyle.Automatic to R.string.digits_automatic, DigitStyle.ArabicIndic to R.string.digits_arabic_indic,
            DigitStyle.Western to R.string.digits_western), state.digitStyle, state::updateDigitStyle)
        Section(R.string.page_progress_style)
        Choices(listOf(ProgressStyle.Books to R.string.style_books, ProgressStyle.MushafMap to R.string.style_map,
            ProgressStyle.Filmstrip to R.string.style_filmstrip), state.progressStyle, state::updateProgressStyle)
        Section(R.string.language)
        Text(
            stringResource(R.string.change_language),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                } else {
                    Intent(Settings.ACTION_LOCALE_SETTINGS)
                }
                // The Compose context can be a locale wrapper rather than the Activity (MIUI crashed
                // without NEW_TASK); fall back to the system language list if the app page is missing.
                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
            }.padding(vertical = 8.dp),
        )
        Text(stringResource(R.string.language_footer), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp).clickable { showsSources = true }.padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.sources), modifier = Modifier.weight(1f).padding(start = 16.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Section(title: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun <T> Choices(options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) {
    options.forEach { (value, label) ->
        Row(
            Modifier.fillMaxWidth().selectable(selected = selected == value) { onSelect(value) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected == value, onClick = null)
            Text(stringResource(label), modifier = Modifier.padding(start = 12.dp))
        }
    }
}

/** Page theme swatches: each one a tiny page in its colours, with the name under it. */
@Composable
private fun PageThemeSwatches(selected: com.quranhub.app.PageTheme, onSelect: (com.quranhub.app.PageTheme) -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val names = mapOf(
        com.quranhub.app.PageTheme.Automatic to R.string.page_auto, com.quranhub.app.PageTheme.White to R.string.page_white,
        com.quranhub.app.PageTheme.Sepia to R.string.theme_sepia, com.quranhub.app.PageTheme.Night to R.string.page_night,
        com.quranhub.app.PageTheme.Black to R.string.page_black,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        com.quranhub.app.PageTheme.entries.forEach { theme ->
            val style = com.quranhub.app.ui.theme.PageStyle.of(theme.resolved(dark))
            val isSelected = theme == selected
            Column(
                Modifier.weight(1f).clickable { onSelect(theme) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(width = 46.dp, height = 60.dp)
                        .background(style.background, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .border(
                            if (isSelected) 2.5.dp else 0.8.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (theme == com.quranhub.app.PageTheme.Automatic) {
                        // Half sepia, half night.
                        val other = com.quranhub.app.ui.theme.PageStyle.of(if (dark) com.quranhub.app.PageTheme.Sepia else com.quranhub.app.PageTheme.Night)
                        androidx.compose.foundation.layout.Box(Modifier.align(Alignment.CenterEnd).size(23.dp, 60.dp)
                            .background(other.background, androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
                        Text("بِسْمِ ٱللَّهِ", color = style.ink, fontSize = 10.sp, maxLines = 1)
                        repeat(3) {
                            androidx.compose.foundation.layout.Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(2.dp)
                                .background(style.ink.copy(alpha = 0.55f), androidx.compose.foundation.shape.RoundedCornerShape(1.dp)))
                        }
                    }
                }
                Text(stringResource(names.getValue(theme)), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
