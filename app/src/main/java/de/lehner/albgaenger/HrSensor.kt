package de.lehner.albgaenger

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

/**
 * Live-Puls über Bluetooth (Standard-Herzfrequenz-Dienst): WHOOP mit „Herzfrequenz übertragen“, Brustgurte, manche Uhren.
 * Wird nur während einer eigenen Aufnahme verbunden.
 */
object HrSensor {
    private val SERVICE = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val MEASURE = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val CCC = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private val BAT_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    private val BAT_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    /** Akkustand des Bands in % (-1 = Band gibt ihn nicht heraus / noch unbekannt). */
    var battery by mutableStateOf(-1)
    var batteryAt = 0L
    private val batHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @SuppressLint("MissingPermission")
    private fun readBattery(g: BluetoothGatt) {
        val ch = g.getService(BAT_SERVICE)?.getCharacteristic(BAT_LEVEL) ?: return
        try { g.readCharacteristic(ch) } catch (_: Exception) { }
    }
    private fun gotBattery(v: ByteArray) {
        val pct = (v.firstOrNull()?.toInt() ?: return) and 0xFF
        if (pct !in 0..100) return
        battery = pct; batteryAt = System.currentTimeMillis()
        app?.let { c ->
            prefs(c).edit().putInt("bat", pct).putLong("batAt", batteryAt).apply()
            if (pct < 20) lowBattery(c, pct)
        }
    }
    /** Einmal am Tag erinnern, wenn das Band fast leer ist. */
    private fun lowBattery(c: Context, pct: Int) {
        val day = java.time.LocalDate.now().toString()
        if (prefs(c).getString("batWarn", "") == day) return
        prefs(c).edit().putString("batWarn", day).apply()
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("band") == null)
            nm.createNotificationChannel(android.app.NotificationChannel("band", "Band-Akku", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val open = android.app.PendingIntent.getActivity(c, 8, android.content.Intent(c, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = androidx.core.app.NotificationCompat.Builder(c, "band").setSmallIcon(R.drawable.ic_stat_albg)
            .setContentTitle("Band fast leer: $pct %").setContentText("Kurz aufladen, damit Puls und Schlaf weiter aufgezeichnet werden.")
            .setContentIntent(open).setAutoCancel(true).build()
        try { nm.notify(45, n) } catch (_: Exception) { }
    }
    /** Letzter bekannter Akkustand (auch nach Neustart der App), wenn höchstens 12 h alt. */
    fun batteryKnown(c: Context): Int? {
        if (battery >= 0) return battery
        val at = prefs(c).getLong("batAt", 0L)
        return prefs(c).getInt("bat", -1).takeIf { it >= 0 && System.currentTimeMillis() - at < 12 * 3_600_000L }
    }

    var bpm by mutableStateOf(0)
    var at = 0L
    var found by mutableStateOf<List<Pair<String, String>>>(emptyList())
    var scanning by mutableStateOf(false)
    private var gatt: BluetoothGatt? = null

    private fun prefs(c: Context) = c.getSharedPreferences("hr", 0)
    fun saved(c: Context): Pair<String, String>? = prefs(c).getString("addr", null)?.let { it to (prefs(c).getString("name", "Sensor") ?: "Sensor") }
    fun save(c: Context, addr: String?, name: String?) = prefs(c).edit().putString("addr", addr).putString("name", name).apply()

    /** Aktueller Puls, wenn höchstens 10 Sekunden alt. */
    fun live(): Int? = if (bpm > 0 && System.currentTimeMillis() - at < 10_000) bpm else null

    fun permsOk(c: Context) = if (Build.VERSION.SDK_INT >= 31)
        c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
            c.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    else c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun perms() = if (Build.VERSION.SDK_INT >= 31) arrayOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)

    private val scanCb = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(type: Int, r: ScanResult) {
            val name = r.scanRecord?.deviceName ?: r.device.name ?: "Pulssensor"
            if (found.none { it.first == r.device.address }) found = found + (r.device.address to name)
        }
    }

    @SuppressLint("MissingPermission")
    fun scan(c: Context, on: Boolean) {
        if (!permsOk(c)) return
        val sc = c.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return
        try {
            if (on) {
                found = emptyList(); scanning = true
                sc.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
                    ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCb)
            } else { sc.stopScan(scanCb); scanning = false }
        } catch (_: Exception) { scanning = false }
    }

    @SuppressLint("MissingPermission")
    fun connect(c: Context) {
        val (addr, _) = saved(c) ?: return
        app = c.applicationContext
        if (!permsOk(c) || gatt != null) return
        val dev: BluetoothDevice = try { c.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(addr) } catch (_: Exception) { null } ?: return
        gatt = dev.connectGatt(c, true, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
                if (state == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
            }
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val ch = g.getService(SERVICE)?.getCharacteristic(MEASURE) ?: return
                g.setCharacteristicNotification(ch, true)
                val d = ch.getDescriptor(CCC) ?: return
                if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                else { @Suppress("DEPRECATION") run { d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(d) } }
            }
            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                // Puls-Meldungen laufen – jetzt den Akku abfragen, danach alle 20 Minuten
                readBattery(g)
                batHandler.removeCallbacksAndMessages(null)
                val again = object : Runnable { override fun run() { gatt?.let { readBattery(it) }; batHandler.postDelayed(this, 20 * 60_000L) } }
                batHandler.postDelayed(again, 20 * 60_000L)
            }
            override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                if (ch.uuid == BAT_LEVEL && status == BluetoothGatt.GATT_SUCCESS) gotBattery(value)
            }
            @Deprecated("alt")
            override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
                @Suppress("DEPRECATION") if (ch.uuid == BAT_LEVEL && status == BluetoothGatt.GATT_SUCCESS) ch.value?.let { gotBattery(it) }
            }
            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) { if (ch.uuid == BAT_LEVEL) gotBattery(value) else read(value) }
            @Deprecated("alt")
            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) { @Suppress("DEPRECATION") ch.value?.let { read(it) } }
        })
    }

    private var app: Context? = null
    private var curMin = 0L; private var sum = 0; private var cnt = 0
    private val rrMin = ArrayList<Int>()
    /** Live-HRV (RMSSD in ms aus den Schlag-Abständen), falls das Band sie mitsendet. */
    var hrv by mutableStateOf(0)
    private val rrWindow = ArrayDeque<Pair<Long, Int>>()
    /** Läuft der Hintergrund-Rekorder, bleibt die Verbindung immer offen. */
    var keep = false

    /** Live-Werte minütlich mitschreiben, damit die Tageskurve auch ohne WHOOP-Abgleich weiterläuft. */
    private fun log(hr: Int) {
        val m = System.currentTimeMillis() / 60_000
        if (m != curMin && cnt > 0) {
            app?.let { HrLog.add(it, curMin * 60_000, sum / cnt, rmssd(rrMin)) }
            sum = 0; cnt = 0; rrMin.clear()
        }
        curMin = m; sum += hr; cnt++
    }

    private fun rmssd(rr: List<Int>): Int {
        if (rr.size < 10) return 0
        val d = rr.zipWithNext { a, b -> (b - a).toDouble() }.filter { kotlin.math.abs(it) < 250 }
        return if (d.size < 8) 0 else kotlin.math.sqrt(d.map { it * it }.average()).toInt().takeIf { it in 5..250 } ?: 0
    }

    private fun read(v: ByteArray) {
        if (v.isEmpty()) return
        val flags = v[0].toInt()
        val wide = (flags and 1) == 1
        val hr = if (wide && v.size >= 3) (v[1].toInt() and 0xFF) or ((v[2].toInt() and 0xFF) shl 8) else if (v.size >= 2) v[1].toInt() and 0xFF else return
        // Schlag-Abstände (RR) – Standard-Format: nach Puls (und ggf. Energie) je 2 Byte in 1/1024 s
        var i = if (wide) 3 else 2
        if ((flags and 0x08) != 0) i += 2
        if ((flags and 0x10) != 0) {
            val now = System.currentTimeMillis()
            while (i + 1 < v.size) {
                val rr = ((v[i].toInt() and 0xFF) or ((v[i + 1].toInt() and 0xFF) shl 8)) * 1000 / 1024
                if (rr in 270..2000) { rrMin += rr; rrWindow.addLast(now to rr) }
                i += 2
            }
            while (rrWindow.isNotEmpty() && rrWindow.first().first < now - 5 * 60_000) rrWindow.removeFirst()
            hrv = rmssd(rrWindow.map { it.second })
        }
        if (hr in 30..230) { bpm = hr; at = System.currentTimeMillis(); log(hr) }
    }

    @SuppressLint("MissingPermission")
    fun disconnect(force: Boolean = false) {
        if (keep && !force) return
        try { gatt?.close() } catch (_: Exception) { }; gatt = null; bpm = 0
    }
}


/** Minütliche Live-Pulswerte vom Band (eine kleine Datei pro Tag). */
object HrLog {
    private fun file(c: Context, d: java.time.LocalDate) = java.io.File(c.filesDir, "hrlog_$d.txt")
    fun add(c: Context, t: Long, bpm: Int, hrv: Int = 0) = try {
        val d = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        file(c, d).appendText("$t,$bpm,$hrv\n")
        c.filesDir.listFiles { f -> f.name.startsWith("hrlog_") && f.name < "hrlog_${d.minusDays(40)}" }?.forEach { it.delete() }
    } catch (_: Exception) { }
    /** Zeilen eines Tages: (Zeit, Puls, HRV oder 0). */
    fun day(c: Context, d: java.time.LocalDate): List<Triple<Long, Int, Int>> = try {
        file(c, d).takeIf { it.exists() }?.readLines()?.mapNotNull { l -> l.split(',').let { p ->
            if (p.size >= 2) Triple(p[0].toLong(), p[1].toInt(), p.getOrNull(2)?.toIntOrNull() ?: 0) else null } }.orEmpty()
    } catch (_: Exception) { emptyList() }
    fun today(c: Context): List<Pair<Long, Int>> = day(c, java.time.LocalDate.now()).map { it.first to it.second }

    /** Nacht eines Morgens: von 21 Uhr am Vortag bis 10 Uhr. */
    private fun night(c: Context, d: java.time.LocalDate): List<Triple<Long, Int, Int>> {
        val z = java.time.ZoneId.systemDefault()
        val a = d.minusDays(1).atTime(21, 0).atZone(z).toInstant().toEpochMilli(); val b = d.atTime(10, 0).atZone(z).toInstant().toEpochMilli()
        return (day(c, d.minusDays(1)) + day(c, d)).filter { it.first in a..b }
    }
    /** Ruhepuls aus den eigenen Nachtwerten: tiefster 5-Minuten-Schnitt der Nacht. */
    fun nightRest(c: Context, d: java.time.LocalDate): Long? {
        val n = night(c, d).map { it.second }
        if (n.size < 30) return null
        // robust: 10-%-Wert der Nacht-Minuten (einzelne Aussetzer/Fehlmessungen zählen nicht)
        val s = n.filter { it >= 38 }.sorted().takeIf { it.size >= 30 } ?: return null
        return s.subList(0, maxOf(5, s.size / 10)).average().toLong().takeIf { it in 38..110 }
    }
    /** HRV der Nacht aus den eigenen Schlag-Abständen (Mittel der Minutenwerte). */
    fun nightHrv(c: Context, d: java.time.LocalDate): Double? =
        night(c, d).map { it.third }.filter { it > 0 }.takeIf { it.size >= 20 }?.average()
    /** WHOOP/Health-Connect-Werte und eigene Live-Werte zusammenführen (pro Minute, Live gewinnt). */
    fun merge(hc: List<Pair<Long, Int>>, own: List<Pair<Long, Int>>): List<Pair<Long, Int>> =
        (hc.associate { it.first / 60_000 to it } + own.associate { it.first / 60_000 * 60_000 / 60_000 to (it.first / 60_000 * 60_000 to it.second) }).values.sortedBy { it.first }
}
