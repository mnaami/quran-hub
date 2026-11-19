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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp

/** Settings › topics. Null is the root list. */
private enum class Topic { Mushaf, Appearance, Reading, Recitation, Numbers, Downloads, Sources }

/** Settings: a short index of topics, each showing its current value; details are one level down.
 *  Drawn like iOS grouped lists (same look as the iPhone app), not Material lists. */
@Composable
fun SettingsScreen(state: AppState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val packs = remember { PackManager.get(context) }
    var topic by rememberSaveable { mutableStateOf<Topic?>(null) }
    val colors = groupedColors()
    when (topic) {
        null -> SettingsRoot(state, onOpen = { topic = it }, modifier = modifier.background(colors.background))
        Topic.Downloads -> DownloadsScreen(packs, onBack = { topic = null }, modifier = modifier)
        Topic.Sources -> SourcesScreen(onBack = { topic = null }, modifier = modifier)
        else -> {
            val current = topic!!
            BackHandler { topic = null }
            Column(modifier.fillMaxSize().background(colors.background)) {
                Box(Modifier.fillMaxWidth().height(52.dp)) {
                    Row(
                        Modifier.align(Alignment.CenterStart).clickable { topic = null }.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBackIos, stringResource(R.string.back),
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.tab_settings), color = MaterialTheme.colorScheme.primary, fontSize = 17.sp)
                    }
                    Text(stringResource(current.title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center))
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                    when (current) {
                        Topic.Mushaf -> MushafPage(state)
                        Topic.Appearance -> AppearancePage(state)
                        Topic.Reading -> ReadingPage(state)
                        Topic.Recitation -> RecitationPage(state)
                        Topic.Numbers -> NumbersPage(state)
                        Topic.Downloads, Topic.Sources -> Unit
                    }
                }
            }
        }
    }
}

private val Topic.title: Int get() = when (this) {
    Topic.Mushaf -> R.string.mushaf
    Topic.Appearance -> R.string.settings_appearance
    Topic.Reading -> R.string.reading
    Topic.Recitation -> R.string.recitation
    Topic.Numbers -> R.string.numbers
    Topic.Downloads -> R.string.downloads
    Topic.Sources -> R.string.sources
}

@Composable
private fun SettingsRoot(state: AppState, onOpen: (Topic) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.tab_settings), fontSize = 34.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 12.dp))
        Group {
            TopicRow(Icons.Outlined.MenuBook, Tint.Mushaf, R.string.mushaf, stringResource(riwayahName(state.riwayah))) { onOpen(Topic.Mushaf) }
            val paper = stringResource(pageThemeName(state.pageTheme))
            TopicRow(Icons.Outlined.Contrast, Tint.Appearance, R.string.settings_appearance,
                if (state.theme == ThemeChoice.System) paper else paper + " · " + stringResource(themeName(state.theme))) { onOpen(Topic.Appearance) }
            TopicRow(Icons.Outlined.Article, Tint.Reading, R.string.reading,
                stringResource(if (state.keepScreenOn) R.string.settings_on else R.string.off)) { onOpen(Topic.Reading) }
            TopicRow(Icons.Outlined.GraphicEq, Tint.Recitation, R.string.recitation,
                stringResource(if (state.audioFollowsSwipes) R.string.settings_follows_swipes else R.string.off)) { onOpen(Topic.Recitation) }
            TopicRow(Icons.Outlined.Tag, Tint.Numbers, R.string.numbers, when (state.digitStyle) {
                DigitStyle.Automatic -> stringResource(R.string.digits_automatic)
                DigitStyle.ArabicIndic -> "١٢٣"
                DigitStyle.Western -> "123"
            }) { onOpen(Topic.Numbers) }
        }
        Spacer(Modifier.height(32.dp))
        Group {
            TopicRow(Icons.Outlined.Download, Tint.Downloads, R.string.downloads, null) { onOpen(Topic.Downloads) }
            TopicRow(Icons.Outlined.Language, Tint.Language, R.string.language, languageName(context)) { openLanguageSettings(context) }
            TopicRow(Icons.Outlined.Info, Tint.Sources, R.string.sources, null) { onOpen(Topic.Sources) }
        }
        Footer(stringResource(R.string.language_footer))
        Spacer(Modifier.height(24.dp))
    }
}

/** Icon tiles in the app's greens and inks rather than a rainbow (same as iOS). */
private object Tint {
    val Mushaf = Color(0xFF1D6B52)
    val Appearance = Color(0xFF6E5A3C)
    val Reading = Color(0xFF3E6E8C)
    val Recitation = Color(0xFF8A4F5E)
    val Numbers = Color(0xFF55605B)
    val Downloads = Color(0xFF2F7F66)
    val Language = Color(0xFF4B5F8A)
    val Sources = Color(0xFF6B726F)
}

/** iOS grouped-list colours (systemGroupedBackground and friends). */
private class GroupedColors(val background: Color, val card: Color, val separator: Color, val secondary: Color, val switchOff: Color)

@Composable
private fun groupedColors(): GroupedColors =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        GroupedColors(Color.Black, Color(0xFF1C1C1E), Color(0x73545458), Color(0xFF8D8D93), Color(0x52787880))
    } else {
        GroupedColors(Color(0xFFF2F2F7), Color.White, Color(0x2E3C3C43), Color(0xFF8A8A8E), Color(0x29787880))
    }

/** Rows of one group: each row after the first draws a hairline above itself. */
private class GroupScope(val colors: GroupedColors) {
    private var rows = 0
    fun nextIsFirst(): Boolean = rows++ == 0
}

@Composable
private fun Group(content: @Composable GroupScope.() -> Unit) {
    val colors = groupedColors()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.card)) {
        GroupScope(colors).content()
    }
}

/** Hairline above a row, inset to where the row's text starts. */
@Composable
private fun GroupScope.Separator(inset: Dp) {
    if (!nextIsFirst()) {
        Box(Modifier.fillMaxWidth().padding(start = inset).height(0.5.dp).background(colors.separator))
    }
}

@Composable
private fun GroupScope.TopicRow(icon: ImageVector, tint: Color, title: Int, value: String?, onClick: () -> Unit) {
    Separator(57.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(29.dp).background(tint, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Text(stringResource(title), fontSize = 17.sp, modifier = Modifier.padding(start = 14.dp).weight(1f))
        if (value != null) {
            Text(value, fontSize = 17.sp, color = colors.secondary, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.secondary.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 4.dp).size(22.dp))
    }
}

@Composable
private fun Header(text: Int) {
    Text(stringResource(text).uppercase(), fontSize = 13.sp, color = groupedColors().secondary, letterSpacing = 0.2.sp,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 7.dp))
}

@Composable
private fun Footer(text: String) {
    Text(text, fontSize = 13.sp, lineHeight = 17.sp, color = groupedColors().secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
}

@Composable
private fun GroupScope.SwitchRow(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Separator(16.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f).padding(end = 12.dp), fontSize = 17.sp)
        IosSwitch(checked, colors)
    }
}

/** The iOS switch: 51×31 track, white knob that slides across. */
@Composable
private fun IosSwitch(checked: Boolean, colors: GroupedColors) {
    val offset by animateDpAsState(if (checked) 20.dp else 0.dp, label = "knob")
    val track by animateColorAsState(if (checked) MaterialTheme.colorScheme.primary else colors.switchOff, label = "track")
    Box(Modifier.size(51.dp, 31.dp).background(track, CircleShape).padding(2.dp)) {
        Box(Modifier.offset(x = offset).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}

@Composable
private fun <T> GroupScope.ChoiceRows(options: List<Triple<T, String, String?>>, selected: T, onSelect: (T) -> Unit) {
    options.forEach { (value, label, sub) ->
        Separator(16.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected == value, role = Role.RadioButton) { onSelect(value) }
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 17.sp)
                if (sub != null) Text(sub, fontSize = 13.sp, color = colors.secondary)
            }
            if (selected == value) {
                Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun MushafPage(state: AppState) {
    Header(R.string.riwayah)
    Group {
        ChoiceRows(listOf(
            Triple(Riwayah.Hafs, stringResource(R.string.hafs), stringResource(R.string.settings_hafs_from_asim)),
            Triple(Riwayah.Warsh, stringResource(R.string.warsh), stringResource(R.string.settings_warsh_from_nafi)),
        ), state.riwayah, state::updateRiwayah)
    }
    if (state.riwayah == Riwayah.Warsh) KfgqpcCredit(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
}

@Composable
private fun AppearancePage(state: AppState) {
    Header(R.string.settings_app)
    Group {
        ChoiceRows(listOf(ThemeChoice.System, ThemeChoice.Light, ThemeChoice.Dark).map { Triple(it, stringResource(themeName(it)), null) },
            state.theme, state::updateTheme)
    }
    Header(R.string.settings_paper)
    Group { Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) { PageThemeSwatches(state.pageTheme, state::updatePageTheme) } }
}

@Composable
private fun ReadingPage(state: AppState) {
    Spacer(Modifier.height(8.dp))
    Group {
        SwitchRow(R.string.keep_screen_on, state.keepScreenOn, state::updateKeepScreenOn)
        SwitchRow(R.string.lock_portrait, state.lockPortrait, state::updateLockPortrait)
    }
    Footer(stringResource(R.string.keep_screen_on_footer))
    Header(R.string.page_progress_style)
    Group {
        ChoiceRows(listOf(
            Triple(ProgressStyle.Books, stringResource(R.string.style_books), null),
            Triple(ProgressStyle.MushafMap, stringResource(R.string.style_map), null),
            Triple(ProgressStyle.Filmstrip, stringResource(R.string.style_filmstrip), null),
        ), state.progressStyle, state::updateProgressStyle)
    }
}

@Composable
private fun RecitationPage(state: AppState) {
    Spacer(Modifier.height(8.dp))
    Group { SwitchRow(R.string.follow_page_swipe, state.audioFollowsSwipes, state::updateAudioFollowsSwipes) }
    Footer(stringResource(R.string.follow_page_swipe_footer))
}

@Composable
private fun NumbersPage(state: AppState) {
    Spacer(Modifier.height(8.dp))
    Group {
        ChoiceRows(listOf(
            Triple(DigitStyle.Automatic, stringResource(R.string.digits_automatic), stringResource(R.string.settings_follows_language)),
            Triple(DigitStyle.ArabicIndic, stringResource(R.string.digits_arabic_indic), null),
            Triple(DigitStyle.Western, stringResource(R.string.digits_western), null),
        ), state.digitStyle, state::updateDigitStyle)
    }
    Footer(stringResource(R.string.settings_numbers_footer))
}

private fun riwayahName(r: Riwayah) = if (r == Riwayah.Hafs) R.string.hafs else R.string.warsh

private fun themeName(t: ThemeChoice) = when (t) {
    ThemeChoice.System -> R.string.theme_system
    ThemeChoice.Light -> R.string.theme_light
    ThemeChoice.Dark -> R.string.theme_dark
}

private fun pageThemeName(t: com.quranhub.app.PageTheme) = when (t) {
    com.quranhub.app.PageTheme.Automatic -> R.string.page_auto
    com.quranhub.app.PageTheme.White -> R.string.page_white
    com.quranhub.app.PageTheme.Sepia -> R.string.theme_sepia
    com.quranhub.app.PageTheme.Night -> R.string.page_night
    com.quranhub.app.PageTheme.Black -> R.string.page_black
}

/** The UI language in its own words: "English", "العربية". */
private fun languageName(context: android.content.Context): String {
    val locale = context.resources.configuration.locales[0]
    return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

private fun openLanguageSettings(context: android.content.Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
    } else {
        Intent(Settings.ACTION_LOCALE_SETTINGS)
    }
    // The Compose context can be a locale wrapper rather than the Activity (MIUI crashed
    // without NEW_TASK); fall back to the system language list if the app page is missing.
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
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
