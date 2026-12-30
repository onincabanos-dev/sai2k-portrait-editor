package com.sai2k.portraiteditor

import android.graphics.Bitmap
import kotlin.math.roundToInt

/**
 * First-stage encoder for the individual-mode RGB blocks understood by
 * PortraitTextureDecoder, with opaque EAC-style alpha blocks.
 *
 * Output is 16 bytes per 4x4 block: 8 alpha bytes followed by 8 RGB bytes.
 * This deliberately emits only the simple non-differential RGB mode. It is
 * a building block for round-trip tests, not yet a complete CDF writer.
 */
object PortraitTextureEncoder {
    private val modifiers = arrayOf(
        intArrayOf(2, 8), intArrayOf(5, 17), intArrayOf(9, 29), intArrayOf(13, 42),
        intArrayOf(18, 60), intArrayOf(24, 80), intArrayOf(33, 106), intArrayOf(47, 183)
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
                for (x in 0 until 4) {
                    for (y in 0 until 4) {
                        block[x * 4 + y] = argb[(by * 4 + y) * 256 + bx * 4 + x]
                    }
                }
                val rgb = encodeRgbBlock(block)
                // Alpha block: base 255, multiplier 0, table 0, selectors 0.
                // The decoder therefore reconstructs fully opaque pixels.
                output[out] = 255.toByte()
                output[out + 1] = 0
                for (i in 2 until 8) output[out + i] = 0
                for (i in 0 until 8) output[out + 8 + i] = rgb[i]
                out += 16
            }
        }
        return output
    }

    private fun encodeRgbBlock(pixels: IntArray): ByteArray {
        var bestFlip = 0
        var bestScore = Double.POSITIVE_INFINITY
        var bestEndpoints = IntArray(6)
        var bestTables = IntArray(2)
        var bestSelectors = IntArray(16)

        // flip=0 splits the 4x4 block into left/right 2x4 halves;
        // flip=1 splits it into top/bottom 4x2 halves.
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
                    val mean = avg[k].toDouble() / members.size
                    endpoints[subset * 3 + k] = (mean / 17.0).roundToInt().coerceIn(0, 15)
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
                                val reconstructed = (((endpoints[subset * 3 + k] * 17) + delta).coerceIn(0, 255))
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
        put(63, 4, bestEndpoints[0])
        put(59, 4, bestEndpoints[3])
        put(55, 4, bestEndpoints[1])
        put(51, 4, bestEndpoints[4])
        put(47, 4, bestEndpoints[2])
        put(43, 4, bestEndpoints[5])
        put(39, 3, bestTables[0])
        put(36, 3, bestTables[1])
        put(33, 1, 0) // individual mode
        put(32, 1, bestFlip)
        for (i in 0 until 16) {
            val selector = bestSelectors[i]
            put(16 + i, 1, (selector ushr 1) and 1)
            put(i, 1, selector and 1)
        }
        return ByteArray(8) { i -> (word ushr (56 - 8 * i)).toByte() }
    }
}
