package dev.segually.websim.data

/**
 * A stored (uncompressed) zip, written the way the site's `projectZip` chunk does: UTF-8 names flag, version 20,
 * unix 0644 attributes, DOS time/date, central directory and end record. Entries are added as bytes.
 */
class ZipWriter {
    private class Entry(val name: ByteArray, val data: ByteArray, val crc: Int, val time: Int, val date: Int)

    private val entries = ArrayList<Entry>()
    val count: Int get() = entries.size

    fun add(path: String, data: ByteArray, epochMillis: Long? = null) {
        val (time, date) = dos(epochMillis)
        entries += Entry(path.encodeToByteArray(), data, crc32(data), time, date)
    }

    fun toByteArray(): ByteArray {
        require(entries.size <= 65535) { "Too many files for one zip (65,535 at most)" }
        val out = ByteSink()
        val central = ByteSink()
        for (e in entries) {
            val offset = out.size
            out.u32(0x04034b50); out.u16(20); out.u16(2048); out.u16(0); out.u16(e.time); out.u16(e.date)
            out.u32(e.crc); out.u32(e.data.size); out.u32(e.data.size); out.u16(e.name.size); out.u16(0)
            out.bytes(e.name); out.bytes(e.data)
            central.u32(0x02014b50); central.u16(788); central.u16(20); central.u16(2048); central.u16(0); central.u16(e.time); central.u16(e.date)
            central.u32(e.crc); central.u32(e.data.size); central.u32(e.data.size); central.u16(e.name.size); central.u16(0); central.u16(0)
            central.u16(0); central.u16(0); central.u32((33188 shl 16)); central.u32(offset)
            central.bytes(e.name)
        }
        val cdOffset = out.size
        out.bytes(central.toByteArray())
        out.u32(0x06054b50); out.u16(0); out.u16(0); out.u16(entries.size); out.u16(entries.size); out.u32(central.size); out.u32(cdOffset); out.u16(0)
        return out.toByteArray()
    }

    private class ByteSink {
        private var buf = ByteArray(1 shl 16)
        var size = 0
            private set
        private fun ensure(n: Int) { if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n)) }
        fun u16(v: Int) { ensure(2); buf[size++] = v.toByte(); buf[size++] = (v ushr 8).toByte() }
        fun u32(v: Int) { ensure(4); for (i in 0..3) buf[size++] = (v ushr (8 * i)).toByte() }
        fun bytes(b: ByteArray) { ensure(b.size); b.copyInto(buf, size); size += b.size }
        fun toByteArray(): ByteArray = buf.copyOf(size)
    }

    companion object {
        private val table = IntArray(256) { n ->
            var c = n
            repeat(8) { c = if (c and 1 != 0) (0xEDB88320.toInt() xor (c ushr 1)) else c ushr 1 }
            c
        }

        fun crc32(data: ByteArray): Int {
            var c = -1
            for (b in data) c = table[(c xor b.toInt()) and 0xFF] xor (c ushr 8)
            return c.inv()
        }

        /** DOS time and date, clamped to 1980-01-01 … 2107-12-31 as the site does. */
        private fun dos(epochMillis: Long?): Pair<Int, Int> {
            val ms = (epochMillis ?: kotlin.time.Clock.System.now().toEpochMilliseconds()).coerceIn(315532800000L, 4354819198000L)
            val days = ms.floorDiv(86_400_000L)
            val secs = (ms.mod(86_400_000L) / 1000).toInt()
            // civil-from-days (Howard Hinnant)
            val z = days + 719468
            val era = z.floorDiv(146097L)
            val doe = (z - era * 146097).toInt()
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = doy - (153 * mp + 2) / 5 + 1
            val m = if (mp < 10) mp + 3 else mp - 9
            val y = (yoe + era * 400).toInt() + if (m <= 2) 1 else 0
            val time = ((secs / 3600) shl 11) or (((secs / 60) % 60) shl 5) or ((secs % 60) shr 1)
            val date = ((y - 1980) shl 9) or (m shl 5) or d
            return time to date
        }
    }
}
