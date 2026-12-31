package de.lehner.albgaenger

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.io.File

/**
 * Eigene GPS-Aufzeichnung, weil Samsung Health seine Strecken nicht an andere Apps weitergibt.
 *
 * Automatisch: Android meldet „läuft/geht los“ (Bewegungserkennung, stromsparend). Dann startet die Aufzeichnung.
 * Meldet Android „steht wieder“, endet sie nach 3 Minuten ohne neue Bewegung (kurzes Stehenbleiben schadet nicht).
 * Aufnahmen unter 3 Minuten oder 300 m werden verworfen.
 * Per Knopf: „Los geht's“ startet, „Stopp“ beendet.
 * Die Punkte landen in files/tracks/<start>.txt und werden beim Abgleich an den Spaziergang aus Samsung Health gehängt.
 */
object Tracker {
    const val MIN_MS = 3 * 60_000L
    const val MIN_M = 300.0
    private const val PREFS = "tracker"

    fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun autoEnabled(c: Context) = prefs(c).getBoolean("auto", false)
    fun setAuto(c: Context, on: Boolean) { prefs(c).edit().putBoolean("auto", on).apply(); if (on) register(c) else unregister(c) }
    fun runningSince(c: Context) = prefs(c).getLong("since", 0L)
    fun liveMeters(c: Context) = prefs(c).getFloat("meters", 0f)
    fun isManual(c: Context) = prefs(c).getBoolean("manual", false)
    fun liveSteps(c: Context) = prefs(c).getInt("steps", 0)
    fun pausedAt(c: Context) = prefs(c).getLong("pausedAt", 0L)
    /** Automatische Pause beim Stehenbleiben (nach wenigen Sekunden). */
    fun autoPause(c: Context) = prefs(c).getBoolean("autoPause", true)
    fun setAutoPause(c: Context, v: Boolean) = prefs(c).edit().putBoolean("autoPause", v).apply()
    /** Nach langer Pause die Aufnahme automatisch beenden. */
    fun autoEnd(c: Context) = prefs(c).getBoolean("autoEnd", true)
    fun announce(c: Context) = prefs(c).getBoolean("announce", true)
    fun setAnnounce(c: Context, v: Boolean) = prefs(c).edit().putBoolean("announce", v).apply()
    fun setAutoEnd(c: Context, v: Boolean) = prefs(c).edit().putBoolean("autoEnd", v).apply()
    const val PAUSE_SECS = 3
    const val END_MIN = 5
    fun pausedTotal(c: Context) = prefs(c).getLong("pausedTotal", 0L)
    /** Genauigkeit des letzten GPS-Fixes in Metern, -1 = noch keiner. */
    fun gpsAccuracy(c: Context) = prefs(c).getFloat("acc", -1f)
    fun gpsFix(c: Context): Pair<Double, Double>? = prefs(c).getString("fix", null)?.split(",")?.let {
        try { it[0].toDouble() to it[1].toDouble() } catch (_: Exception) { null }
    }

    fun dir(c: Context) = File(c.filesDir, "tracks").apply { mkdirs() }

    fun hasActivityPermission(c: Context) = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    fun hasFineLocation(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasBackgroundLocation(c: Context) = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun pending(c: Context) = PendingIntent.getBroadcast(
        c, 7, Intent(c, MoveReceiver::class.java).setAction(MoveReceiver.ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** Bewegungserkennung anmelden (nach Neustart und App-Update erneut nötig). */
    @SuppressLint("MissingPermission")
    fun register(c: Context) {
        if (!autoEnabled(c) || !hasActivityPermission(c)) return
        val types = listOf(DetectedActivity.WALKING, DetectedActivity.RUNNING, DetectedActivity.ON_FOOT)
        val list = types.flatMap { t ->
            listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map {
                ActivityTransition.Builder().setActivityType(t).setActivityTransition(it).build()
            }
        }
        try { ActivityRecognition.getClient(c).requestActivityTransitionUpdates(ActivityTransitionRequest(list), pending(c)) } catch (_: Exception) { }
    }

    @SuppressLint("MissingPermission")
    fun unregister(c: Context) {
        try { ActivityRecognition.getClient(c).removeActivityTransitionUpdates(pending(c)) } catch (_: Exception) { }
    }

    fun start(c: Context, manual: Boolean) {
        if (!hasFineLocation(c)) return
        val i = Intent(c, TrackService::class.java).setAction(if (manual) TrackService.START_MANUAL else TrackService.START_AUTO)
        try { ContextCompat.startForegroundService(c, i) } catch (_: Exception) { }
    }

    /** Mitteilung: Tour unterbrochen – Antippen öffnet die App und setzt fort. */
    fun notifyInterrupted(c: Context) {
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("tour_cut") == null)
            nm.createNotificationChannel(android.app.NotificationChannel("tour_cut", "Tour unterbrochen", android.app.NotificationManager.IMPORTANCE_HIGH))
        val open = android.app.PendingIntent.getActivity(c, 7, Intent(c, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = androidx.core.app.NotificationCompat.Builder(c, "tour_cut").setSmallIcon(R.drawable.ic_stat_albg)
            .setContentTitle("Deine Tour wurde kurz unterbrochen").setContentText("Antippen – die Aufnahme läuft sofort weiter, nichts geht verloren.")
            .setContentIntent(open).setAutoCancel(true).setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH).build()
        try { nm.notify(44, n) } catch (_: Exception) { }
    }

    /** Läuft laut Speicher eine Aufnahme, aber der Dienst nicht (z. B. nach Update)? Dann fortsetzen. */
    fun resumeIfRunning(c: Context) {
        if (runningSince(c) == 0L || !hasFineLocation(c)) return
        try { ContextCompat.startForegroundService(c, Intent(c, TrackService::class.java).setAction(TrackService.RESUME)) } catch (_: Exception) { notifyInterrupted(c) }
    }

    fun stop(c: Context) {
        try { c.startService(Intent(c, TrackService::class.java).setAction(TrackService.STOP)) } catch (_: Exception) { }
    }

    fun stillSoon(c: Context) {
        if (runningSince(c) == 0L) return
        try { c.startService(Intent(c, TrackService::class.java).setAction(TrackService.STILL)) } catch (_: Exception) { }
    }

    /** Eine gespeicherte Aufnahme: Zeitpunkte und Punkte. */
    data class Track(val file: File, val start: Long, val end: Long, val pts: List<Triple<Double, Double, Long>>)

    fun tracks(c: Context): List<Track> {
        // Aufnahmen retten, die nicht sauber beendet wurden (z. B. App vom System beendet)
        val running = runningSince(c)
        dir(c).listFiles { f -> f.name.endsWith(".part") }.orEmpty().forEach { f ->
            val start = f.nameWithoutExtension.toLongOrNull() ?: return@forEach
            if (start != running && System.currentTimeMillis() - f.lastModified() > 10 * 60_000L) {
                f.renameTo(File(f.parentFile, "$start.txt"))
                // abgebrochen (nicht per Stopp beendet) – später mit der nächsten Tour verbinden
                prefs(c).edit().putStringSet("cut", (prefs(c).getStringSet("cut", emptySet()).orEmpty()) + start.toString()).apply()
            }
        }
        return dir(c).listFiles { f -> f.name.endsWith(".txt") }.orEmpty().mapNotNull { f ->
        val pts = f.readText().split(";").mapNotNull {
            val p = it.split(","); if (p.size < 3) null else try { Triple(p[0].toDouble(), p[1].toDouble(), p[2].toLong()) } catch (_: Exception) { null }
        }
        if (pts.size < 2) null else Track(f, pts.first().third, pts.last().third, pts)
    }
    }
}

/** Empfängt „geht los / steht wieder“ von der Bewegungserkennung. */
class MoveReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        val r = ActivityTransitionResult.extractResult(intent) ?: return
        val last = r.transitionEvents.lastOrNull() ?: return
        if (last.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) Tracker.start(c, manual = false)
        else Tracker.stillSoon(c)
    }
    companion object { const val ACTION = "de.lehner.albgaenger.MOVE" }
}

/** Nach Neustart oder Update die Bewegungserkennung wieder anmelden. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) { Tracker.register(c); HrService.ensure(c); Tracker.resumeIfRunning(c) }
}

class TrackService : Service(), android.hardware.SensorEventListener {
    private val handler = Handler(Looper.getMainLooper())
    private var file: File? = null
    private var since = 0L
    private var meters = 0.0
    private var last: Pair<Double, Double>? = null
    private var lastMoveAt = 0L
    private var manual = false
    private var stillAt = 0L
    private var stepBase = -1f
    private var stepOffset = 0
    // Automatische Pause: ~3 s keine Schritte und kein GPS-Tempo -> Pause; erste Schritte oder Bewegung -> weiter
    private var lastStepAt = 0L
    private var lastGpsMoveAt = 0L
    private var resumeSteps = 0
    private var resumeStepAt = 0L
    private var pausedAt = 0L
    private var pausedTotal = 0L
    private var pausePos: Pair<Double, Double>? = null
    private var announcer: Announcer? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(res: LocationResult) {
            res.locations.forEach { l ->
                // Jeder Fix zählt fürs „GPS bereit“-Signal, auch wenn er (noch) ungenau ist
                Tracker.prefs(this@TrackService).edit().putFloat("acc", l.accuracy).putLong("fixAt", System.currentTimeMillis())
                    .putString("fix", "%.6f,%.6f".format(java.util.Locale.US, l.latitude, l.longitude)).apply()
                if (l.accuracy > (if (last == null) 50f else 30f)) return@forEach
                val p = l.latitude to l.longitude
                val prev = last
                val d = if (prev == null) 0.0 else haversine(prev, p)
                if (l.hasSpeed() && l.speed >= 0.7f) lastGpsMoveAt = System.currentTimeMillis()
                if (pausedAt > 0) {
                    // in der Pause: erst ab 8 m vom Pausenort wieder aufzeichnen (oder wenn Schritte kommen, siehe Sensor)
                    if (haversine(pausePos ?: p, p) < 8.0) return@forEach
                    resume()
                    last = p; lastMoveAt = System.currentTimeMillis()
                    file?.appendText("%.6f,%.6f,%d,%s;".format(java.util.Locale.US, p.first, p.second, l.time, if (l.hasAltitude()) "%.1f".format(java.util.Locale.US, l.altitude) else ""))
                    return@forEach
                }
                if (prev != null && d < 5.0) return@forEach        // Zittern im Stand ignorieren
                if (prev != null) {
                    meters += d; lastMoveAt = System.currentTimeMillis(); stillAt = 0L
                    val secs = (System.currentTimeMillis() - since - pausedTotal) / 1000
                    announcer?.update(meters, secs, p)
                    // Ausflugsziel in der Nähe? Dann Stempel ansagen
                    Places.pois.firstOrNull { haversine(it.lat to it.lon, p) <= it.radiusM && announcer?.saidStamp(it.name) == false }?.let { poi ->
                        val visits = try { Progress(Store(this@TrackService), Store(this@TrackService).walks(), withPoints = false).visits[poi.name] ?: 0 } catch (_: Exception) { 0 }
                        announcer?.stamp(poi, meters, secs, visits)
                    }
                }
                last = p
                file?.appendText("%.6f,%.6f,%d,%s;".format(java.util.Locale.US, p.first, p.second, l.time, if (l.hasAltitude()) "%.1f".format(java.util.Locale.US, l.altitude) else ""))
            }
            Tracker.prefs(this@TrackService).edit().putFloat("meters", meters.toFloat()).apply()
            notifyNow()
        }
    }

    private val pauseCheck = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (since != 0L && pausedAt == 0L && Tracker.autoPause(this@TrackService) && now - since > 10_000L) {
                // Stehen = seit PAUSE_SECS keine Schritte und kein GPS-Tempo (Handy im Kinderwagen: dann zählt nur GPS)
                val lastMotion = maxOf(lastStepAt, lastGpsMoveAt, since)
                if (now - lastMotion > Tracker.PAUSE_SECS * 1000L) {
                    pausedAt = lastMotion; pausePos = last
                    resumeSteps = 0
                    Tracker.prefs(this@TrackService).edit().putLong("pausedAt", pausedAt).apply()
                    notifyNow()
                }
            }
            // Lange Pause: Aufnahme beenden
            if (since != 0L && pausedAt > 0 && Tracker.autoEnd(this@TrackService) && now - pausedAt > Tracker.END_MIN * 60_000L) { finish(); return }
            if (since != 0L) handler.postDelayed(this, 1_000L)
        }
    }

    private fun resume() {
        if (pausedAt == 0L) return
        val now = System.currentTimeMillis()
        pausedTotal += now - pausedAt
        pausedAt = 0L
        lastGpsMoveAt = now
        Tracker.prefs(this).edit().putLong("pausedAt", 0L).putLong("pausedTotal", pausedTotal).apply()
        notifyNow()
    }

    private val watchdog = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val idle = now - maxOf(lastMoveAt, since)
            // Auto: 3 Min. nach „steht wieder“ oder 5 Min. ohne Bewegung beenden. Knopf: nach 30 Min. Stillstand.
            if ((!manual && stillAt > 0 && now - stillAt > Tracker.MIN_MS) || (!manual && idle > 5 * 60_000L) || (manual && idle > 30 * 60_000L)) finish()
            else handler.postDelayed(this, 30_000L)
        }
    }

    // Schritte vom Handy-Schrittzähler (Handy in der Tasche) – live während der Aufnahme
    override fun onSensorChanged(e: android.hardware.SensorEvent) {
        if (e.sensor.type == android.hardware.Sensor.TYPE_STEP_DETECTOR) {
            val now = System.currentTimeMillis()
            lastStepAt = now
            if (pausedAt > 0) {
                // 2 Schritte innerhalb von 3 s: es geht weiter
                resumeSteps = if (now - resumeStepAt < 3000L) resumeSteps + 1 else 1
                resumeStepAt = now
                if (resumeSteps >= 2) resume()
            }
            return
        }
        val v = e.values.firstOrNull() ?: return
        if (stepBase < 0) stepBase = v
        Tracker.prefs(this).edit().putInt("steps", stepOffset + (v - stepBase).toInt()).apply()
    }
    override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> { finish(); return START_NOT_STICKY }
            STILL -> { if (!manual) stillAt = System.currentTimeMillis(); return START_STICKY }
            RESUME, null -> {
                // App wurde neu gestartet (z. B. durch ein Update) – laufende Aufnahme nahtlos fortsetzen
                if (since != 0L) { try { if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(NOTE_ID, note()) } catch (_: Exception) { } }
                else if (Tracker.runningSince(this) != 0L) begin(cont = true)
                else if (since == 0L && intent == null) { stopSelf(); return START_NOT_STICKY }
            }
            START_MANUAL, START_AUTO -> {
                if (since != 0L) { if (intent.action == START_MANUAL) manual = true; stillAt = 0L; return START_STICKY }
                manual = intent.action == START_MANUAL
                // Abgebrochene Tour (z. B. durch Update) der letzten 6 Stunden? Dann dort weitermachen statt neu anfangen
                val old = Tracker.runningSince(this)
                if (old != 0L && System.currentTimeMillis() - old < 6 * 3_600_000L && File(Tracker.dir(this), "$old.part").exists()) { manual = true; begin(cont = true) }
                else begin()
            }
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun begin(cont: Boolean = false) {
        val tp = Tracker.prefs(this)
        since = if (cont) tp.getLong("since", System.currentTimeMillis()) else System.currentTimeMillis()
        lastMoveAt = System.currentTimeMillis()
        meters = if (cont) tp.getFloat("meters", 0f).toDouble() else 0.0
        if (cont) manual = tp.getBoolean("manual", true) else Live.muted = false
        announcer?.stop(); announcer = Announcer(this).also { it.start() }
        HrSensor.connect(this)
        file = File(Tracker.dir(this), "$since.part")
        if (cont) {
            // letzter gespeicherter Punkt: die Lücke wird als gerade Strecke mitgezählt
            last = runCatching { file?.readText()?.trimEnd(';')?.substringAfterLast(';')?.split(",")?.let { it[0].toDouble() to it[1].toDouble() } }.getOrNull()
            announcer?.resumeAt(meters, (System.currentTimeMillis() - since - tp.getLong("pausedTotal", 0L)) / 1000)
        }
        tp.edit().putLong("since", since).putFloat("meters", meters.toFloat()).putBoolean("manual", manual).apply()
        val n = note()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(NOTE_ID, n)
        } catch (_: Exception) {
            // Darf gerade nicht starten (z. B. aus dem Hintergrund nach einem Update): Tour NICHT verwerfen,
            // beim nächsten Öffnen der App geht es weiter. Nur ein ganz neuer Start wird zurückgesetzt.
            since = 0L; file = null; stopSelf()
            if (!cont) Tracker.prefs(this).edit().putLong("since", 0L).apply() else Tracker.notifyInterrupted(this)
            return
        }
        Tracker.prefs(this).edit().remove("fix").putFloat("acc", -1f).apply()
        // Schneller erster Fix: jede Sekunde fragen, nicht auf „besonders genau“ warten
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L).setWaitForAccurateLocation(false).setMaxUpdateDelayMillis(0L).build()
        val fused = LocationServices.getFusedLocationProviderClient(this)
        try { fused.requestLocationUpdates(req, callback, Looper.getMainLooper()) } catch (_: Exception) { }
        // Letzte bekannte Position sofort für die Karte (wird nicht als Strecke gezählt)
        try {
            fused.lastLocation.addOnSuccessListener { l ->
                if (l != null && Tracker.prefs(this).getString("fix", null) == null)
                    Tracker.prefs(this).edit().putString("fix", "%.6f,%.6f".format(java.util.Locale.US, l.latitude, l.longitude)).apply()
            }
        } catch (_: Exception) { }
        handler.postDelayed(watchdog, 30_000L)
        if (cont) {
            pausedTotal = tp.getLong("pausedTotal", 0L) + (tp.getLong("pausedAt", 0L).takeIf { it > 0 }?.let { System.currentTimeMillis() - it } ?: 0L)
            pausedAt = 0L; pausePos = null; stepOffset = tp.getInt("steps", 0)
            tp.edit().putLong("pausedAt", 0L).putLong("pausedTotal", pausedTotal).apply()
        } else {
            pausedAt = 0L; pausedTotal = 0L; pausePos = null; stepOffset = 0
            tp.edit().putLong("pausedAt", 0L).putLong("pausedTotal", 0L).apply()
            tp.edit().putInt("steps", 0).apply()
        }
        lastStepAt = 0L; lastGpsMoveAt = System.currentTimeMillis()
        handler.postDelayed(pauseCheck, 1_000L)
        stepBase = -1f
        try {
            val sm = getSystemService(android.hardware.SensorManager::class.java)
            sm.getDefaultSensor(android.hardware.Sensor.TYPE_STEP_COUNTER)?.let { sm.registerListener(this, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL) }
            sm.getDefaultSensor(android.hardware.Sensor.TYPE_STEP_DETECTOR)?.let { sm.registerListener(this, it, android.hardware.SensorManager.SENSOR_DELAY_FASTEST) }
        } catch (_: Exception) { }
    }

    private fun finish() {
        // Zusammenfassung ansagen (läuft weiter, auch wenn der Dienst schon beendet ist)
        announcer?.summaryThenStop(meters, (System.currentTimeMillis() - since - pausedTotal - (if (pausedAt > 0) System.currentTimeMillis() - pausedAt else 0L)) / 1000, meters / 1000.0 / ((System.currentTimeMillis() - since) / 3_600_000.0).coerceAtLeast(0.01) > 8.0, since)
            ?: announcer?.stop()
        announcer = null
        HrSensor.disconnect()
        handler.removeCallbacks(watchdog)
        handler.removeCallbacks(pauseCheck)
        try { getSystemService(android.hardware.SensorManager::class.java).unregisterListener(this) } catch (_: Exception) { }
        try { LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(callback) } catch (_: Exception) { }
        val f = file
        val dur = System.currentTimeMillis() - since
        if (f != null && f.exists()) {
            // Per Knopf gestartet: ab 1 Minute immer behalten. Automatisch: ab 3 Minuten und 300 m (oder 400 Schritten).
            val steps = Tracker.liveSteps(this)
            val keep = if (manual) dur >= 60_000L else dur >= Tracker.MIN_MS && (meters >= Tracker.MIN_M || steps >= 400)
            if (keep) {
                f.renameTo(File(f.parentFile, "$since.txt"))
                // Spaziergang (nicht gejoggt): gleich nach dem Kinderwagen fragen
                val kmh = meters / 1000.0 / (dur / 3_600_000.0).coerceAtLeast(0.01)
                if (meters >= 500 && kmh < 7.5) {
                    Tracker.prefs(this).edit().putString("askStroller", "$since,${System.currentTimeMillis()},${meters.toInt()}").apply()
                    StrollerAsk.notify(this, since, System.currentTimeMillis(), meters)
                }
            } else f.delete()
        }
        file = null
        since = 0L
        Tracker.prefs(this).edit().putLong("since", 0L).putFloat("meters", 0f).apply()
        StepsWorker.runNow(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchdog)
        super.onDestroy()
    }

    private fun note(): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Strecke aufzeichnen", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, TrackService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_albg)
            .setContentTitle(if (pausedAt > 0) "Aufnahme pausiert – geht weiter, sobald du losläufst" else "Albgänger zeichnet deinen Weg auf")
            .setContentText("%.2f km".format(java.util.Locale.GERMANY, meters / 1000.0))
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Stopp", stop)
            .build()
    }

    private fun notifyNow() {
        try { getSystemService(NotificationManager::class.java).notify(NOTE_ID, note()) } catch (_: Exception) { }
    }

    companion object {
        const val START_AUTO = "start_auto"
        const val START_MANUAL = "start_manual"
        const val RESUME = "resume"
        const val STOP = "stop"
        const val STILL = "still"
        private const val CHANNEL = "aufzeichnung"
        private const val NOTE_ID = 43
    }
}

/** Frage nach der Tour: „War der Kinderwagen dabei?“ – in der App und als Mitteilung mit zwei Knöpfen. */
object StrollerAsk {
    const val NOTE_ID = 45
    const val ACTION = "de.lehner.albgaenger.STROLLER"

    fun notify(c: Context, start: Long, end: Long, meters: Double) {
        try {
            val nm = c.getSystemService(android.app.NotificationManager::class.java)
            fun pi(v: Int) = android.app.PendingIntent.getBroadcast(c, 450 + v,
                Intent(c, StrollerReceiver::class.java).setAction(ACTION).putExtra("start", start).putExtra("end", end).putExtra("v", v),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
            val open = android.app.PendingIntent.getActivity(c, 449, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
            if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("frage") == null)
                nm.createNotificationChannel(android.app.NotificationChannel("frage", "Fragen nach der Tour", android.app.NotificationManager.IMPORTANCE_DEFAULT))
            val n = androidx.core.app.NotificationCompat.Builder(c, "frage")
                .setSmallIcon(R.drawable.ic_stat_albg)
                .setContentTitle("Tour beendet · %.1f km".format(java.util.Locale.GERMANY, meters / 1000))
                .setContentText("War der Kinderwagen dabei?")
                .setContentIntent(open).setAutoCancel(true)
                .addAction(0, "Ja, mit Kinderwagen", pi(1))
                .addAction(0, "Nein, ohne", pi(2))
                .build()
            nm.notify(NOTE_ID, n)
        } catch (_: Exception) { }
    }

    fun answer(c: Context, start: Long, end: Long, v: Int) {
        Store(c).answerStroller(start, end, v)
        Tracker.prefs(c).edit().remove("askStroller").apply()
        try { c.getSystemService(android.app.NotificationManager::class.java).cancel(NOTE_ID) } catch (_: Exception) { }
    }
}

class StrollerReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        StrollerAsk.answer(c, intent.getLongExtra("start", 0), intent.getLongExtra("end", 0), intent.getIntExtra("v", 0))
    }
}
