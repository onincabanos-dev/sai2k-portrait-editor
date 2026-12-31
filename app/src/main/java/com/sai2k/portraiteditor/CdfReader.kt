package com.sai2k.portraiteditor

import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.InflaterInputStream
import java.util.zip.CRC32

data class PortraitRecord(
    val playerCode: String,
    val recordIndex: Int,
    val offset: Int,
    val recordSize: Int,
    val unpackedSize: Int
)

data class CdfIndex(
    val recordsScanned: Int,
    val metadataRecords: Int,
    val textureRecords: Int,
    val portraits: List<PortraitRecord>
)

object CdfReader {
    private const val SIGNATURE = 0x5A4C4942L
    private const val METADATA_SIZE = 240L
    private const val PORTRAIT_SIZE = 87408L

    fun scan(bytes: ByteArray, onProgress: (Int) -> Unit = {}): CdfIndex {
        var offset = 0
        var recordIndex = 0
        var metadataRecords = 0
        var textureRecords = 0
        var lastMetadata: ByteArray? = null
        val portraits = mutableListOf<PortraitRecord>()

        while (offset < bytes.size) {
            require(offset + 16 <= bytes.size) { "Incomplete CDF header at byte $offset." }
            val signature = readU32(bytes, offset)
            require(signature == SIGNATURE) {
                "Unknown record signature at byte $offset. Scan stopped safely."
            }

            val unpackedSize = readU32(bytes, offset + 4)
            val recordSizeLong = readU32(bytes, offset + 8)
            require(recordSizeLong >= 17L && recordSizeLong <= Int.MAX_VALUE) {
                "Invalid record length at byte $offset."
            }
            val recordSize = recordSizeLong.toInt()
            require(offset.toLong() + recordSizeLong <= bytes.size.toLong()) {
                "Record at byte $offset extends beyond the file."
            }

            when (unpackedSize) {
                METADATA_SIZE -> {
                    // Metadata is small and contains the player-code hash needed
                    // to associate the following texture record.
                    val compressed = bytes.copyOfRange(offset + 16, offset + recordSize)
                    lastMetadata = inflateExact(compressed, METADATA_SIZE.toInt())
                    metadataRecords++
                }
                PORTRAIT_SIZE -> {
                    // Do not inflate every 256x256 texture during indexing.
                    // The gallery decoder loads only the visible page later.
                    textureRecords++
                    val metadata = lastMetadata
                    if (metadata != null) {
                        val hash = readU32LittleEndian(metadata, 0)
                        val code = codeForHash(hash)
                        if (code != null) {
                            portraits += PortraitRecord(
                                playerCode = code,
                                recordIndex = recordIndex,
                                offset = offset,
                                recordSize = recordSize,
                                unpackedSize = unpackedSize.toInt()
                            )
                        }
                    }
                }
            }

            offset += recordSize
            recordIndex++
            if (recordIndex % 250 == 0) onProgress(recordIndex)
        }

        require(offset == bytes.size) { "CDF file boundary mismatch." }
        return CdfIndex(recordIndex, metadataRecords, textureRecords, portraits)
    }


    fun scan(file: File, onProgress: (Int) -> Unit = {}): CdfIndex {
        require(file.isFile && file.canRead()) { "Selected CDF file cannot be read." }
        RandomAccessFile(file, "r").use { input ->
            var offset = 0L
            var recordIndex = 0
            var metadataRecords = 0
            var textureRecords = 0
            var lastMetadata: ByteArray? = null
            val portraits = mutableListOf<PortraitRecord>()
            val header = ByteArray(16)
            while (offset < input.length()) {
                require(input.length() - offset >= 16L) { "Incomplete CDF header at byte $offset." }
                input.seek(offset)
                input.readFully(header)
                val signature = readU32(header, 0)
                require(signature == SIGNATURE) { "Unknown record signature at byte $offset. Scan stopped safely." }
                val unpackedSize = readU32(header, 4)
                val recordSizeLong = readU32(header, 8)
                require(recordSizeLong >= 17L && recordSizeLong <= Int.MAX_VALUE) { "Invalid record length at byte $offset." }
                require(offset + recordSizeLong <= input.length()) { "Record at byte $offset extends beyond the file." }
                val recordSize = recordSizeLong.toInt()
                when (unpackedSize) {
                    METADATA_SIZE -> {
                        val compressed = ByteArray(recordSize - 16)
                        input.readFully(compressed)
                        lastMetadata = inflateExact(compressed, METADATA_SIZE.toInt())
                        metadataRecords++
                    }
                    PORTRAIT_SIZE -> {
                        textureRecords++
                        val metadata = lastMetadata
                        if (metadata != null) {
                            val code = codeForHash(readU32LittleEndian(metadata, 0))
                            if (code != null) portraits += PortraitRecord(code, recordIndex, offset.toInt(), recordSize, unpackedSize.toInt())
                        }
                    }
                }
                offset += recordSizeLong
                recordIndex++
                if (recordIndex % 250 == 0) onProgress(recordIndex)
            }
            require(offset == input.length()) { "CDF file boundary mismatch." }
            return CdfIndex(recordIndex, metadataRecords, textureRecords, portraits)
        }
    }

    private fun readU32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)

    private fun readU32LittleEndian(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)

    private fun inflateExact(compressed: ByteArray, expectedSize: Int): ByteArray {
        val output = InflaterInputStream(ByteArrayInputStream(compressed)).use { stream ->
            val buffer = ByteArray(expectedSize + 1)
            var total = 0
            while (total < buffer.size) {
                val read = stream.read(buffer, total, buffer.size - total)
                if (read < 0) break
                total += read
            }
            require(total == expectedSize) {
                "Compressed record size mismatch: expected $expectedSize bytes, got $total."
            }
            buffer.copyOf(expectedSize)
        }
        return output
    }

    private val hashToCode: Map<Long, String> by lazy {
        (0..19999).associate { number ->
            val code = number.toString().padStart(4, '0')
            val crc = CRC32().apply { update(code.toByteArray(Charsets.US_ASCII)) }.value
            crc to code
        }
    }

    private fun codeForHash(hash: Long): String? = hashToCode[hash]
}
