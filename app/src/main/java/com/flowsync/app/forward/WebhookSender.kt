package com.flowsync.app.forward

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object WebhookSender {

    fun isValidUrl(url: String): Boolean =
        try {
            val u = URL(url.trim())
            u.protocol == "https" && !u.host.isNullOrBlank()
        } catch (e: Exception) {
            false
        }

    suspend fun send(url: String, json: String, idempotencyKey: String): SendResult = withContext(Dispatchers.IO) {
        if (!isValidUrl(url)) return@withContext SendResult.Fail("Webhook URL must start with https://")
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url.trim()).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Idempotency-Key", idempotencyKey)
                setRequestProperty("User-Agent", "FlowSync")
            }
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            when {
                code in 200..299 -> SendResult.Ok
                // Google Apps Script runs the script, then redirects to its result: that is a success.
                code in 300..399 && (conn.url.host.orEmpty().endsWith("script.google.com")) -> SendResult.Ok
                code in 300..399 -> SendResult.Fail("Webhook redirected (HTTP $code); use the final URL")
                code == 408 || code == 429 || code >= 500 -> SendResult.Retry("Webhook server busy (HTTP $code)")
                else -> SendResult.Fail("Webhook rejected the message (HTTP $code)")
            }
        } catch (e: IOException) {
            SendResult.Retry(e.message ?: "Network error")
        } catch (e: Exception) {
            SendResult.Fail(e.message ?: "Unknown error")
        } finally {
            conn?.disconnect()
        }
    }
}
