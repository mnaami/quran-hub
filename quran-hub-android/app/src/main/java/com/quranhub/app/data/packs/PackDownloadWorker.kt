package com.quranhub.app.data.packs

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads one pack, resuming a partial file with `Range` (guarded by the
 * server's ETag via `If-Range`), then verifies and installs it. Runs under
 * WorkManager, so it survives the app going to the background or being killed;
 * a cancelled download keeps its partial file for the next attempt.
 */
class PackDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString(KEY_ID) ?: return@withContext Result.failure()
        val manager = PackManager.get(applicationContext)
        val info = manager.packInfo(id) ?: return@withContext Result.failure(workDataOf(KEY_ERROR to "unknown pack"))
        val url = manager.resolve(info.url)
        val parts = File(applicationContext.cacheDir, "pack-parts").apply { mkdirs() }
        val part = File(parts, "$id-v${info.version}.part")
        val etagFile = File(parts, "$id-v${info.version}.etag")
        try {
            // At most three downloads at a time (like iOS); the rest wait as "queued".
            gate.withPermit {
                download(url, part, etagFile, info.size)
                manager.storage.install(part, info)
            }
            part.delete(); etagFile.delete()
            Result.success()
        } catch (e: PackException) {
            Log.w(TAG, "pack $id rejected", e)
            // A corrupt or mismatched file: start from scratch next time.
            part.delete(); etagFile.delete()
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: "checksum mismatch")))
        } catch (e: Exception) {
            Log.w(TAG, "pack $id failed", e)
            if (isStopped) Result.failure() // cancelled: keep the partial file for resume
            else if (runAttemptCount < 3) Result.retry()
            else Result.failure(workDataOf(KEY_ERROR to (e.message ?: e.javaClass.simpleName)))
        }
    }

    private suspend fun download(url: URL, part: File, etagFile: File, expected: Long) {
        val have = if (part.exists()) part.length() else 0L
        if (have == expected && expected > 0) return
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            val etag = etagFile.takeIf { it.exists() }?.readText()
            if (have > 0 && etag != null) {
                setRequestProperty("Range", "bytes=$have-")
                setRequestProperty("If-Range", etag)
            }
        }
        try {
            val code = conn.responseCode
            val append = code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && !append) throw java.io.IOException("HTTP $code")
            conn.getHeaderField("ETag")?.let { etagFile.writeText(it) }
            var written = if (append) have else 0L
            val total = if (expected > 0) expected else written + conn.contentLengthLong
            var lastReport = 0L
            conn.inputStream.buffered().use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        if (isStopped) throw java.io.InterruptedIOException("stopped")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        if (written - lastReport > 128 * 1024 || written == total) {
                            lastReport = written
                            setProgress(workDataOf(KEY_DONE to written, KEY_TOTAL to total))
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        // Only used if the work is run expedited on Android 11 and older.
        val notification = PackNotifications.progress(applicationContext)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(PackNotifications.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(PackNotifications.ID, notification)
        }
    }

    companion object {
        const val KEY_ID = "id"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        const val TAG = "pack"
        private val gate = Semaphore(3)
    }
}
