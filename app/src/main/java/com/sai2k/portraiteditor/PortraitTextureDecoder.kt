package com.sai2k.portraiteditor

import android.graphics.Bitmap
import java.util.zip.InflaterInputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile

/**
 * Port of the existing SAI2K portrait-engine.js block decoder.
 * The compressed texture record expands to 87,408 bytes; the first
 * 65,536 bytes contain the 256x256 block texture payload.
 */
object PortraitTextureDecoder {
    private val weights = arrayOf(
        intArrayOf(2,8), intArrayOf(5,17), intArrayOf(9,29), intArrayOf(13,42),
        intArrayOf(18,60), intArrayOf(24,80), intArrayOf(33,106), intArrayOf(47,183)
    )
    private val distances = intArrayOf(3,6,11,16,23,32,41,64)
    private val alphaTables = listOf(
        "-3 -6 -9 -15 2 5 8 14","-3 -7 -10 -13 2 6 9 12",
        "-2 -5 -8 -13 1 4 7 12","-2 -4 -6 -13 1 3 5 12",
        "-3 -6 -8 -12 2 5 7 11","-3 -7 -9 -11 2 6 8 10",
        "-4 -7 -8 -11 3 6 7 10","-3 -5 -8 -11 2 4 7 10",
        "-2 -6 -8 -10 1 5 7 9","-2 -5 -8 -10 1 4 7 9",
        "-2 -4 -8 -10 1 3 7 9","-2 -5 -7 -10 1 4 6 9",
        "-3 -4 -7 -10 2 3 6 9","-1 -2 -3 -10 0 1 2 9",
        "-4 -6 -8 -9 3 5 7 8","-3 -5 -7 -9 2 4 6 8"
    ).map { row -> row.split(" ").map { it.toInt() }.toIntArray() }


    fun decode(cdfBytes: ByteArray, record: PortraitRecord): Bitmap {
        require(record.offset >= 0 && record.recordSize >= 16 &&
            record.offset.toLong() + record.recordSize <= cdfBytes.size.toLong()) {
            "Portrait record is outside the selected CDF."
        }
        val compressed = cdfBytes.copyOfRange(record.offset + 16, record.offset + record.recordSize)
        val raw = InflaterInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
        require(raw.size == record.unpackedSize && raw.size == 87408) {
            "Portrait texture size mismatch: expected 87408 bytes, got ${raw.size}."
        }
        return decodeRaw(raw)
    }

    private fun decodeRaw(raw: ByteArray): Bitmap {
        require(raw.size >= 65536) { "Portrait texture payload is incomplete." }
        val pixels = ByteArray(256 * 256 * 4)
        val blocks = 64
        for (block in 0 until blocks * blocks) {
            val base = block * 16
            val colors = decodeRgb(raw, base + 8)
            val alphas = decodeAlpha(raw, base)
            val blockX = block % blocks
            val blockY = block / blocks
            for (i in 0 until 16) {
                // Match the original portrait-engine.js block-to-pixel layout.
                val x = blockX * 4 + (i ushr 2)
                val y = blockY * 4 + (i and 3)
                val dst = (y * 256 + x) * 4
                pixels[dst] = colors[i][0].toByte()
                pixels[dst + 1] = colors[i][1].toByte()
                pixels[dst + 2] = colors[i][2].toByte()
                pixels[dst + 3] = alphas[i].toByte()
            }
        }
        return Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { bitmap ->
            val argb = IntArray(256 * 256)
            for (i in argb.indices) {
                val p = i * 4
                argb[i] = ((pixels[p + 3].toInt() and 255) shl 24) or
                    ((pixels[p].toInt() and 255) shl 16) or
                    ((pixels[p + 1].toInt() and 255) shl 8) or
                    (pixels[p + 2].toInt() and 255)
            }
            bitmap.setPixels(argb, 0, 256, 0, 0, 256, 256)
        }
    }


    fun decode(file: File, record: PortraitRecord): Bitmap {
        require(file.isFile && file.canRead()) { "Selected CDF file cannot be read." }
        require(record.offset >= 0 && record.recordSize >= 16 &&
            record.offset.toLong() + record.recordSize <= file.length()) {
            "Portrait record is outside the selected CDF."
        }
        val compressed = ByteArray(record.recordSize - 16)
        RandomAccessFile(file, "r").use { input ->
            input.seek(record.offset.toLong() + 16L)
            input.readFully(compressed)
        }
        val raw = InflaterInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
        require(raw.size == record.unpackedSize && raw.size == 87408) {
            "Portrait texture size mismatch: expected 87408 bytes, got ${raw.size}."
        }
        return decodeRaw(raw)
    }

    private fun clamp(v: Int) = v.coerceIn(0, 255)
    private fun e4(v: Int) = v * 17
    private fun e5(v: Int) = (v shl 3) or (v ushr 2)
    private fun e6(v: Int) = (v shl 2) or (v ushr 4)
    private fun e7(v: Int) = (v shl 1) or (v ushr 6)
    private fun add(color: IntArray, delta: Int) = color.map { clamp(it + delta) }.toIntArray()

    private fun decodeRgb(b: ByteArray, offset: Int): Array<IntArray> {
        fun word(at: Int): Long {
            return ((b[at].toLong() and 255) shl 24) or
                ((b[at + 1].toLong() and 255) shl 16) or
                ((b[at + 2].toLong() and 255) shl 8) or
                (b[at + 3].toLong() and 255)
        }
        val high = word(offset)
        val low = word(offset + 4)
        fun bits(hi: Int, count: Int): Int {
            val start = hi - count + 1
            val combined = (high shl 32) or low
            return ((combined ushr start) and ((1L shl count) - 1L)).toInt()
        }
        fun selector(i: Int): Int =
            ((((low ushr (16 + i)) and 1L).toInt()) shl 1) or
                (((low ushr i) and 1L).toInt())
        fun pick(palette: List<IntArray>): Array<IntArray> =
            Array(16) { palette[selector(it)] }
        val mode7 = bits(33, 1) != 0
        if (mode7) {
            val base = intArrayOf(bits(63,5), bits(55,5), bits(47,5))
            val signed = intArrayOf(bits(58,3), bits(50,3), bits(42,3))
                .mapIndexed { k, d -> base[k] + if (d > 3) d - 8 else d }.toIntArray()
            if (signed[0] !in 0..31) {
                val p = intArrayOf(e4((bits(60,2) shl 2) or bits(57,2)), e4(bits(55,4)), e4(bits(51,4)))
                val q = intArrayOf(e4(bits(47,4)), e4(bits(43,4)), e4(bits(39,4)))
                val t = distances[(bits(35,2) shl 1) or bits(32,1)]
                return pick(listOf(p, add(q,t), q, add(q,-t)))
            }
            if (signed[1] !in 0..31) {
                var p = intArrayOf(bits(62,4), (bits(58,3) shl 1) or bits(52,1), (bits(51,1) shl 3) or bits(49,3))
                var q = intArrayOf(bits(46,4), bits(42,4), bits(38,4))
                val packedP = (p[0] shl 8) or (p[1] shl 4) or p[2]
                val packedQ = (q[0] shl 8) or (q[1] shl 4) or q[2]
                val t = distances[(bits(34,1) shl 2) or (bits(32,1) shl 1) or if (packedP >= packedQ) 1 else 0]
                p = p.map(::e4).toIntArray(); q = q.map(::e4).toIntArray()
                return pick(listOf(add(p,t), add(p,-t), add(q,t), add(q,-t)))
            }
            if (signed[2] !in 0..31) {
                val o = intArrayOf(e6(bits(62,6)), e7((bits(56,1) shl 6) or bits(54,6)), e6((bits(48,1) shl 5) or (bits(44,2) shl 3) or bits(41,3)))
                val h = intArrayOf(e6((bits(38,5) shl 1) or bits(32,1)), e7(bits(31,7)), e6(bits(24,6)))
                val v = intArrayOf(e6(bits(18,6)), e7(bits(12,7)), e6(bits(5,6)))
                return Array(16) { i -> IntArray(3) { k ->
                    clamp((((i ushr 2) * (h[k] - o[k]) + (i and 3) * (v[k] - o[k]) + 4 * o[k] + 2) shr 2))
                } }
            }
            val endpoints = listOf(base.map(::e5).toIntArray(), signed.map(::e5).toIntArray())
            val table = intArrayOf(bits(39,3), bits(36,3))
            val flip = bits(32,1)
            return Array(16) { i ->
                val subset = (if (flip != 0) i and 3 else i ushr 2) ushr 1
                val sel = selector(i)
                val delta = weights[table[subset]][sel and 1] * if ((sel and 2) != 0) -1 else 1
                add(endpoints[subset], delta)
            }
        }
        val endpoints = listOf(
            intArrayOf(e4(bits(63,4)), e4(bits(55,4)), e4(bits(47,4))),
            intArrayOf(e4(bits(59,4)), e4(bits(51,4)), e4(bits(43,4)))
        )
        val table = intArrayOf(bits(39,3), bits(36,3))
        val flip = bits(32,1)
        return Array(16) { i ->
            val subset = (if (flip != 0) i and 3 else i ushr 2) ushr 1
            val sel = selector(i)
            val delta = weights[table[subset]][sel and 1] * if ((sel and 2) != 0) -1 else 1
            add(endpoints[subset], delta)
        }
    }

    private fun decodeAlpha(b: ByteArray, offset: Int): IntArray {
        var selectors = 0L
        for (k in 2 until 8) selectors = (selectors shl 8) or (b[offset + k].toLong() and 255)
        val table = alphaTables[(b[offset + 1].toInt() and 15)]
        val multiplier = (b[offset + 1].toInt() ushr 4) and 15
        return IntArray(16) { i ->
            val index = ((selectors ushr (45 - 3 * i)) and 7L).toInt()
            clamp((b[offset].toInt() and 255) + table[index] * multiplier)
        }
    }
}
