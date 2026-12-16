package com.flowsync.app.web

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.flowsync.app.R
import com.flowsync.app.data.SettingsStore
import com.flowsync.app.data.UiPrefs
import com.flowsync.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

/** Runs the local web page while "PC Sync" is on. Only devices on the same Wi-Fi can reach it. */
class WebSyncService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (server != null) return START_STICKY

        val settings = SettingsStore.get(this)
        if (settings.webSyncKey.isBlank()) settings.webSyncKey = newKey()
        val ip = wifiAddress(this)
        val url = if (ip != null) "http://$ip:$PORT" else null
        address.value = url
        startForegroundNotification(url)

        try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(PORT))
            server = socket
            running.value = true
            val api = WebApi(applicationContext)
            scope.launch {
                while (isActive) {
                    val client = try { socket.accept() } catch (e: Exception) { break }
                    launch { handle(api, client) }
                }
            }
        } catch (e: Exception) {
            running.value = false
            stopSelf()
        }
        return START_STICKY
    }

    private fun handle(api: WebApi, client: Socket) {
        client.use { s ->
            try {
                s.soTimeout = 15_000
                val remote = s.inetAddress
                // Same network only: refuse anything that is not a local/private address.
                if (!(remote.isSiteLocalAddress || remote.isLinkLocalAddress || remote.isLoopbackAddress)) return
                val request = Http.read(s.getInputStream()) ?: return
                val response = api.handle(request, remote.hostAddress.orEmpty())
                Http.write(s.getOutputStream(), response.status, response.type, response.body)
            } catch (e: Exception) {
                // drop the connection
            }
        }
    }

    private fun startForegroundNotification(url: String?) {
        val text = UiPrefs.wrap(this)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, text.getString(R.string.web_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 2, Intent(this, WebSyncService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_flow)
            .setContentTitle(text.getString(R.string.web_on))
            .setContentText(url ?: text.getString(R.string.web_no_wifi))
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, text.getString(R.string.web_stop), stop)
            .build()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
    }

    override fun onDestroy() {
        running.value = false
        try { server?.close() } catch (e: Exception) { }
        server = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val PORT = 8765
        private const val CHANNEL_ID = "web_sync"
        private const val NOTIFICATION_ID = 1003
        private const val ACTION_STOP = "com.flowsync.app.WEB_STOP"

        /** Observed by the PC Sync screen. */
        val running = mutableStateOf(false)
        val address = mutableStateOf<String?>(null)

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, WebSyncService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WebSyncService::class.java))
        }

        /** 8 easy-to-type characters (no 0/O, 1/I). */
        fun newKey(): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val rnd = SecureRandom()
            return (1..8).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
        }

        fun wifiAddress(context: Context): String? = try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            cm.getLinkProperties(cm.activeNetwork)?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }
    }
}
