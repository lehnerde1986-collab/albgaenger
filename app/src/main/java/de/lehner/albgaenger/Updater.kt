package de.lehner.albgaenger

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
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

    /** Lädt die neue Version herunter und öffnet den Android-Installationsdialog. */
    suspend fun install(context: Context, r: Release): String? {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return "Bitte einmal erlauben, dass Albgänger Updates installieren darf, dann nochmal tippen."
        }
        val file = withContext(Dispatchers.IO) {
            try {
                val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                val f = File(dir, "albgaenger.apk")
                var con = URL(r.apkUrl).openConnection() as HttpURLConnection
                con.instanceFollowRedirects = true
                var hops = 0
                while (con.responseCode in 300..399 && hops < 5) {
                    val loc = con.getHeaderField("Location")
                    con = URL(loc).openConnection() as HttpURLConnection
                    hops++
                }
                con.inputStream.use { input -> f.outputStream().use { input.copyTo(it) } }
                f
            } catch (_: Exception) {
                null
            }
        } ?: return "Download hat nicht geklappt. Bitte später nochmal versuchen."
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return null
    }
}

object AppIcon {
    val names = listOf("Nachtwanderung", "Google-Blau", "Albgrün", "Abendrot")
    private val aliases = listOf("IconNachtwanderung", "IconGoogleBlau", "IconAlbgruen", "IconAbendrot")
    val logos = listOf(R.drawable.logo_v0, R.drawable.logo_v1, R.drawable.logo_v2, R.drawable.logo_v3)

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
