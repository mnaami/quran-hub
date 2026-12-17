package com.quranhub.app.audio

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import android.os.StatFs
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
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.DownloadSettings
import com.quranhub.app.data.packs.PackNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Downloads a reciter's files for offline playback (a surah or every surah), straight from
 * the reciter's server into [AudioFiles]. Nothing is re-hosted: the recordings may not be
 * redistributed through our pack server (see audio-sources.md). Runs under WorkManager, so a
 * job survives the app being closed and waits for the network; a job's failures stay visible
 * after it ends, until it is retried.
 */
object AudioDownloads {
    data class Job(val done: Int, val total: Int, val failed: Int = 0, val waiting: Boolean = false) {
        val fraction get() = if (total == 0) 1f else done.toFloat() / total
    }

    /** How a finished job went, kept until it is retried or the files are deleted. */
    data class Failure(val done: Int, val total: Int, val failed: Int)

    /** Running jobs by "reciter/surah" ("reciter/all" for every surah). */
    val jobs = mutableStateMapOf<String, Job>()
    /** Finished jobs with failed files, same keys. */
    val failures = mutableStateMapOf<String, Failure>()
    /** Bumped when files change, so the UI re-reads sizes. */
    var revision by mutableIntStateOf(0); private set
    /** A reciter the mini player asked Settings › Downloads to open. */
    var pendingReciter by mutableStateOf<String?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var attached = false

    /** A played file was saved with the downloads (AudioCache.keep). */
    fun filesChanged() { revision++ }

    fun key(reciter: Reciter, surah: Int?) = "${reciter.id}/${surah ?: "all"}"

    /** Follow the work queue; called once at app start. */
    fun attach(context: Context) {
        if (attached) return
        attached = true
        val app = context.applicationContext
        DownloadSettings.load(app)
        NetworkMonitor.start(app)
        failurePrefs(app).all.forEach { (key, value) ->
            val parts = (value as? String)?.split(",")?.mapNotNull { it.toIntOrNull() }.orEmpty()
            if (parts.size == 3) failures[key] = Failure(parts[0], parts[1], parts[2])
        }
        scope.launch {
            WorkManager.getInstance(app).getWorkInfosByTagFlow(AudioDownloadWorker.TAG).collect { infos -> onWork(app, infos) }
        }
    }

    private fun onWork(context: Context, infos: List<WorkInfo>) {
        val next = HashMap<String, Job>()
        for (info in infos) {
            val key = info.tags.firstOrNull { it.startsWith(AudioDownloadWorker.KEY_TAG) }
                ?.removePrefix(AudioDownloadWorker.KEY_TAG) ?: continue
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                    next[key] = (jobs[key] ?: Job(0, 0)).copy(waiting = true)
                WorkInfo.State.RUNNING -> {
                    val total = info.progress.getInt(AudioDownloadWorker.KEY_TOTAL, jobs[key]?.total ?: 0)
                    next[key] = Job(
                        info.progress.getInt(AudioDownloadWorker.KEY_DONE, jobs[key]?.done ?: 0), total,
                        info.progress.getInt(AudioDownloadWorker.KEY_FAILED, 0),
                    )
                }
                else -> Unit
            }
        }
        val finished = jobs.keys - next.keys
        jobs.keys.retainAll(next.keys)
        jobs.putAll(next)
        if (finished.isNotEmpty()) {
            finished.forEach { key -> readFailure(context, key)?.let { failures[key] = it } ?: failures.remove(key) }
            revision++
        }
    }

    private fun failurePrefs(context: Context) =
        context.applicationContext.getSharedPreferences("audio-failures", Context.MODE_PRIVATE)

    private fun readFailure(context: Context, key: String): Failure? =
        failurePrefs(context).getString(key, null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 3 }?.let { Failure(it[0], it[1], it[2]) }

    internal fun recordResult(context: Context, key: String, done: Int, total: Int, failed: Int) {
        failurePrefs(context).edit(commit = true) {
            if (failed > 0) putString(key, "$done,$total,$failed") else remove(key)
        }
    }

    /** Files of [surah] after the reciter's file map. */
    fun files(reciter: Reciter, surah: Int, count: Int): List<String> =
        (1..maxOf(count, 1)).map { reciter.fileName(RecitationItem(AyahRef(surah, it))) }.distinct()

    fun isDownloaded(context: Context, reciter: Reciter, surah: Int, count: Int): Boolean {
        val folder = AudioFiles.folder(context, reciter)
        return files(reciter, surah, count).all { File(folder, it).exists() }
    }

    /** Roughly what downloading everything still needs, or null without a known bitrate. */
    fun remainingBytes(context: Context, reciter: Reciter): Long? = reciter.bitrateKbps?.let {
        (StorageCheck.wholeQuranBytes(it) - AudioFiles.bytesUsed(context, reciter)).coerceAtLeast(0)
    }

    fun freeBytes(context: Context): Long = StatFs(context.filesDir.path).availableBytes

    /** Download [surahs] (number to ayah count); [label] null = every surah. */
    fun download(context: Context, reciter: Reciter, surahs: List<Pair<Int, Int>>, label: Int?) {
        attach(context)
        com.quranhub.app.NotificationPermission.requestIfNeeded(context)
        val key = key(reciter, label)
        if (jobs.containsKey(key)) return
        val app = context.applicationContext
        failures.remove(key)
        recordResult(app, key, 0, 0, 0)
        jobs[key] = Job(0, 0, waiting = true)
        // Remembered now: a job still waiting for Wi-Fi must follow a change of the setting.
        rememberSpec(app, key, reciter.id, surahs.map { it.first }.toIntArray(), surahs.map { it.second }.toIntArray())
        enqueue(app, key, reciter.id, surahs, ExistingWorkPolicy.KEEP)
    }

    private fun enqueue(context: Context, key: String, reciterId: String, surahs: List<Pair<Int, Int>>, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<AudioDownloadWorker>()
            .setInputData(workDataOf(
                AudioDownloadWorker.KEY_RECITER to reciterId,
                AudioDownloadWorker.KEY_JOB to key,
                AudioDownloadWorker.KEY_SURAHS to surahs.map { it.first }.toIntArray(),
                AudioDownloadWorker.KEY_COUNTS to surahs.map { it.second }.toIntArray(),
            ))
            .addTag(AudioDownloadWorker.TAG)
            .addTag(AudioDownloadWorker.KEY_TAG + key)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(DownloadSettings.networkType(context)).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("audio-$key", policy, request)
    }

    /** The Wi-Fi setting changed: queued and running jobs continue under the new rule (files already fetched stay). */
    fun applyNetworkSetting(context: Context) {
        val app = context.applicationContext
        val manager = WorkManager.getInstance(app)
        scope.launch(Dispatchers.IO) {
            val infos = runCatching { manager.getWorkInfosByTag(AudioDownloadWorker.TAG).get() }.getOrDefault(emptyList())
            for (info in infos.filter { !it.state.isFinished }) {
                val key = info.tags.firstOrNull { it.startsWith(AudioDownloadWorker.KEY_TAG) }
                    ?.removePrefix(AudioDownloadWorker.KEY_TAG) ?: continue
                val spec = pendingSpecs(app)[key] ?: continue
                enqueue(app, key, spec.first, spec.second, ExistingWorkPolicy.REPLACE)
            }
        }
    }

    private fun specPrefs(context: Context) = context.getSharedPreferences("audio-jobs", Context.MODE_PRIVATE)

    internal fun rememberSpec(context: Context, key: String, reciterId: String, surahs: IntArray, counts: IntArray) {
        specPrefs(context).edit(commit = true) {
            putString(key, reciterId + "|" + surahs.indices.joinToString(",") { "${surahs[it]}:${counts[it]}" })
        }
    }

    internal fun forgetSpec(context: Context, key: String) = specPrefs(context).edit(commit = true) { remove(key) }

    private fun pendingSpecs(context: Context): Map<String, Pair<String, List<Pair<Int, Int>>>> =
        specPrefs(context).all.mapNotNull { (key, value) ->
            val text = value as? String ?: return@mapNotNull null
            val id = text.substringBefore('|')
            val surahs = text.substringAfter('|').split(",").mapNotNull { pair ->
                val (surah, count) = pair.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
                (surah.toIntOrNull() ?: return@mapNotNull null) to (count.toIntOrNull() ?: return@mapNotNull null)
            }
            key to (id to surahs)
        }.toMap()

    fun cancel(context: Context, reciter: Reciter, surah: Int?) {
        val key = key(reciter, surah)
        WorkManager.getInstance(context).cancelUniqueWork("audio-$key")
        forgetSpec(context.applicationContext, key)
        jobs.remove(key)
        revision++
    }

    /** Forget a job's failure report without retrying. */
    fun dismissFailure(context: Context, reciter: Reciter, surah: Int?) {
        val key = key(reciter, surah)
        failures.remove(key)
        recordResult(context, key, 0, 0, 0)
    }

    fun delete(context: Context, reciter: Reciter, surah: Int? = null, count: Int = 0) {
        val folder = AudioFiles.folder(context, reciter)
        val parts = partsFolder(context, reciter)
        if (surah == null) {
            folder.deleteRecursively()
            parts.deleteRecursively()
            failures.keys.filter { it.startsWith("${reciter.id}/") }.forEach {
                failures.remove(it)
                recordResult(context, it, 0, 0, 0)
            }
        } else {
            files(reciter, surah, count).forEach {
                File(folder, it).delete()
                File(parts, "$it.part").delete()
                File(parts, "$it.etag").delete()
            }
            dismissFailure(context, reciter, surah)
        }
        revision++
    }

    /** Partial files live in the cache folder, so they never count as downloaded audio. */
    internal fun partsFolder(context: Context, reciter: Reciter) = File(context.cacheDir, "audio-parts/${reciter.id}")
}

/** Fetches one job's missing files, four at a time, resuming partial files. */
class AudioDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext
        val job = inputData.getString(KEY_JOB) ?: return Result.failure()
        val reciter = Reciters.all(app).firstOrNull { it.id == inputData.getString(KEY_RECITER) } ?: return Result.failure()
        val surahs = inputData.getIntArray(KEY_SURAHS) ?: return Result.failure()
        val counts = inputData.getIntArray(KEY_COUNTS) ?: return Result.failure()
        AudioDownloads.rememberSpec(app, job, reciter.id, surahs, counts)
        val folder = AudioFiles.folder(app, reciter).apply { mkdirs() }
        val parts = AudioDownloads.partsFolder(app, reciter).apply { mkdirs() }
        val files = (surahs.indices.flatMap { AudioDownloads.files(reciter, surahs[it], counts[it]) } +
            listOfNotNull(reciter.basmalaFile)).distinct()
        val missing = files.filterNot { File(folder, it).exists() }
        val total = files.size
        val done = AtomicInteger(total - missing.size)
        val failed = AtomicInteger(0)
        setProgress(workDataOf(KEY_DONE to done.get(), KEY_TOTAL to total, KEY_FAILED to 0))
        // A long job keeps a notification, so the system doesn't stop it.
        if (missing.size > LONG_JOB_FILES) runCatching { setForeground(getForegroundInfo()) }

        val permits = Semaphore(4)
        coroutineScope {
            missing.map { file ->
                async(Dispatchers.IO) {
                    val ok = permits.withPermit {
                        // Two jobs can want the same file (a surah and "all"): one fetches it.
                        lockFor(File(folder, file).path).withLock {
                            File(folder, file).exists() || fetchWithRetries(reciter.baseUrl + file, File(folder, file), parts)
                        }
                    }
                    if (ok) done.incrementAndGet() else failed.incrementAndGet()
                    setProgress(workDataOf(KEY_DONE to done.get(), KEY_TOTAL to total, KEY_FAILED to failed.get()))
                }
            }.awaitAll()
        }
        // Stopped (network lost, Wi-Fi rule): not a failure, WorkManager runs it again.
        if (isStopped) return Result.retry()
        if (failed.get() > 0 && runAttemptCount < MAX_ATTEMPTS) return Result.retry()
        AudioDownloads.recordResult(app, job, done.get(), total, failed.get())
        AudioDownloads.forgetSpec(app, job)
        return Result.success()
    }

    private suspend fun fetchWithRetries(url: String, destination: File, parts: File): Boolean {
        repeat(FILE_TRIES) { attempt ->
            if (isStopped) return false
            val result = runCatching { fetch(url, destination, parts) }
                .onFailure { Log.w(TAG, "fetch $url failed (try ${attempt + 1})", it) }
            if (result.getOrDefault(false)) return true
            if (attempt < FILE_TRIES - 1) delay(2_000L shl attempt)
        }
        return false
    }

    /** One attempt: resumes `<file>.part` with Range (guarded by ETag), checks the size, moves it into place. */
    private fun fetch(url: String, destination: File, parts: File): Boolean {
        val part = File(parts, destination.name + ".part")
        val etagFile = File(parts, destination.name + ".etag")
        val have = if (part.exists()) part.length() else 0L
        val etag = etagFile.takeIf { it.exists() }?.readText()
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        if (etag != null) DownloadResume.rangeHeader(have)?.let {
            connection.setRequestProperty("Range", it)
            connection.setRequestProperty("If-Range", etag)
        }
        try {
            val code = connection.responseCode
            val action = DownloadResume.action(code, have, DownloadResume.contentRangeStart(connection.getHeaderField("Content-Range")))
            if (action == DownloadResume.Action.Fail) {
                Log.w(TAG, "fetch $url: HTTP $code")
                // The file is gone or refused: a partial copy of it is of no use.
                if (code in 400..499) { part.delete(); etagFile.delete() }
                return false
            }
            if (code == 416) { part.delete(); etagFile.delete(); return false }
            val append = action == DownloadResume.Action.Append
            connection.getHeaderField("ETag")?.let { etagFile.writeText(it) } ?: etagFile.delete()
            val length = connection.contentLengthLong.takeIf { it > 0 }
            val expected = length?.let { if (append) have + it else it }
            connection.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        if (isStopped) throw IOException("stopped") // keep the part for resume
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            return when (DownloadResume.verify(part.length(), expected)) {
                DownloadResume.Verdict.Complete -> {
                    val moved = part.renameTo(destination) || runCatching {
                        part.copyTo(destination, overwrite = true)
                        part.delete()
                    }.isSuccess
                    etagFile.delete()
                    moved
                }
                DownloadResume.Verdict.Incomplete -> false // keep it: the next try resumes
                DownloadResume.Verdict.Corrupt -> {
                    part.delete(); etagFile.delete()
                    false
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = PackNotifications.progress(applicationContext, R.string.downloading_recitation)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val TAG = "audio-download"
        const val KEY_TAG = "audio-job:"
        const val KEY_RECITER = "reciter"
        const val KEY_JOB = "job"
        const val KEY_SURAHS = "surahs"
        const val KEY_COUNTS = "counts"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_FAILED = "failed"
        private const val NOTIFICATION_ID = 4202
        private const val LONG_JOB_FILES = 20
        private const val FILE_TRIES = 3
        private const val MAX_ATTEMPTS = 4
        private val locks = ConcurrentHashMap<String, Mutex>()
        private fun lockFor(path: String) = locks.getOrPut(path) { Mutex() }
    }
}
