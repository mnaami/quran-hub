package com.quranhub.app.audio

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec

/**
 * Opens a file from the byte in its URI's fragment ("...002.mp3#from=81234") as if it began there.
 * Used for VBR surah files, which ExoPlayer can only seek in roughly: an MP3 played from a frame
 * keeps exact time. The fragment is dropped before [upstream], so the cache sees one file.
 * Same role as iOS OffsetAudio.
 */
@UnstableApi
class OffsetDataSource(private val upstream: DataSource) : DataSource by upstream {
    override fun open(dataSpec: DataSpec): Long {
        val from = AudioOffset.byte(dataSpec.uri.fragment) ?: return upstream.open(dataSpec)
        return upstream.open(
            dataSpec.buildUpon()
                .setUri(dataSpec.uri.buildUpon().fragment(null).build())
                .setPosition(dataSpec.position + from)
                .build()
        )
    }

    // Kotlin delegation skips Java default methods.
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = OffsetDataSource(upstream.createDataSource())
    }
}

object AudioOffset {
    private const val KEY = "from="

    fun uri(uri: String, byte: Long) = if (byte > 0) "$uri#$KEY$byte" else uri

    fun byte(fragment: String?): Long? = fragment?.takeIf { it.startsWith(KEY) }?.removePrefix(KEY)?.toLongOrNull()
}
