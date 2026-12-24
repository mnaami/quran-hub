package com.quranhub.app.data.packs

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** One entry of the server's manifest.json (schemaVersion 1). */
data class PackInfo(
    val id: String,
    val version: Int,
    /** The edition the pack belongs to ([com.quranhub.app.data.Mushaf.packKey]); null for shared packs. */
    val riwayah: String?,
    val kind: String,
    val title: String,
    val titleAr: String,
    val pages: IntRange?,
    val url: String,
    val sha256: String,
    val size: Long,
    val installedSize: Long,
    val files: List<String>,
    val minAppVersion: String,
) {
    /** Holds some of the pages (their fonts or images), so it is needed only for those. */
    val isPages: Boolean get() = kind == "fonts" || kind == "pages"
}

data class PackManifest(val schemaVersion: Int, val minAppVersion: String, val packs: List<PackInfo>) {
    /** Packs this app version can use. */
    fun usable(appVersion: String) = packs.filter { AppVersion.compare(appVersion, it.minAppVersion) >= 0 }

    companion object {
        fun parse(json: String): PackManifest {
            val root = JSONObject(json)
            val schema = root.getInt("schemaVersion")
            require(schema == 1) { "unsupported manifest schema $schema" }
            val packs = root.getJSONArray("packs").let { a ->
                (0 until a.length()).map { i ->
                    val p = a.getJSONObject(i)
                    PackInfo(
                        id = p.getString("id"),
                        version = p.getInt("version"),
                        riwayah = if (p.isNull("riwayah")) null else p.getString("riwayah"),
                        kind = p.getString("kind"),
                        title = p.getString("title"),
                        titleAr = p.optString("titleAr", p.getString("title")),
                        pages = if (p.isNull("pages")) null else p.getJSONArray("pages").let { it.getInt(0)..it.getInt(1) },
                        url = p.getString("url"),
                        sha256 = p.getString("sha256"),
                        size = p.getLong("size"),
                        installedSize = p.optLong("installedSize", p.getLong("size")),
                        files = p.getJSONArray("files").let { f -> (0 until f.length()).map { f.getString(it) } },
                        minAppVersion = p.optString("minAppVersion", "0.0.0"),
                    )
                }
            }
            return PackManifest(schema, root.optString("minAppVersion", "0.0.0"), packs)
        }
    }
}

data class InstalledPack(
    val id: String, val version: Int, val riwayah: String?, val kind: String,
    val pages: IntRange?, val files: List<String>, val size: Long,
)

object AppVersion {
    /** Numeric dotted comparison ("0.10.0" > "0.9.1"). */
    fun compare(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }
}

class PackException(message: String) : Exception(message)

/**
 * Downloaded packs on disk: `<root>/<id>/<files>`, `installed.json` and a cached
 * `manifest.json`. Pure JVM (unit-testable); thread-safe.
 */
class PackStorage(val root: File) {
    private var cache: Map<String, InstalledPack>? = null

    /** Bumped whenever packs are installed or removed; stores reload against it. */
    @Volatile var revision = 0
        private set

    init { root.mkdirs() }

    val manifestCache get() = File(root, "manifest.json")
    private val installedFile get() = File(root, "installed.json")
    fun directory(id: String) = File(root, id)

    @get:Synchronized
    val installed: Map<String, InstalledPack>
        get() = cache ?: load().also { cache = it }

    private fun load(): Map<String, InstalledPack> {
        if (!installedFile.exists()) return emptyMap()
        val a = JSONArray(installedFile.readText())
        return (0 until a.length()).associate { i ->
            val p = a.getJSONObject(i)
            p.getString("id") to InstalledPack(
                id = p.getString("id"), version = p.getInt("version"),
                riwayah = if (p.isNull("riwayah")) null else p.getString("riwayah"),
                kind = p.getString("kind"),
                pages = if (p.isNull("pages")) null else p.getJSONArray("pages").let { it.getInt(0)..it.getInt(1) },
                files = p.getJSONArray("files").let { f -> (0 until f.length()).map { f.getString(it) } },
                size = p.getLong("size"),
            )
        }
    }

    private fun save(map: Map<String, InstalledPack>) {
        val a = JSONArray()
        map.values.sortedBy { it.id }.forEach { p ->
            a.put(JSONObject().apply {
                put("id", p.id); put("version", p.version); put("riwayah", p.riwayah ?: JSONObject.NULL)
                put("kind", p.kind); put("size", p.size)
                put("pages", p.pages?.let { JSONArray(listOf(it.first, it.last)) } ?: JSONObject.NULL)
                put("files", JSONArray(p.files))
            })
        }
        val tmp = File(root, "installed.json.tmp")
        tmp.writeText(a.toString())
        if (!tmp.renameTo(installedFile)) { installedFile.delete(); tmp.renameTo(installedFile) }
        cache = map
        revision++
    }

    /** Verifies [zip] against [info], unpacks it and records it. Replaces an older version. */
    @Synchronized
    fun install(zip: File, info: PackInfo) {
        if (sha256(zip) != info.sha256) throw PackException("${info.id}: checksum mismatch")
        val staging = File(root, ".staging-${info.id}").apply { deleteRecursively(); mkdirs() }
        try {
            val names = mutableListOf<String>()
            ZipInputStream(zip.inputStream().buffered()).use { zin ->
                while (true) {
                    val entry = zin.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val name = entry.name
                    // Flat packs only: never write outside the staging directory.
                    if (name.contains('/') || name.contains('\\') || name.startsWith(".")) {
                        throw PackException("${info.id}: bad entry $name")
                    }
                    File(staging, name).outputStream().use { zin.copyTo(it) }
                    names += name
                }
            }
            if (names.toSet() != info.files.toSet()) throw PackException("${info.id}: unexpected files")
            val target = directory(info.id)
            target.deleteRecursively()
            if (!staging.renameTo(target)) throw PackException("${info.id}: could not move files")
            save(installed + (info.id to InstalledPack(info.id, info.version, info.riwayah, info.kind,
                info.pages, info.files, info.installedSize)))
        } finally {
            staging.deleteRecursively()
        }
    }

    @Synchronized
    fun remove(id: String) {
        directory(id).deleteRecursively()
        save(installed - id)
    }

    /** A file from an installed pack of [kind], optionally the one covering [page]. */
    fun file(name: String, kind: String, page: Int? = null): File? {
        for (pack in installed.values) {
            if (pack.kind != kind || name !in pack.files) continue
            if (page != null && pack.pages != null && page !in pack.pages) continue
            File(directory(pack.id), name).takeIf { it.exists() }?.let { return it }
        }
        return null
    }

    val usedBytes: Long get() = installed.values.sumOf { it.size }

    companion object {
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
