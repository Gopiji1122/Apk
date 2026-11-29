package com.oneshot.camera.phase2.raw

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Spec-accurate baseline TIFF/DNG parser used to validate saved DNGs and verify
 * graceful failure recovery on corrupted, truncated, or unsupported compressed DNG files.
 */
object DngFileRecoveryParser {

    data class ParsedDngInfo(
        val width: Int,
        val height: Int,
        val bitsPerSample: Int,
        val compression: Int,
        val samplesPerPixel: Int,
        val byteOrder: String
    )

    fun parseAndValidateDng(bytes: ByteArray): Result<ParsedDngInfo> {
        return runCatching {
            if (bytes.size < 16) {
                throw IllegalArgumentException("Corrupted DNG: file too small (${bytes.size} bytes)")
            }
            val order = when {
                bytes[0] == 0x49.toByte() && bytes[1] == 0x49.toByte() -> ByteOrder.LITTLE_ENDIAN
                bytes[0] == 0x4D.toByte() && bytes[1] == 0x4D.toByte() -> ByteOrder.BIG_ENDIAN
                else -> throw IllegalArgumentException("Invalid TIFF/DNG magic bytes: 0x${bytes[0].toUByte().toString(16)}${bytes[1].toUByte().toString(16)}")
            }
            val buf = ByteBuffer.wrap(bytes).order(order)
            val magic = buf.getShort(2).toInt() and 0xFFFF
            if (magic != 42) {
                throw IllegalArgumentException("Invalid TIFF version identifier: $magic (expected 42)")
            }
            val ifdOffset = buf.getInt(4)
            if (ifdOffset < 8 || ifdOffset + 2 > bytes.size) {
                throw IllegalArgumentException("Truncated DNG: IFD0 offset $ifdOffset outside buffer (${bytes.size})")
            }

            var width = 0
            var height = 0
            var bps = 0
            var compression = 1
            var spp = 1

            fun scanIfd(offset: Int) {
                if (offset < 8 || offset + 2 > bytes.size) return
                val entryCount = buf.getShort(offset).toInt() and 0xFFFF
                if (offset + 2 + entryCount * 12 > bytes.size) {
                    throw IllegalArgumentException("Truncated IFD entries at offset $offset")
                }
                for (i in 0 until entryCount) {
                    val ePos = offset + 2 + i * 12
                    val tag = buf.getShort(ePos).toInt() and 0xFFFF
                    val type = buf.getShort(ePos + 2).toInt() and 0xFFFF
                    val count = buf.getInt(ePos + 4)
                    val valOrOffset = if (type == 3 && count == 1) {
                        buf.getShort(ePos + 8).toInt() and 0xFFFF
                    } else {
                        buf.getInt(ePos + 8)
                    }
                    when (tag) {
                        256 -> width = valOrOffset
                        257 -> height = valOrOffset
                        258 -> bps = valOrOffset
                        259 -> compression = valOrOffset
                        277 -> spp = valOrOffset
                        330 -> {
                            // SubIFD pointer (Android DngCreator stores full-res RAW IFD in SubIFD)
                            if (count == 1 && valOrOffset > 8 && valOrOffset < bytes.size) {
                                scanIfd(valOrOffset)
                            }
                        }
                    }
                }
            }

            scanIfd(ifdOffset)

            if (compression != 1) {
                throw UnsupportedOperationException("Unsupported DNG compression mode=$compression (only uncompressed=1 supported)")
            }
            if (width <= 0 || height <= 0) {
                throw IllegalArgumentException("Invalid DNG dimensions: ${width}x${height}")
            }
            val expectedMinPayload = width.toLong() * height.toLong() * 2L
            if (bytes.size < expectedMinPayload) {
                throw IllegalArgumentException("Truncated RAW payload: file=${bytes.size}B < expected ${expectedMinPayload}B")
            }

            ParsedDngInfo(
                width = width,
                height = height,
                bitsPerSample = bps,
                compression = compression,
                samplesPerPixel = spp,
                byteOrder = if (order == ByteOrder.LITTLE_ENDIAN) "LITTLE_ENDIAN (II)" else "BIG_ENDIAN (MM)"
            )
        }
    }

    fun runFailureRecoverySelfTest(validDngBytes: ByteArray?): Pair<Boolean, String> {
        // Case 1: Bad magic bytes
        val badMagic = parseAndValidateDng("NOT_A_DNG_HEADER_123456".toByteArray())
        // Case 2: Truncated file
        val truncated = parseAndValidateDng(byteArrayOf(0x49, 0x49, 42, 0, 8, 0, 0, 0, 10, 0))
        // Case 3: Unsupported compression (Compression tag 259 = 7 JPEG)
        val compressedBuf = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        compressedBuf.put(0x49).put(0x49).putShort(42).putInt(8)
        compressedBuf.putShort(3) // 3 entries
        compressedBuf.putShort(256).putShort(3).putInt(1).putShort(100).putShort(0) // width=100
        compressedBuf.putShort(257).putShort(3).putInt(1).putShort(100).putShort(0) // height=100
        compressedBuf.putShort(259).putShort(3).putInt(1).putShort(7).putShort(0)   // compression=7
        val unsupportedComp = parseAndValidateDng(compressedBuf.array())

        val validCheck = if (validDngBytes != null) {
            parseAndValidateDng(validDngBytes).isSuccess
        } else true

        val allHandled = badMagic.isFailure && truncated.isFailure && unsupportedComp.isFailure && validCheck
        val summary = "BadMagic=${badMagic.exceptionOrNull()?.message}; " +
            "Truncated=${truncated.exceptionOrNull()?.message}; " +
            "Compressed=${unsupportedComp.exceptionOrNull()?.message}; " +
            "ValidDngOk=$validCheck"
        return allHandled to summary
    }
}
