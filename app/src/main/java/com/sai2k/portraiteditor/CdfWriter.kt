package com.sai2k.portraiteditor

import android.graphics.Bitmap
import java.io.ByteArrayInputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * Streams a rebuilt CDF directly to the destination. It never creates a
 * second full-size CDF ByteArray, reducing peak memory use on Android phones.
 */
object CdfWriter {
    private const val HEADER_SIZE = 16
    private const val PORTRAIT_RAW_SIZE = 87408
    private const val PAYLOAD_SIZE = 87408

    fun writeTo(
        original: ByteArray,
        index: CdfIndex,
        replacements: Map<String, Bitmap>,
        destination: OutputStream
    ) {
        require(replacements.isNotEmpty()) { "Import at least one replacement portrait first." }
        // A CDF can contain more than one texture record for the same player code.
        // Do not silently select only the last one: the game may still read another
        // matching record, leaving the old portrait visible.
        val recordsByCode = index.portraits.groupBy { it.playerCode }
        val unknownCodes = replacements.keys - recordsByCode.keys
        require(unknownCodes.isEmpty()) {
            "No matching CDF portrait record for player code(s): ${unknownCodes.sorted().joinToString()}."
        }

        val replacementsByOffset = mutableMapOf<Int, ByteArray>()
        for ((code, bitmap) in replacements) {
            require(bitmap.width == 256 && bitmap.height == 256) {
                "Replacement for player $code is not 256 × 256."
            }
            val encoded = PortraitTextureEncoder.encode(bitmap)
            for (record in recordsByCode.getValue(code)) {
                replacementsByOffset[record.offset] = encoded
            }
        }

        var offset = 0
        var recordIndex = 0
        var replacedRecords = 0
        while (offset < original.size) {
            require(offset + HEADER_SIZE <= original.size) { "Incomplete record header at byte $offset." }
            val recordSize = readU32(original, offset + 8)
            require(recordSize >= HEADER_SIZE + 1 && recordSize <= Int.MAX_VALUE) {
                "Invalid record size at byte $offset."
            }
            val endLong = offset.toLong() + recordSize
            require(endLong <= original.size.toLong()) { "Record extends beyond source CDF at byte $offset." }
            val end = endLong.toInt()
            val replacementPayload = replacementsByOffset[offset]

            if (replacementPayload == null) {
                destination.write(original, offset, end - offset)
            } else {
                val compressedStart = offset + HEADER_SIZE
                val compressed = original.copyOfRange(compressedStart, end)
                val raw = InflaterInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }
                require(raw.size == PORTRAIT_RAW_SIZE) {
                    "Target record $recordIndex expanded to ${raw.size} bytes, expected $PORTRAIT_RAW_SIZE."
                }
                require(replacementPayload.size == PORTRAIT_RAW_SIZE) { "Replacement texture must include the complete mipmap chain." }
                System.arraycopy(replacementPayload, 0, raw, 0, PAYLOAD_SIZE)
                val compressedOutput = java.io.ByteArrayOutputStream()
                DeflaterOutputStream(compressedOutput, Deflater(Deflater.BEST_COMPRESSION, false)).use {
                    it.write(raw)
                }
                val newCompressed = compressedOutput.toByteArray()
                val originalPayloadSize = end - (offset + HEADER_SIZE)

                // CDF records can contain zero-filled reserved space after the
                // zlib stream. Keep the original record length so every later
                // record remains at its original absolute file offset.
                require(newCompressed.size <= originalPayloadSize) {
                    "Replacement for player record $recordIndex is larger than its original CDF slot. Export cancelled safely."
                }

                destination.write(original, offset, HEADER_SIZE)
                destination.write(newCompressed)
                val paddingSize = originalPayloadSize - newCompressed.size
                if (paddingSize > 0) destination.write(ByteArray(paddingSize))
                replacedRecords++
            }
            offset = end
            recordIndex++
        }

        require(offset == original.size) { "Source CDF ended between records." }
        require(recordIndex == index.recordsScanned) { "Rebuild validation failed: source record count changed." }
        require(replacedRecords == replacementsByOffset.size) {
            "Rebuild validation failed: expected ${replacementsByOffset.size} matching texture records to be replaced, wrote $replacedRecords."
        }
        destination.flush()
    }

    private fun readU32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 255) shl 24) or
            ((bytes[offset + 1].toLong() and 255) shl 16) or
            ((bytes[offset + 2].toLong() and 255) shl 8) or
            (bytes[offset + 3].toLong() and 255)

}
