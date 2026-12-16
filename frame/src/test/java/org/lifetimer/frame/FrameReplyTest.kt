package org.lifetimer.frame

import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class FrameReplyTest {
    private val png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGNgYGAAAAAEAAH2FzhVAAAAAElFTkSuQmCC"
    private val bytes = Base64.getDecoder().decode(png)
    private fun sha(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    @Test fun clearRenewAndReplace() {
        val hash = sha(bytes)
        assertSame(FrameReply.Clear, FrameReply.parse(emptyMap(), hash))
        assertSame(FrameReply.Renew, FrameReply.parse(mapOf("sha256" to hash), hash))
        val photo = FrameReply.parse(mapOf("sha256" to hash, "png" to png), "") as FrameReply.Photo
        assertArrayEquals(bytes, photo.bytes)
    }

    @Test fun invalidResponsesDoNotRenew() {
        val hash = sha(bytes)
        val truncated = bytes.copyOf(bytes.size - 1)
        for (fields in listOf(mapOf("sha256" to hash), mapOf("png" to png), mapOf("extra" to ""),
            mapOf("sha256" to hash.uppercase(), "png" to png), mapOf("sha256" to "0".repeat(64), "png" to png),
            mapOf("sha256" to hash, "png" to "$png\n"),
            mapOf("sha256" to sha(truncated), "png" to Base64.getEncoder().encodeToString(truncated)))) {
            assertThrows(IllegalArgumentException::class.java) { FrameReply.parse(fields, "") }
        }
    }
}
