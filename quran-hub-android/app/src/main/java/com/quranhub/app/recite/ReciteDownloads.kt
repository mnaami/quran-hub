package com.quranhub.app.recite

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.quranhub.app.R
import com.quranhub.app.data.DownloadSettings
import com.quranhub.app.data.packs.PackNotifications
import com.quranhub.app.data.packs.PackStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** A Tilawa model size (`assets/tilawa/models-v3.json`, bundled: ids, sizes and sha256 only, never the model). */
data class ModelTier(val tier: String, val id: String, val version: String, val fileName: String, val bytes: Long, val sha256: String) {
    /** On tilawa.dev/v3 under models/; in the SDK's cache as `id@version/model.onnx`, the key the SDK looks for. */
    val file get() = RemoteFile("models/$id/$version/$fileName", "$id@$version/$fileName", bytes, sha256)
}

/**
 * A file on tilawa.dev/v3 (immutable paths) and its key in the Tilawa SDK's cache: we download it there ourselves
 * (Wi-Fi rule, resume, progress), and the SDK finds it in place and never downloads it again.
 */
data class RemoteFile(val path: String, val localName: String, val bytes: Long, val sha256: String)

/**
 * Recite and check: on-demand download of Tilawa's model and Quran reference from tilawa.dev, the same way other
 * downloads in the app work (WorkManager, resume with Range, progress, Wi-Fi rule, sha256 against Tilawa's published
 * values, delete). Nothing is fetched until the user turns the feature on.
 */
class ReciteDownloads private constructor(private val context: Context) {
    sealed interface State {
        data object NotInstalled : State
        data object Queued : State
        data class Downloading(val fraction: Float) : State
        data object Installed : State
        data class Failed(val message: String) : State
    }

    private val prefs = context.getSharedPreferences("recite", Context.MODE_PRIVATE)
    private val work = WorkManager.getInstance(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    /** The Tilawa SDK's cache (`Tilawa.create` reads `noBackupFilesDir/tilawa`). */
    val dir = File(context.noBackupFilesDir, "tilawa").apply { mkdirs() }

    private val registry = JSONObject(context.assets.open("tilawa/models-v3.json").bufferedReader().readText())

    val tiers: List<ModelTier> = run {
        val a = registry.getJSONArray("tiers")
        (0 until a.length()).map { i ->
            val t = a.getJSONObject(i)
            ModelTier(t.getString("tier"), t.getString("id"), t.getString("version"), t.getString("file"), t.getLong("bytes"), t.getString("sha256"))
        }
    }

    /** The Quran reference the v3 models use, at its SDK cache key. */
    val reference: RemoteFile = registry.getJSONObject("reference").let {
        RemoteFile(it.getString("path"), it.getString("path"), it.getLong("bytes"), it.getString("sha256"))
    }

    /** Settings › Recite and check is on. */
    var enabled by mutableStateOf(prefs.getBoolean("enabled", false)); private set
    /** "full" (68 MB, default) or "lite" (25 MB). */
    var tierName by mutableStateOf(prefs.getString("tier", "full") ?: "full"); private set
    /** Bumped when files are installed or removed. */
    var revision by mutableIntStateOf(0); private set
    private val workStates = mutableStateMapOf<String, State>()

    val tier: ModelTier get() = tiers.first { it.tier == tierName }
    val files: List<RemoteFile> get() = listOf(tier.file, reference)

    init {
        scope.launch { work.getWorkInfosByTagFlow(TAG).collect(::onWork) }
        // Tilawa 1.0's files (v1 model, ref-v2) lived in filesDir/tilawa: the v3 ones replace them.
        val old = File(context.filesDir, "tilawa")
        if (old.exists()) scope.launch(Dispatchers.IO) {
            old.deleteRecursively()
            File(context.cacheDir, "tilawa-parts").deleteRecursively()
            withContext(Dispatchers.Main) { revision++; if (enabled) downloadMissing() }
        }
    }

    fun local(file: RemoteFile) = File(dir, file.localName)
    fun isInstalled(file: RemoteFile) = local(file).let { it.exists() && it.length() == file.bytes }
    val ready: Boolean get() { revision; return files.all(::isInstalled) }
    val usedBytes: Long get() { revision; return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    /** Model and reference together. */
    val state: State get() {
        revision
        val parts = files.map { stateOf(it) to it.bytes }
        parts.firstNotNullOfOrNull { (s, _) -> s as? State.Failed }?.let { return it }
        if (parts.all { it.first == State.Installed }) return State.Installed
        if (parts.none { it.first is State.Downloading || it.first == State.Queued }) return State.NotInstalled
        if (parts.none { it.first is State.Downloading } && parts.none { it.first == State.Installed }) return State.Queued
        val total = parts.sumOf { it.second }.toFloat()
        val done = parts.sumOf { (s, b) ->
            when (s) { State.Installed -> b.toDouble(); is State.Downloading -> (s.fraction * b).toDouble(); else -> 0.0 }
        }
        return State.Downloading((done / total).toFloat())
    }

    private fun stateOf(file: RemoteFile): State = workStates[file.localName] ?: if (isInstalled(file)) State.Installed else State.NotInstalled

    /** Turns the feature on and fetches what is missing. */
    fun enable() {
        enabled = true
        prefs.edit { putBoolean("enabled", true) }
        com.quranhub.app.NotificationPermission.requestIfNeeded(context)
        downloadMissing()
    }

    /** Turns the feature off; the files stay until [delete]. */
    fun disable() {
        enabled = false
        prefs.edit { putBoolean("enabled", false) }
        files.forEach { work.cancelUniqueWork("tilawa-${it.localName}") }
    }

    fun chooseTier(name: String) {
        if (name == tierName || tiers.none { it.tier == name }) return
        val old = tier.file
        work.cancelUniqueWork("tilawa-${old.localName}")
        tierName = name
        prefs.edit { putString("tier", name) }
        // One model at a time on the phone: the other size goes once this one is chosen.
        ReciteController.releaseEngine()
        scope.launch(Dispatchers.IO) { local(old).parentFile?.deleteRecursively(); partOf(old).delete(); withContext(Dispatchers.Main) { revision++ } }
        if (enabled) downloadMissing()
    }

    fun downloadMissing() = files.filterNot(::isInstalled).forEach(::download)

    private fun download(file: RemoteFile) {
        val request = OneTimeWorkRequestBuilder<TilawaDownloadWorker>()
            .setInputData(workDataOf(KEY_PATH to file.path, KEY_NAME to file.localName, KEY_BYTES to file.bytes, KEY_SHA to file.sha256))
            .addTag(TAG).addTag("tilawa:${file.localName}")
            .setConstraints(Constraints.Builder().setRequiredNetworkType(DownloadSettings.networkType(context)).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .build()
        workStates[file.localName] = State.Queued
        work.enqueueUniqueWork("tilawa-${file.localName}", ExistingWorkPolicy.KEEP, request)
    }

    /** Removes the model and reference (and partial downloads); the setting stays as it is. */
    fun delete() {
        files.forEach { work.cancelUniqueWork("tilawa-${it.localName}") }
        workStates.clear()
        ReciteController.releaseEngine()
        scope.launch(Dispatchers.IO) {
            dir.listFiles()?.forEach { it.deleteRecursively() }
            File(context.cacheDir, "tilawa-parts").deleteRecursively()
            withContext(Dispatchers.Main) { revision++ }
        }
    }

    internal fun partOf(file: RemoteFile) = File(File(context.cacheDir, "tilawa-parts").apply { mkdirs() }, "${file.localName.replace('/', '_')}.part")

    private fun onWork(infos: List<WorkInfo>) {
        val next = HashMap<String, State>()
        var finished = false
        for (info in infos) {
            val name = info.tags.firstOrNull { it.startsWith("tilawa:") }?.removePrefix("tilawa:") ?: continue
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> next[name] = State.Queued
                WorkInfo.State.RUNNING -> {
                    val done = info.progress.getLong(KEY_DONE, 0)
                    val total = info.progress.getLong(KEY_TOTAL, 0)
                    next[name] = State.Downloading(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f)
                }
                WorkInfo.State.FAILED -> if (!File(dir, name).exists()) next[name] = State.Failed(info.outputData.getString(KEY_ERROR) ?: "failed")
                WorkInfo.State.SUCCEEDED -> finished = true
                else -> Unit
            }
        }
        workStates.keys.retainAll(next.keys)
        workStates.putAll(next)
        if (finished) revision++
    }

    companion object {
        const val BASE = "https://tilawa.dev/v3/"
        const val TAG = "tilawa"
        const val KEY_PATH = "path"
        const val KEY_NAME = "name"
        const val KEY_BYTES = "bytes"
        const val KEY_SHA = "sha"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"

        @Volatile private var instance: ReciteDownloads? = null
        fun get(context: Context): ReciteDownloads = instance ?: synchronized(this) {
            instance ?: ReciteDownloads(context.applicationContext).also { instance = it }
        }
    }
}

/** Downloads one Tilawa file with resume, checks its size and sha256, then moves it into place. */
class TilawaDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val d = ReciteDownloads.get(applicationContext)
        val file = RemoteFile(
            inputData.getString(ReciteDownloads.KEY_PATH) ?: return@withContext Result.failure(),
            inputData.getString(ReciteDownloads.KEY_NAME) ?: return@withContext Result.failure(),
            inputData.getLong(ReciteDownloads.KEY_BYTES, 0), inputData.getString(ReciteDownloads.KEY_SHA).orEmpty(),
        )
        val part = d.partOf(file)
        try {
            download(URL(ReciteDownloads.BASE + file.path), part, file.bytes)
            if (part.length() != file.bytes) throw IntegrityException("${file.localName}: ${part.length()} of ${file.bytes} bytes")
            if (PackStorage.sha256(part) != file.sha256) throw IntegrityException("${file.localName}: checksum mismatch")
            val target = d.local(file).apply { parentFile?.mkdirs() }
            if (!part.renameTo(target)) { part.copyTo(target, overwrite = true); part.delete() }
            Result.success()
        } catch (e: IntegrityException) {
            part.delete()
            Result.failure(workDataOf(ReciteDownloads.KEY_ERROR to e.message))
        } catch (e: Exception) {
            if (isStopped) Result.failure()
            else if (runAttemptCount < 3) Result.retry()
            else Result.failure(workDataOf(ReciteDownloads.KEY_ERROR to (e.message ?: e.javaClass.simpleName)))
        }
    }

    private suspend fun download(url: URL, part: File, expected: Long) {
        var have = if (part.exists()) part.length() else 0L
        if (have > expected) { part.delete(); have = 0 }
        if (have == expected) return
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            // tilawa.dev paths are immutable, so a partial file can always be continued.
            if (have > 0) setRequestProperty("Range", "bytes=$have-")
        }
        try {
            val code = conn.responseCode
            val append = code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && !append) throw java.io.IOException("HTTP $code")
            var written = if (append) have else 0L
            var lastReport = -1L
            conn.inputStream.buffered().use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        if (isStopped) throw java.io.InterruptedIOException("stopped")
                        val n = input.read(buf)
                        if (n < 0) break
                        if (written + n > expected) throw IntegrityException("larger than the expected $expected bytes")
                        out.write(buf, 0, n)
                        written += n
                        if (written - lastReport > 256 * 1024 || written == expected) {
                            lastReport = written
                            setProgress(workDataOf(ReciteDownloads.KEY_DONE to written, ReciteDownloads.KEY_TOTAL to expected))
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = PackNotifications.progress(applicationContext, R.string.recite_downloading)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(PackNotifications.ID + 7, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else ForegroundInfo(PackNotifications.ID + 7, notification)
    }

    private class IntegrityException(message: String) : Exception(message)
}
