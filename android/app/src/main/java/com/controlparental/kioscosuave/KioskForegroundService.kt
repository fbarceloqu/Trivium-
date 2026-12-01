package com.controlparental.kioscosuave

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Servicio persistente en primer plano para reducir la probabilidad de que
 * Android mate el proceso del kiosco en reposo (Doze).
 */
class KioskForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "kiosco_suave_channel"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, KioskForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    /** Latido: confirma al panel cada 15 min que el kiosco sigue armado. */
    private val heartbeat = object : Runnable {
        override fun run() {
            KioskHealth.report(this@KioskForegroundService)
            handler.postDelayed(this, KioskGuardRules.HEARTBEAT_MS)
        }
    }

    /** Al encender la pantalla también se revisa: es cuando se usa la tablet. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) = KioskHealth.report(context)
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        KioskHealth.report(this, force = true)
        handler.postDelayed(heartbeat, KioskGuardRules.HEARTBEAT_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(heartbeat)
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Kiosco Suave",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Mantiene activo el kiosco educativo." }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Kiosco Suave activo")
            .setContentText("Completa tus tareas del día para desbloquear la tablet.")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .build()
    }
}
