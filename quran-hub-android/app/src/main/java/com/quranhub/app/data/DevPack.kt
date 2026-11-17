package com.quranhub.app.data

import android.content.Context
import android.graphics.Typeface
import android.util.LruCache
import java.io.File

/**
 * DEV/PROTOTYPE ONLY pack in `assets/devpack/` (see assets/devpack/README.md):
 * the full Hafs pack installed by scripts/install_devpack.sh, else the
 * committed pages 1-3 sample.
 */
class DevPack private constructor(private val context: Context, val store: LayoutStore?) {
    private val fonts = object : LruCache<Int, Typeface>(40) {}

    /** Per-page QPC font, or null when the pack has none for [page]. */
    fun pageTypeface(page: Int): Typeface? {
        fonts.get(page)?.let { return it }
        val path = "devpack/fonts/p$page.ttf"
        val exists = runCatching { context.assets.open(path).close() }.isSuccess
        if (!exists) return null
        return Typeface.createFromAsset(context.assets, path).also { fonts.put(page, it) }
    }

    companion object {
        @Volatile private var instance: DevPack? = null

        fun get(context: Context): DevPack = instance ?: synchronized(this) {
            instance ?: DevPack(context.applicationContext, openStore(context.applicationContext)).also { instance = it }
        }

        private fun openStore(context: Context): LayoutStore? {
            val names = context.assets.list("devpack").orEmpty()
            val asset = listOf("hafs_layout.db", "hafs_layout_sample.db").firstOrNull { it in names } ?: return null
            // SQLite needs a real file: copy the asset once (again if its size changes).
            val file = File(context.noBackupFilesDir, asset)
            val size = context.assets.openFd("devpack/$asset").use { it.length }
            if (!file.exists() || file.length() != size) {
                context.assets.open("devpack/$asset").use { input -> file.outputStream().use { input.copyTo(it) } }
            }
            return runCatching { LayoutStore(AndroidSqlDb(file)) }.getOrNull()
        }
    }
}
