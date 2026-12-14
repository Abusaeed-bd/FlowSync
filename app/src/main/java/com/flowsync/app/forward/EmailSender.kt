package com.flowsync.app.forward

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Minimal SMTP client: TLS on port 465, or STARTTLS on 587. The user's own mailbox
 * (e.g. Gmail with an App Password) sends the mail, so FlowSync needs no server.
 */
object EmailSender {

    private class SmtpError(val code: Int, message: String) : Exception(message)

    private class Conn(val socket: Socket) {
        private val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        private val out: OutputStream = socket.getOutputStream()

        fun reply(): Pair<Int, String> {
            var line: String
            do {
                line = reader.readLine() ?: throw IOException("Mail server closed the connection")
            } while (line.length > 3 && line[3] == '-')
            val code = line.take(3).toIntOrNull() ?: throw IOException("Unexpected reply from mail server")
            return code to line
        }

        fun expect(vararg codes: Int) {
            val (code, line) = reply()
            if (code !in codes) throw SmtpError(code, line)
        }

        fun send(command: String, vararg codes: Int) {
            write(command + "\r\n")
            expect(*codes)
        }

        fun write(text: String) {
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    private fun b64(text: String): String = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun secure(factory: SSLSocketFactory, socket: Socket?, host: String, port: Int): SSLSocket {
        val ssl = if (socket == null) {
            factory.createSocket() as SSLSocket
        } else {
            factory.createSocket(socket, host, port, true) as SSLSocket
        }
        if (socket == null) ssl.connect(InetSocketAddress(host, port), 15_000)
        ssl.soTimeout = 20_000
        ssl.startHandshake()
        // SSLSocket does not check the host name by itself.
        if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.session)) {
            ssl.close()
            throw IOException("Mail server certificate does not match $host")
        }
        return ssl
    }

    suspend fun send(
        host: String, port: Int, user: String, password: String,
        to: String, subject: String, body: String,
    ): SendResult = withContext(Dispatchers.IO) {
        if (host.isBlank() || user.isBlank() || password.isBlank() || to.isBlank()) {
            return@withContext SendResult.Fail("Email settings are incomplete")
        }
        var socket: Socket? = null
        try {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val conn: Conn
            if (port == 465) {
                socket = secure(factory, null, host, port)
                conn = Conn(socket)
                conn.expect(220)
                conn.send("EHLO flowsync", 250)
            } else {
                val plain = Socket()
                plain.connect(InetSocketAddress(host, port), 15_000)
                plain.soTimeout = 20_000
                socket = plain
                val first = Conn(plain)
                first.expect(220)
                first.send("EHLO flowsync", 250)
                first.send("STARTTLS", 220)
                socket = secure(factory, plain, host, port)
                conn = Conn(socket)
                conn.send("EHLO flowsync", 250)
            }
            conn.send("AUTH LOGIN", 334)
            conn.send(b64(user), 334)
            conn.send(b64(password), 235)
            conn.send("MAIL FROM:<$user>", 250)
            conn.send("RCPT TO:<$to>", 250, 251)
            conn.send("DATA", 354)
            val message = buildString {
                append("From: FlowSync <").append(user).append(">\r\n")
                append("To: <").append(to).append(">\r\n")
                append("Subject: =?UTF-8?B?").append(b64(subject)).append("?=\r\n")
                append("MIME-Version: 1.0\r\n")
                append("Content-Type: text/plain; charset=UTF-8\r\n")
                append("Content-Transfer-Encoding: base64\r\n")
                append("\r\n")
                Base64.encodeToString(body.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    .chunked(76).forEach { append(it).append("\r\n") }
                append(".\r\n")
            }
            conn.write(message)
            conn.expect(250)
            try { conn.send("QUIT", 221) } catch (e: Exception) { /* already sent */ }
            SendResult.Ok
        } catch (e: SmtpError) {
            when {
                e.code == 535 || e.code == 534 -> SendResult.Fail("Email login failed. Use a Gmail App Password, not your normal password.")
                e.code in 400..499 -> SendResult.Retry("Mail server busy (${e.code})")
                else -> SendResult.Fail("Mail server refused: " + (e.message ?: e.code.toString()).take(160))
            }
        } catch (e: IOException) {
            SendResult.Retry(e.message ?: "Network error")
        } catch (e: Exception) {
            SendResult.Fail(e.message ?: "Could not send email")
        } finally {
            try { socket?.close() } catch (e: Exception) { }
        }
    }
}
