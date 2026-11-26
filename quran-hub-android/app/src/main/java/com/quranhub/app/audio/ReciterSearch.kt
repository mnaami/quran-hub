package com.quranhub.app.audio

import com.quranhub.app.data.ArabicNormalizer
import java.text.Normalizer
import java.util.Locale

/**
 * Finds reciters by their Arabic or English name, whatever the UI language. Arabic ignores
 * harakat, hamza seats, tatweel, ة/ه and ى/ي (and alefs); English ignores case, accents, spaces,
 * hyphens and vowels, so "Mohamed", "Muhammad" and "Mohammad" all match. Same rules as iOS
 * ReciterSearch.swift.
 */
object ReciterSearch {
    /** What a reciter is searched by: both names folded three ways. */
    class Key(val latin: String, val skeleton: String, val arabic: String)

    fun key(reciter: Reciter) = key(reciter.nameEn, reciter.nameAr)

    fun key(vararg names: String): Key {
        val all = names.joinToString(" ")
        val latin = latin(all)
        return Key(latin, skeleton(latin), arabic(all))
    }

    /** Lower-case a–z and digits only, accents removed: "Al-Ḥuṣarī" -> "alhusari". */
    fun latin(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).lowercase(Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' }

    /**
     * Consonants only, doubled letters once: "muhammad" -> "mhmd". "ou" and "oo" (a long u, as in
     * Mahmoud) counts as a w, so Mahmoud and Muhammad stay apart.
     */
    fun skeleton(latin: String): String {
        val out = StringBuilder()
        for (c in latin.replace("ou", "w").replace("oo", "w")) if (c !in "aeiouy" && out.lastOrNull() != c) out.append(c)
        return out.toString()
    }

    /** Arabic letters only, normalised, without alefs or spaces: "عبد الرحمن السديس" -> "عبدلرحمنلسديس". */
    fun arabic(text: String): String = ArabicNormalizer.searchKey(text).replace(" ", "")

    /** Each word of [query] is in the name, or the whole query is (typed without its spaces). */
    fun matches(key: Key, query: String): Boolean {
        val words = query.split(' ', '\t', '-', '\'', '’', '‏', '‎').filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        return words.all { part(key, it) } || part(key, query)
    }

    private fun part(key: Key, text: String): Boolean {
        val arabic = arabic(text)
        val latin = latin(text)
        if (arabic.isEmpty() && latin.isEmpty()) return true
        if (arabic.isNotEmpty() && key.arabic.contains(arabic)) return true
        if (latin.isEmpty()) return false
        if (key.latin.contains(latin)) return true
        // Spelling variants; too loose for very short words ("ali" would match every "l").
        val skeleton = skeleton(latin)
        return skeleton.length >= 3 && key.skeleton.contains(skeleton)
    }

    fun filter(reciters: List<Reciter>, query: String): List<Reciter> =
        if (query.isBlank()) reciters else reciters.filter { matches(key(it), query) }
}

/** A reciter's name split for display: "Mahmoud Khalil Al-Husary" and "Mujawwad". */
data class ReciterTitle(val name: String, val style: String?)

/** "Name (Style)" in English and "الاسم - النمط" in Arabic; the riwayah alone (Warsh) is not a style. */
fun Reciter.title(locale: Locale): ReciterTitle = splitTitle(name(locale))

/** The name in the other language (Arabic in an English UI, English in an Arabic one), without the style. */
fun Reciter.otherName(locale: Locale): String =
    splitTitle(if (locale.language == "ar") nameEn else nameAr).name

internal fun splitTitle(full: String): ReciterTitle {
    val paren = Regex("""^(.*?)\s*\((.+)\)\s*$""").find(full)
    val dash = Regex("""^(.*?)\s+-\s+(.+)$""").find(full)
    val (name, style) = when {
        paren != null -> paren.groupValues[1] to paren.groupValues[2]
        dash != null -> dash.groupValues[1] to dash.groupValues[2]
        else -> return ReciterTitle(full.trim(), null)
    }
    return ReciterTitle(name.trim(), style.trim().takeUnless { it.equals("Warsh", true) || it == "ورش" })
}
