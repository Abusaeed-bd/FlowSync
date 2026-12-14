package com.flowsync.app.forward

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object TelegramSender {

    private const val MAX_LEN = 4000 // Telegram limit is 4096 characters

    suspend fun send(token: String, chatId: String, text: String): SendResult = withContext(Dispatchers.IO) {
        if (token.isBlank() || chatId.isBlank()) {
            return@withContext SendResult.Fail("Telegram bot token or chat ID is missing")
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("https://api.telegram.org/bot$token/sendMessage").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 15_000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            }
            val form = "chat_id=" + URLEncoder.encode(chatId, "UTF-8") +
                "&text=" + URLEncoder.encode(text.take(MAX_LEN), "UTF-8") +
                "&disable_web_page_preview=true"
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val response = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(response) } catch (e: Exception) { null }

            // A group that became a supergroup gets a new chat ID; Telegram tells us which.
            val migrateTo = json?.optJSONObject("parameters")?.optLong("migrate_to_chat_id", 0L) ?: 0L

            when {
                code in 200..299 -> SendResult.Ok
                migrateTo != 0L -> SendResult.Migrated(migrateTo.toString())
                code == 429 || code >= 500 -> SendResult.Retry("Telegram is busy (HTTP $code)")
                else -> SendResult.Fail("Telegram: " + (json?.optString("description")?.ifBlank { null } ?: "HTTP $code"))
            }
        } catch (e: IOException) {
            SendResult.Retry(clean(e.message ?: "Network error", token))
        } catch (e: Exception) {
            SendResult.Fail(clean(e.message ?: "Unknown error", token))
        } finally {
            conn?.disconnect()
        }
    }

    /** Make sure the bot token never ends up in the log. */
    private fun clean(message: String, token: String): String =
        if (token.isNotBlank()) message.replace(token, "•••") else message
}
