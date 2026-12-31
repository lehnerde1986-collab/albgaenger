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
 * die Schritte bis zum Tagesziel. Läuft über Kopfhörer oder Lautsprecher,
 * Musik wird währenddessen leiser.
 */
class Announcer(private val c: Context) {
    companion object { private var current: Announcer? = null; fun hushAll() { current?.hush() } }
    private var tts: TextToSpeech? = null
    private var ready = false
    private var done = 0
    private var lastKmSecs = 0L
    private val am = c.getSystemService(AudioManager::class.java)
    private val attrs = Speaker.attrs
    private var waiting: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    fun start() {
        current = this
        done = 0; lastKmSecs = 0; prevSplit = 0; hinted.clear(); airBefore = emptyMap()
        if (!Tracker.announce(c)) return
        CoroutineScope(Dispatchers.Default).launch { record = try { Store(c).walks().maxOfOrNull { it.km } ?: 0.0 } catch (_: Exception) { 0.0 } }
        val engine = Voices.engine(c)
        val listener = TextToSpeech.OnInitListener { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale.GERMANY
                tts?.let { Voices.apply(c, it) }
                tts?.setAudioAttributes(attrs)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { if (id == "end") waiting?.complete(Unit) }
                    @Deprecated("alt") override fun onError(id: String?) { waiting?.complete(Unit) }
                })
                ready = true
            }
        }
        tts = if (engine != null) TextToSpeech(c, listener, engine) else TextToSpeech(c, listener)
    }

    private fun online(): Boolean = try {
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    } catch (_: Exception) { true }
    private val stampsSaid = HashSet<String>()
    fun saidStamp(n: String) = n in stampsSaid

    /** Ausflugsziel erreicht: Stempel feiern, Strecke bis hierher nennen, loben. */
    fun stamp(poi: Poi, meters: Double, movingSecs: Long, before: Int) {
        if (!stampsSaid.add(poi.name)) return
        CoroutineScope(Dispatchers.Default).launch {
            val km = meters / 1000
            val parts = mutableListOf(
                if (before == 0) "Glückwunsch! Du hast ${poi.name} erreicht." else "${poi.name} erreicht!",
                if (before == 0) "Neuer Stempel für dein Gipfelbuch – die Münze gehört dir!" else "Schon zum ${before + 1}. Mal hier – dafür gibt's einen Stern mehr auf deinem Stempel.",
                "Bis hierher ${dist(km)} in ${dur(movingSecs)}.",
            )
            HrSensor.live()?.let { parts += "Puls $it." }
            parts += Phrases.pick(c, "stampPraise", Phrases.stampPraise)
            speak(parts)
        }
    }

    /** Nach der Tour: kurze Zusammenfassung (Strecke, Zeit, Stempel, Punkte, Level), danach Stimme freigeben. */
    fun summaryThenStop(meters: Double, movingSecs: Long, running: Boolean, start: Long = System.currentTimeMillis() - movingSecs * 1000) {
        val stamps = stampsSaid.toList()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (meters >= 300) {
                    val km = meters / 1000
                    val pts = Points.forWalk(Walk("x", 0, 0, running, meters, 0, 0, 0, false, false)) + stamps.size * Places.STAMP_POINTS
                    val before = try { Progress(Store(c), Store(c).walks(), withPoints = true).points } catch (_: Exception) { -1 }
                    val parts = mutableListOf("Tour beendet. Stark gemacht!", "${dist(km)} in ${dur(movingSecs)}.")
                    if (km > 0.3) { val p = movingSecs / km; parts += "Im Schnitt ${(p / 60).toInt()} Minuten ${(p % 60).toInt()} pro Kilometer." }
                    if (stamps.isNotEmpty()) parts += if (stamps.size == 1) "Neuer Stempel: ${stamps[0]}." else "${stamps.size} Stempel geholt: ${stamps.joinToString(" und ")}."
                    parts += "Das bringt dir rund $pts Punkte."
                    if (before >= 0) {
                        val after = before + pts
                        parts += if (Points.level(after) > Points.level(before)) "Und das heißt: Level ${Points.level(after)}! Glückwunsch!"
                            else "Noch ${500 - after % 500} Punkte bis Level ${Points.level(after) + 1}."
                    }
                    // Wasserverlust schätzen und Nachtrinken empfehlen
                    try {
                        val store = Store(c)
                        val sw = Energy.sweat(c, store, start, System.currentTimeMillis(), meters, running, Energy.tempNow(store))
                        Energy.saveTour(c, start, sw)
                        if (sw.lost >= 0.1) parts += "Du hast etwa ${Energy.litersSpoken(Math.round(sw.lost * 10) / 10.0)} Flüssigkeit verloren. Trink rund ${Energy.litersSpoken(sw.drink)} nach."
                    } catch (_: Exception) { }
                    speak(parts)
                }
            } finally { stop() }
        }
    }

    /** Nach einem Neustart der Aufzeichnung (z. B. Update): bisherige Kilometer nicht nochmal ansagen. */
    fun resumeAt(meters: Double, movingSecs: Long) { done = (meters / 1000).toInt(); lastKmSecs = movingSecs }

    fun hush() { try { tts?.stop() } catch (_: Exception) { }; Speaker.stop(); waiting?.complete(Unit) }
    fun stop() { try { tts?.shutdown() } catch (_: Exception) { }; tts = null; ready = false }

    /** Bei jeder neuen Strecke aufrufen. movingSecs = Zeit ohne Pausen. */
    fun update(meters: Double, movingSecs: Long, pos: Pair<Double, Double>? = null) {
        val km = (meters / 1000).toInt()
        if (km <= done || !ready) { if (km > done && !ready) done = km; return }
        done = km
        val split = movingSecs - lastKmSecs
        lastKmSecs = movingSecs
        CoroutineScope(Dispatchers.Default).launch {
            val store = Store(c)
            val today = LocalDate.now()
            val steps = store.stepsOn(today).toLong(); val goal = store.goalOn(today).toLong()
            val parts = mutableListOf(
                if (km == 1) "1 Kilometer." else "$km Kilometer.",
                "Gesamtzeit ${dur(movingSecs)}.",
                "Letzter Kilometer ${dur(split)}.",
            )
            HrSensor.live()?.let { parts += "Puls $it." } // nur echter Live-Puls vom Bluetooth-Sensor
            parts += if (steps < goal) "Noch ${say(goal - steps)} Schritte bis zum Tagesziel." else "Tagesziel geschafft, ${say(steps - goal)} Schritte drüber."
            motivation(km, split, steps, goal)?.let { parts += it }
            pos?.let { p -> try { stampHint(p) } catch (_: Exception) { null }?.let { parts += it } }
            prevSplit = split
            speak(parts)
        }
    }

    private var prevSplit = 0L
    private var record = 0.0
    private var stepsAtStart = 0L
    private val hinted = HashMap<String, Boolean>()
    private var airBefore: Map<String, Double> = emptyMap()

    /** Stempelziel in der Nähe? Tagsüber und nur, wenn der Körper heute mitmacht. Pro Ziel höchstens zweimal je Tour. */
    private fun stampHint(pos: Pair<Double, Double>): String? {
        val before = airBefore
        airBefore = Places.pois.associate { it.name to haversine(it.lat to it.lon, pos) }
        if (java.time.LocalTime.now().hour !in 7..19) return null
        Form.today(c)?.let { if (it.ill || it.score < 45) return null }
        val store = Store(c)
        val visits = Progress(store, store.walks(), withPoints = false).visits
        val h = StampHint.find(pos, Places.pois, visits, stampsSaid.toSet(), hinted, before) ?: return null
        hinted[h.poi.name] = h.close
        val (key, list) = if (h.again) "stampAgain" to Phrases.stampAgain else if (h.close) "stampClose" to Phrases.stampClose else "stampNear" to Phrases.stampNear
        return Phrases.pick(c, key, list, "p" to h.poi.name, "d" to dist(h.walkKm.coerceAtLeast(0.1)), "s" to h.steps.coerceAtLeast(100).toString())
    }

    /** Motivation passend zur Lage: dezent, wenn alles läuft – lauter, wenn ein Meilenstein nah ist. */
    private fun motivation(km: Int, split: Long, steps: Long, goal: Long): String? {
        val m = mutableListOf<String>()
        fun say(group: String, list: List<String>, vararg v: Pair<String, String>) { m += Phrases.pick(c, group, list, *v) }
        // Rekord-Strecke
        if (record > 0 && km.toDouble() > record && km - 1 <= record) say("record", Phrases.record)
        else if (record > 0 && record - km in 0.0..1.0 && record >= 3) say("recordNear", Phrases.recordNear, "d" to dist((record - km).coerceAtLeast(0.1)))
        // Strecken-Abzeichen: ein neues Abzeichen nur versprechen, wenn diese Tour wirklich die nächste Stufe bringt
        fun newBadge(k: Int) = try { Distances.state(Store(c).walks(), k).let { it.count + 1 >= it.need } } catch (_: Exception) { false }
        val next = Distances.kms.firstOrNull { it > km }
        if (km in Distances.kms) { if (newBadge(km)) say("badgeDone", Phrases.badgeDone, "n" to "$km") else say("markDone", Phrases.markDone, "n" to "$km") }
        else if (next != null && next - km == 1 && km >= 3) { if (newBadge(next)) say("badgeNear", Phrases.badgeNear, "n" to "$next") else say("markNear", Phrases.markNear, "n" to "$next") }
        // Tagesziel
        val stepsBefore = steps - 1300
        if (steps >= goal && stepsBefore < goal) say("goalDone", Phrases.goalDone)
        else if (steps < goal && goal - steps <= 1500) say("goalNear", Phrases.goalNear, "s" to say(goal - steps))
        if (m.isNotEmpty()) return m.take(2).joinToString(" ")
        val form = Form.today(c)
        val tired = form != null && (form.ill || form.score < 45)
        // Tempo
        if (!tired && prevSplit > 0 && split < prevSplit - 10) return Phrases.pick(c, "faster", Phrases.faster, "t" to "${prevSplit - split}")
        // Müder Tag: kein Tempo-Druck, nur ruhige Bestärkung
        if (tired) return if (km % 2 == 0) Phrases.pick(c, "tired", Phrases.tired) else null
        if (prevSplit > 0 && split > prevSplit + 60) return Phrases.pick(c, "slower", Phrases.slower)
        if (km % 2 != 0) return null
        return if (form != null && form.score >= 75 && km % 4 == 0) Phrases.pick(c, "topForm", Phrases.topForm) else Phrases.pick(c, "calm", Phrases.calm)
    }

    private fun dist(k: Double): String = if (k < 1) "${((k * 1000) / 50).toInt() * 50} Meter" else "%.1f Kilometer".format(Locale.GERMANY, k).replace(",0 ", " ")

    private val lock = kotlinx.coroutines.sync.Mutex()

    /** Infos einzeln mit kurzer Pause; natürliche Stimme wenn möglich, sonst Handy-Stimme. */
    private suspend fun speak(parts: List<String>) = lock.withLockSafe {
        if (Live.muted) return@withLockSafe
        // Natürliche Stimme vorab holen, damit es dann flüssig läuft
        val net = online()
        val files = (if (ElevenVoice.on(c) && net) kotlinx.coroutines.withTimeoutOrNull(12_000) { ElevenVoice.synthAll(c, parts) } else null)
            ?: if (CloudVoice.on(c) && net) CloudVoice.synthAll(c, parts) else null
        if (Live.muted) return@withLockSafe
        Speaker.begin(c)
        try {
            if (files != null) Speaker.playFiles(files)
            else {
                val t = tts ?: return@withLockSafe
                val d = kotlinx.coroutines.CompletableDeferred<Unit>(); waiting = d
                parts.forEachIndexed { i, p ->
                    t.speak(p, TextToSpeech.QUEUE_ADD, null, if (i == parts.lastIndex) "end" else "p$i")
                    if (i < parts.lastIndex) t.playSilentUtterance(Speaker.GAP_MS, TextToSpeech.QUEUE_ADD, "s$i")
                }
                kotlinx.coroutines.withTimeoutOrNull(60_000) { d.await() }
            }
        } finally { Speaker.end(c) }
    }

    private suspend inline fun kotlinx.coroutines.sync.Mutex.withLockSafe(crossinline block: suspend () -> Unit) { lock(); try { block() } finally { unlock() } }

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

/** Auswahl der Stimme: gespeicherte Stimme, sonst möglichst eine weibliche deutsche Stimme, die ohne Internet geht. */
object Voices {
    private fun prefs(c: Context) = c.getSharedPreferences("voice", 0)
    fun engine(c: Context): String? = prefs(c).getString("engine", null)
    fun name(c: Context): String? = prefs(c).getString("name", null)
    fun set(c: Context, engine: String?, name: String) = prefs(c).edit().putString("engine", engine).putString("name", name).apply()

    private val femaleGoogle = listOf("x-deb", "x-dea", "x-nfh", "x-dee")
    private val maleGoogle = listOf("x-deg", "x-def", "x-deh")
    /** Grobe Schätzung am Namen: true = weiblich, false = männlich, null = unbekannt. */
    fun female(v: android.speech.tts.Voice): Boolean? {
        val n = v.name.lowercase()
        return when {
            "female" in n || femaleGoogle.any { it in n } || Regex("smtf\\d").containsMatchIn(n) -> true
            "male" in n || maleGoogle.any { it in n } || Regex("smtm\\d").containsMatchIn(n) -> false
            else -> null
        }
    }

    fun german(t: TextToSpeech): List<android.speech.tts.Voice> = try {
        t.voices.orEmpty().filter { it.locale.language == "de" && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { female(it) != true }, { it.name }))
    } catch (_: Exception) { emptyList() }

    fun apply(c: Context, t: TextToSpeech) {
        val all = german(t)
        val chosen = name(c)?.let { n -> all.firstOrNull { it.name == n } }
            ?: all.firstOrNull { female(it) == true && !it.isNetworkConnectionRequired }
            ?: all.firstOrNull { !it.isNetworkConnectionRequired }
        if (chosen != null) t.voice = chosen
    }
}
