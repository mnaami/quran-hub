package com.quranhub.app.ui.downloads

import com.quranhub.app.audio.AudioDownloads
import com.quranhub.app.audio.AudioFiles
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
import com.quranhub.app.data.packs.PackInfo
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.ui.localized
import kotlinx.coroutines.launch

@Composable
private fun bytes(size: Long): String = Formatter.formatShortFileSize(LocalContext.current, size)

/** Settings › Downloads: per-pack size and progress, download / cancel / delete, download all, updates. */
@Composable
fun DownloadsScreen(packs: PackManager, onBack: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var showsFonts by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Riwayah?>(null) }
    val context = LocalContext.current
    var expandedReciter by rememberSaveable { mutableStateOf<String?>(null) }
    AudioDownloads.revision
    LaunchedEffect(Unit) { packs.loadManifest() }
    // Read the revision so the list refreshes when packs are installed.
    packs.revision

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.downloads), style = MaterialTheme.typography.headlineMedium)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
            if (packs.manifest == null && packs.manifestError != null) {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.ErrorOutline, null, tint = Color(0xFFE08A00))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(stringResource(R.string.server_unreachable))
                            Text(packs.manifestError.orEmpty(), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { scope.launch { packs.loadManifest() } }) { Text(stringResource(R.string.try_again)) }
                    }
                }
            }
            val updates = packs.updatesAvailable
            if (updates.isNotEmpty()) item {
                ActionRow(Icons.Outlined.Sync, stringResource(R.string.update_all, bytes(packs.bytes(updates)))) { packs.downloadAll(updates) }
            }
            for (riwayah in listOf(Riwayah.Hafs, Riwayah.Warsh)) {
                val all = packs.packs(riwayah)
                if (all.isEmpty()) continue
                item { SectionHeader(stringResource(if (riwayah == Riwayah.Hafs) R.string.hafs else R.string.warsh)) }
                val missing = all.filter { packs.needsDownload(it.id) }
                val busy = all.filter { packs.isBusy(it.id) }
                if (missing.isNotEmpty()) item {
                    ActionRow(Icons.Outlined.CloudDownload, stringResource(R.string.download_all_size, bytes(packs.bytes(missing)))) {
                        packs.downloadAll(missing)
                    }
                }
                if (busy.isNotEmpty()) item {
                    ActionRow(Icons.Filled.Close, stringResource(R.string.cancel_downloads), MaterialTheme.colorScheme.error) {
                        busy.forEach { packs.cancel(it.id) }
                    }
                }
                items(all.filter { it.kind != "fonts" }, key = { it.id }) { PackRow(it, packs) }
                val fonts = all.filter { it.kind == "fonts" }
                if (fonts.isNotEmpty()) {
                    item(key = "fonts-$riwayah") {
                        Row(
                            Modifier.fillMaxWidth().clickable { showsFonts = !showsFonts }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.page_fonts), Modifier.weight(1f))
                            Text("${fonts.count { packs.isInstalled(it.id) }.localized()}/${fonts.size.localized()}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(if (showsFonts) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null,
                                modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    if (showsFonts) items(fonts, key = { it.id }) { PackRow(it, packs, Modifier.padding(start = 16.dp)) }
                }
                if (all.any { packs.isInstalled(it.id) }) item {
                    ActionRow(Icons.Outlined.Delete, stringResource(R.string.delete_riwayah_downloads,
                        stringResource(if (riwayah == Riwayah.Hafs) R.string.hafs else R.string.warsh)),
                        MaterialTheme.colorScheme.error) { confirmDelete = riwayah }
                }
                item {
                    Text(stringResource(R.string.total_size, bytes(packs.bytes(all))), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            }
            for (riwayah in Riwayah.entries) audioSection(context, riwayah, expandedReciter) { expandedReciter = it }
            packs.packs(null).takeIf { it.isNotEmpty() }?.let { core ->
                item { SectionHeader(stringResource(R.string.shared)) }
                items(core, key = { it.id }) { PackRow(it, packs) }
            }
            item { SectionHeader(stringResource(R.string.storage)) }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.used), Modifier.weight(1f))
                    Text(bytes(packs.storage.usedBytes), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (BuildConfig.DEBUG) item {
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
            item {
                Text(stringResource(R.string.downloads_footer), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
        }
    }

    confirmDelete?.let { riwayah ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_downloads_title)) },
            text = { Text(stringResource(R.string.delete_downloads_body)) },
            confirmButton = {
                TextButton(onClick = { packs.deleteAll(riwayah); confirmDelete = null }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String,
                      color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Text(text, color = color, modifier = Modifier.padding(start = 16.dp))
    }
}

/** One pack: title, size / state, and one action showing its state. */
@Composable
fun PackRow(pack: PackInfo, packs: PackManager, modifier: Modifier = Modifier) {
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    val state = packs.state(pack.id)
    val size = bytes(pack.size)
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (arabic) pack.titleAr else pack.title)
            Text(
                when (state) {
                    PackManager.State.NotInstalled -> size
                    PackManager.State.Queued -> stringResource(R.string.waiting)
                    is PackManager.State.Downloading -> stringResource(R.string.percent_of, (state.fraction * 100).toInt().localized(), size)
                    is PackManager.State.Installed -> stringResource(R.string.downloaded)
                    is PackManager.State.UpdateAvailable -> stringResource(R.string.update_available, size)
                    is PackManager.State.Failed -> stringResource(R.string.failed_reason, state.message)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state is PackManager.State.Failed) Color(0xFFE08A00) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (state) {
            PackManager.State.NotInstalled, is PackManager.State.Failed -> IconButton(onClick = { packs.download(pack.id) }) {
                Icon(if (state is PackManager.State.Failed) Icons.Outlined.Refresh else Icons.Outlined.CloudDownload,
                    stringResource(R.string.download), tint = MaterialTheme.colorScheme.primary)
            }
            is PackManager.State.UpdateAvailable -> IconButton(onClick = { packs.download(pack.id) }) {
                Icon(Icons.Outlined.Sync, stringResource(R.string.update), tint = MaterialTheme.colorScheme.primary)
            }
            PackManager.State.Queued, is PackManager.State.Downloading -> {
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
                IconButton(onClick = { packs.delete(pack.id) }) {
                    Icon(Icons.Outlined.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Filled.CheckCircle, stringResource(R.string.downloaded), tint = Color(0xFF2E9E5B))
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

/** First launch: pick a riwayah and download its mushaf, or keep the sample pages for now. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WelcomeSheet(packs: PackManager, current: Riwayah, onChoose: (Riwayah) -> Unit, onLater: () -> Unit) {
    var choice by rememberSaveable { mutableStateOf(current) }
    LaunchedEffect(Unit) { if (packs.manifest == null) packs.loadManifest() }
    ModalBottomSheet(onDismissRequest = onLater, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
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
                        .clickable { choice = riwayah }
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
            AnimatedVisibility(packs.manifest == null && !packs.loading) {
                Text(stringResource(R.string.welcome_offline), color = Color(0xFFE08A00), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = { onChoose(choice) }, enabled = packs.manifest != null,
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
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
    LaunchedEffect(page, riwayah, packs.manifest) {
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
        if (packs.packs.isEmpty()) {
            Text(stringResource(R.string.not_downloaded_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.not_downloaded_body), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stringResource(if (failed) R.string.download_failed else R.string.downloading_page), style = MaterialTheme.typography.titleMedium)
            if (failed) Button(onClick = { needed.forEach { packs.download(it.id, priority = true) } }) { Text(stringResource(R.string.try_again)) }
        }
        Text(page.localized(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Downloads › Audio · <riwayah>: one expandable row per reciter, with every surah inside. */
private fun androidx.compose.foundation.lazy.LazyListScope.audioSection(
    context: android.content.Context, riwayah: Riwayah, expanded: String?, onExpand: (String?) -> Unit,
) {
    val reciters = Reciters.forRiwayah(context, riwayah)
    if (reciters.isEmpty()) return
    val surahs = DevPack.get(context).store(riwayah)?.surahs?.sortedBy { it.number }.orEmpty()
    val counts = surahs.map { it.number to it.versesCount }
    item(key = "audio-$riwayah") {
        SectionHeader("${context.getString(R.string.audio)} · ${context.getString(if (riwayah == Riwayah.Hafs) R.string.hafs else R.string.warsh)}")
    }
    reciters.forEach { reciter ->
        val open = expanded == reciter.id
        item(key = "reciter-${reciter.id}") {
            val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            val all = AudioDownloads.jobs[AudioDownloads.key(reciter, null)]
            Row(
                Modifier.fillMaxWidth().clickable { onExpand(if (open) null else reciter.id) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(reciter.name(locale), Modifier.weight(1f))
                val used = AudioFiles.bytesUsed(context, reciter)
                when {
                    all != null -> LinearProgressIndicator(progress = { all.fraction }, modifier = Modifier.width(64.dp))
                    used > 0 -> Text(bytes(used), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.padding(start = 8.dp))
            }
        }
        if (open) {
            item(key = "reciter-${reciter.id}-actions") {
                val all = AudioDownloads.jobs[AudioDownloads.key(reciter, null)]
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    if (all != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.downloading_all_surahs), Modifier.weight(1f))
                            TextButton(onClick = { AudioDownloads.cancel(reciter, null) }) { Text(stringResource(R.string.cancel)) }
                        }
                        LinearProgressIndicator(progress = { all.fraction }, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.n_of_m_ayat, all.done, all.total), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        TextButton(onClick = { AudioDownloads.download(context, reciter, counts, null) }) {
                            Icon(Icons.Outlined.Download, null)
                            Text(stringResource(R.string.download_all_surahs), Modifier.padding(start = 8.dp))
                        }
                    }
                    reciter.bitrateKbps?.let { kbps ->
                        // About 20 hours of murattal recitation in all.
                        Text(stringResource(R.string.whole_quran_size, bytes(kbps * 1000L / 8 * 3600 * 20), kbps),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (AudioFiles.bytesUsed(context, reciter) > 0) {
                        TextButton(onClick = { AudioDownloads.delete(context, reciter) }) {
                            Text(stringResource(R.string.delete_audio), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            items(surahs, key = { "reciter-${reciter.id}-${it.number}" }) { surah ->
                val job = AudioDownloads.jobs[AudioDownloads.key(reciter, surah.number)]
                val done = AudioDownloads.isDownloaded(context, reciter, surah.number, surah.versesCount)
                Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 8.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${surah.number.localized()}. ${surah.displayName()}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    when {
                        job != null -> {
                            LinearProgressIndicator(progress = { job.fraction }, modifier = Modifier.width(56.dp))
                            IconButton(onClick = { AudioDownloads.cancel(reciter, surah.number) }) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
                        }
                        done -> IconButton(onClick = { AudioDownloads.delete(context, reciter, surah.number, surah.versesCount) }) {
                            Icon(Icons.Filled.CheckCircle, stringResource(R.string.delete), tint = Color(0xFF2E7D32))
                        }
                        else -> IconButton(onClick = { AudioDownloads.download(context, reciter, listOf(surah.number to surah.versesCount), surah.number) }) {
                            Icon(Icons.Outlined.Download, stringResource(R.string.download))
                        }
                    }
                }
            }
        }
    }
    item(key = "audio-$riwayah-footer") {
        Text(context.getString(R.string.audio_footer), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    }
}
