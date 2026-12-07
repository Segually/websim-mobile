package dev.segually.websim.data

/**
 * Ranks of the sidebar's pinned projects (`POST /pinned {rank}`): the site orders them with the `lexorank` library,
 * strings like `0|hzzzzz:`. Only what the site's `calculateNewRank` needs is here: the bucket, six base-36 digits and an
 * optional base-36 fraction. A rank is placed before the first (genPrev), after the last, or between two neighbours.
 */
object LexoRank {
    private const val DIGITS = "0123456789abcdefghijklmnopqrstuvwxyz"
    private const val INT_LEN = 6
    private const val MAX_FRAC = 6

    private class Parsed(val bucket: String, val int: String, val frac: String)

    private fun parse(rank: String): Parsed {
        val bucket = rank.substringBefore('|', "0")
        val body = rank.substringAfter('|').removeSuffix(":")
        val int = body.substringBefore('.').padStart(INT_LEN, '0')
        return Parsed(bucket, int, body.substringAfter('.', ""))
    }

    private fun toLong(s: String): Long { var v = 0L; for (ch in s) v = v * 36 + DIGITS.indexOf(ch).coerceAtLeast(0); return v }
    private fun fromLong(v: Long, len: Int): String {
        var x = v; val sb = StringBuilder()
        repeat(len) { sb.append(DIGITS[(x % 36).toInt()]); x /= 36 }
        return sb.reverse().toString()
    }
    private fun scaled(p: Parsed, frac: Int): Long = toLong(p.int + p.frac.padEnd(frac, '0'))
    private fun format(bucket: String, v: Long, frac: Int): String {
        val all = fromLong(v, INT_LEN + frac)
        val f = all.substring(INT_LEN).trimEnd('0')
        return "$bucket|${all.substring(0, INT_LEN)}${if (f.isEmpty()) "" else ".$f"}:"
    }

    fun middle(): String = "0|hzzzzz:"

    /** Strictly between [lo] and [hi] (either null = open end). */
    fun between(lo: String?, hi: String?): String {
        if (lo == null && hi == null) return middle()
        val bucket = parse((hi ?: lo)!!).bucket
        val min = Parsed(bucket, "0".repeat(INT_LEN), ""); val max = Parsed(bucket, "z".repeat(INT_LEN), "")
        val a = if (lo == null) min else parse(lo); val b = if (hi == null) max else parse(hi)
        for (frac in 0..MAX_FRAC) {
            val x = scaled(a, frac); val y = scaled(b, frac)
            if (y - x >= 2) return format(bucket, x + (y - x) / 2, frac)
        }
        return format(bucket, scaled(a, MAX_FRAC), MAX_FRAC)
    }
}
