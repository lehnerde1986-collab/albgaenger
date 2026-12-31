package de.lehner.albgaenger

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Stimme über ElevenLabs (Wunschstimme Laura). Klappt etwas nicht, übernimmt die Google-Stimme oder die Handy-Stimme. */
object ElevenVoice {
    data class Voice(val id: String, val name: String, val desc: String)

    private const val BASE = "https://api.elevenlabs.io"
    private const val MODEL = "eleven_multilingual_v2"
    private fun p(c: Context) = c.getSharedPreferences("elevenvoice", 0)
    fun key(c: Context) = p(c).getString("key", "")!!.trim()
    fun setKey(c: Context, k: String) = p(c).edit().putString("key", k.trim()).apply()
    fun voiceId(c: Context) = p(c).getString("voiceId", "")!!
    fun voiceName(c: Context) = p(c).getString("voiceName", "")!!
    fun setVoice(c: Context, v: Voice) = p(c).edit().putString("voiceId", v.id).putString("voiceName", v.name).apply()
    fun ready(c: Context) = key(c).length > 20 && voiceId(c).isNotEmpty()
    fun on(c: Context) = ready(c) && p(c).getBoolean("on", true)
    fun setOn(c: Context, v: Boolean) = p(c).edit().putBoolean("on", v).apply()
    @Volatile var lastError: String? = null

    // Kleine Tarife erlauben nur wenige Anfragen gleichzeitig
    private val slots = Semaphore(2)

    /** Fehlermeldungen des Dienstes in verständliches Deutsch übersetzen. */
    fun errorText(code: Int, body: String): String {
        val b = body.lowercase()
        return when {
            "paid_plan_required" in b || "library voices" in b || code == 402 -> "Für diese Stimme brauchst du bei ElevenLabs das Starter-Abo"
            "quota_exceeded" in b -> "Das Guthaben bei ElevenLabs ist aufgebraucht"
            "missing_permissions" in b -> "Dem Schlüssel fehlt ein Recht: „Text to Speech“ und „Voices“ (Lesen) einschalten"
            code == 401 -> "Der Schlüssel stimmt nicht"
            code == 429 -> "Gerade zu viele Anfragen, gleich noch mal versuchen"
            code == 404 -> "Diese Stimme gibt es in deinem Konto nicht mehr"
            else -> "Fehler $code bei ElevenLabs"
        }
    }

    /** Antwort der Stimmenliste lesen, Laura zuerst. */
    fun parseVoices(json: String): List<Voice> {
        val a = JSONObject(json).getJSONArray("voices")
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val full = o.getString("name")
            Voice(o.getString("voice_id"), full.substringBefore(" - ").trim(), full.substringAfter(" - ", "").trim())
        }.sortedBy { !it.name.startsWith("Laura", ignoreCase = true) }
    }

    private fun open(c: Context, path: String) = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
        connectTimeout = 4000; readTimeout = 9000; setRequestProperty("xi-api-key", key(c))
    }

    /** Stimmen, die in deinem Konto gespeichert sind. */
    suspend fun load(c: Context): List<Voice>? = withContext(Dispatchers.IO) {
        try {
            val con = open(c, "/v2/voices?page_size=100")
            if (con.responseCode != 200) { lastError = errorText(con.responseCode, con.errorStream?.bufferedReader()?.readText().orEmpty()); return@withContext null }
            lastError = null
            parseVoices(con.inputStream.bufferedReader().readText())
        } catch (_: java.io.IOException) { lastError = "Kein Internet"; null } catch (_: Exception) { lastError = "Antwort von ElevenLabs nicht lesbar"; null }
    }

    /** Motivation (Ausruf oder Satz ohne Zahlen) wird lebhafter gesprochen als die reinen Infos. */
    fun lively(text: String) = '!' in text || text.none { it.isDigit() }

    /** Kurze Atempausen: nach einem Satz länger, bei Komma und Gedankenstrich kürzer. Höchstens drei, sonst wird die Stimme unruhig. */
    fun withPauses(text: String): String {
        var n = 0
        return Regex("(?<=[.!?]) (?=\\S)|(?<=\\p{L}), | – ").replace(text.trim()) { m ->
            if (n++ >= 3) m.value
            else if (m.value == " ") " <break time=\"0.6s\" /> " else (if (m.value.startsWith(",")) "," else "") + " <break time=\"0.4s\" /> "
        }
    }

    private fun settings(text: String) = JSONObject().put("similarity_boost", 0.8).put("use_speaker_boost", true)
        .put("stability", if (lively(text)) 0.35 else 0.55).put("style", if (lively(text)) 0.4 else 0.0).put("speed", if (lively(text)) 0.9 else 0.95)

    /** Einen Satz als MP3 holen. Bekannte Sätze kommen aus dem Zwischenspeicher und kosten nichts. */
    private suspend fun synth(c: Context, text: String, voice: String): File? = withContext(Dispatchers.IO) {
        val dir = File(c.cacheDir, "eleven").apply { mkdirs() }
        val f = File(dir, "${voice}_${text.hashCode().toUInt()}_${text.length}_v2.mp3")
        if (f.exists() && f.length() > 500) { f.setLastModified(System.currentTimeMillis()); return@withContext f }
        slots.withPermit {
            try {
                val con = open(c, "/v1/text-to-speech/$voice?output_format=mp3_44100_128")
                con.requestMethod = "POST"; con.doOutput = true
                con.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                con.outputStream.use { it.write(JSONObject().put("text", withPauses(text)).put("model_id", MODEL).put("voice_settings", settings(text)).toString().toByteArray()) }
                if (con.responseCode != 200) { lastError = errorText(con.responseCode, con.errorStream?.bufferedReader()?.readText().orEmpty()); return@withPermit null }
                val tmp = File.createTempFile("neu", ".part", dir)
                con.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                if (tmp.length() < 500 || !tmp.renameTo(f)) { tmp.delete(); lastError = "Keine Tondaten erhalten"; return@withPermit null }
                f
            } catch (_: java.io.IOException) { lastError = "Kein Internet"; null }
        }
    }

    suspend fun synthAll(c: Context, parts: List<String>, voice: String = voiceId(c)): List<File>? = coroutineScope {
        lastError = null
        val files = parts.map { async { synth(c, it, voice) } }.awaitAll()
        withContext(Dispatchers.IO) { File(c.cacheDir, "eleven").listFiles()?.sortedBy { it.lastModified() }?.dropLast(400)?.forEach { it.delete() } }
        if (files.any { it == null }) null else files.filterNotNull()
    }
}
