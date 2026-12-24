package com.quranhub.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import com.quranhub.app.audio.title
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
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.ScreenLockPortrait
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
import com.quranhub.app.data.Mushaf
import com.quranhub.app.data.Riwayah
import com.quranhub.app.ui.label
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
import androidx.compose.material.icons.outlined.Mic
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
private enum class Topic { Mushaf, Appearance, Reading, Recitation, Recite, Numbers, Downloads, Language, About, Sources }

/** Settings: a short index of topics, each showing its current value; details are one level down.
 *  Drawn as Material 3 grouped lists, like Android's own Settings app (the iPhone app keeps iOS lists). */
@Composable
fun SettingsScreen(state: AppState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val packs = remember { PackManager.get(context) }
    var topic by rememberSaveable { mutableStateOf<Topic?>(null) }
    var openReciter by remember { mutableStateOf<String?>(null) }
    // The mini player's "download this surah" hint lands on that reciter's page.
    com.quranhub.app.audio.AudioDownloads.pendingReciter?.let { id ->
        androidx.compose.runtime.LaunchedEffect(id) {
            openReciter = id
            topic = Topic.Downloads
            com.quranhub.app.audio.AudioDownloads.pendingReciter = null
        }
    }
    state.settingsTopic?.let { t ->
        androidx.compose.runtime.LaunchedEffect(t) {
            topic = Topic.entries.firstOrNull { it.name.equals(t, ignoreCase = true) }
            state.settingsTopic = null
        }
    }
    val colors = groupedColors()
    when (topic) {
        null -> SettingsRoot(state, onOpen = { topic = it }, modifier = modifier.background(colors.background))
        Topic.Downloads -> DownloadsScreen(packs, onBack = { topic = null; openReciter = null }, modifier = modifier, openReciter = openReciter)
        Topic.Sources -> SourcesScreen(onBack = { topic = Topic.About }, modifier = modifier)
        else -> {
            val current = topic!!
            BackHandler { topic = null }
            Column(modifier.fillMaxSize().background(colors.background)) {
                val scroll = androidx.compose.runtime.key(current) { rememberScrollState() }
                GroupedNavBar(stringResource(current.title), stringResource(R.string.tab_settings), scrolled = scroll.value > 0) { topic = null }
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                    when (current) {
                        Topic.Mushaf -> MushafPage(state)
                        Topic.Appearance -> AppearancePage(state)
                        Topic.Reading -> ReadingPage(state)
                        Topic.Recitation -> RecitationPage(state)
                        Topic.Recite -> RecitePage(state)
                        Topic.Numbers -> NumbersPage(state)
                        Topic.Language -> LanguagePage()
                        Topic.About -> AboutPage(onSources = { topic = Topic.Sources })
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
    Topic.Recite -> R.string.hifz
    Topic.Numbers -> R.string.numbers
    Topic.Language -> R.string.language
    Topic.Downloads -> R.string.downloads
    Topic.About -> R.string.about
    Topic.Sources -> R.string.sources
}

@Composable
private fun SettingsRoot(state: AppState, onOpen: (Topic) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.tab_settings), fontSize = 36.sp,
            modifier = Modifier.padding(start = 8.dp, top = 40.dp, bottom = 24.dp))
        Group {
            TopicRow(Icons.Outlined.MenuBook, Tint.Mushaf, R.string.mushaf, stringResource(state.mushaf.label)) { onOpen(Topic.Mushaf) }
            val paper = stringResource(pageThemeName(state.pageTheme))
            TopicRow(Icons.Outlined.Contrast, Tint.Appearance, R.string.settings_appearance,
                if (state.theme == ThemeChoice.System) paper else paper + " · " + stringResource(themeName(state.theme))) { onOpen(Topic.Appearance) }
            // Each value is the choice a person looks for on that page (Apple Settings style), or nothing.
            TopicRow(Icons.Outlined.Article, Tint.Reading, R.string.reading,
                stringResource(if (state.verticalPages) R.string.page_turning_vertical else R.string.page_turning_sideways)) { onOpen(Topic.Reading) }
            val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            val reciter = remember(state.riwayah) { com.quranhub.app.audio.Reciters.selected(context, state.riwayah) }
            TopicRow(Icons.Outlined.GraphicEq, Tint.Recitation, R.string.recitation, reciter?.title(locale)?.name) { onOpen(Topic.Recitation) }
            val recite = remember { com.quranhub.app.recite.ReciteDownloads.get(context) }
            TopicRow(Icons.Outlined.Mic, Tint.Recite, R.string.hifz,
                if (recite.enabled) stringResource(R.string.settings_on) else null) { onOpen(Topic.Recite) }
            TopicRow(Icons.Outlined.Tag, Tint.Numbers, R.string.numbers, when (state.digitStyle) {
                DigitStyle.Automatic -> stringResource(R.string.digits_automatic)
                DigitStyle.ArabicIndic -> "١٢٣"
                DigitStyle.Western -> "123"
            }) { onOpen(Topic.Numbers) }
        }
        Spacer(Modifier.height(16.dp))
        Group {
            TopicRow(Icons.Outlined.Download, Tint.Downloads, R.string.downloads, null) { onOpen(Topic.Downloads) }
            TopicRow(Icons.Outlined.Language, Tint.Language, R.string.language, languageName(context)) {
                // Android 13+: our own three choices; older phones only have the system language list.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) onOpen(Topic.Language) else openLanguageSettings(context)
            }
            TopicRow(Icons.Outlined.Info, Tint.Sources, R.string.about, null) { onOpen(Topic.About) }
        }
        Footer(stringResource(R.string.language_footer))
        Spacer(Modifier.height(24.dp))
    }
}

/** Icon circles in the app's greens and inks rather than a rainbow (same tints as iOS). */
private object Tint {
    val Mushaf = Color(0xFF1D6B52)
    val Appearance = Color(0xFF6E5A3C)
    val Reading = Color(0xFF3E6E8C)
    val Recitation = Color(0xFF8A4F5E)
    val Recite = Color(0xFF7A6A2E)
    val Numbers = Color(0xFF55605B)
    val Downloads = Color(0xFF2F7F66)
    val Language = Color(0xFF4B5F8A)
    val Sources = Color(0xFF6B726F)
}

@Composable
private fun GroupScope.TopicRow(icon: ImageVector, tint: Color, title: Int, value: String?, onClick: () -> Unit) {
    Separator(0.dp)
    if (colors.hyperOs) {
        // HyperOS Settings: rounded-square icon, title, the value and a chevron at the end.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(30.dp).background(tint, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
            }
            // The title keeps its width; a long value (a reciter's name) is cut instead.
            Text(stringResource(title), fontSize = 18.sp, maxLines = 1, modifier = Modifier.padding(start = 16.dp))
            Text(value.orEmpty(), fontSize = 15.sp, color = colors.secondary, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.padding(start = 12.dp).weight(1f))
            Chevron()
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        // As in Android Settings: the current value is the line under the title; a long one (a reciter's name) is cut.
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(stringResource(title), fontSize = 18.sp, maxLines = 1)
            if (!value.isNullOrEmpty()) Text(value, fontSize = 14.sp, color = colors.secondary, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun <T> GroupScope.ChoiceRows(options: List<Triple<T, String, String?>>, selected: T, onSelect: (T) -> Unit) {
    options.forEach { (value, label, sub) ->
        Separator(0.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected == value, role = Role.RadioButton) { onSelect(value) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Material puts the radio button first; HyperOS puts the check at the end.
            if (!colors.hyperOs) SettingsRadio(selected == value)
            Column(Modifier.padding(start = if (colors.hyperOs) 0.dp else 16.dp).weight(1f)) {
                Text(label, fontSize = 17.sp)
                if (sub != null) Text(sub, fontSize = 14.sp, color = colors.secondary)
            }
            if (colors.hyperOs) SettingsRadio(selected == value)
        }
    }
}

@Composable
private fun MushafPage(state: AppState) {
    Spacer(Modifier.height(8.dp))
    Group { MushafPreview(state) }
    // Editions beyond Hafs and Warsh show only when the pack server offers them, so look at a fresh list.
    val context = LocalContext.current
    val packs = remember { PackManager.get(context) }
    androidx.compose.runtime.LaunchedEffect(Unit) { packs.loadManifest() }
    // The Muhammadi mushaf is one row; below it, whether to read it as text or as page images.
    val forms = listOf(Mushaf.MuhammadiText, Mushaf.Muhammadi).filter { packs.packs(it).isNotEmpty() || state.mushaf == it }
    val muhammadi = if (state.mushaf.isMuhammadi) state.mushaf else forms.firstOrNull()
    Header(R.string.riwayah)
    Group {
        ChoiceRows(listOfNotNull(
            Triple(Mushaf.Hafs, stringResource(R.string.hafs), stringResource(R.string.settings_hafs_from_asim)),
            Triple(Mushaf.Warsh, stringResource(R.string.warsh), stringResource(R.string.settings_warsh_from_nafi)),
            muhammadi?.let { Triple(it, stringResource(R.string.warsh_muhammadi), stringResource(R.string.settings_muhammadi_sub)) },
        ), state.mushaf, state::updateMushaf)
    }
    if (state.mushaf.isMuhammadi && forms.size > 1) {
        Header(R.string.muhammadi_pages_as)
        Group {
            ChoiceRows(listOf(
                Triple(Mushaf.MuhammadiText, stringResource(R.string.muhammadi_text), stringResource(R.string.muhammadi_text_sub)),
                Triple(Mushaf.Muhammadi, stringResource(R.string.muhammadi_images), stringResource(R.string.muhammadi_images_sub)),
            ), state.mushaf, state::updateMushaf)
        }
    }
    if (state.mushaf.isMuhammadi) MuhammadiCredit(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
    else KfgqpcCredit(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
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
    // Page images have their own surah titles.
    if (!state.mushaf.isImages) Header(R.string.surah_headers)
    if (!state.mushaf.isImages) Group {
        com.quranhub.app.ui.reader.SurahBandStyle.entries.forEachIndexed { i, style ->
            Separator(0.dp)
            SurahBandOption(style, selected = state.surahBand == style) { state.updateSurahBand(style) }
        }
    }
}

/** One surah-header style, drawn as it looks on the page (Al-Fatihah) in the current paper colours. */
@Composable
private fun SurahBandOption(style: com.quranhub.app.ui.reader.SurahBandStyle, selected: Boolean, onSelect: () -> Unit) {
    val page = com.quranhub.app.ui.theme.LocalPageStyle.current
    val colors = groupedColors()
    val label = stringResource(when (style) {
        com.quranhub.app.ui.reader.SurahBandStyle.Stars -> R.string.surah_band_stars
        com.quranhub.app.ui.reader.SurahBandStyle.Lattice -> R.string.surah_band_lattice
        com.quranhub.app.ui.reader.SurahBandStyle.Simple -> R.string.surah_band_simple
    })
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().height(56.dp).background(page.background, RoundedCornerShape(10.dp)).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(44.dp)) {
                    com.quranhub.app.ui.reader.SurahBand.draw(this, style, 0f, size.width, size.height / 2, size.height, page)
                }
                com.quranhub.app.ui.SurahCalligraphy(1, "الفاتحة", fontSize = 30.sp, color = page.ink)
            }
            Text(label, fontSize = 15.sp, color = colors.secondary, modifier = Modifier.padding(top = 6.dp))
        }
        Box(Modifier.padding(start = 12.dp)) { SettingsRadio(selected) }
    }
}

@Composable
private fun ReadingPage(state: AppState) {
    // Each option below carries its own drawing, so no preview on top.
    Spacer(Modifier.height(8.dp))
    Group {
        SwitchRow(R.string.keep_screen_on, state.keepScreenOn, state::updateKeepScreenOn,
            icon = Icons.Outlined.LightMode)
        SwitchRow(R.string.lock_portrait, state.lockPortrait, state::updateLockPortrait,
            icon = Icons.Outlined.ScreenLockPortrait)
    }
    Footer(stringResource(R.string.keep_screen_on_footer))
    Header(R.string.page_turning)
    Group {
        ThumbRows(listOf(
            Triple(false, stringResource(R.string.page_turning_sideways), stringResource(R.string.page_turning_sideways_sub)),
            Triple(true, stringResource(R.string.page_turning_vertical), stringResource(R.string.page_turning_vertical_sub)),
        ), state.verticalPages, state::updateVerticalPages) { PageTurnThumb(it, selected = it == state.verticalPages) }
    }
    Header(R.string.ayah_sheet)
    Group {
        ThumbRows(listOf(
            Triple(com.quranhub.app.ui.reader.AyahSheetStyle.Card, stringResource(R.string.ayah_sheet_card), stringResource(R.string.ayah_sheet_card_sub)),
            Triple(com.quranhub.app.ui.reader.AyahSheetStyle.Study, stringResource(R.string.ayah_sheet_study), stringResource(R.string.ayah_sheet_study_sub)),
            Triple(com.quranhub.app.ui.reader.AyahSheetStyle.Lift, stringResource(R.string.ayah_sheet_lift), stringResource(R.string.ayah_sheet_lift_sub)),
        ), state.ayahSheetStyle, state::updateAyahSheetStyle) { AyahSheetThumb(it) }
    }
    Header(R.string.page_progress_style)
    Group {
        listOf(
            ProgressStyle.Books to R.string.style_books,
            ProgressStyle.MushafMap to R.string.style_map,
            ProgressStyle.Filmstrip to R.string.style_filmstrip,
        ).forEach { (style, label) ->
            Separator(0.dp)
            val selected = state.progressStyle == style
            Row(
                Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { state.updateProgressStyle(style) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    ProgressStrip(style)
                    Text(stringResource(label), fontSize = 15.sp, color = colors.secondary, modifier = Modifier.padding(top = 6.dp))
                }
                Box(Modifier.padding(start = 12.dp)) { SettingsRadio(selected) }
            }
        }
    }
}

/** Choice rows with a small drawing of each option at the start. */
@Composable
private fun <T> GroupScope.ThumbRows(
    options: List<Triple<T, String, String?>>,
    selected: T,
    onSelect: (T) -> Unit,
    thumb: @Composable (T) -> Unit,
) {
    options.forEach { (value, label, sub) ->
        Separator(0.dp)
        Row(
            Modifier.fillMaxWidth().selectable(selected == value, role = Role.RadioButton) { onSelect(value) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            thumb(value)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(label, fontSize = 17.sp)
                if (sub != null) Text(sub, fontSize = 13.sp, color = colors.secondary)
            }
            Box(Modifier.padding(start = 12.dp)) { SettingsRadio(selected == value) }
        }
    }
}

@Composable
private fun RecitationPage(state: AppState) {
    val context = LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    var showsPicker by remember { mutableStateOf(false) }
    // Re-read after the picker closes.
    val reciter = remember(state.riwayah, showsPicker) { com.quranhub.app.audio.Reciters.selected(context, state.riwayah) }
    Header(stringResource(R.string.reciter) + " · " + stringResource(riwayahName(state.riwayah)))
    Group {
        Separator(0.dp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { showsPicker = true }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (reciter != null) {
                com.quranhub.app.ui.audio.ReciterAvatar(reciter, 40)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(reciter.title(locale).name, fontSize = 17.sp, maxLines = 1)
                    com.quranhub.app.ui.audio.subtitle(reciter, locale)?.let { Text(it, fontSize = 14.sp, color = groupedColors().secondary, maxLines = 1) }
                }
            } else {
                Text(stringResource(R.string.reciter), Modifier.weight(1f), fontSize = 17.sp)
            }
            Chevron()
        }
    }
    if (showsPicker) com.quranhub.app.ui.audio.ReciterPickerSheet(state.riwayah, null) { showsPicker = false }
    // The player loads its saved speed when it first starts; here it may not have yet.
    remember { com.quranhub.app.audio.RecitationController.init(context) }
    Header(R.string.speed)
    Group {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            com.quranhub.app.ui.audio.SpeedControl(com.quranhub.app.audio.RecitationController.speed) {
                com.quranhub.app.audio.RecitationController.changeSpeed(it)
            }
        }
    }
    Spacer(Modifier.height(28.dp))
    Group {
        SwitchRow(R.string.follow_page_swipe, state.audioFollowsSwipes, state::updateAudioFollowsSwipes)
        RecitationPreview(state)
    }
    Footer(stringResource(R.string.follow_page_swipe_footer))
    Spacer(Modifier.height(28.dp))
    remember { com.quranhub.app.data.DownloadSettings.load(context) }
    Group {
        SwitchRow(R.string.keep_played_audio, com.quranhub.app.data.DownloadSettings.keepPlayed, {
            com.quranhub.app.data.DownloadSettings.changeKeepPlayed(context, it)
        })
    }
    Footer(stringResource(R.string.keep_played_audio_footer))
}

@Composable
private fun NumbersPage(state: AppState) {
    Spacer(Modifier.height(8.dp))
    Group { NumbersPreview(state) }
    Spacer(Modifier.height(28.dp))
    Group {
        ChoiceRows(listOf(
            Triple(DigitStyle.Automatic, stringResource(R.string.digits_automatic), stringResource(R.string.settings_follows_language)),
            Triple(DigitStyle.ArabicIndic, stringResource(R.string.digits_arabic_indic), null),
            Triple(DigitStyle.Western, stringResource(R.string.digits_western), null),
        ), state.digitStyle, state::updateDigitStyle)
    }
    Footer(stringResource(R.string.settings_numbers_footer))
}

/** Automatic, العربية, English: the app's two languages, without the system list's regional duplicates. */
@Composable
private fun LanguagePage() {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val manager = remember { context.getSystemService(android.app.LocaleManager::class.java) }
    val current = remember { manager.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language ?: "" }
    Spacer(Modifier.height(8.dp))
    Group {
        ChoiceRows(listOf(
            Triple("", stringResource(R.string.digits_automatic), stringResource(R.string.language_follows_phone)),
            Triple("ar", "العربية", null),
            Triple("en", "English", null),
        ), current) { choice ->
            // The system recreates the activity in the new language.
            manager.applicationLocales = if (choice.isEmpty()) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(choice)
        }
    }
    Footer(stringResource(R.string.language_footer))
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
