package com.quranhub.app.ui.downloads

import com.quranhub.app.audio.AudioDownloads
import com.quranhub.app.audio.AudioFiles
import com.quranhub.app.audio.NetworkMonitor
import com.quranhub.app.ui.reader.sheetMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.luminance
import com.quranhub.app.audio.StorageCheck
import com.quranhub.app.data.DownloadSettings
import com.quranhub.app.audio.Reciters
import com.quranhub.app.data.DevPack
import com.quranhub.app.ui.displayName
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.width
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quranhub.app.BuildConfig
import com.quranhub.app.R
import com.quranhub.app.data.Riwayah
import com.quranhub.app.data.TafsirBook
import com.quranhub.app.data.packs.PackInfo
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.ui.localized
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.sp
import com.quranhub.app.ui.settings.Chevron
import com.quranhub.app.ui.settings.Footer
import com.quranhub.app.ui.settings.Group
import com.quranhub.app.ui.settings.GroupScope
import com.quranhub.app.ui.settings.GroupedNavBar
import com.quranhub.app.ui.settings.Header
import com.quranhub.app.ui.settings.NavRow
import com.quranhub.app.ui.settings.groupedColors

@Composable
private fun bytes(size: Long): String = com.quranhub.app.ui.fileSize(LocalContext.current, size)

/** Where Downloads is: the root, one riwayah's mushaf, the reciter list, or one reciter. */
private sealed interface DlRoute {
    data object Root : DlRoute
    data class Mushaf(val riwayah: Riwayah) : DlRoute
    data object Reciters : DlRoute
    data class Reciter(val id: String, val fromList: Boolean) : DlRoute
}

/** Settings › Downloads: two short groups, the Mushaf (Hafs, Warsh) and Recitations (downloaded reciters,
 *  then "All reciters"); each opens its own page. Drawn like the iOS app (grouped lists). */
@Composable
fun DownloadsScreen(packs: PackManager, onBack: () -> Unit, modifier: Modifier = Modifier, openReciter: String? = null) {
    var route by remember(openReciter) { mutableStateOf(openReciter?.let { DlRoute.Reciter(it, fromList = false) } ?: DlRoute.Root) }
    val back: () -> Unit = {
        route = when (val r = route) {
            DlRoute.Root -> { onBack(); DlRoute.Root }
            is DlRoute.Reciter -> if (r.fromList) DlRoute.Reciters else DlRoute.Root
            else -> DlRoute.Root
        }
    }
    BackHandler(onBack = back)
    LaunchedEffect(Unit) { packs.loadManifest() }
    // Read the revision so the lists refresh when packs are installed.
    packs.revision
    val colors = groupedColors()
    Column(modifier.fillMaxSize().background(colors.background)) {
        val title = when (val r = route) {
            DlRoute.Root -> stringResource(R.string.downloads)
            is DlRoute.Mushaf -> stringResource(riwayahLabel(r.riwayah))
            DlRoute.Reciters -> stringResource(R.string.reciters)
            is DlRoute.Reciter -> Reciters.all(LocalContext.current).firstOrNull { it.id == r.id }
                ?.name(LocalConfiguration.current.locales[0]).orEmpty()
        }
        val backLabel = when (val r = route) {
            DlRoute.Root -> stringResource(R.string.tab_settings)
            is DlRoute.Reciter -> stringResource(if (r.fromList) R.string.reciters else R.string.downloads)
            else -> stringResource(R.string.downloads)
        }
        GroupedNavBar(title, backLabel, onBack = back)
        when (val r = route) {
            DlRoute.Root -> DownloadsRoot(packs, onOpen = { route = it })
            is DlRoute.Mushaf -> MushafPacks(packs, r.riwayah)
            DlRoute.Reciters -> AllReciters(onOpen = { route = DlRoute.Reciter(it, fromList = true) })
            is DlRoute.Reciter -> ReciterPage(r.id)
        }
    }
}

private fun riwayahLabel(r: Riwayah) = if (r == Riwayah.Hafs) R.string.hafs else R.string.warsh

/** Reciters with files on the phone or a download running. */
private fun isOnPhone(context: android.content.Context, reciter: com.quranhub.app.audio.Reciter) =
    AudioDownloads.jobs.containsKey(AudioDownloads.key(reciter, null)) || AudioFiles.bytesUsed(context, reciter) > 0

@Composable
private fun DownloadsRoot(packs: PackManager, onOpen: (DlRoute) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        // Everything the app has downloaded, at a glance.
        Spacer(Modifier.height(8.dp))
        Group {
            val audio = Reciters.all(context).sumOf { AudioFiles.bytesUsed(context, it) }
            NavRow(stringResource(R.string.used_on_phone), value = bytes(packs.storage.usedBytes + audio + extraDownloadBytes(context)), trailing = {})
        }
        if (packs.manifest == null && packs.manifestError != null) {
            Spacer(Modifier.height(8.dp))
            Group {
                NavRow(stringResource(R.string.server_unreachable), packs.manifestError.orEmpty(), trailing = {
                    TextButton(onClick = { scope.launch { packs.loadManifest() } }) { Text(stringResource(R.string.try_again)) }
                })
            }
        }
        val updates = packs.updatesAvailable
        if (updates.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Group {
                NavRow(stringResource(R.string.update_all, bytes(packs.bytes(updates))), titleColor = MaterialTheme.colorScheme.primary,
                    onClick = { packs.downloadAll(updates) }, trailing = {})
            }
        }
        if (packs.packs(Riwayah.Hafs).isNotEmpty() || packs.packs(Riwayah.Warsh).isNotEmpty()) Header(R.string.mushaf)
        if (packs.packs(Riwayah.Hafs).isNotEmpty() || packs.packs(Riwayah.Warsh).isNotEmpty()) Group {
            for (riwayah in listOf(Riwayah.Hafs, Riwayah.Warsh)) {
                val all = packs.packs(riwayah)
                if (all.isEmpty()) continue
                val missing = all.filter { packs.needsDownload(it.id) }
                val busy = all.any { packs.isBusy(it.id) }
                val size = bytes(packs.bytes(all))
                val sub = when {
                    busy -> stringResource(R.string.downloading_ellipsis)
                    missing.isEmpty() -> stringResource(R.string.downloaded_size, size)
                    missing.size == all.size -> stringResource(R.string.not_downloaded_size, size)
                    else -> stringResource(R.string.partly_downloaded_size, size)
                }
                NavRow(stringResource(riwayahLabel(riwayah)), sub, onClick = { onOpen(DlRoute.Mushaf(riwayah)) }, trailing = {
                    if (missing.isEmpty() && !busy) Icon(Icons.Filled.CheckCircle, stringResource(R.string.downloaded), tint = Color(0xFF2E9E5B),
                        modifier = Modifier.padding(start = 8.dp).size(22.dp))
                    Chevron()
                })
            }
        }
        Spacer(Modifier.height(16.dp))
        Group {
            NavRow(stringResource(R.string.wifi_only), onClick = {
                DownloadSettings.change(context, !DownloadSettings.wifiOnly)
                AudioDownloads.applyNetworkSetting(context)
                packs.applyNetworkSetting()
            }, trailing = {
                androidx.compose.material3.Switch(checked = DownloadSettings.wifiOnly, onCheckedChange = {
                    DownloadSettings.change(context, it)
                    AudioDownloads.applyNetworkSetting(context)
                    packs.applyNetworkSetting()
                })
            })
        }
        Footer(stringResource(R.string.wifi_only_footer))
        Header(R.string.recitations)
        Group {
            val all = Reciters.all(context)
            all.filter { isOnPhone(context, it) }.forEach { reciter -> ReciterItem(reciter) { onOpen(DlRoute.Reciter(reciter.id, fromList = false)) } }
            NavRow(stringResource(R.string.all_reciters), value = all.size.localized(), titleColor = MaterialTheme.colorScheme.primary,
                onClick = { onOpen(DlRoute.Reciters) })
        }
        Footer(stringResource(R.string.audio_footer))
        // Tafsir and i'rab books, in the order the tafsir panel offers them.
        Header(R.string.tafsir_and_irab)
        Group {
            val arabic = LocalConfiguration.current.locales[0].language == "ar"
            TafsirBook.all.forEach { book ->
                val pack = packs.packInfo(book.packId)
                val title = if (arabic) book.name else book.nameEn
                if (pack != null) PackItem(pack, packs, title = title, confirmDelete = true)
                else NavRow(title, stringResource(R.string.not_on_server), trailing = {})
            }
        }
        Footer(stringResource(R.string.tafsir_downloads_footer))
        ExtraDownloads()
        Header(R.string.storage)
        Group {
            // Core holds what the app needs to run, so it has no delete.
            packs.packs(null).forEach { PackItem(it, packs, deletable = it.kind != "core") }
            // Recite and check's model lives here too, so it is found when freeing space.
            val recite = remember { com.quranhub.app.recite.ReciteDownloads.get(context) }
            // Deleted from Settings › Recite and check, which confirms nothing else is lost.
            if (recite.usedBytes > 0) NavRow(stringResource(R.string.recite_check), value = bytes(recite.usedBytes), trailing = {})
            if (BuildConfig.DEBUG) {
                var url by remember { mutableStateOf(packs.manifestUrl) }
                OutlinedTextField(
                    value = url, onValueChange = { url = it }, singleLine = true,
                    label = { Text(stringResource(R.string.manifest_url)) },
                    trailingIcon = {
                        IconButton(onClick = { packs.manifestUrl = url; scope.launch { packs.loadManifest() } }) {
                            Icon(Icons.Outlined.Refresh, stringResource(R.string.try_again))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        Footer(stringResource(R.string.downloads_footer))
    }
}

/** Downloads › Hafs / Warsh: download all, cancel, the packs, page fonts and delete. */
@Composable
private fun MushafPacks(packs: PackManager, riwayah: Riwayah) {
    var showsFonts by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val all = packs.packs(riwayah)
    val missing = all.filter { packs.needsDownload(it.id) }
    val busy = all.filter { packs.isBusy(it.id) }
    val fonts = all.filter { it.kind == "fonts" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Spacer(Modifier.height(8.dp))
        Group {
            if (missing.isNotEmpty()) NavRow(stringResource(R.string.download_all_size, bytes(packs.bytes(missing))),
                titleColor = MaterialTheme.colorScheme.primary, onClick = { packs.downloadAll(missing) }, trailing = {})
            if (busy.isNotEmpty()) NavRow(stringResource(R.string.cancel_downloads), titleColor = MaterialTheme.colorScheme.error,
                onClick = { busy.forEach { packs.cancel(it.id) } }, trailing = {})
            all.filter { it.kind != "fonts" }.forEach { PackItem(it, packs) }
            if (fonts.isNotEmpty()) {
                NavRow(stringResource(R.string.page_fonts), value = "${fonts.count { packs.isInstalled(it.id) }.localized()}/${fonts.size.localized()}",
                    onClick = { showsFonts = !showsFonts }, trailing = {
                        Icon(if (showsFonts) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = groupedColors().secondary,
                            modifier = Modifier.padding(start = 4.dp))
                    })
                if (showsFonts) fonts.forEach { PackItem(it, packs) }
            }
        }
        Footer(stringResource(R.string.total_size, bytes(packs.bytes(all))))
        if (all.any { packs.isInstalled(it.id) }) {
            Spacer(Modifier.height(24.dp))
            Group {
                NavRow(stringResource(R.string.delete_riwayah_downloads, stringResource(riwayahLabel(riwayah))),
                    titleColor = MaterialTheme.colorScheme.error, onClick = { confirmDelete = true }, trailing = {})
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_downloads_title)) },
            text = { Text(stringResource(R.string.delete_downloads_body)) },
            confirmButton = {
                TextButton(onClick = { packs.deleteAll(riwayah); confirmDelete = false }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Downloads › All reciters: search; the ones on the phone first, then Hafs and Warsh. */
@Composable
private fun AllReciters(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val colors = groupedColors()
    // Arabic or English, ignoring harakat, hamza seats and spelling variants.
    val matches = com.quranhub.app.audio.ReciterSearch.filter(Reciters.all(context), query)
    val onPhone = matches.filter { isOnPhone(context, it) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).height(38.dp)
                .background(colors.switchOff, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, null, tint = colors.secondary, modifier = Modifier.size(18.dp))
            Box(Modifier.weight(1f).padding(start = 6.dp)) {
                if (query.isEmpty()) Text(stringResource(R.string.search_reciters), color = colors.secondary, fontSize = 17.sp)
                BasicTextField(query, { query = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth())
            }
        }
        if (onPhone.isNotEmpty()) {
            Header(R.string.on_this_phone)
            Group { onPhone.forEach { ReciterItem(it) { onOpen(it.id) } } }
        }
        for (riwayah in listOf(Riwayah.Hafs, Riwayah.Warsh)) {
            val rest = matches.filter { it.riwayah == riwayah && it !in onPhone }
            if (rest.isEmpty()) continue
            Header(riwayahLabel(riwayah))
            Group { rest.forEach { ReciterItem(it) { onOpen(it.id) } } }
        }
    }
}

/** Reciter name, with "Downloading · 45%" or the space used underneath when there is any. */
@Composable
private fun GroupScope.ReciterItem(reciter: com.quranhub.app.audio.Reciter, onClick: () -> Unit) {
    val context = LocalContext.current
    val job = AudioDownloads.jobs[AudioDownloads.key(reciter, null)]
    val failure = AudioDownloads.failures[AudioDownloads.key(reciter, null)]
    val used = AudioFiles.bytesUsed(context, reciter)
    val sub = when {
        job?.waiting == true -> stringResource(waitingLabel())
        job != null -> stringResource(R.string.downloading_percent, (job.fraction * 100).toInt().localized())
        failure != null -> stringResource(R.string.n_of_m_failed, failure.done.localized(), failure.total.localized(), failure.failed.localized())
        used > 0 -> bytes(used)
        else -> null
    }
    NavRow(reciter.name(LocalConfiguration.current.locales[0]), sub, onClick = onClick)
}

/** What a queued download is waiting for. */
private fun waitingLabel() = when {
    !NetworkMonitor.isOnline -> R.string.waiting_for_internet
    DownloadSettings.wifiOnly && NetworkMonitor.isExpensive -> R.string.waiting_for_wifi
    else -> R.string.waiting
}

/** Downloads › one reciter: download all or single surahs, delete, space used. */
@Composable
private fun ReciterPage(id: String) {
    val context = LocalContext.current
    val reciter = Reciters.all(context).firstOrNull { it.id == id } ?: return
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }
    var noSpace by remember { mutableStateOf<Long?>(null) }
    AudioDownloads.revision
    val surahs = DevPack.get(context).store(reciter.riwayah)?.surahs?.sortedBy { it.number }.orEmpty()
    val counts = surahs.map { it.number to it.versesCount }
    val all = AudioDownloads.jobs[AudioDownloads.key(reciter, null)]
    val used = AudioFiles.bytesUsed(context, reciter)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Spacer(Modifier.height(8.dp))
        Group {
            if (all != null) {
                NavRow(stringResource(R.string.downloading_all_surahs),
                    if (all.waiting) stringResource(waitingLabel()) else stringResource(R.string.n_of_m_ayat, all.done, all.total), trailing = {
                    TextButton(onClick = { AudioDownloads.cancel(context, reciter, null) }) { Text(stringResource(R.string.cancel)) }
                })
                LinearProgressIndicator(progress = { all.fraction }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp))
            } else {
                NavRow(stringResource(R.string.download_all_surahs), titleColor = MaterialTheme.colorScheme.primary,
                    onClick = {
                        val need = AudioDownloads.remainingBytes(context, reciter) ?: 0L
                        if (StorageCheck.hasRoom(need, AudioDownloads.freeBytes(context))) confirmAll = true else noSpace = need
                    }, trailing = {
                        Icon(Icons.Outlined.Download, null, tint = MaterialTheme.colorScheme.primary)
                    })
                AudioDownloads.failures[AudioDownloads.key(reciter, null)]?.let { failure ->
                    NavRow(stringResource(R.string.n_of_m_failed, failure.done.localized(), failure.total.localized(), failure.failed.localized()), trailing = {
                        TextButton(onClick = { AudioDownloads.download(context, reciter, counts, null) }) { Text(stringResource(R.string.retry)) }
                    })
                }
            }
            NavRow(stringResource(R.string.used), value = bytes(used), trailing = {})
            if (used > 0) NavRow(stringResource(R.string.delete_audio), titleColor = MaterialTheme.colorScheme.error,
                onClick = { confirmDelete = true }, trailing = {})
        }
        reciter.bitrateKbps?.let { kbps ->
            // About 20 hours of murattal recitation in all.
            Footer(stringResource(R.string.whole_quran_size, bytes(kbps * 1000L / 8 * 3600 * 20), kbps))
        }
        Header(R.string.surahs_header)
        Group {
            surahs.forEach { surah ->
                val job = AudioDownloads.jobs[AudioDownloads.key(reciter, surah.number)]
                val done = AudioDownloads.isDownloaded(context, reciter, surah.number, surah.versesCount)
                val failure = AudioDownloads.failures[AudioDownloads.key(reciter, surah.number)].takeIf { job == null && !done }
                NavRow("${surah.number.localized()}. ${surah.displayName()}",
                    failure?.let { stringResource(R.string.n_of_m_failed, it.done.localized(), it.total.localized(), it.failed.localized()) }
                        ?: if (job?.waiting == true) stringResource(waitingLabel()) else null,
                    trailing = {
                    when {
                        job != null -> {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(40.dp)
                                .clickable { AudioDownloads.cancel(context, reciter, surah.number) }) {
                                CircularProgressIndicator(progress = { job.fraction.coerceAtLeast(0.02f) }, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                Icon(Icons.Filled.Close, stringResource(R.string.cancel), Modifier.size(12.dp))
                            }
                        }
                        done -> IconButton(onClick = { AudioDownloads.delete(context, reciter, surah.number, surah.versesCount) }) {
                            Icon(Icons.Filled.CheckCircle, stringResource(R.string.delete), tint = Color(0xFF2E9E5B))
                        }
                        else -> IconButton(onClick = { AudioDownloads.download(context, reciter, listOf(surah.number to surah.versesCount), surah.number) }) {
                            Icon(if (failure != null) Icons.Outlined.Refresh else Icons.Outlined.Download,
                                stringResource(if (failure != null) R.string.retry else R.string.download), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                })
            }
        }
    }
    if (confirmAll) {
        val need = AudioDownloads.remainingBytes(context, reciter)
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text(stringResource(R.string.download_all_title)) },
            text = {
                Text(buildString {
                    if (need != null) append(stringResource(R.string.download_all_size_body, bytes(need)))
                    if (DownloadSettings.wifiOnly) {
                        if (isNotEmpty()) append(' ')
                        append(stringResource(R.string.download_all_wifi_note))
                    }
                })
            },
            confirmButton = {
                TextButton(onClick = { AudioDownloads.download(context, reciter, counts, null); confirmAll = false }) {
                    Text(stringResource(R.string.download))
                }
            },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    noSpace?.let { need ->
        AlertDialog(
            onDismissRequest = { noSpace = null },
            title = { Text(stringResource(R.string.not_enough_space)) },
            text = { Text(stringResource(R.string.not_enough_space_body, bytes(need), bytes(AudioDownloads.freeBytes(context)))) },
            confirmButton = { TextButton(onClick = { noSpace = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_audio_title)) },
            confirmButton = {
                TextButton(onClick = { AudioDownloads.delete(context, reciter); confirmDelete = false }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** One pack inside a group: title, size / state, and one action showing its state. */
@Composable
private fun GroupScope.PackItem(pack: PackInfo, packs: PackManager, title: String? = null, confirmDelete: Boolean = false, deletable: Boolean = true) {
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    val state = packs.state(pack.id)
    val size = bytes(pack.size)
    val sub = when (state) {
        PackManager.State.NotInstalled -> size
        PackManager.State.Queued -> stringResource(if (NetworkMonitor.isOnline) R.string.waiting else R.string.waiting_for_internet)
        PackManager.State.Retrying -> stringResource(R.string.retrying)
        is PackManager.State.Downloading -> stringResource(R.string.percent_of, (state.fraction * 100).toInt().localized(), size)
        is PackManager.State.Installed -> stringResource(R.string.downloaded)
        is PackManager.State.UpdateAvailable -> stringResource(R.string.update_available, size)
        is PackManager.State.Failed -> stringResource(R.string.failed_reason, state.message)
    }
    var asking by remember { mutableStateOf(false) }
    val name = title ?: if (arabic) pack.titleAr else pack.title
    NavRow(name, sub, trailing = { PackAction(pack, packs, state, onDelete = if (confirmDelete) ({ asking = true }) else null, deletable = deletable) })
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.delete_pack_title, name)) },
        text = { Text(stringResource(R.string.delete_pack_body)) },
        confirmButton = {
            TextButton(onClick = { packs.delete(pack.id); asking = false }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Other downloads a feature adds to this page (none on this branch). */
@Composable
private fun ExtraDownloads() = Unit

/** Bytes of [ExtraDownloads], for the total at the top. */
private fun extraDownloadBytes(context: android.content.Context): Long = 0L

@Composable
private fun PackAction(pack: PackInfo, packs: PackManager, state: PackManager.State, onDelete: (() -> Unit)? = null, deletable: Boolean = true) {
    when (state) {
        PackManager.State.NotInstalled, is PackManager.State.Failed -> IconButton(onClick = { packs.download(pack.id) }) {
            Icon(if (state is PackManager.State.Failed) Icons.Outlined.Refresh else Icons.Outlined.Download,
                stringResource(R.string.download), tint = MaterialTheme.colorScheme.primary)
        }
        is PackManager.State.UpdateAvailable -> IconButton(onClick = { packs.download(pack.id) }) {
            Icon(Icons.Outlined.Sync, stringResource(R.string.update), tint = MaterialTheme.colorScheme.primary)
        }
        PackManager.State.Queued, PackManager.State.Retrying, is PackManager.State.Downloading -> {
            val target = (state as? PackManager.State.Downloading)?.fraction ?: 0f
            val progress by animateFloatAsState(target.coerceAtLeast(0.02f), label = "pack")
            IconButton(onClick = { packs.cancel(pack.id) }) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Icon(Icons.Filled.Close, stringResource(R.string.cancel), Modifier.size(12.dp))
                }
            }
        }
        is PackManager.State.Installed -> Row(verticalAlignment = Alignment.CenterVertically) {
            if (deletable) IconButton(onClick = { onDelete?.invoke() ?: packs.delete(pack.id) }) {
                Icon(Icons.Outlined.Delete, stringResource(R.string.delete), tint = groupedColors().secondary)
            }
            Icon(Icons.Filled.CheckCircle, stringResource(R.string.downloaded), tint = Color(0xFF2E9E5B))
        }
    }
}

/** First launch: pick a riwayah and download its mushaf, or keep the sample pages for now. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WelcomeSheet(packs: PackManager, current: Riwayah, onChoose: (Riwayah) -> Unit, onLater: () -> Unit) {
    var choice by rememberSaveable { mutableStateOf(current) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    /** A load has finished, so a missing manifest is a failure and not just the first frame. */
    var tried by remember { mutableStateOf(false) }
    LaunchedEffect(NetworkMonitor.isOnline) {
        NetworkMonitor.start(context)
        if (packs.manifest == null) packs.loadManifest()
        tried = true
    }
    // Only a button closes it: a stray tap outside or Back would mean "never ask again".
    ModalBottomSheet(onDismissRequest = {}, contentWindowInsets = { com.quranhub.app.ui.reader.sheetInsets() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != androidx.compose.material3.SheetValue.Hidden }),
        sheetGesturesEnabled = false, dragHandle = null,
        properties = androidx.compose.material3.ModalBottomSheetProperties(shouldDismissOnBackPress = false)) {
        // Scrolls when large text or a short screen needs it.
        Column(Modifier.fillMaxWidth().sheetMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 28.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            com.quranhub.app.ui.settings.AppIcon(64.dp, 15.dp)
            Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.welcome_body), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            for (riwayah in listOf(Riwayah.Hafs, Riwayah.Warsh)) {
                val selected = choice == riwayah
                val size = packs.bytes(packs.packs(riwayah) + packs.packs(null))
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
                        .border(1.5.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                        .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) { choice = riwayah }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(stringResource(if (riwayah == Riwayah.Hafs) R.string.hafs else R.string.warsh),
                            style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(if (riwayah == Riwayah.Hafs) R.string.welcome_hafs else R.string.welcome_warsh),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (size > 0) Text(bytes(size), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (packs.manifest == null && tried && !packs.loading) {
                Text(stringResource(R.string.welcome_offline), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { scope.launch { packs.loadManifest() } }) { Text(stringResource(R.string.try_again)) }
            } else if (packs.manifest == null) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            } else if (DownloadSettings.wifiOnly && NetworkMonitor.isExpensive) {
                Text(stringResource(R.string.welcome_wifi), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = { onChoose(choice) }, enabled = packs.manifest != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp),
                // Dark mode: deep green on the mint, not Material's purple.
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    contentColor = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF0D281E) else Color.White)) {
                Text(stringResource(R.string.download), style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = onLater) { Text(stringResource(R.string.later)) }
        }
    }
}

/** A page whose data isn't downloaded yet: fetches what it needs first and shows progress. */
@Composable
fun MissingPage(page: Int, riwayah: Riwayah, packs: PackManager, modifier: Modifier = Modifier) {
    var refreshed by remember(riwayah) { mutableStateOf(false) }
    LaunchedEffect(page, riwayah, packs.manifest, NetworkMonitor.isOnline) {
        // The page is missing but the cached manifest has nothing left to fetch for it
        // (e.g. it predates the Warsh layout packs): refresh it once.
        val nothingToFetch = packs.requiredPacks(page, riwayah).all { packs.isInstalled(it.id) }
        if (packs.manifest == null || (nothingToFetch && !refreshed)) {
            refreshed = true
            packs.loadManifest()
        }
        packs.ensure(page, riwayah)
    }
    val needed = packs.requiredPacks(page, riwayah).filter { !packs.isInstalled(it.id) }
    val failed = needed.any { packs.state(it.id) is PackManager.State.Failed }
    val progress = if (needed.isEmpty()) 0f else needed.map {
        when (val s = packs.state(it.id)) { is PackManager.State.Downloading -> s.fraction; is PackManager.State.Installed -> 1f; else -> 0f }
    }.average().toFloat()
    val animated by animateFloatAsState(progress, label = "page")
    Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { animated }, modifier = Modifier.size(64.dp), strokeWidth = 4.dp,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            Icon(if (failed) Icons.Outlined.ErrorOutline else Icons.Outlined.CloudDownload, null,
                tint = if (failed) Color(0xFFE08A00) else MaterialTheme.colorScheme.primary)
        }
        if (packs.packs.isEmpty() && !NetworkMonitor.isOnline) {
            Text(stringResource(R.string.waiting_for_internet), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        } else if (packs.packs.isEmpty()) {
            Text(stringResource(R.string.not_downloaded_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.not_downloaded_body), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val retrying = needed.any { packs.state(it.id) == PackManager.State.Retrying }
            Text(stringResource(when {
                !NetworkMonitor.isOnline -> R.string.waiting_for_internet
                failed -> R.string.download_failed
                retrying -> R.string.retrying
                else -> R.string.downloading_page
            }), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (failed && NetworkMonitor.isOnline) Button(onClick = { needed.forEach { packs.download(it.id, priority = true) } }) { Text(stringResource(R.string.try_again)) }
        }
        Text(page.localized(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

