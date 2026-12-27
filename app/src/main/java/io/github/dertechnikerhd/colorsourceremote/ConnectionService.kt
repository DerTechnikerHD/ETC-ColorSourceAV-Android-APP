package io.github.dertechnikerhd.colorsourceremote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build

/**
 * Hält die App am Leben, während sie minimiert ist. Ohne diesen Dienst friert Android
 * sie nach kurzer Zeit ein. Die Abfragen selbst laufen weiter im RemoteViewModel.
 */
class ConnectionService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == END) {
            end()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.note_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val end = PendingIntent.getService(this, 1, Intent(this, ConnectionService::class.java).setAction(END), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_beam)
            .setContentTitle(getString(R.string.note_title))
            .setContentText(getString(R.string.note_text))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.disconnect), end).build())
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(1, note)
        return START_NOT_STICKY
    }

    /** App aus der Übersicht gewischt: wirklich beenden. */
    override fun onTaskRemoved(rootIntent: Intent?) = end()

    private fun end() {
        onEnd?.invoke()
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "verbindung"
        const val END = "trennen"
        var onEnd: (() -> Unit)? = null

        /** Nur aufrufen, solange die App sichtbar ist, sonst verweigert Android den Start. */
        fun start(context: Context) { runCatching { context.startService(Intent(context, ConnectionService::class.java)) } }
        fun stop(context: Context) { context.stopService(Intent(context, ConnectionService::class.java)) }
    }
}
