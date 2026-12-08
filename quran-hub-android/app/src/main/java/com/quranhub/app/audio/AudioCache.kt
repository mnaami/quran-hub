package com.quranhub.app.audio

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.quranhub.app.data.DownloadSettings
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Streamed recitation kept on disk (LRU, about 500 MB in the cache folder), so a repeat or a
 * seek back never fetches a file twice. Separate from explicit downloads ([AudioFiles]), but a
 * file fetched whole is copied there when "Keep played audio" is on ([keep]).
 * Same role as iOS AudioStreamCache.
 */
@UnstableApi
object AudioCache {
    private const val MAX_BYTES = 500L * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000

    @Volatile private var cache: SimpleCache? = null
    private var factory: CacheDataSource.Factory? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefetchJob: Job? = null
    private var prefetchUrls: List<String> = emptyList()
    @Volatile private var writer: CacheWriter? = null

    @Synchronized
    private fun cacheFactory(context: Context): CacheDataSource.Factory = factory ?: run {
        val app = context.applicationContext
        val store = cache ?: SimpleCache(
            File(app.cacheDir, "audio-stream"),
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(app),
        ).also { cache = it }
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(READ_TIMEOUT_MS)
            .setAllowCrossProtocolRedirects(true)
        CacheDataSource.Factory()
            .setCache(store)
            .setUpstreamDataSourceFactory(http)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .also { factory = it }
    }

    /** For the player: local files are read directly, http(s) goes through the cache. */
    fun dataSourceFactory(context: Context): DataSource.Factory =
        DefaultDataSource.Factory(context.applicationContext, cacheFactory(context))

    /** Fetch [urls] in order, quietly; a new request replaces the one still running. Each file fetched whole is kept for [reciter]. */
    @Synchronized
    fun prefetch(context: Context, urls: List<String>, reciter: Reciter? = null) {
        val remote = urls.filter { it.startsWith("http") }
        if (remote == prefetchUrls && prefetchJob?.isActive == true) return
        cancelPrefetch()
        prefetchUrls = remote
        if (remote.isEmpty()) return
        val source = cacheFactory(context)
        prefetchJob = scope.launch {
            for (url in remote) {
                if (!isActive || !NetworkMonitor.isOnline) break
                val task = CacheWriter(source.createDataSourceForDownloading(), DataSpec(Uri.parse(url)), null, null)
                writer = task
                // A failed file is simply streamed when its turn comes.
                val fetched = runCatching { task.cache() }.isSuccess
                writer = null
                if (fetched && reciter != null && url.startsWith(reciter.baseUrl)) keep(context, reciter, url.removePrefix(reciter.baseUrl))
            }
        }
    }

    @Synchronized
    fun cancelPrefetch() {
        prefetchUrls = emptyList()
        prefetchJob?.cancel()
        prefetchJob = null
        writer?.cancel()
    }

    private val keeping = ConcurrentHashMap.newKeySet<String>()

    /**
     * Saves [reciter]'s [name] into its downloads folder when the stream of it is fully in the
     * cache (copied from the cache, never fetched again). A partly fetched file is left alone,
     * and so is everything when the setting is off or the phone has no room.
     */
    fun keep(context: Context, reciter: Reciter, name: String) {
        val app = context.applicationContext
        DownloadSettings.load(app)
        if (!DownloadSettings.keepPlayed) return
        val store = cache ?: return
        val destination = File(AudioFiles.folder(app, reciter), name)
        if (destination.exists() || !keeping.add(destination.path)) return
        scope.launch {
            try {
                if (runCatching { save(app, store, reciter.baseUrl + name, destination) }.getOrDefault(false)) {
                    launch(Dispatchers.Main) { AudioDownloads.filesChanged() }
                }
            } finally {
                keeping.remove(destination.path)
            }
        }
    }

    /** Copies the cached [url] to [destination] through a temporary file; true when saved. */
    private fun save(context: Context, store: SimpleCache, url: String, destination: File): Boolean {
        val length = ContentMetadata.getContentLength(store.getContentMetadata(url)).takeIf { it != C.LENGTH_UNSET.toLong() }
        var cached = length?.let { store.getCachedBytes(url, 0, it) } ?: 0L
        // The player stops reading before a trailing ID3v1 tag (128 bytes): fetch just that.
        if (length != null && NetworkMonitor.isOnline && KeepPlayed.isTailGap(length, store.getCachedLength(url, 0, length))) {
            val writer = CacheWriter(cacheFactory(context).createDataSourceForDownloading(), DataSpec(Uri.parse(url)), null, null)
            runCatching { writer.cache() }
            cached = store.getCachedBytes(url, 0, length)
        }
        val free = StatFs(context.filesDir.path).availableBytes
        if (!KeepPlayed.canKeep(true, destination.exists(), length, cached, free)) return false
        val folder = destination.parentFile ?: return false
        folder.mkdirs()
        val temp = File(folder, ".${destination.name}.keep")
        // No upstream: reads only what is cached, and fails rather than fetch anything.
        val source = CacheDataSource(store, null)
        try {
            source.open(DataSpec(Uri.parse(url)))
            FileOutputStream(temp).use { output ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = source.read(buffer, 0, buffer.size)
                    if (read == C.RESULT_END_OF_INPUT) break
                    output.write(buffer, 0, read)
                }
            }
        } catch (e: Exception) {
            temp.delete()
            throw e
        } finally {
            source.close()
        }
        if (!KeepPlayed.isWhole(temp.length(), length) || destination.exists() || !temp.renameTo(destination)) {
            temp.delete()
            return false
        }
        return true
    }
}
