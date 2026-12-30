package com.sai2k.portraiteditor

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import java.io.ByteArrayInputStream

/**
 * Rebuilds a CDF by replacing only the 65,536-byte portrait block payload
 * inside selected 87,408-byte texture records. All other raw record bytes
 * and all non-target records are preserved.
 */
object CdfWriter {
    private const val HEADER_SIZE = 16
    private const val PORTRAIT_RAW_SIZE = 87408
    private const val PAYLOAD_SIZE = 65536

    fun rebuild(
        original: ByteArray,
        index: CdfIndex,
        replacements: Map<String, Bitmap>
    ): ByteArray {
        require(replacements.isNotEmpty()) { "Import at least one replacement portrait first." }

        val recordByCode = index.portraits.associateBy { it.playerCode }
        val unknownCodes = replacements.keys - recordByCode.keys
        require(unknownCodes.isEmpty()) {
            "No matching CDF portrait record for player code(s): ${unknownCodes.sorted().joinToString()}."
        }

        val replacementsByOffset = replacements.map { (code, bitmap) ->
            require(bitmap.width == 256 && bitmap.height == 256) {
                "Replacement for player $code is not 256 × 256."
            }
            val record = recordByCode.getValue(code)
            record.offset to PortraitTextureEncoder.encode(bitmap)
        }.toMap()

        val output = ByteArrayOutputStream(original.size + replacements.size * 1024)
        var offset = 0
        var recordIndex = 0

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
                output.write(original, offset, end - offset)
            } else {
                val raw = inflate(original.copyOfRange(offset + HEADER_SIZE, end))
                require(raw.size == PORTRAIT_RAW_SIZE) {
                    "Target record $recordIndex expanded to ${raw.size} bytes, expected $PORTRAIT_RAW_SIZE."
                }
                System.arraycopy(replacementPayload, 0, raw, 0, PAYLOAD_SIZE)
                val compressed = deflate(raw)
                val newRecordSize = HEADER_SIZE + compressed.size
                val header = original.copyOfRange(offset, offset + HEADER_SIZE)
                writeU32(header, 8, newRecordSize.toLong())
                output.write(header)
                output.write(compressed)
            }

            offset = end
            recordIndex++
        }

        require(offset == original.size) { "Source CDF ended between records." }
        val rebuilt = output.toByteArray()
        val verified = CdfReader.scan(rebuilt)
        require(verified.recordsScanned == index.recordsScanned) {
            "Rebuild validation failed: record count changed."
        }
        require(verified.textureRecords == index.textureRecords) {
            "Rebuild validation failed: texture record count changed."
        }

        // Verify every replacement by decoding the rebuilt record again.
        replacements.keys.forEach { code ->
            val record = verified.portraits.firstOrNull { it.playerCode == code }
                ?: error("Rebuild validation failed: player $code is missing.")
            val decoded = PortraitTextureDecoder.decode(rebuilt, record)
            require(decoded.width == 256 && decoded.height == 256) {
                "Rebuild validation failed for player $code."
            }
        }
        return rebuilt
    }

    private fun inflate(compressed: ByteArray): ByteArray =
        InflaterInputStream(ByteArrayInputStream(compressed)).use { it.readBytes() }

    private fun deflate(raw: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        DeflaterOutputStream(output, Deflater(Deflater.DEFAULT_COMPRESSION, false)).use { it.write(raw) }
        return output.toByteArray()
    }

    private fun readU32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 255) shl 24) or
            ((bytes[offset + 1].toLong() and 255) shl 16) or
            ((bytes[offset + 2].toLong() and 255) shl 8) or
            (bytes[offset + 3].toLong() and 255)

    private fun writeU32(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }
}
