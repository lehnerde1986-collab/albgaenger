package de.lehner.albgaenger

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.pm.PackageInstaller
import android.widget.Toast
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Release(val versionCode: Int, val apkUrl: String)

object Updater {
    private const val LATEST = "https://api.github.com/repos/lehnerde1986-collab/albgaenger/releases/latest"

    /** Fragt bei GitHub nach der neuesten Version. Null, wenn nichts Neueres da ist. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        try {
            val con = URL(LATEST).openConnection() as HttpURLConnection
            con.setRequestProperty("Accept", "application/vnd.github+json")
            con.connectTimeout = 8000
            con.readTimeout = 8000
            val text = con.inputStream.bufferedReader().use { it.readText() }
            val o = JSONObject(text)
            val code = o.getString("tag_name").trimStart('v').toIntOrNull() ?: return@withContext null
            val assets = o.getJSONArray("assets")
            var url: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
            }
            if (url != null && code > BuildConfig.VERSION_CODE) Release(code, url) else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Lädt die neue Version herunter und übergibt sie dem Android-Installer.
     * onProgress bekommt 0..100. Gibt eine Meldung für den Nutzer zurück oder null, wenn der Installer startet.
     */
    suspend fun install(context: Context, r: Release, onProgress: (Int) -> Unit = {}): String? {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "Bitte erlauben, dass Albgänger Updates installieren darf, dann nochmal tippen."
        }
        return withContext(Dispatchers.IO) {
            try {
                var con = URL(r.apkUrl).openConnection() as HttpURLConnection
                var hops = 0
                while (con.responseCode in 300..399 && hops < 6) {
                    val loc = con.getHeaderField("Location")
                    con.disconnect()
                    con = URL(URL(r.apkUrl), loc).openConnection() as HttpURLConnection
                    hops++
                }
                if (con.responseCode != 200) return@withContext "Download hat nicht geklappt (Fehler ${con.responseCode})."
                val total = con.contentLengthLong
                val dir = java.io.File(context.cacheDir, "updates").apply { mkdirs() }
                val file = java.io.File(dir, "albgaenger.apk")
                file.outputStream().use { out ->
                    con.inputStream.use { input ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var last = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val p = (done * 100 / total).toInt()
                                if (p != last) { last = p; withContext(Dispatchers.Main) { onProgress(p) } }
                            }
                        }
                    }
                }
                // Über den normalen Android-Installer öffnen (ein Selbst-Update blockiert Android bei Apps aus dem Browser)
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
                withContext(Dispatchers.Main) {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                null
            } catch (e: Exception) {
                "Update hat nicht geklappt: ${e.message ?: "unbekannter Fehler"}"
            }
        }
    }
}

/** Nimmt die Antwort des Android-Installers entgegen und zeigt die Bestätigung an. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unbekannt"
                Toast.makeText(context, "Update fehlgeschlagen: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}

object AppIcon {
    val names = listOf("Petrol-Nacht", "Lila-Nacht", "Nachtblau", "Graphit", "Nebel", "Neon-Gelb", "Schnee", "Lavendel")
    private val aliases = listOf("IconNachtwanderung", "IconGoogleBlau", "IconAlbgruen", "IconAbendrot", "IconV4", "IconV5", "IconV6", "IconV7")
    val logos = listOf(R.drawable.logo_v0, R.drawable.logo_v1, R.drawable.logo_v2, R.drawable.logo_v3, R.drawable.logo_v4, R.drawable.logo_v5, R.drawable.logo_v6, R.drawable.logo_v7)

    fun set(context: Context, variant: Int) {
        val pm = context.packageManager
        aliases.forEachIndexed { i, a ->
            pm.setComponentEnabledSetting(
                ComponentName(context, context.packageName + "." + a),
                if (i == variant) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
