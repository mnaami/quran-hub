package com.quranhub.app.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Streamed recitation kept on disk (LRU, about 500 MB in the cache folder), so a repeat or a
 * seek back never fetches a file twice. Separate from explicit downloads ([AudioFiles]).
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

    /** Fetch [urls] in order, quietly; a new request replaces the one still running. */
    @Synchronized
    fun prefetch(context: Context, urls: List<String>) {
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
                runCatching { task.cache() }
                writer = null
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
}
