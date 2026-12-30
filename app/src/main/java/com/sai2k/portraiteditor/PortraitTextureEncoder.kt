package com.sai2k.portraiteditor

import android.graphics.Bitmap
import kotlin.math.roundToInt

/**
 * First-stage encoder for the individual-mode RGB blocks understood by
 * PortraitTextureDecoder, plus EAC-style alpha blocks.
 *
 * Output is 16 bytes per 4x4 block: 8 alpha bytes followed by 8 RGB bytes.
 * This is a texture-payload encoder only, not yet a complete CDF writer.
 */
object PortraitTextureEncoder {
    private val modifiers = arrayOf(
        intArrayOf(2,8), intArrayOf(5,17), intArrayOf(9,29), intArrayOf(13,42),
        intArrayOf(18,60), intArrayOf(24,80), intArrayOf(33,106), intArrayOf(47,183)
    )
    private val alphaTables = arrayOf(
        intArrayOf(-3,-6,-9,-15,2,5,8,14), intArrayOf(-3,-7,-10,-13,2,6,9,12),
        intArrayOf(-2,-5,-8,-13,1,4,7,12), intArrayOf(-2,-4,-6,-13,1,3,5,12),
        intArrayOf(-3,-6,-8,-12,2,5,7,11), intArrayOf(-3,-7,-9,-11,2,6,8,10),
        intArrayOf(-4,-7,-8,-11,3,6,7,10), intArrayOf(-3,-5,-8,-11,2,4,7,10),
        intArrayOf(-2,-6,-8,-10,1,5,7,9), intArrayOf(-2,-5,-8,-10,1,4,7,9),
        intArrayOf(-2,-4,-8,-10,1,3,7,9), intArrayOf(-2,-5,-7,-10,1,4,6,9),
        intArrayOf(-3,-4,-7,-10,2,3,6,9), intArrayOf(-1,-2,-3,-10,0,1,2,9),
        intArrayOf(-4,-6,-8,-9,3,5,7,8), intArrayOf(-3,-5,-7,-9,2,4,6,8)
    )

    /** Encode a 256x256 bitmap into the 65,536-byte block texture payload. */
    fun encode(bitmap: Bitmap): ByteArray {
        require(bitmap.width == 256 && bitmap.height == 256) {
            "Portrait encoder requires a 256 × 256 bitmap."
        }
        val argb = IntArray(256 * 256)
        bitmap.getPixels(argb, 0, 256, 0, 0, 256, 256)
        val output = ByteArray(65536)
        var out = 0
        for (by in 0 until 64) {
            for (bx in 0 until 64) {
                val block = IntArray(16)
                for (x in 0 until 4) for (y in 0 until 4) {
                    block[x * 4 + y] = argb[(by * 4 + y) * 256 + bx * 4 + x]
                }
                val alpha = encodeAlphaBlock(block)
                val rgb = encodeRgbBlock(block)
                for (i in 0 until 8) output[out + i] = alpha[i]
                for (i in 0 until 8) output[out + 8 + i] = rgb[i]
                out += 16
            }
        }
        return output
    }

    private fun encodeAlphaBlock(pixels: IntArray): ByteArray {
        val source = IntArray(16) { (pixels[it] ushr 24) and 255 }
        val average = source.average().roundToInt()
        val spread = (source.maxOrNull()!! - source.minOrNull()!!)
        val multiplier = if (spread == 0) 0 else ((spread + 6) / 7).coerceIn(1, 15)
        var bestScore = Long.MAX_VALUE
        var bestBase = average
        var bestTable = 0
        var bestSelectors = IntArray(16)
        // Search every decoder table; a compact block-level base/multiplier
        // keeps the encoder deterministic and reasonably quick on phones.
        for (table in alphaTables.indices) {
            val selectors = IntArray(16)
            var score = 0L
            for (i in 0 until 16) {
                var local = Int.MAX_VALUE
                var selected = 0
                for (s in 0..7) {
                    val reconstructed = (average + alphaTables[table][s] * multiplier).coerceIn(0,255)
                    val error = source[i] - reconstructed
                    if (error * error < local) {
                        local = error * error
                        selected = s
                    }
                }
                score += local.toLong()
                selectors[i] = selected
            }
            if (score < bestScore) {
                bestScore = score
                bestBase = average
                bestTable = table
                bestSelectors = selectors
            }
        }
        var packed = 0L
        for (selector in bestSelectors) packed = (packed shl 3) or selector.toLong()
        val result = ByteArray(8)
        result[0] = bestBase.toByte()
        result[1] = ((multiplier shl 4) or bestTable).toByte()
        for (i in 0 until 6) result[i + 2] = (packed ushr (40 - i * 8)).toByte()
        return result
    }

    private fun encodeRgbBlock(pixels: IntArray): ByteArray {
        var bestFlip = 0
        var bestScore = Double.POSITIVE_INFINITY
        var bestEndpoints = IntArray(6)
        var bestTables = IntArray(2)
        var bestSelectors = IntArray(16)

        for (flip in 0..1) {
            val endpoints = IntArray(6)
            val tables = IntArray(2)
            val selectors = IntArray(16)
            var score = 0.0
            for (subset in 0..1) {
                val members = (0 until 16).filter { i ->
                    val part = if (flip == 0) (i ushr 2) ushr 1 else (i and 3) ushr 1
                    part == subset
                }
                val avg = IntArray(3)
                for (i in members) {
                    val c = pixels[i]
                    avg[0] += (c ushr 16) and 255
                    avg[1] += (c ushr 8) and 255
                    avg[2] += c and 255
                }
                for (k in 0..2) {
                    endpoints[subset * 3 + k] =
                        ((avg[k].toDouble() / members.size / 17.0).roundToInt()).coerceIn(0,15)
                }
                var localBest = Double.POSITIVE_INFINITY
                var localTable = 0
                val localSelectors = IntArray(16)
                for (table in 0..7) {
                    var tableScore = 0.0
                    val candidateSelectors = IntArray(16)
                    for (i in members) {
                        val c = pixels[i]
                        val source = intArrayOf((c ushr 16) and 255, (c ushr 8) and 255, c and 255)
                        var pixelBest = Double.POSITIVE_INFINITY
                        var pixelSelector = 0
                        for (selector in 0..3) {
                            val magnitude = modifiers[table][selector and 1]
                            val delta = if ((selector and 2) != 0) -magnitude else magnitude
                            var error = 0.0
                            for (k in 0..2) {
                                val reconstructed = (endpoints[subset * 3 + k] * 17 + delta).coerceIn(0,255)
                                val d = source[k] - reconstructed
                                error += d.toDouble() * d
                            }
                            if (error < pixelBest) {
                                pixelBest = error
                                pixelSelector = selector
                            }
                        }
                        tableScore += pixelBest
                        candidateSelectors[i] = pixelSelector
                    }
                    if (tableScore < localBest) {
                        localBest = tableScore
                        localTable = table
                        for (i in members) localSelectors[i] = candidateSelectors[i]
                    }
                }
                score += localBest
                tables[subset] = localTable
                for (i in members) selectors[i] = localSelectors[i]
            }
            if (score < bestScore) {
                bestScore = score
                bestFlip = flip
                bestEndpoints = endpoints
                bestTables = tables
                bestSelectors = selectors
            }
        }

        var word = 0L
        fun put(highBit: Int, count: Int, value: Int) {
            val shift = highBit - count + 1
            val mask = (1L shl count) - 1L
            word = word or ((value.toLong() and mask) shl shift)
        }
        put(63,4,bestEndpoints[0]); put(59,4,bestEndpoints[3])
        put(55,4,bestEndpoints[1]); put(51,4,bestEndpoints[4])
        put(47,4,bestEndpoints[2]); put(43,4,bestEndpoints[5])
        put(39,3,bestTables[0]); put(36,3,bestTables[1])
        put(33,1,0); put(32,1,bestFlip)
        for (i in 0 until 16) {
            val selector = bestSelectors[i]
            put(16 + i,1,(selector ushr 1) and 1)
            put(i,1,selector and 1)
        }
        return ByteArray(8) { i -> (word ushr (56 - 8 * i)).toByte() }
    }
}
