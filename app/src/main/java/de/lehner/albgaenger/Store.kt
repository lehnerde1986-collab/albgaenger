package de.lehner.albgaenger

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Ein Spaziergang oder Lauf, so wie er aus Health Connect kommt. */
data class Walk(
    val id: String,
    val start: Long,
    val end: Long,
    val running: Boolean,
    val distanceM: Double,
    val watchSteps: Long,
    val phoneSteps: Long,
    /** 0 = noch nicht gefragt, 1 = mit Kinderwagen, 2 = ohne */
    val stroller: Int,
    val hasRoute: Boolean,
    val routeNeedsConsent: Boolean,
    /** Minute für Minute abgeglichen: pro Minute das Gerät mit mehr Schritten. */
    val mergedSteps: Long = 0,
    val avgHr: Long = 0,
) {
    val km get() = distanceM / 1000.0
    /** Tempo in Minuten pro km */
    val pace: Double get() = if (km > 0.1) (end - start) / 60000.0 / km else 0.0
    val strollerSuspected get() = watchSteps > 0 && phoneSteps > watchSteps * 1.3
    /** Die Schritte, die zählen. Wurde zu wenig gezählt (Handy im Kinderwagen, Uhr am Schieber),
     *  kommt ein Schätzwert aus der GPS-Strecke. */
    val steps: Long get() = if (stepsEstimated) estimatedSteps else countedSteps
    /** Schritte aus der Strecke: Gehen mit deinen Schritten pro km, Joggen mit längeren Schritten. */
    val estimatedSteps: Long get() = (km * if (running) maxOf(850.0, perKm * 0.75) else perKm.toDouble()).toLong()
    val stepsEstimated: Boolean get() = hasRoute && km >= 0.5 && countedSteps < estimatedSteps * 0.6
    private val countedSteps: Long
        get() = when {
            stroller == 2 && watchSteps > 0 -> watchSteps
            stroller == 1 -> maxOf(phoneSteps, mergedSteps)
            mergedSteps > 0 -> mergedSteps
            else -> maxOf(phoneSteps, watchSteps)
        }

    fun toJson() = JSONObject().apply {
        put("id", id); put("start", start); put("end", end); put("running", running)
        put("distanceM", distanceM); put("watchSteps", watchSteps); put("phoneSteps", phoneSteps)
        put("stroller", stroller); put("hasRoute", hasRoute); put("routeNeedsConsent", routeNeedsConsent); put("mergedSteps", mergedSteps); put("avgHr", avgHr)
    }

    companion object {
        /** Schritte pro km aus den Einstellungen (wird beim Öffnen des Speichers gesetzt). */
        @Volatile var perKm: Int = 1275
        fun fromJson(o: JSONObject) = Walk(
            o.getString("id"), o.getLong("start"), o.getLong("end"), o.optBoolean("running"),
            o.optDouble("distanceM", 0.0), o.optLong("watchSteps"), o.optLong("phoneSteps"),
            o.optInt("stroller"), o.optBoolean("hasRoute"), o.optBoolean("routeNeedsConsent"), o.optLong("mergedSteps"), o.optLong("avgHr"),
        )
    }
}

object Points {
    /** 10 Punkte pro km gehen, 15 pro km joggen, ab dem 7. km +5 pro km extra. */
    fun forWalk(w: Walk): Int {
        val perKm = if (w.running) 15.0 else 10.0
        val bonus = max(0.0, w.km - 7.0) * 5.0
        return (w.km * perKm + bonus).roundToInt()
    }

    private val names = listOf(
        "Spaziergänger", "Entdecker", "Wegkenner", "Feldwegprofi",
        "Nebelbrecher", "Albkenner", "Albgänger", "Alblegende",
    )

    fun level(points: Int) = 1 + points / 500
    fun levelName(level: Int) = names[(level - 1).coerceIn(0, names.size - 1)]
    fun levelProgress(points: Int) = (points % 500) / 500f
    /** Wie viele km bis zum nächsten Level (ohne Langstrecken-Bonus gerechnet) */
    fun kmToNext(points: Int, running: Boolean = false): Int {
        val need = 500 - points % 500
        return kotlin.math.ceil(need / if (running) 15.0 else 10.0).toInt()
    }
}

class Store(val context: Context) {
    companion object {
        /** Gelesene Listen nur neu einlesen, wenn sich der gespeicherte Text geändert hat (spart viel Rechenzeit). */
        private val cache = HashMap<String, Pair<String, Any>>()
        @Suppress("UNCHECKED_CAST")
        private fun <T : Any> parsed(key: String, raw: String, parse: (String) -> T): T = synchronized(cache) {
            cache[key]?.takeIf { it.first == raw }?.second as T? ?: parse(raw).also { cache[key] = raw to it }
        }
    }
    private val prefs = context.getSharedPreferences("albgaenger", Context.MODE_PRIVATE)
    private val routeDir = File(context.filesDir, "routes").apply { mkdirs() }

    /** Ab hier zählt das Spiel. Alles davor ist nur Statistik. */
    val gameStart: Long
        get() {
            val v = prefs.getLong("gameStart", 0L)
            if (v != 0L) return v
            val now = System.currentTimeMillis()
            prefs.edit().putLong("gameStart", now).apply()
            return now
        }

    var dataVersion: Int
        get() = prefs.getInt("dataVersion", 1)
        set(v) = prefs.edit().putInt("dataVersion", v).apply()

    var oldestSeen: Long
        get() = prefs.getLong("oldestSeen", 0L)
        set(v) = prefs.edit().putLong("oldestSeen", v).apply()

    var historyGranted: Boolean
        get() = prefs.getBoolean("historyGranted", false)
        set(v) = prefs.edit().putBoolean("historyGranted", v).apply()

    var monthlySteps: Map<String, Long>
        get() {
            val o = JSONObject(prefs.getString("monthlySteps", "{}") ?: "{}")
            return o.keys().asSequence().associateWith { o.getLong(it) }
        }
        set(v) {
            val o = JSONObject()
            v.forEach { (k, n) -> o.put(k, n) }
            prefs.edit().putString("monthlySteps", o.toString()).apply()
        }

    /** Schritte pro Tag (JJJJ-MM-TT), Uhr und Handy minutengenau abgeglichen. */
    var dailySteps: Map<String, Long>
        get() = parsed("dailySteps", prefs.getString("dailySteps", "{}") ?: "{}") { raw ->
            val o = JSONObject(raw); o.keys().asSequence().associateWith { o.getLong(it) }
        }
        set(v) {
            val o = JSONObject()
            v.forEach { (k, n) -> o.put(k, n) }
            prefs.edit().putString("dailySteps", o.toString()).apply()
        }

    /** Schritte an einem Tag: heute live, sonst aus der Tagesliste. */
    fun stepsOn(day: LocalDate): Long =
        if (day == LocalDate.now()) maxOf(todaySteps + liveExtra, dailySteps[day.toString()] ?: 0L) else dailySteps[day.toString()] ?: 0L

    val home: Pair<Double, Double>?
        get() = if (prefs.contains("homeLat")) prefs.getString("homeLat", "0")!!.toDouble() to prefs.getString("homeLon", "0")!!.toDouble() else null
    val homeSet get() = prefs.contains("homeLat")
    fun setHome(lat: Double, lon: Double) = prefs.edit().putString("homeLat", lat.toString()).putString("homeLon", lon.toString()).apply()

    val openedChests: Set<String>
        get() = prefs.getStringSet("chests", emptySet()) ?: emptySet()
    fun openChest(key: String) = prefs.edit().putStringSet("chests", openedChests + key).apply()

    // ---------- Profil & Gewicht ----------
    data class Weight(val time: Long, val kg: Double)

    var profileName: String
        get() = prefs.getString("pName", "") ?: ""
        set(v) = prefs.edit().putString("pName", v).apply()
    /** Geburtsdatum als yyyy-MM-dd, das Alter rechnet sich daraus jeden Tag neu. */
    var profileBirth: String
        get() = prefs.getString("pBirth", "") ?: ""
        set(v) = prefs.edit().putString("pBirth", v).apply()
    val profileAge: Int
        get() = try {
            java.time.Period.between(LocalDate.parse(profileBirth), LocalDate.now()).years
        } catch (_: Exception) { 0 }
    var profileHeight: Int
        get() = prefs.getInt("pHeight", 0)
        set(v) = prefs.edit().putInt("pHeight", v).apply()
    val hasProfile get() = profileName.isNotBlank()
    val photoFile = File(context.filesDir, "profil.jpg")

    var weights: List<Weight>
        get() = parsed("weights", prefs.getString("weights", "[]") ?: "[]") { raw ->
            val a = JSONArray(raw)
            (0 until a.length()).map { val o = a.getJSONObject(it); Weight(o.getLong("t"), o.getDouble("kg")) }.sortedBy { it.time }
        }
        set(v) {
            val a = JSONArray()
            v.sortedBy { it.time }.forEach { a.put(JSONObject().put("t", it.time).put("kg", it.kg)) }
            prefs.edit().putString("weights", a.toString()).apply()
        }
    fun addWeight(kg: Double, time: Long = System.currentTimeMillis()) { weights = weights + Weight(time, kg) }
    /** Ersetzt alle Wiegungen eines Tages durch einen korrigierten Wert. */
    fun replaceWeight(old: Weight, kg: Double) {
        val d = WeighCoach.day(old.time)
        weights = weights.filter { WeighCoach.day(it.time) != d } + Weight(old.time, kg)
    }

    /** Gewicht zu einem Zeitpunkt: letzter Eintrag davor, sonst der erste. */
    fun weightAt(time: Long): Double? {
        val w = weights
        if (w.isEmpty()) return null
        return (w.lastOrNull { it.time <= time } ?: w.first()).kg
    }
    /** Wiegen fällig, wenn der Coach heute als guten Wiegetag sieht. */
    val weighInDue: Boolean
        get() {
            if (!hasProfile || weights.isEmpty()) return false
            val p = WeighCoach.plan(context, this, walks())
            return !p.weighedToday && !p.bestDay.isAfter(LocalDate.now())
        }
    var reminderHour: Int
        get() = prefs.getInt("reminderHour", 9)
        set(v) = prefs.edit().putInt("reminderHour", v).apply()
    var reminderMinute: Int
        get() = prefs.getInt("reminderMinute", 0)
        set(v) = prefs.edit().putInt("reminderMinute", v).apply()
    var lastReminderDay: String
        get() = prefs.getString("lastReminderDay", "") ?: ""
        set(v) = prefs.edit().putString("lastReminderDay", v).apply()

    var dailyGoal: Int
        get() = prefs.getInt("dailyGoal", 12000)
        set(v) { prefs.edit().putInt("dailyGoal", v).apply(); goalHistory = goalHistory + (LocalDate.now().toString() to v) }
    /** Tagesziel-Verlauf (ab Datum -> Ziel), damit alte Tage mit dem damaligen Ziel bewertet werden. */
    private var goalHistory: Map<String, Int>
        get() {
            val o = JSONObject(prefs.getString("goalHistory", "{}") ?: "{}")
            return o.keys().asSequence().associateWith { o.getInt(it) }
        }
        set(v) { val o = JSONObject(); v.forEach { (k, n) -> o.put(k, n) }; prefs.edit().putString("goalHistory", o.toString()).apply() }

    /** Das Tagesziel, das an diesem Tag galt (vor dem ersten Eintrag: 10.500). */
    /** Freiwillig kleineres Ziel für einen einzelnen Tag (z. B. bei Erkältung). */
    fun setDayGoal(day: LocalDate, v: Int?) = prefs.edit().apply { if (v == null) remove("goalDay_$day") else putInt("goalDay_$day", v) }.apply()
    fun dayGoal(day: LocalDate): Int? = prefs.getInt("goalDay_$day", 0).takeIf { it > 0 }
    fun goalOn(day: LocalDate): Int {
        dayGoal(day)?.let { return it }
        val d = day.toString()
        return goalHistory.filterKeys { it <= d }.maxByOrNull { it.key }?.value ?: 10500
    }

    /** Einmalig: Ziel fest auf 12.000 ab heute, alte Tage bleiben bei 10.500. */
    fun migrateGoal() {
        if (prefs.getBoolean("goalFix12", false)) return
        goalHistory = mapOf(LocalDate.now().toString() to 12000)
        prefs.edit().putInt("dailyGoal", 12000).putBoolean("goalFix12", true).apply()
    }

    var stepsPerKm: Int
        get() = prefs.getInt("stepsPerKm", 1275).also { Walk.perKm = it }
        set(v) { prefs.edit().putInt("stepsPerKm", v).apply(); Walk.perKm = v }
    /** Schritte heute (Uhr und Handy minutengenau abgeglichen) */
    var todaySteps: Long
        get() = if (prefs.getString("todayDate", "") == LocalDate.now().toString()) prefs.getLong("todaySteps", 0) else 0
        set(v) {
            val e = prefs.edit()
            // Neue Samsung-Zahl: ab hier zählt der Handy-Schrittzähler wieder von vorn dazu
            if (v != todaySteps || prefs.getString("todayDate", "") != LocalDate.now().toString()) e.putFloat("sensorAt", prefs.getFloat("sensorNow", -1f))
            e.putLong("todaySteps", v).putString("todayDate", LocalDate.now().toString()).apply()
        }

    /** Schritte seit der letzten Samsung-Zahl, gezählt vom Schrittzähler im Handy (überbrückt die Verzögerung). */
    val liveExtra: Long
        get() {
            if (prefs.getString("todayDate", "") != LocalDate.now().toString()) return 0
            val now = prefs.getFloat("sensorNow", -1f); val at = prefs.getFloat("sensorAt", -1f)
            return if (now >= 0 && at >= 0 && now >= at) (now - at).toLong().coerceAtMost(30000) else 0
        }

    fun sensorReading(v: Float) {
        val e = prefs.edit().putFloat("sensorNow", v)
        val at = prefs.getFloat("sensorAt", -1f)
        if (at < 0 || v < at) e.putFloat("sensorAt", v)   // erster Wert oder Handy neu gestartet
        e.apply()
    }

    var iconVariant: Int
        get() = prefs.getInt("icon", 0)
        set(v) = prefs.edit().putInt("icon", v).apply()

    /** Quellen-Apps, die schon einmal Schritte geliefert haben. */
    var stepSources: Set<String>
        get() = prefs.getStringSet("stepSources", emptySet()) ?: emptySet()
        set(v) = prefs.edit().putStringSet("stepSources", v).apply()

    /** Touren, die als doppelt (zweite Uhr) aussortiert wurden. */
    fun skip(id: String) = prefs.edit().putStringSet("skipped", (prefs.getStringSet("skipped", emptySet()) ?: emptySet()) + id).apply()
    fun isSkipped(id: String) = prefs.getStringSet("skipped", emptySet())?.contains(id) == true

    fun walks(): List<Walk> = parsed("walks", (prefs.getString("walks", "[]") ?: "[]") + "|" + (prefs.getString("strollerRanges", "") ?: "")) { walksParse() }
    private fun walksParse(): List<Walk> {
        Walk.perKm = prefs.getInt("stepsPerKm", 1275)
        val arr = JSONArray(prefs.getString("walks", "[]"))
        val ranges = strollerRanges()
        return (0 until arr.length()).map { Walk.fromJson(arr.getJSONObject(it)) }.map { w ->
            // Antwort „Kinderwagen ja/nein“ direkt nach der Aufnahme gilt auch für die Samsung-Tour zur selben Zeit
            if (w.stroller != 0) w else ranges.firstOrNull { (a, b, _) -> overlap(w.start, w.end, a, b) }?.let { w.copy(stroller = it.third) } ?: w
        }.sortedByDescending { it.start }
    }

    private fun overlap(a1: Long, b1: Long, a2: Long, b2: Long): Boolean {
        val o = minOf(b1, b2) - maxOf(a1, a2)
        return o > 0 && o >= 0.5 * minOf(b1 - a1, b2 - a2)
    }

    /** Gespeicherte Antworten zum Kinderwagen: (von, bis, 1 = mit / 2 = ohne). */
    fun strollerRanges(): List<Triple<Long, Long, Int>> = (prefs.getString("strollerRanges", "") ?: "").split(";").mapNotNull {
        val p = it.split(","); if (p.size < 3) null else Triple(p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toLongOrNull() ?: return@mapNotNull null, p[2].toIntOrNull() ?: 0)
    }

    fun answerStroller(start: Long, end: Long, value: Int) {
        val list = strollerRanges().filter { !overlap(it.first, it.second, start, end) } + Triple(start, end, value)
        prefs.edit().putString("strollerRanges", list.takeLast(200).joinToString(";") { "${it.first},${it.second},${it.third}" }).apply()
        saveWalksRaw(walksRaw().map { if (overlap(it.start, it.end, start, end)) it.copy(stroller = value) else it })
    }

    private fun walksRaw(): List<Walk> {
        val arr = JSONArray(prefs.getString("walks", "[]"))
        return (0 until arr.length()).map { Walk.fromJson(arr.getJSONObject(it)) }
    }
    private fun saveWalksRaw(list: List<Walk>) = saveWalks(list)

    /** Touren der letzten Tage, bei denen noch keiner gesagt hat, ob der Kinderwagen dabei war (nur Spaziergänge). */
    fun strollerOpen(): List<Walk> {
        val since = System.currentTimeMillis() - 4 * 86_400_000L
        val ranges = strollerRanges()
        return walks().filter { w ->
            w.start >= since && w.stroller == 0 && !w.running && w.km >= 1.0 &&
                w.km / ((w.end - w.start) / 3_600_000.0).coerceAtLeast(0.01) < 7.5 &&
                ranges.none { overlap(w.start, w.end, it.first, it.second) }
        }.sortedBy { it.start }
    }

    fun saveWalks(list: List<Walk>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("walks", arr.toString()).apply()
    }

    fun upsert(w: Walk) {
        val list = walks().filter { it.id != w.id } + w
        saveWalks(list)
    }

    fun remove(id: String) { saveWalks(walks().filter { it.id != id }) }

    fun setStroller(id: String, value: Int) {
        val w = walksRaw().firstOrNull { it.id == id } ?: return
        answerStroller(w.start, w.end, value)
    }

    /** Seit Dez. 2026 zählen alle Touren (auch die von vor dem Spielstart) für Statistik und Abzeichen. */
    fun counts(w: Walk) = true

    /** Einmal nach dem großen Datenimport (alle alten Touren) gesetzt. */
    var importDone: Boolean
        get() = prefs.getBoolean("importDone", false)
        set(v) { prefs.edit().putBoolean("importDone", v).apply() }

    // ---------------------------------------------------------------- Runden (Normal, Bronze, Silber …)
    /** Startzeitpunkte der Runden ab Runde 2 (Runde 1 beginnt mit dem Spielstart). */
    var roundStarts: List<Long>
        get() = (prefs.getString("roundStarts", "") ?: "").split(",").mapNotNull { it.toLongOrNull() }
        set(v) = prefs.edit().putString("roundStarts", v.joinToString(",")).apply()
    val round: Int get() = roundStarts.size
    val roundStart: Long get() = roundStarts.lastOrNull() ?: gameStart
    var roundUpPending: Boolean
        get() = prefs.getBoolean("roundUpPending", false)
        set(v) = prefs.edit().putBoolean("roundUpPending", v).apply()

    /** Neue Runde: Nebel und Stempel fangen neu an, Punkte gibt es mehr. */
    fun startNextRound() {
        if (round >= Tiers.all.size - 1) return
        roundStarts = roundStarts + System.currentTimeMillis()
        roundUpPending = true
    }

    /** Zeitabschnitte aller Runden mit ihrem Punkte-Faktor. */
    fun roundBounds(): List<Triple<Long, Long, Double>> {
        val starts = listOf(gameStart) + roundStarts
        return starts.mapIndexed { i, a -> Triple(a, starts.getOrNull(i + 1) ?: Long.MAX_VALUE, 1.0 + Tiers.all[i.coerceAtMost(Tiers.all.size - 1)].bonus) }
    }

    fun saveRoute(id: String, pts: List<Pair<Double, Double>>) {
        val text = pts.joinToString(";") { "%.6f,%.6f".format(java.util.Locale.US, it.first, it.second) }
        File(routeDir, safe(id) + ".txt").writeText(text)
    }

    fun route(id: String): List<Pair<Double, Double>> {
        val f = File(routeDir, safe(id) + ".txt")
        if (!f.exists()) return emptyList()
        val t = f.readText()
        if (t.isBlank()) return emptyList()
        return t.split(";").mapNotNull {
            val p = it.split(",")
            if (p.size == 2) p[0].toDoubleOrNull()?.let { a -> p[1].toDoubleOrNull()?.let { b -> a to b } } else null
        }
    }

    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    // ---------- Auswertungen ----------

    fun totalPoints(list: List<Walk>) = list.filter { counts(it) }.sumOf { Points.forWalk(it) }

    fun strollerKm(list: List<Walk>) = list.filter { counts(it) && it.stroller == 1 }.sumOf { it.km }

    /** Tage am Stück mit mindestens einem Spaziergang (heute oder gestern beginnend). */
    /** Tage, die für die Serie zählen: Tagesziel an Schritten erreicht (wie bei Samsung Health). */
    fun activeDays(list: List<Walk>): Set<LocalDate> {
        val zone = ZoneId.systemDefault()
        val days = mutableSetOf<LocalDate>()
        dailySteps.forEach { (d, n) -> try { val day = LocalDate.parse(d); if (n >= goalOn(day)) days += day } catch (_: Exception) { } }
        if (todaySteps >= goalOn(LocalDate.now(zone))) days += LocalDate.now(zone)
        return days
    }

    fun streak(list: List<Walk>): Int {
        val zone = ZoneId.systemDefault()
        val days = activeDays(list)
        var d = LocalDate.now(zone)
        if (d !in days) d = d.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }

    /** Aufgedeckte Fläche: Kacheln von etwa 100 x 100 m, durch die eine gezählte Route läuft. */
    fun discoveredCells(list: List<Walk>): Int {
        val cells = HashSet<Long>()
        list.filter { counts(it) && it.hasRoute }.forEach { w ->
            route(w.id).forEach { (lat, lon) ->
                val y = floor(lat / 0.0009).toLong()
                val x = floor(lon / 0.00135).toLong()
                cells.add(y * 1_000_000L + x)
            }
        }
        return cells.size
    }
}
