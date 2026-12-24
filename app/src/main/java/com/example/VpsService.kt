package com.example

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class VpsService : Service() {

    private val channelId = "VpsServiceChannel"
    private val warningChannelId = "WarningChannel"
    private var gatewayServer: VpsGatewayServer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastOverheatWarningMs = 0L
    private var receiverRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (scale > 0 && level >= 0) {
                _batteryLevel.value = ((level * 100f) / scale).toInt().coerceIn(0, 100)
            }
            if (temp > 0f) {
                _batteryTemp.value = temp
            }

            if (temp > OVERHEAT_THRESHOLD_C) {
                val now = SystemClock.elapsedRealtime()
                if (lastOverheatWarningMs == 0L || now - lastOverheatWarningMs >= OVERHEAT_COOLDOWN_MS) {
                    lastOverheatWarningMs = now
                    showOverheatWarning(temp)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        NodeTokenManager.ensureInitialized(applicationContext)
        GatewayConfigManager.ensureInitialized(applicationContext)
        createNotificationChannels()

        try {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            receiverRegistered = true
        } catch (_: Exception) {
            receiverRegistered = false
        }

        acquireWakeLock()
        NodeStateStore.markServiceStarted()
        _isRunning.value = true
        startOrRestartGatewayServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RESTART_SERVER) {
            startOrRestartGatewayServer()
        }
        val activePort = GatewayConfigManager.resolveEffectivePort()
        startForeground(SERVICE_NOTIFICATION_ID, buildForegroundNotification(activePort, isFallback = false))
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        if (receiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver)
            } catch (_: Exception) {}
            receiverRegistered = false
        }
        gatewayServer?.stop()
        gatewayServer = null
        releaseWakeLock()
        NodeStateStore.markServiceStopped()
        _isRunning.value = false
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startOrRestartGatewayServer() {
        gatewayServer?.stop()
        val preferred = GatewayConfigManager.getPreferredPort(applicationContext)
        gatewayServer = VpsGatewayServer(
            context = applicationContext,
            preferredPort = preferred,
            onBoundPortChanged = { actualPort, isFallback ->
                updateForegroundNotification(actualPort, isFallback)
            }
        ).apply {
            start()
        }
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG).apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            wakeLock = null
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
        } catch (_: Exception) {}
        wakeLock = null
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val serviceChannel = NotificationChannel(
                channelId,
                "Layanan Node VPS",
                NotificationManager.IMPORTANCE_LOW
            )
            val warningChannel = NotificationChannel(
                warningChannelId,
                "Peringatan Suhu Tinggi",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(serviceChannel)
            manager.createNotificationChannel(warningChannel)
        }
    }

    private fun buildForegroundNotification(port: Int, isFallback: Boolean): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE
        )
        val subtitle = if (isFallback) {
            "Gateway aktif di port $port (port pilihan sedang dipakai)"
        } else {
            "Gateway port $port aktif & siap dihubungkan"
        }

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("ider VPS Node [ONLINE]")
            .setContentText(subtitle)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateForegroundNotification(port: Int, isFallback: Boolean) {
        if (!canPostNotifications()) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(SERVICE_NOTIFICATION_ID, buildForegroundNotification(port, isFallback))
    }

    private fun showOverheatWarning(temp: Float) {
        if (!canPostNotifications()) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val notification = NotificationCompat.Builder(this, warningChannelId)
            .setContentTitle("Peringatan: Suhu Perangkat Tinggi")
            .setContentText("Suhu baterai ${String.format("%.1f", temp)}°C. Disarankan jeda layanan atau dinginkan HP.")
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        manager.notify(OVERHEAT_NOTIFICATION_ID, notification)
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    companion object {
        const val ACTION_RESTART_SERVER = "com.example.ACTION_RESTART_SERVER"
        private const val SERVICE_NOTIFICATION_ID = 1
        private const val OVERHEAT_NOTIFICATION_ID = 2
        private const val OVERHEAT_THRESHOLD_C = 40f
        private const val OVERHEAT_COOLDOWN_MS = 15L * 60L * 1000L
        private const val WAKELOCK_TAG = "idervps:NodeWakeLock"

        private val _isRunning = MutableStateFlow(false)
        val isRunning = _isRunning.asStateFlow()

        private val _batteryTemp = MutableStateFlow(35f)
        val batteryTemp = _batteryTemp.asStateFlow()

        private val _batteryLevel = MutableStateFlow(100)
        val batteryLevel = _batteryLevel.asStateFlow()
    }
}
