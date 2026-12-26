package de.lehner.albgaenger

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/** Natürliche Stimme über Google Cloud (Chirp 3 HD). Ohne Schlüssel oder ohne Netz übernimmt die Handy-Stimme. */
object CloudVoice {
    val voices = listOf(
        "Aoede" to "weiblich · warm", "Kore" to "weiblich · klar", "Leda" to "weiblich · jung", "Zephyr" to "weiblich · hell",
        "Despina" to "weiblich · ruhig", "Sulafat" to "weiblich · sanft", "Puck" to "männlich · locker", "Charon" to "männlich · tief",
    )
    private fun p(c: Context) = c.getSharedPreferences("cloudvoice", 0)
    fun key(c: Context) = p(c).getString("key", "")!!.trim()
    fun setKey(c: Context, k: String) = p(c).edit().putString("key", k.trim()).apply()
    fun voice(c: Context) = p(c).getString("voice", "Aoede")!!
    fun setVoice(c: Context, v: String) = p(c).edit().putString("voice", v).apply()
    fun on(c: Context) = key(c).length > 20 && p(c).getBoolean("on", true)
    fun setOn(c: Context, v: Boolean) = p(c).edit().putBoolean("on", v).apply()
    var lastError: String? = null

    /** Einen Satz als MP3 holen (häufige Sätze werden zwischengespeichert). */
    suspend fun synth(c: Context, text: String, voice: String = voice(c)): File? = withContext(Dispatchers.IO) {
        val dir = File(c.cacheDir, "voice").apply { mkdirs() }
        val f = File(dir, "${voice}_${text.hashCode().toUInt()}.mp3")
        if (f.exists() && f.length() > 500) return@withContext f
        try {
            val con = URL("https://texttospeech.googleapis.com/v1/text:synthesize?key=" + key(c)).openConnection() as HttpURLConnection
            con.connectTimeout = 4000; con.readTimeout = 5000; con.requestMethod = "POST"; con.doOutput = true
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val body = JSONObject()
                .put("input", JSONObject().put("text", text))
                .put("voice", JSONObject().put("languageCode", "de-DE").put("name", "de-DE-Chirp3-HD-$voice"))
                .put("audioConfig", JSONObject().put("audioEncoding", "MP3"))
            con.outputStream.use { it.write(body.toString().toByteArray()) }
            if (con.responseCode != 200) {
                lastError = try { JSONObject(con.errorStream.bufferedReader().readText()).getJSONObject("error").getString("message") } catch (_: Exception) { "Fehler ${con.responseCode}" }
                return@withContext null
            }
            val audio = JSONObject(con.inputStream.bufferedReader().readText()).getString("audioContent")
            f.writeBytes(Base64.decode(audio, Base64.DEFAULT))
            // Cache klein halten
            dir.listFiles()?.sortedBy { it.lastModified() }?.dropLast(300)?.forEach { it.delete() }
            lastError = null
            f
        } catch (e: Exception) { lastError = "Kein Internet"; null }
    }

    suspend fun synthAll(c: Context, parts: List<String>, voice: String = voice(c)): List<File>? = coroutineScope {
        val files = parts.map { async { synth(c, it, voice) } }.awaitAll()
        if (files.any { it == null }) null else files.filterNotNull()
    }
}

/**
 * Spricht Ansagen: andere Musik/Videos/Podcasts halten an, Lautstärke für die Ansage auf 55 %,
 * kurze Pause zwischen den einzelnen Infos – danach alles wie vorher.
 */
object Speaker {
    const val GAP_MS = 700L
    val attrs: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var focus: AudioFocusRequest? = null
    private var savedVol = -1
    private var player: MediaPlayer? = null
    private var waiting: kotlinx.coroutines.CancellableContinuation<Unit>? = null

    /** Vorher: andere Wiedergabe pausieren, Lautstärke auf 55 %. */
    suspend fun begin(c: Context) {
        val am = c.getSystemService(AudioManager::class.java)
        val f = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).setWillPauseWhenDucked(false).build()
        focus = f
        am.requestAudioFocus(f)
        try {
            if (savedVol < 0) savedVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(max * 0.55f).coerceAtLeast(1), 0)
        } catch (_: Exception) { }
        delay(350)   // den anderen Apps einen Moment zum Anhalten geben
    }

    /** Nachher: alte Lautstärke zurück, Musik läuft weiter. */
    fun end(c: Context) {
        val am = c.getSystemService(AudioManager::class.java)
        try { if (savedVol >= 0) am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVol, 0) } catch (_: Exception) { }
        savedVol = -1
        focus?.let { am.abandonAudioFocusRequest(it) }; focus = null
    }

    /** MP3-Teile nacheinander abspielen, mit kurzer Pause dazwischen. */
    suspend fun playFiles(files: List<File>) {
        files.forEachIndexed { i, f ->
            if (Live.muted) return
            suspendCancellableCoroutine { cont ->
                waiting = cont
                val mp = MediaPlayer()
                player = mp
                try {
                    mp.setAudioAttributes(attrs)
                    mp.setDataSource(f.absolutePath)
                    mp.setOnCompletionListener { it.release(); player = null; if (cont.isActive) cont.resume(Unit) }
                    mp.setOnErrorListener { m, _, _ -> m.release(); player = null; if (cont.isActive) cont.resume(Unit); true }
                    mp.prepare(); mp.start()
                } catch (_: Exception) { try { mp.release() } catch (_: Exception) { }; player = null; if (cont.isActive) cont.resume(Unit) }
                cont.invokeOnCancellation { try { mp.release() } catch (_: Exception) { } }
            }
            if (i < files.lastIndex) delay(GAP_MS)
        }
    }

    fun stop() {
        try { player?.stop(); player?.release() } catch (_: Exception) { }; player = null
        waiting?.let { if (it.isActive) it.resume(Unit) }; waiting = null
    }
}
