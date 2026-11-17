package com.quranhub.app.audio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import com.quranhub.app.data.AyahRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads a reciter's per-ayah files for offline playback (a surah or every surah),
 * straight from the reciter's server into [AudioFiles]. Nothing is re-hosted: the
 * recordings may not be redistributed through our pack server (see audio-sources.md).
 */
object AudioDownloads {
    data class Job(val done: Int, val total: Int, val failed: Int = 0) {
        val fraction get() = if (total == 0) 1f else done.toFloat() / total
    }

    /** Running jobs by "reciter/surah" ("reciter/all" for every surah). */
    val jobs = mutableStateMapOf<String, Job>()
    /** Bumped when files change, so the UI re-reads sizes. */
    var revision by mutableIntStateOf(0); private set
    private val running = mutableMapOf<String, kotlinx.coroutines.Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun key(reciter: Reciter, surah: Int?) = "${reciter.id}/${surah ?: "all"}"

    /** Files of [surah] after the reciter's file map. */
    fun files(reciter: Reciter, surah: Int, count: Int): List<String> =
        (1..maxOf(count, 1)).map { reciter.fileName(RecitationItem(AyahRef(surah, it))) }.distinct()

    fun isDownloaded(context: Context, reciter: Reciter, surah: Int, count: Int): Boolean {
        val folder = AudioFiles.folder(context, reciter)
        return files(reciter, surah, count).all { File(folder, it).exists() }
    }

    /** Download [surahs] (number to ayah count); [label] null = every surah. */
    fun download(context: Context, reciter: Reciter, surahs: List<Pair<Int, Int>>, label: Int?) {
        val key = key(reciter, label)
        if (running.containsKey(key)) return
        val folder = AudioFiles.folder(context, reciter).apply { mkdirs() }
        val files = (surahs.flatMap { (s, c) -> files(reciter, s, c) } + listOfNotNull(reciter.basmalaFile))
            .distinct().filterNot { File(folder, it).exists() }
        jobs[key] = Job(0, files.size)
        running[key] = scope.launch {
            val permits = Semaphore(4)
            files.map { file ->
                async {
                    val ok = permits.withPermit { if (isActive) fetch(reciter.baseUrl + file, File(folder, file)) else false }
                    jobs[key]?.let { jobs[key] = it.copy(done = it.done + 1, failed = it.failed + if (ok) 0 else 1) }
                }
            }.awaitAll()
            running.remove(key)
            jobs.remove(key)
            revision++
        }
    }

    fun cancel(reciter: Reciter, surah: Int?) {
        val key = key(reciter, surah)
        running.remove(key)?.cancel()
        jobs.remove(key)
        revision++
    }

    fun delete(context: Context, reciter: Reciter, surah: Int? = null, count: Int = 0) {
        val folder = AudioFiles.folder(context, reciter)
        if (surah == null) folder.deleteRecursively()
        else files(reciter, surah, count).forEach { File(folder, it).delete() }
        revision++
    }

    private suspend fun fetch(url: String, destination: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            try {
                if (connection.responseCode != 200) return@runCatching false
                val temp = File(destination.parentFile, destination.name + ".part")
                connection.inputStream.use { input -> temp.outputStream().use { input.copyTo(it) } }
                temp.renameTo(destination)
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }
}
