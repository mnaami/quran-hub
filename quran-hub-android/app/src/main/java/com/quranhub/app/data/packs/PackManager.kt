package com.quranhub.app.data.packs

import android.util.Log
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.quranhub.app.BuildConfig
import com.quranhub.app.data.DownloadSettings
import com.quranhub.app.data.Mushaf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Manifest, pack states and download control (WorkManager), observable from
 * Compose. Same behaviour as the iOS PackManager.
 */
class PackManager private constructor(private val context: Context) {
    sealed interface State {
        data object NotInstalled : State
        data object Queued : State
        /** The last attempt failed; WorkManager tries again by itself. */
        data object Retrying : State
        data class Downloading(val fraction: Float) : State
        data class Installed(val version: Int) : State
        data class UpdateAvailable(val installed: Int) : State
        data class Failed(val message: String) : State
    }

    val storage = PackStorage(File(context.filesDir, "packs"))
    private val prefs = context.getSharedPreferences("packs", Context.MODE_PRIVATE)
    private val work = WorkManager.getInstance(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var manifest by mutableStateOf<PackManifest?>(null)
        private set
    var manifestError by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    /** Bumped when installed content changes, so pages and stores reload. */
    var revision by mutableIntStateOf(0)
        private set
    private val workStates = mutableStateMapOf<String, State>()

    var manifestUrl: String
        // Only debug builds can point at another server (Settings › Downloads); release always uses the built-in one.
        get() = (if (BuildConfig.DEBUG) prefs.getString("manifestUrl", null) else null) ?: BuildConfig.DEFAULT_MANIFEST_URL
        set(value) = prefs.edit().putString("manifestUrl", value).apply()

    init {
        manifest = runCatching { PackManifest.parse(storage.manifestCache.readText()) }.getOrNull()
        scope.launch {
            work.getWorkInfosByTagFlow(PackDownloadWorker.TAG).collect { infos -> onWork(infos) }
        }
    }

    val packs: List<PackInfo> get() = manifest?.usable(APP_VERSION).orEmpty()

    /** Packs of [mushaf] (null: shared packs). Tafsir packs are left out: the ayah sheet fetches them. */
    fun packs(mushaf: Mushaf?): List<PackInfo> =
        packs.filter { it.riwayah == mushaf?.packKey && it.kind != "tafsir" }

    fun packInfo(id: String) = packs.firstOrNull { it.id == id }

    fun resolve(url: String): URL = URL(URL(manifestUrl), url)

    suspend fun loadManifest() {
        if (loading) return // several missing pages ask at once: one request is enough
        loading = true
        try {
            val text = withContext(Dispatchers.IO) {
                val conn = URL(manifestUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 10_000
                conn.readTimeout = 15_000
                try {
                    if (conn.responseCode != 200) throw java.io.IOException("HTTP ${conn.responseCode}")
                    conn.inputStream.bufferedReader().readText()
                } finally { conn.disconnect() }
            }
            manifest = PackManifest.parse(text)
            withContext(Dispatchers.IO) { storage.manifestCache.writeText(text) }
            manifestError = null
        } catch (e: Exception) {
            Log.w("PackManager", "manifest $manifestUrl failed", e)
            manifestError = e.message ?: e.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    // region State

    fun state(id: String): State {
        workStates[id]?.let { return it }
        val have = storage.installed[id] ?: return State.NotInstalled
        val latest = packInfo(id)
        return if (latest != null && latest.version > have.version) State.UpdateAvailable(have.version)
        else State.Installed(have.version)
    }

    fun isInstalled(id: String) = storage.installed.containsKey(id)

    fun isBusy(id: String) = when (state(id)) { State.Queued, State.Retrying, is State.Downloading -> true; else -> false }

    fun needsDownload(id: String) = when (state(id)) {
        State.NotInstalled, is State.UpdateAvailable, is State.Failed -> true
        else -> false
    }

    val updatesAvailable: List<PackInfo> get() = packs.filter { state(it.id) is State.UpdateAvailable }

    fun bytes(packs: List<PackInfo>) = packs.sumOf { it.size }

    private fun onWork(infos: List<WorkInfo>) {
        val before = storage.revision
        val next = HashMap<String, State>()
        for (info in infos) {
            val id = info.tags.firstOrNull { it.startsWith("pack:") }?.removePrefix("pack:") ?: continue
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                    next[id] = if (info.runAttemptCount > 0) State.Retrying else State.Queued
                WorkInfo.State.RUNNING -> {
                    // Running but waiting for a download slot: no progress reported yet.
                    if (!info.progress.keyValueMap.containsKey(PackDownloadWorker.KEY_TOTAL)) {
                        next[id] = State.Queued
                        continue
                    }
                    val done = info.progress.getLong(PackDownloadWorker.KEY_DONE, 0)
                    val total = info.progress.getLong(PackDownloadWorker.KEY_TOTAL, packInfo(id)?.size ?: 0)
                    next[id] = State.Downloading(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f)
                }
                WorkInfo.State.FAILED -> info.outputData.getString(PackDownloadWorker.KEY_ERROR)?.let {
                    if (!isInstalled(id)) next[id] = State.Failed(it)
                }
                else -> Unit
            }
        }
        workStates.keys.retainAll(next.keys)
        workStates.putAll(next)
        if (storage.revision != before || revision != storage.revision) revision = storage.revision
    }

    // endregion

    // region Downloads

    fun download(id: String, priority: Boolean = false) {
        val info = packInfo(id) ?: return
        if (isBusy(id) && !priority) return
        if (!priority) com.quranhub.app.NotificationPermission.requestIfNeeded(context)
        // Queued for Wi-Fi but the reader needs it now on mobile data: requeue it without that rule.
        val heldForWifi = priority && state(id) == State.Queued && DownloadSettings.wifiOnly &&
            com.quranhub.app.audio.NetworkMonitor.isExpensive
        val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
            .setInputData(workDataOf(PackDownloadWorker.KEY_ID to id))
            .addTag(PackDownloadWorker.TAG)
            .addTag("pack:$id")
            // Wi-Fi only applies to bulk downloads: a page the reader has open, and tafsir books, still load on mobile data.
            .setConstraints(Constraints.Builder().setRequiredNetworkType(
                if (priority || !followsWifiOnly(info)) NetworkType.CONNECTED else DownloadSettings.networkType(context)).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .apply { if (priority) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        workStates[id] = State.Queued
        // KEEP: a running download continues; REPLACE only for a newer version.
        val policy = if (state(id) is State.UpdateAvailable || storage.installed[id]?.version?.let { it < info.version } == true)
            ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        work.enqueueUniqueWork("pack-$id", when {
            heldForWifi -> ExistingWorkPolicy.REPLACE
            priority -> ExistingWorkPolicy.KEEP
            else -> policy
        }, request)
    }

    /** The Wi-Fi setting changed: downloads waiting or running continue under the new rule. */
    fun applyNetworkSetting() {
        packs.filter { isBusy(it.id) && followsWifiOnly(it) }.forEach { pack ->
            val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
                .setInputData(workDataOf(PackDownloadWorker.KEY_ID to pack.id))
                .addTag(PackDownloadWorker.TAG)
                .addTag("pack:${pack.id}")
                .setConstraints(Constraints.Builder().setRequiredNetworkType(DownloadSettings.networkType(context)).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
                .build()
            work.enqueueUniqueWork("pack-${pack.id}", ExistingWorkPolicy.REPLACE, request)
        }
    }

    /** "Wi-Fi only" covers reciters and mushaf packs (as its footer says); tafsir books are small and load anywhere. */
    private fun followsWifiOnly(pack: PackInfo) = pack.kind != "tafsir"

    fun downloadAll(packs: List<PackInfo>) = packs.filter { needsDownload(it.id) }.forEach { download(it.id) }

    /** Packs needed to show [page] in [mushaf]. */
    fun requiredPacks(page: Int, mushaf: Mushaf): List<PackInfo> = packs.filter { p ->
        (p.riwayah == mushaf.packKey || p.kind == "core") &&
            (!p.isPages || (p.pages?.contains(page) ?: false))
    }

    /** Downloads what [page] needs ahead of the rest (expedited work). */
    fun ensure(page: Int, mushaf: Mushaf) {
        requiredPacks(page, mushaf).filter { needsDownload(it.id) || state(it.id) == State.Queued }.forEach { download(it.id, priority = true) }
    }

    fun cancel(id: String) {
        work.cancelUniqueWork("pack-$id")
        workStates.remove(id)
    }

    fun delete(id: String) {
        cancel(id)
        scope.launch(Dispatchers.IO) {
            storage.remove(id)
            withContext(Dispatchers.Main) { revision = storage.revision }
        }
    }

    fun deleteAll(mushaf: Mushaf?) = packs(mushaf).filter { isInstalled(it.id) }.forEach { delete(it.id) }

    // endregion

    companion object {
        const val APP_VERSION = BuildConfig.VERSION_NAME
        @Volatile private var instance: PackManager? = null

        fun get(context: Context): PackManager = instance ?: synchronized(this) {
            instance ?: PackManager(context.applicationContext).also { instance = it }
        }
    }
}
