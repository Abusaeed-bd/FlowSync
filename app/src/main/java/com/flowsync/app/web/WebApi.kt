package com.flowsync.app.web

import android.content.Context
import android.net.Uri
import com.flowsync.app.data.AppDatabase
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.engine.ContactsLookup
import com.flowsync.app.forward.CatchUp
import com.flowsync.app.forward.SendResult
import com.flowsync.app.forward.SmsSender
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

class WebResponse(val status: Int, val type: String, val body: ByteArray)

/** The few things the PC page can do: read messages, send an SMS, see FlowSync activity. */
class WebApi(private val context: Context) {

    private val failures = mutableMapOf<String, MutableList<Long>>()

    private fun json(status: Int, obj: Any) =
        WebResponse(status, "application/json; charset=utf-8", obj.toString().toByteArray(Charsets.UTF_8))

    fun handle(req: HttpRequest, remote: String): WebResponse {
        if (req.method == "GET" && (req.path == "/" || req.path == "/index.html")) {
            val html = context.assets.open("web/index.html").use { it.readBytes() }
            return WebResponse(200, "text/html; charset=utf-8", html)
        }
        if (!req.path.startsWith("/api/")) return json(404, JSONObject().put("error", "not found"))

        // Too many wrong keys from one computer: wait a minute.
        val now = System.currentTimeMillis()
        val recent = synchronized(failures) { failures.getOrPut(remote) { mutableListOf() }.also { l -> l.removeAll { now - it > 60_000 } } }
        if (recent.size >= 10) return json(429, JSONObject().put("error", "too many attempts"))
        val key = SettingsStore.get(context).webSyncKey
        if (!Http.sameKey(req.headers["x-flowsync-key"].orEmpty(), key)) {
            synchronized(failures) { recent.add(now) }
            return json(401, JSONObject().put("error", "wrong key"))
        }

        return when {
            req.method == "GET" && req.path == "/api/ping" ->
                json(200, JSONObject().put("ok", true).put("device", android.os.Build.MODEL))
            req.method == "GET" && req.path == "/api/messages" -> json(200, messages())
            req.method == "GET" && req.path == "/api/activity" -> json(200, activity())
            req.method == "POST" && req.path == "/api/send" -> send(req.body)
            else -> json(404, JSONObject().put("error", "not found"))
        }
    }

    private fun messages(): JSONArray {
        val list = JSONArray()
        if (!CatchUp.canRead(context)) return list
        val names = mutableMapOf<String, String?>()
        try {
            context.contentResolver.query(
                Uri.parse("content://sms"), arrayOf("_id", "address", "body", "date", "type"),
                "type IN (1, 2)", null, "date DESC",
            )?.use { c ->
                var n = 0
                while (c.moveToNext() && n < 400) {
                    n++
                    val address = c.getString(1) ?: continue
                    val name = names.getOrPut(address) { ContactsLookup.nameFor(context, address) }
                    list.put(JSONObject().apply {
                        put("id", c.getLong(0))
                        put("address", address)
                        put("name", name ?: JSONObject.NULL)
                        put("body", c.getString(2).orEmpty())
                        put("date", c.getLong(3))
                        put("out", c.getInt(4) == 2)
                    })
                }
            }
        } catch (e: Exception) {
            // return what we have
        }
        return list
    }

    private fun activity(): JSONArray {
        val list = JSONArray()
        val jobs = runBlocking { AppDatabase.get(context).jobDao().observeRecent(50).first() }
        jobs.forEach { j ->
            list.put(JSONObject().apply {
                put("time", j.createdAt)
                put("sender", j.sender)
                put("destination", j.destinationName)
                put("status", j.status)
                put("error", j.lastError ?: JSONObject.NULL)
            })
        }
        return list
    }

    private fun send(body: String): WebResponse {
        val o = try { JSONObject(body) } catch (e: Exception) { return json(400, JSONObject().put("error", "bad request")) }
        val to = o.optString("to").filter { it.isDigit() || it == '+' }
        val text = o.optString("text")
        if (!to.matches(Regex("^\\+?[0-9]{6,15}$"))) return json(400, JSONObject().put("error", "invalid number"))
        if (text.isBlank() || text.length > 1000) return json(400, JSONObject().put("error", "empty or too long"))
        return when (val r = SmsSender.send(context, to, text, -1)) {
            SendResult.Ok -> json(200, JSONObject().put("ok", true))
            is SendResult.Fail -> json(200, JSONObject().put("ok", false).put("error", r.reason))
            else -> json(200, JSONObject().put("ok", false).put("error", "not sent"))
        }
    }
}
