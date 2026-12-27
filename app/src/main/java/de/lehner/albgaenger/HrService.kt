package de.lehner.albgaenger

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat

/** Puls-Rekorder: hält das Band im Hintergrund verbunden und schreibt jede Minute einen Wert mit. */
class HrService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            HrSensor.connect(this@HrService)   // verbindet neu, falls die Verbindung weg ist
            notifyNow()
            h.postDelayed(this, 60_000)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, "Puls-Rekorder", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val n = note()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(ID, n)
        } catch (_: Exception) { stopSelf(); return }
        HrSensor.keep = true
        HrSensor.connect(this)
        h.post(tick)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY

    override fun onDestroy() {
        h.removeCallbacks(tick)
        HrSensor.keep = false
        if (Live.since == 0L) HrSensor.disconnect(force = true)
        super.onDestroy()
    }

    private fun note(): Notification {
        val live = HrSensor.live()
        val open = PendingIntent.getActivity(this, 7, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return androidx.core.app.NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_albg)
            .setContentTitle(if (live != null) "❤️ $live bpm" else "❤️ Puls-Rekorder")
            .setContentText(if (live != null) "Puls wird aufgezeichnet" + (HrSensor.hrv.takeIf { it > 0 }?.let { " · HRV $it ms" } ?: "") else "Warte auf das Band …")
            .setOngoing(true).setSilent(true).setContentIntent(open)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN).build()
    }
    private fun notifyNow() { try { getSystemService(NotificationManager::class.java).notify(ID, note()) } catch (_: Exception) { } }

    companion object {
        const val CH = "puls"; private const val ID = 4711
        /** Öffnet die Einstellung für die Rekorder-Mitteilung – dort lässt sie sich ausblenden, die Aufzeichnung läuft weiter. */
        fun openNoteSettings(c: Context) {
            val i = if (Build.VERSION.SDK_INT >= 26) Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.packageName).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CH)
            else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + c.packageName))
            try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
        }
        /** Rekorder starten, wenn das WHOOP gewählt und gekoppelt ist – sonst beenden. */
        fun ensure(c: Context) {
            val want = Wear.mode(c) == "whoop" && HrSensor.saved(c) != null && HrSensor.permsOk(c)
            val i = Intent(c, HrService::class.java)
            try { if (want) ContextCompat.startForegroundService(c, i) else c.stopService(i) } catch (_: Exception) { }
        }
    }
}
