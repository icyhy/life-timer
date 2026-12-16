package org.lifetimer.frame

import android.os.SystemClock
import android.util.JsonReader
import android.util.JsonToken
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.nio.ByteBuffer
import javax.net.ssl.HttpsURLConnection
import org.lifetimer.app.directPairCode

private fun InputStream.readBounded(limit: Int, checkTime: () -> Unit = {}): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        checkTime()
        val count = read(buffer, 0, minOf(buffer.size, limit - output.size() + 1))
        if (count < 0) return output.toByteArray()
        require(count > 0 && output.size() + count <= limit)
        output.write(buffer, 0, count)
    }
}

private fun fields(bytes: ByteArray, vararg allowed: String): Map<String, String> {
    val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    return JsonReader(text.reader()).use { reader ->
        val fields = mutableMapOf<String, String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            require(name in allowed && name !in fields && reader.peek() == JsonToken.STRING)
            fields[name] = reader.nextString()
        }
        reader.endObject()
        require(reader.peek() == JsonToken.END_DOCUMENT)
        fields
    }
}

internal class FrameFeed private constructor(private val endpoint: URL, private val token: String) {
    companion object {
        fun load(noBackupFilesDir: File): FrameFeed? {
            val file = File(noBackupFilesDir, "frame.json")
            if (!file.exists()) return null
            val config = fields(file.inputStream().use { it.readBounded(4096) }, "base", "token")
            val uri = URI(config.getValue("base")).parseServerAuthority()
            require(uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null &&
                uri.rawQuery == null && uri.rawFragment == null && uri.rawPath in setOf("", "/") &&
                (uri.port == -1 || uri.port in 1..65535))
            val token = config.getValue("token")
            require(Regex("[A-Za-z0-9_-]{43}").matches(token))
            return FrameFeed(uri.resolve("/v1/family/frame").toURL(), token)
        }
    }

    fun request(after: String, deadline: Long): Map<String, String> {
        require(after.isEmpty() || hashPattern.matches(after))
        return fields(post(endpoint, "{\"after\":\"$after\"}", MAX_BASE64 + 4096, deadline), "sha256", "png")
    }

    fun pairCode(deadline: Long, active: () -> Unit): String {
        val bytes = post(URL(endpoint, "frame_pair_code"), "{}", 512, deadline, active)
        return fields(bytes, "code").getValue("code").also { require(directPairCode.matches(it)) }
    }

    fun unbind(deadline: Long, active: () -> Unit) {
        val bytes = post(URL(endpoint, "frame_unbind"), "{}", 512, deadline, active)
        JsonReader(bytes.decodeToString(throwOnInvalidSequence=true).reader()).use { reader ->
            reader.beginObject()
            require(reader.nextName() == "ok" && reader.peek() == JsonToken.BOOLEAN && reader.nextBoolean())
            reader.endObject(); require(reader.peek() == JsonToken.END_DOCUMENT)
        }
    }

    private fun post(url: URL, payload: String, limit: Int, deadline: Long, active: () -> Unit = {}): ByteArray {
        fun checkTime() { active(); check(SystemClock.elapsedRealtime() < deadline) }
        checkTime()
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Cache-Control", "no-store")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
                val body = payload.toByteArray(Charsets.US_ASCII)
                doOutput = true
                setFixedLengthStreamingMode(body.size)
                outputStream.use { checkTime(); it.write(body) }
                require(responseCode == 200)
            }
            require(connection.contentLengthLong <= limit)
            val bytes = connection.inputStream.use { it.readBounded(limit, ::checkTime) }
            checkTime()
            return bytes
        } finally {
            connection.disconnect()
        }
    }
}
