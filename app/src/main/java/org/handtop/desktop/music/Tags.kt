package org.handtop.desktop.music

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Turns MediaStore's raw columns into the values the library shows. Pure, so it runs in JVM tests. */
object Tags {

    private const val UNKNOWN = "<unknown>"

    /** Volumes whose files live in the phone's own storage: no prefix in front of their folders. */
    private val PRIMARY_VOLUMES = setOf("external", "external_primary")

    private val EMULATED = Regex("^/storage/emulated/\\d+/")
    private val VOLUME = Regex("^/storage/([^/]+)/")
    private val MARKS = Regex("\\p{Mn}+")

    /** A tag value, or null when it is blank or MediaStore's "<unknown>". */
    fun clean(raw: String?): String? {
        val text = raw?.trim() ?: return null
        return if (text.isEmpty() || text == UNKNOWN) null else text
    }

    /** The title tag, else the file name without its extension. */
    fun title(raw: String?, fileName: String): String =
        clean(raw) ?: fileName.substringBeforeLast('.').ifEmpty { fileName }

    /**
     * The folder of a file, like "Music/Artist/Album" (no trailing slash). A file on a card gets the
     * card's volume name in front ("1234-5678/Music"). Uses RELATIVE_PATH and VOLUME_NAME (API 29+),
     * else the absolute DATA path.
     */
    fun folder(relativePath: String?, data: String?, volume: String?): String {
        if (relativePath != null) {
            val path = relativePath.trim('/')
            val vol = volume?.takeUnless { it in PRIMARY_VOLUMES }
            return when {
                vol == null -> path
                path.isEmpty() -> vol
                else -> "$vol/$path"
            }
        }
        val dir = data?.substringBeforeLast('/', "") ?: return ""
        val withSlash = "$dir/"
        EMULATED.find(withSlash)?.let { return withSlash.substring(it.range.last + 1).trim('/') }
        VOLUME.find(withSlash)?.let { m ->
            val rest = withSlash.substring(m.range.last + 1).trim('/')
            val vol = m.groupValues[1]
            return if (rest.isEmpty()) vol else "$vol/$rest"
        }
        return dir.trim('/')
    }

    private val CARD = Regex("^[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}(/|$)")

    /** The path of a library [folder]: in the phone's storage at [primaryRoot], or on its card. */
    fun storagePath(folder: String, primaryRoot: String): String = when {
        CARD.containsMatchIn(folder) -> "/storage/$folder"
        folder.isEmpty() -> primaryRoot
        else -> "$primaryRoot/$folder"
    }

    /**
     * Disc and track numbers. [cdTrack] and [disc] are the API 30+ columns ("3/12", "2/2");
     * [legacyTrack] is the old TRACK column, disc * 1000 + number. Anything unreadable is 0.
     */
    fun discAndNumber(cdTrack: String?, disc: String?, legacyTrack: Int?): Pair<Int, Int> {
        if (cdTrack == null && disc == null && legacyTrack != null) {
            return (legacyTrack / 1000) to (legacyTrack % 1000)
        }
        return leadingNumber(disc) to leadingNumber(cdTrack)
    }

    private fun leadingNumber(text: String?): Int =
        text?.trim()?.substringBefore('/')?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** A form of [text] for search: lower case, "ё" as "е", accents dropped. */
    fun searchKey(text: String): String {
        val lower = text.lowercase(Locale.ROOT).replace('ё', 'е')
        return MARKS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
    }
}

/**
 * Orders names as people expect: runs of digits compare as numbers ("2" before "10"), the rest
 * ignores case and accents.
 */
object NaturalOrder : Comparator<String> {

    private val collator = ThreadLocal.withInitial {
        Collator.getInstance().apply { strength = Collator.PRIMARY }
    }

    override fun compare(a: String, b: String): Int {
        val names = collator.get()!!
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val digitA = a[i].isDigit()
            val digitB = b[j].isDigit()
            val endA = run(a, i, digitA)
            val endB = run(b, j, digitB)
            val partA = a.substring(i, endA)
            val partB = b.substring(j, endB)
            val result = if (digitA && digitB) compareNumbers(partA, partB) else names.compare(partA, partB)
            if (result != 0) return result
            i = endA
            j = endB
        }
        val byLength = (a.length - i).compareTo(b.length - j)
        if (byLength != 0) return byLength
        val byNames = names.compare(a, b)
        return if (byNames != 0) byNames else a.compareTo(b)
    }

    private fun run(s: String, from: Int, digits: Boolean): Int {
        var k = from
        while (k < s.length && s[k].isDigit() == digits) k++
        return k
    }

    private fun compareNumbers(a: String, b: String): Int {
        val x = a.trimStart('0')
        val y = b.trimStart('0')
        if (x.length != y.length) return x.length.compareTo(y.length)
        return x.compareTo(y)
    }
}
