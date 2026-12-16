package com.flowsync.app.web

import java.io.InputStream
import java.io.OutputStream

/** A tiny HTTP/1.1 request reader and response writer. Pure Kotlin so it can be tested. */
data class HttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val body: String,
)

object Http {
    const val MAX_HEADER = 16 * 1024
    const val MAX_BODY = 64 * 1024

    /** Returns null for anything malformed or too large. */
    fun read(input: InputStream): HttpRequest? {
        val head = StringBuilder()
        var last4 = 0
        while (head.length < MAX_HEADER) {
            val b = input.read()
            if (b < 0) return null
            head.append(b.toChar())
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) break
        }
        if (head.length >= MAX_HEADER) return null
        val lines = head.toString().split("\r\n")
        val first = lines.firstOrNull()?.split(" ") ?: return null
        if (first.size < 3) return null
        val method = first[0].uppercase()
        val target = first[1]
        val headers = lines.drop(1).filter { ':' in it }.associate {
            it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length < 0 || length > MAX_BODY) return null
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return null
            read += n
        }
        val path = target.substringBefore('?')
        val query = if ('?' in target) target.substringAfter('?').split('&').filter { '=' in it }.associate {
            decode(it.substringBefore('=')) to decode(it.substringAfter('='))
        } else emptyMap()
        return HttpRequest(method, path, query, headers, String(body, Charsets.UTF_8))
    }

    private fun decode(s: String): String = try { java.net.URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }

    fun write(out: OutputStream, status: Int, contentType: String, body: ByteArray) {
        val reason = when (status) {
            200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"
            404 -> "Not Found"; 429 -> "Too Many Requests"; else -> "Error"
        }
        val head = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "X-Frame-Options: DENY\r\n" +
            "Referrer-Policy: no-referrer\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    /** Compares secrets in constant time. */
    fun sameKey(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        var diff = a.length xor b.length
        for (i in 0 until maxOf(a.length, b.length)) {
            diff = diff or ((a.getOrElse(i) { ' ' }.code) xor (b.getOrElse(i) { ' ' }.code))
        }
        return diff == 0
    }
}
