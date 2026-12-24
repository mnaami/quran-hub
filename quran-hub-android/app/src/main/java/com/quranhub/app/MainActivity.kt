package com.quranhub.app

import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.ui.downloads.WelcomeSheet
import androidx.compose.runtime.mutableStateOf
import com.quranhub.app.ui.bookmarks.BookmarksScreen
import com.quranhub.app.ui.index.IndexScreen
import com.quranhub.app.ui.reader.ReaderScreen
import com.quranhub.app.ui.settings.SettingsScreen
import com.quranhub.app.ui.theme.QuranHubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationPermission.register(this)
        com.quranhub.app.audio.AudioDownloads.attach(this)
        if (BuildConfig.DEBUG) intent?.getStringExtra("debug.mushaf")?.let { n ->
            com.quranhub.app.data.Mushaf.entries.firstOrNull { it.name == n }?.let(AppState(this)::updateMushaf)
        }
        setContent { QuranHubApp() }
        // Debug: `--es debug.mushaf Muhammadi` switches the mushaf (persists; read before the UI starts).
        // Debug: `--es debug.downloadAll Muhammadi` downloads every pack of that mushaf and the shared ones.
        if (BuildConfig.DEBUG) intent?.getStringExtra("debug.downloadAll")?.let { n ->
            com.quranhub.app.data.Mushaf.entries.firstOrNull { it.name == n }?.let { mushaf ->
                val packs = com.quranhub.app.data.packs.PackManager.get(this)
                lifecycleScope.launch {
                    packs.loadManifest()
                    packs.downloadAll(packs.packs(mushaf) + packs.packs(null))
                }
            }
        }
        // Debug: `--ei debug.page 301` opens that page.
        if (BuildConfig.DEBUG) intent?.getIntExtra("debug.page", 0)?.takeIf { it > 0 }?.let { page ->
            AppState(this).let { it.pageShown(it.mushaf, page) }
        }
        // Debug: `--es debug.tafsir 2:3` opens that ayah's tafsir.
        if (BuildConfig.DEBUG) intent?.getStringExtra("debug.tafsir")?.split(":")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 2 }?.let { (s, a) -> com.quranhub.app.ui.reader.debugTafsir = com.quranhub.app.data.AyahRef(s, a) }
        // Debug: `--ez debug.reciteEnable true [--es debug.reciteTier lite]` turns Recite and check on (starts the download).
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("debug.reciteEnable", false) == true) {
            val recite = com.quranhub.app.recite.ReciteDownloads.get(this)
            intent?.getStringExtra("debug.reciteTier")?.let(recite::chooseTier)
            recite.enable()
        }
        // Debug: `--es debug.recite 1:1-7 [--es debug.reciteWav take.wav]` starts Recite and check on that passage,
        // from the WAV (16 kHz mono, in the app's external files folder) instead of the microphone.
        if (BuildConfig.DEBUG) intent?.getStringExtra("debug.recite")?.split(":", "-")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 3 }?.let { (s, a, b) ->
                val wav = intent?.getStringExtra("debug.reciteWav")?.let { java.io.File(getExternalFilesDir(null), it) }
                com.quranhub.app.ui.reader.debugRecite = Triple(s, a, b) to wav
            }
        // Debug: `--es debug.testMe 1:1-7 [--ez debug.testMeTouch true] [--es debug.reciteWav take.wav]` starts Test me.
        if (BuildConfig.DEBUG) intent?.getStringExtra("debug.testMe")?.split(":", "-")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 3 }?.let { (s, a, b) ->
                val wav = intent?.getStringExtra("debug.reciteWav")?.let { java.io.File(getExternalFilesDir(null), it) }
                com.quranhub.app.ui.reader.debugTestMe = Triple(Triple(s, a, b), intent?.getBooleanExtra("debug.testMeTouch", false) == true, wav)
            }
        // Debug: `--es debug.ayah 2:148` opens that ayah's long-press sheet.
        if (BuildConfig.DEBUG) intent?.getStringExtra("debug.ayah")?.split(":")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 2 }?.let { (s, a) -> com.quranhub.app.ui.reader.debugAyah = com.quranhub.app.data.AyahRef(s, a) }
        // Debug: `--es debug.play 2:255` starts recitation there.
        if (BuildConfig.DEBUG) intent?.getStringExtra("debug.play")?.split(":")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 2 }?.let { (s, a) ->
                val mushaf = AppState(this).mushaf
                // `--es debug.reciter yassin_warsh` picks the reciter (of its riwayah).
                intent?.getStringExtra("debug.reciter")?.let { id ->
                    com.quranhub.app.audio.Reciters.all(this).firstOrNull { it.id == id }?.let { com.quranhub.app.audio.Reciters.select(this, it) }
                }
                val store = com.quranhub.app.data.DevPack.get(this).store(mushaf)
                val ayah = com.quranhub.app.data.AyahRef(s, a)
                com.quranhub.app.ui.audio.playFrom(this, ayah, mushaf.riwayah, store)
                // `--ez debug.recitationOptions true` opens the recitation options.
                com.quranhub.app.ui.audio.debugOpenOptions = intent?.getBooleanExtra("debug.recitationOptions", false) == true
                // `--ez debug.repeatPage true` loops the page of that ayah.
                if (store != null && intent?.getBooleanExtra("debug.repeatPage", false) == true) {
                    store.pageOf(ayah)?.let { com.quranhub.app.ui.audio.pageRange(it, store) }?.let {
                        com.quranhub.app.audio.RecitationController.changeOptions(
                            com.quranhub.app.audio.RepeatOptions(range = it, rangeTimes = com.quranhub.app.audio.RepeatOptions.FOREVER, rangeIsPage = true))
                    }
                }
            }
    }
}

@Composable
fun QuranHubApp() {
    val context = LocalContext.current
    val state = remember {
        AppState(context).also {
            // Screenshot / UI-check hook: `am start ... --es debug.search "<text>"` opens search.
            if (BuildConfig.DEBUG && (context as? android.app.Activity)?.intent?.hasExtra("debug.search") == true) it.showsSearch = true
            // `--ei debug.scrubPreview 301` shows the chrome with the scrub preview at that page.
            val intent = (context as? android.app.Activity)?.intent
            // `--es debug.theme Dark --es debug.pageTheme Night` for theme screenshots.
            if (BuildConfig.DEBUG) {
                intent?.getStringExtra("debug.theme")?.let { n -> ThemeChoice.entries.firstOrNull { e -> e.name == n }?.let(it::updateTheme) }
                intent?.getStringExtra("debug.ayahSheet")?.let { n -> com.quranhub.app.ui.reader.AyahSheetStyle.entries.firstOrNull { it.name == n }?.let(it::updateAyahSheetStyle) }
        intent?.getStringExtra("debug.pageTheme")?.let { n -> PageTheme.entries.firstOrNull { e -> e.name == n }?.let(it::updatePageTheme) }
                if (intent?.getBooleanExtra("debug.showChrome", false) == true) it.readerChrome = true
                // `--ez debug.settings true` opens the Settings tab.
                if (intent?.hasExtra("debug.settings") == true) it.tab = Tab.Settings
                // `--es debug.settingsTopic recite` opens that topic.
                intent?.getStringExtra("debug.settingsTopic")?.let { t -> it.tab = Tab.Settings; it.settingsTopic = t }
                if (intent?.hasExtra("debug.index") == true) it.tab = Tab.Index
                // `--es debug.settingsLook hyperos|material` draws Settings like that phone's Settings app.
                intent?.getStringExtra("debug.settingsLook")?.let { l -> com.quranhub.app.ui.settings.SettingsLook.forced = l == "hyperos" }
            }
            if (BuildConfig.DEBUG && intent?.hasExtra("debug.scrubPreview") == true) {
                it.debugScrubPreview = intent.getIntExtra("debug.scrubPreview", 0).takeIf { p -> p > 0 }
                it.readerChrome = true
            }
        }
    }
    val pack = remember { DevPack.get(context) }
    var bookmarksVersion by remember { mutableIntStateOf(0) }
    DisposableEffect(pack) {
        pack.bookmarks.onChange = { bookmarksVersion++ }
        onDispose { pack.bookmarks.onChange = null }
    }
    // Numbers follow Settings › Numbers: run the UI with the locale's numbering
    // system set (language unchanged), so string resources format digits too.
    val baseConfig = LocalConfiguration.current
    val numberedContext = remember(baseConfig, state.digitStyle) {
        val config = Configuration(baseConfig)
        config.setLocales(LocaleList(state.digitStyle.locale(baseConfig.locales[0])))
        context.createConfigurationContext(config) to config
    }
    // The numbered context isn't the Activity, so keep LocalActivity pointing at it (permission prompts need it).
    val activity = androidx.activity.compose.LocalActivity.current
    CompositionLocalProvider(
        androidx.activity.compose.LocalActivity provides activity,
        LocalContext provides numberedContext.first,
        LocalConfiguration provides numberedContext.second,
        LocalResources provides numberedContext.first.resources,
    ) {
    // Settings › Reading › Lock portrait.
    androidx.compose.runtime.SideEffect {
        (context as? android.app.Activity)?.requestedOrientation =
            if (state.lockPortrait) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    QuranHubTheme(state.theme, state.pageTheme, inReader = state.tab == Tab.Read, surahBand = state.surahBand) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                // The reader is full-bleed: the tab bar slides in and out with its chrome.
                androidx.compose.animation.AnimatedVisibility(
                    // In landscape the reader leaves the tab bar out, so the page keeps some room.
                    visible = state.tab != Tab.Read || (state.readerChrome && !isLandscape()),
                    enter = com.quranhub.app.ui.reader.ChromeMotion.enter(fromTop = false),
                    exit = com.quranhub.app.ui.reader.ChromeMotion.exit(toTop = false),
                ) { NavigationBar {
                    TabItem(state, Tab.Read, R.string.tab_read, Icons.AutoMirrored.Filled.MenuBook, Icons.AutoMirrored.Outlined.MenuBook)
                    TabItem(state, Tab.Index, R.string.tab_index, Icons.AutoMirrored.Filled.FormatListBulleted, Icons.AutoMirrored.Outlined.FormatListBulleted)
                    TabItem(state, Tab.Bookmarks, R.string.tab_bookmarks, Icons.Filled.Bookmark, Icons.Outlined.BookmarkBorder)
                    TabItem(state, Tab.Settings, R.string.tab_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
                } }
            },
        ) { padding ->
            val modifier = Modifier.padding(padding)
            when (state.tab) {
                // Full-bleed: the chrome overlays the page instead of resizing it.
                // The chrome's bottom inset is computed, not taken from the Scaffold, so nothing
                // jumps when the tab bar leaves: tab bar height with the chrome, else the gesture area.
                Tab.Read -> ReaderScreen(state, pack, bookmarksVersion, com.quranhub.app.ui.reader.ChromeMotion.bottomInset(state.readerChrome && !isLandscape()))
                Tab.Index -> IndexScreen(state, pack.store(state.mushaf), modifier)
                Tab.Bookmarks -> BookmarksScreen(state, pack, bookmarksVersion, modifier)
                Tab.Settings -> SettingsScreen(state, modifier)
            }
        }
        if (state.showsSearch) {
            val packsForSearch = remember { PackManager.get(context) }
            com.quranhub.app.ui.search.SearchScreen(
                state, pack.store(state.mushaf), packsForSearch.revision,
                initialQuery = (context as? android.app.Activity)?.intent?.getStringExtra("debug.search").orEmpty(),
                onClose = { state.showsSearch = false },
            )
        }
        // First launch with nothing downloaded: offer the riwayah download.
        val packs = remember { PackManager.get(context) }
        var showsWelcome by remember {
            mutableStateOf(!state.didShowWelcome && packs.storage.installed.isEmpty())
        }
        if (showsWelcome) {
            WelcomeSheet(
                packs, state.riwayah,
                onChoose = { riwayah ->
                    val mushaf = com.quranhub.app.data.Mushaf.of(riwayah)
                    state.updateMushaf(mushaf)
                    packs.ensure(state.lastPage(mushaf), mushaf)
                    packs.downloadAll(packs.packs(mushaf) + packs.packs(null))
                    state.didShowWelcome = true
                    showsWelcome = false
                },
                onLater = { state.didShowWelcome = true; showsWelcome = false },
            )
        }
    }
}
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(
    state: AppState, tab: Tab, label: Int, selectedIcon: ImageVector, icon: ImageVector,
) {
    // Icons only; the label stays as the TalkBack description.
    val selected = state.tab == tab
    NavigationBarItem(
        selected = selected,
        onClick = { state.tab = tab },
        icon = { Icon(if (selected) selectedIcon else icon, stringResource(label), Modifier.size(26.dp)) },
        label = null,
        alwaysShowLabel = false,
    )
}

@Composable
private fun isLandscape() =
    androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
