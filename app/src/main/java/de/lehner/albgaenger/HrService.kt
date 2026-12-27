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
        if (Build.VERSION.SDK_INT >= 26) {
            // alte Rekorder-Mitteilung (ohne Symbol in der Leiste) ersetzen
            try { nm.deleteNotificationChannel("puls") } catch (_: Exception) { }
            if (nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(NotificationChannel(CH, "Puls & Band-Akku", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false); setSound(null, null); enableVibration(false) })
        }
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
        val bat = HrSensor.batteryKnown(this)
        val b = androidx.core.app.NotificationCompat.Builder(this, CH)
        if (bat != null) b.setSmallIcon(androidx.core.graphics.drawable.IconCompat.createWithBitmap(batIcon(bat))) else b.setSmallIcon(R.drawable.ic_stat_albg)
        val batTxt = bat?.let { " · Band $it %" } ?: ""
        return b
            .setContentTitle((if (live != null) "❤️ $live bpm" else "❤️ Puls-Rekorder") + batTxt)
            .setContentText(if (live != null) "Puls wird aufgezeichnet" + (HrSensor.hrv.takeIf { it > 0 }?.let { " · HRV $it ms" } ?: "") else "Warte auf das Band …")
            .setOngoing(true).setSilent(true).setContentIntent(open)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN).build()
    }
    /** Symbol für die Leiste oben: Akkustand als Zahl, darunter ein kleiner Akku-Balken. */
    private fun batIcon(pct: Int): android.graphics.Bitmap {
        val n = 96
        val bm = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bm)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
        val t = pct.toString()
        p.textSize = if (t.length >= 3) 50f else 66f
        cv.drawText(t, n / 2f, 64f, p)
        // Akku-Umriss mit Füllung
        val l = 10f; val r = 80f; val top = 74f; val bot = 92f
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 5f
        cv.drawRoundRect(l, top, r, bot, 4f, 4f, p)
        p.style = android.graphics.Paint.Style.FILL
        cv.drawRect(r + 2f, top + 5f, r + 8f, bot - 5f, p)
        val fill = (r - l - 10f) * (pct.coerceIn(5, 100) / 100f)
        cv.drawRect(l + 5f, top + 5f, l + 5f + fill, bot - 5f, p)
        return bm
    }
    private fun notifyNow() { try { getSystemService(NotificationManager::class.java).notify(ID, note()) } catch (_: Exception) { } }

    companion object {
        const val CH = "puls_akku"; private const val ID = 4711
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
