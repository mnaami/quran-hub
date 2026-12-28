package com.quranhub.app.audio

import android.content.Context
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.Riwayah
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * A reciter with per-ayah MP3s (everyayah.com layout: SSSAAA.mp3) or one gapless MP3 per surah
 * with ayah timings (mp3quran.net layout: SSS.mp3, [surahFiles]). DEV ONLY: see
 * quran-hub-data/docs/audio-sources.md before shipping any of these.
 */
data class Reciter(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val riwayah: Riwayah,
    val baseUrl: String,
    val bitrateKbps: Int?,
    /** Played before ayah 1 of each surah; null = the reciter's files need none. */
    val basmalaFile: String?,
    /** "SSSAAA" -> "SSSAAA" where our ayah is in another file (the reciter splits some surahs differently);
     *  "SSS" -> name of a surah file that isn't called SSS.mp3. */
    val fileMap: Map<String, String> = emptyMap(),
    /** One file per surah (SSS.mp3), ayat played by seeking with [SurahTimings]. */
    val surahFiles: Boolean = false,
    /** Same files at a lower bitrate, used for streaming on a metered network (`low_bitrate_url`). None yet. */
    val lowBitrateUrl: String? = null,
) {
    fun name(locale: Locale) = if (locale.language == "ar") nameAr else nameEn

    fun fileName(item: RecitationItem): String {
        if (surahFiles) return "%03d".format(Locale.ROOT, item.ayah.surah).let { "${fileMap[it] ?: it}.mp3" }
        if (item.isBasmala) return basmalaFile ?: "001001.mp3"
        val name = fileName(item.ayah)
        return fileMap[name.take(6)]?.let { "$it.mp3" } ?: name
    }

    companion object {
        fun fileName(ayah: AyahRef) = "%03d%03d.mp3".format(Locale.ROOT, ayah.surah, ayah.ayah)
    }
}

object Reciters {
    @Volatile private var cache: List<Reciter>? = null

    /** Bundled list (assets/reciters.json, copied from quran-hub-data/data/reciters.json). */
    fun all(context: Context): List<Reciter> = cache ?: runCatching {
        parse(context.assets.open("reciters.json").bufferedReader().use { it.readText() })
    }.getOrDefault(emptyList()).also { cache = it }

    fun parse(json: String): List<Reciter> {
        val array = JSONObject(json).getJSONArray("reciters")
        return (0 until array.length()).mapNotNull { i ->
            val o = array.getJSONObject(i)
            val riwayah = Riwayah.entries.firstOrNull { it.name.equals(o.getString("riwayah"), ignoreCase = true) } ?: return@mapNotNull null
            Reciter(
                id = o.getString("id"),
                nameEn = o.getString("name_en"),
                nameAr = o.getString("name_ar"),
                riwayah = riwayah,
                baseUrl = o.getString("base_url").let { if (it.endsWith("/")) it else "$it/" },
                bitrateKbps = o.optInt("bitrate_kbps").takeIf { it > 0 },
                basmalaFile = if (o.has("basmala_file") && !o.isNull("basmala_file")) o.getString("basmala_file")
                else if (o.has("basmala_file")) null else "001001.mp3",
                fileMap = o.optJSONObject("file_map")?.let { m -> m.keys().asSequence().associateWith { m.getString(it) } }.orEmpty(),
                surahFiles = o.optString("mode") == "surah",
                lowBitrateUrl = o.optString("low_bitrate_url").takeIf { it.isNotEmpty() }
                    ?.let { if (it.endsWith("/")) it else "$it/" },
            )
        }
    }

    private val timingCache = mutableMapOf<String, SurahTimings>()

    /** Ayah timings of a surah-file reciter (assets/timings/<id>.json), or null. */
    @Synchronized
    fun timings(context: Context, reciter: Reciter): SurahTimings? {
        if (!reciter.surahFiles) return null
        timingCache[reciter.id]?.let { return it }
        return runCatching {
            SurahTimings.parse(context.assets.open("timings/${reciter.id}.json").bufferedReader().use { it.readText() })
        }.getOrNull()?.also { timingCache[reciter.id] = it }
    }

    fun forRiwayah(context: Context, riwayah: Riwayah) = all(context).filter { it.riwayah == riwayah }

    fun selected(context: Context, riwayah: Riwayah): Reciter? {
        val id = context.getSharedPreferences("audio", Context.MODE_PRIVATE).getString("reciter.${riwayah.name}", null)
        val fallback = forRiwayah(context, riwayah).let { list -> list.firstOrNull { it.id == DEFAULT_HAFS } ?: list.firstOrNull() }
        return all(context).firstOrNull { it.id == id } ?: fallback
    }

    /** Saad Al-Ghamdi: the Hafs reciter until one is chosen, and the first favourite. */
    const val DEFAULT_HAFS = "ghamdi"

    /** Favourite reciter ids (ids are per riwayah already); never set yet = [DEFAULT_HAFS]. */
    fun favorites(context: Context): Set<String> =
        context.getSharedPreferences("audio", Context.MODE_PRIVATE).getStringSet("favorites", null)?.toSet() ?: setOf(DEFAULT_HAFS)

    /** Adds or removes [reciter] from the favourites; returns the new set. */
    fun toggleFavorite(context: Context, reciter: Reciter): Set<String> {
        val ids = favorites(context).let { if (reciter.id in it) it - reciter.id else it + reciter.id }
        context.getSharedPreferences("audio", Context.MODE_PRIVATE).edit().putStringSet("favorites", ids).apply()
        return ids
    }

    /** Favourites first, each group keeping the bundled order. */
    fun <T> favoritesFirst(items: List<T>, favorites: Set<String>, id: (T) -> String): List<T> {
        val (pinned, rest) = items.partition { id(it) in favorites }
        return pinned + rest
    }

    fun select(context: Context, reciter: Reciter) {
        context.getSharedPreferences("audio", Context.MODE_PRIVATE).edit()
            .putString("reciter.${reciter.riwayah.name}", reciter.id).apply()
    }
}

/** Downloaded audio: files/audio/<reciter id>/SSSAAA.mp3 (or SSS.mp3). */
object AudioFiles {
    fun folder(context: Context, reciter: Reciter) = File(context.filesDir, "audio/${reciter.id}")

    /** Local file when downloaded, otherwise the stream URL. */
    fun uri(context: Context, reciter: Reciter, item: RecitationItem): String = uri(context, reciter, reciter.fileName(item))

    fun uri(context: Context, reciter: Reciter, name: String): String {
        val local = File(folder(context, reciter), name)
        return if (local.exists()) local.toURI().toString() else streamBase(reciter, NetworkMonitor.isExpensive) + name
    }

    /** Where to stream from: the reciter's lower-bitrate source on a metered network, if it has one. */
    fun streamBase(reciter: Reciter, expensive: Boolean) = if (expensive) reciter.lowBitrateUrl ?: reciter.baseUrl else reciter.baseUrl

    fun bytesUsed(context: Context, reciter: Reciter): Long =
        folder(context, reciter).listFiles()?.sumOf { it.length() } ?: 0L
}
