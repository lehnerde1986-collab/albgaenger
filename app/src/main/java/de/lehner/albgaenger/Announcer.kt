package de.lehner.albgaenger

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Ansage nach jedem Kilometer während einer eigenen Aufnahme: Strecke, Gesamtzeit, Zeit für den letzten Kilometer,
 * Puls (nur wenn ein frischer Wert da ist) und die Schritte bis zum Tagesziel. Läuft über Kopfhörer oder Lautsprecher,
 * Musik wird währenddessen leiser.
 */
class Announcer(private val c: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var done = 0
    private var lastKmSecs = 0L
    private val am = c.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build()

    fun start() {
        done = 0; lastKmSecs = 0
        if (!Tracker.announce(c)) return
        tts = TextToSpeech(c) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale.GERMANY
                tts?.setAudioAttributes(attrs)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { am.abandonAudioFocusRequest(focus) }
                    @Deprecated("alt") override fun onError(id: String?) { am.abandonAudioFocusRequest(focus) }
                })
                ready = true
            }
        }
    }

    fun stop() { try { tts?.shutdown() } catch (_: Exception) { }; tts = null; ready = false }

    /** Bei jeder neuen Strecke aufrufen. movingSecs = Zeit ohne Pausen. */
    fun update(meters: Double, movingSecs: Long) {
        val km = (meters / 1000).toInt()
        if (km <= done || !ready) { if (km > done && !ready) done = km; return }
        done = km
        val split = movingSecs - lastKmSecs
        lastKmSecs = movingSecs
        CoroutineScope(Dispatchers.Default).launch {
            val store = Store(c)
            val hr = try { Health(c, store).latestHeartRate()?.takeIf { java.time.Duration.between(it.second, java.time.Instant.now()).seconds <= 120 }?.first } catch (_: Exception) { null }
            val today = LocalDate.now()
            val steps = store.stepsOn(today).toLong(); val goal = store.goalOn(today).toLong()
            val parts = mutableListOf(
                if (km == 1) "1 Kilometer." else "$km Kilometer.",
                "Gesamtzeit ${dur(movingSecs)}.",
                "Letzter Kilometer ${dur(split)}.",
            )
            if (hr != null) parts += "Puls $hr."
            parts += if (steps < goal) "Noch ${say(goal - steps)} Schritte bis zum Tagesziel." else "Tagesziel geschafft, ${say(steps - goal)} Schritte drüber."
            speak(parts.joinToString(" "))
        }
    }

    private fun speak(t: String) {
        am.requestAudioFocus(focus)
        tts?.speak(t, TextToSpeech.QUEUE_ADD, null, "km$done")
    }

    private fun dur(s: Long): String {
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return when {
            h > 0 -> "$h Stunde${if (h > 1) "n" else ""} $m Minuten"
            sec == 0L -> "$m Minuten"
            else -> "$m Minuten $sec"
        }
    }

    /** Schritte gerundet, damit es sich gut anhört (z. B. 3.200 statt 3.187). */
    private fun say(n: Long) = if (n >= 1000) ((n + 50) / 100 * 100).toString() else n.toString()
}
