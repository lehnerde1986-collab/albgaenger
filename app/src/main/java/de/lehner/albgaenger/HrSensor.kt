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
            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) { read(value) }
            @Deprecated("alt")
            override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) { @Suppress("DEPRECATION") ch.value?.let { read(it) } }
        })
    }

    private fun read(v: ByteArray) {
        if (v.isEmpty()) return
        val wide = (v[0].toInt() and 1) == 1
        val hr = if (wide && v.size >= 3) (v[1].toInt() and 0xFF) or ((v[2].toInt() and 0xFF) shl 8) else if (v.size >= 2) v[1].toInt() and 0xFF else return
        if (hr in 30..230) { bpm = hr; at = System.currentTimeMillis() }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() { try { gatt?.close() } catch (_: Exception) { }; gatt = null; bpm = 0 }
}
