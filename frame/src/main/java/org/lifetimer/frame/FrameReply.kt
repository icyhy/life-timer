package org.lifetimer.frame

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.CRC32

internal const val MAX_PNG = 2 * 1024 * 1024
internal const val MAX_BASE64 = ((MAX_PNG + 2) / 3) * 4
internal val hashPattern = Regex("[0-9a-f]{64}")
private val PNG_SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

internal sealed class FrameReply {
    object Clear : FrameReply()
    object Renew : FrameReply()
    class Photo(val sha: String, val bytes: ByteArray) : FrameReply()

    companion object {
        fun parse(fields: Map<String, String>, after: String): FrameReply {
            if (fields.isEmpty()) return Clear
            val sha = requireNotNull(fields["sha256"])
            require(hashPattern.matches(sha))
            val encoded = fields["png"]
            if (encoded == null) {
                require(fields.size == 1 && sha == after)
                return Renew
            }
            require(fields.size == 2 && encoded.length in 1..MAX_BASE64 && encoded.length % 4 == 0)
            val bytes = Base64.getDecoder().decode(encoded)
            require(bytes.size <= MAX_PNG && Base64.getEncoder().encodeToString(bytes) == encoded)
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            require(digest.indices.all { (digest[it].toInt() and 255) == sha.substring(it * 2, it * 2 + 2).toInt(16) })
            validatePng(bytes)
            return Photo(sha, bytes)
        }
    }
}

private fun validatePng(bytes: ByteArray) {
    require(bytes.size >= 33 && bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE))
    val data = ByteBuffer.wrap(bytes)
    var offset = 8
    var hasPixels = false
    val crc = CRC32()
    while (offset <= bytes.size - 12) {
        val length = data.getInt(offset)
        require(length in 0..(bytes.size - offset - 12))
        val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
        crc.reset()
        crc.update(bytes, offset + 4, length + 4)
        require(crc.value.toInt() == data.getInt(offset + 8 + length))
        require((offset == 8) == (type == "IHDR"))
        when (type) {
            "IHDR" -> require(length == 13 && data.getInt(offset + 8) in 1..2048 && data.getInt(offset + 12) in 1..2048)
            "IDAT" -> if (length > 0) hasPixels = true
            "IEND" -> {
                require(length == 0 && hasPixels && offset + 12 == bytes.size)
                return
            }
        }
        offset += length + 12
    }
    throw IllegalArgumentException()
}
