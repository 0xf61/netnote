package com.example.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Lightweight Play-compliant `dataSync` ForegroundService that keeps the embedded
 * NetNot HTTPS LAN Web UI / P2P Sync server alive while the user switches apps or
 * opens the vault from a laptop/desktop browser on the same Wi-Fi network.
 */
class LanServerForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "netnot_lan_server"
        private const val NOTIFICATION_ID = 8473
        private const val ACTION_START = "com.example.sync.ACTION_START_LAN_SERVER"
        private const val ACTION_STOP = "com.example.sync.ACTION_STOP_LAN_SERVER"
        private const val EXTRA_URL = "extra_url"
        private const val IDLE_TIMEOUT_MS = 15L * 60L * 1000L // Auto-stop after 15 min idle

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var lastActivityMs: Long = 0L
            private set

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        fun touchActivity() {
            lastActivityMs = System.currentTimeMillis()
        }

        fun startOrUpdate(context: Context, url: String) {
            val intent = Intent(context.applicationContext, LanServerForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_URL, url)
            }
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            val intent = Intent(context.applicationContext, LanServerForegroundService::class.java)
            runCatching {
                context.applicationContext.stopService(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val idleHandler = Handler(Looper.getMainLooper())
    private val idleCheckRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val elapsed = System.currentTimeMillis() - lastActivityMs
            if (elapsed >= IDLE_TIMEOUT_MS) {
                isRunning = false
                releaseLocks()
                onStopRequested?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                val remaining = (IDLE_TIMEOUT_MS - elapsed).coerceAtLeast(10_000L)
                idleHandler.postDelayed(this, remaining.coerceAtMost(60_000L))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            isRunning = false
            idleHandler.removeCallbacks(idleCheckRunnable)
            releaseLocks()
            onStopRequested?.invoke()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val url = intent?.getStringExtra(EXTRA_URL).orEmpty().ifBlank { "https://0.0.0.0:8473" }
        ensureChannel()
        val notification = buildNotification(url)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            isRunning = true
            lastActivityMs = System.currentTimeMillis()
            acquireLocks()
            idleHandler.removeCallbacks(idleCheckRunnable)
            idleHandler.postDelayed(idleCheckRunnable, 60_000L)
        }.onFailure {
            releaseLocks()
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        idleHandler.removeCallbacks(idleCheckRunnable)
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "netnot:lan_server_wake")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(IDLE_TIMEOUT_MS + 60_000L) // Safety cap matching idle timeout
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "netnot:lan_server_wifi")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            val existing = mgr.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "LAN Web UI & Sync",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps the encrypted HTTPS Web UI server active on your local network."
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(url: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, LanServerForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("NetNot LAN Web UI Active (HTTPS)")
            .setContentText(url)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }
}
