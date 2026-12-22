package de.lehner.albgaenger

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Eine Nacht (Datum = Tag des Aufwachens). Minuten je Phase; ohne Phasen ist alles „asleep“. */
data class Night(
    val date: LocalDate, val start: Long, val end: Long,
    val asleep: Int, val deep: Int, val light: Int, val rem: Int, val awake: Int, val wakeups: Int, val hasStages: Boolean,
) {
    fun toJson() = JSONObject().put("d", date.toString()).put("s", start).put("e", end).put("a", asleep).put("deep", deep)
        .put("l", light).put("r", rem).put("w", awake).put("wu", wakeups).put("st", hasStages)
    companion object {
        fun fromJson(o: JSONObject) = Night(LocalDate.parse(o.getString("d")), o.getLong("s"), o.getLong("e"), o.getInt("a"), o.getInt("deep"),
            o.getInt("l"), o.getInt("r"), o.getInt("w"), o.getInt("wu"), o.optBoolean("st"))
    }
}

object Sleep {
    const val GOAL_MIN = 450   // 7:30 h
    const val GOAL_MAX = 540   // 9:00 h
    const val STREAK_POINTS = 20
    val BADGES = setOf("Ausgeschlafen", "Uhrwerk", "Tiefseetaucher", "Papa-Nacht überstanden", "Schlaf + Schritte")

    // Phasen-Arten aus Health Connect
    const val AWAKE = 1; const val SLEEPING = 2; const val OUT_OF_BED = 3; const val LIGHT = 4; const val DEEP = 5; const val REM = 6; const val AWAKE_IN_BED = 7
    fun isAwake(t: Int) = t == AWAKE || t == OUT_OF_BED || t == AWAKE_IN_BED

    private fun prefs(c: Context) = c.getSharedPreferences("sleep", 0)

    fun nights(c: Context): List<Night> = try {
        val a = JSONArray(prefs(c).getString("nights", "[]"))
        (0 until a.length()).map { Night.fromJson(a.getJSONObject(it)) }.sortedBy { it.date }
    } catch (_: Exception) { emptyList() }

    fun inGoal(n: Night) = n.asleep in GOAL_MIN..GOAL_MAX

    /** Schlafsitzungen in Nächte umrechnen (Sitzungen, die zwischen 3 und 14 Uhr enden, gehören zur Nacht davor). */
    fun build(sessions: List<Triple<Long, Long, List<Triple<Long, Long, Int>>>>): List<Night> {
        val zone = ZoneId.systemDefault()
        return sessions.filter { Instant.ofEpochMilli(it.second).atZone(zone).hour in 3..14 && it.second - it.first >= 2 * 3_600_000L }
            .groupBy { Instant.ofEpochMilli(it.second).atZone(zone).toLocalDate() }
            .map { (d, list) ->
                // Samsung schickt manchmal dieselbe Nacht doppelt (z. B. Uhr und Handy) – Überlappungen nur einmal zählen
                val stages = dedupe(list.flatMap { it.third })
                fun mins(f: (Int) -> Boolean) = (stages.filter { f(it.third) }.sumOf { it.second - it.first } / 60000).toInt()
                val total = (union(list.map { it.first to it.second }) / 60000).toInt()
                val start = list.minOf { it.first }; val end = list.maxOf { it.second }
                if (stages.isEmpty()) Night(d, start, end, total, 0, 0, 0, 0, 0, false)
                else {
                    val awake = mins(::isAwake)
                    val asleep = mins { !isAwake(it) }
                    // Aufwachen zählen: Wach-Abschnitte zwischen zwei Schlafabschnitten
                    var wu = 0; var slept = false; var inAwake = false
                    stages.forEach { s -> if (isAwake(s.third)) { if (slept && !inAwake) { inAwake = true } } else { if (inAwake) wu++; inAwake = false; slept = true } }
                    // Einschlafen = erste Schlafphase, Aufwachen = letzte Schlafphase
                    val sleepSt = stages.filter { !isAwake(it.third) }
                    Night(d, sleepSt.firstOrNull()?.first ?: start, sleepSt.lastOrNull()?.second ?: end, asleep, mins { it == DEEP }, mins { it == LIGHT || it == SLEEPING },
                        mins { it == REM }, awake, wu, true)
                }
            }.sortedBy { it.date }
    }

    /** Phasen ohne Überlappung: was schon abgedeckt ist, wird nicht nochmal gezählt. */
    fun dedupe(stages: List<Triple<Long, Long, Int>>): List<Triple<Long, Long, Int>> {
        val out = ArrayList<Triple<Long, Long, Int>>()
        var covered = Long.MIN_VALUE
        stages.sortedBy { it.first }.forEach { (a, b, t) ->
            val s = maxOf(a, covered)
            if (b > s) { out.add(Triple(s, b, t)); covered = b }
        }
        return out
    }

    /** Gesamtdauer mehrerer Zeiträume ohne doppelte Überlappung. */
    fun union(list: List<Pair<Long, Long>>): Long {
        var total = 0L; var a = -1L; var b = -1L
        list.sortedBy { it.first }.forEach { (s, e) -> if (s > b) { if (b > a) total += b - a; a = s; b = e } else b = maxOf(b, e) }
        if (b > a) total += b - a
        return total
    }

    /** Daten von Samsung (über Health Connect) holen und merken. */
    suspend fun refresh(c: Context, store: Store, days: Int = 90): Boolean {
        val now = System.currentTimeMillis()
        val s = Health(c, store).sleepSessions(now - days * 86_400_000L, now) ?: return false
        val fresh = build(s)
        val keep = if (prefs(c).getInt("v", 0) < 2) emptyList() else nights(c).filter { n -> fresh.none { it.date == n.date } }
        prefs(c).edit().putInt("v", 2).apply()
        val all = (keep + fresh).sortedBy { it.date }.takeLast(400)
        val a = JSONArray(); all.forEach { a.put(it.toJson()) }
        prefs(c).edit().putString("nights", a.toString()).apply()
        return true
    }

    /** Minuten seit 18 Uhr fürs Zubettgehen (damit 23:30 und 0:30 nah beieinander liegen). */
    fun bedMinute(n: Night): Int { val t = Instant.ofEpochMilli(n.start).atZone(ZoneId.systemDefault()); return ((t.hour + 6) % 24) * 60 + t.minute }

    /** Regelmäßigkeit: mittlere Abweichung der Zubettgehzeit vom Mittelwert (Minuten). */
    fun regularity(list: List<Night>): Int {
        if (list.size < 3) return 0
        val m = list.map { bedMinute(it) }.sorted()[list.size / 2]
        return list.map { abs(bedMinute(it) - m) }.average().toInt()
    }

    /** Eigener Schlafwert 0–100 aus Dauer, Tief/REM-Anteil, Aufwachen und Regelmäßigkeit. */
    fun score(n: Night, all: List<Night>): Int {
        val a = n.asleep
        val dur = when { a in GOAL_MIN..GOAL_MAX -> 45.0; a < GOAL_MIN -> max(0.0, 45 - (GOAL_MIN - a) / 30.0 * 8); else -> max(25.0, 45 - (a - GOAL_MAX) / 30.0 * 4) }
        val quality = if (n.hasStages && a > 0) min(25.0, (n.deep + n.rem).toDouble() / a / 0.40 * 25) else 18.0
        val wake = if (n.hasStages) max(0.0, 15.0 - max(0, n.wakeups - 1) * 3.0) else 11.0
        val prev = all.filter { it.date in n.date.minusDays(13)..n.date }
        val dev = if (prev.size >= 3) { val m = prev.map { bedMinute(it) }.sorted()[prev.size / 2]; abs(bedMinute(n) - m) } else 30
        val reg = when { dev <= 30 -> 15.0; dev >= 120 -> 0.0; else -> 15.0 * (120 - dev) / 90 }
        return (dur + quality + wake + reg).toInt().coerceIn(0, 100)
    }

    fun scoreText(s: Int) = when { s >= 85 -> "top erholt"; s >= 70 -> "gut erholt"; s >= 55 -> "geht so"; else -> "wenig Erholung" }

    /** Aktuelle Serie: Nächte am Stück im Ziel (bis heute oder gestern). */
    fun streak(list: List<Night>): Int {
        val byDate = list.associateBy { it.date }
        var d = LocalDate.now(); if (byDate[d] == null) d = d.minusDays(1)
        var n = 0
        while (byDate[d]?.let { inGoal(it) } == true) { n++; d = d.minusDays(1) }
        return n
    }

    /** Punkte: ab der 3. Nacht am Stück im Ziel je Nacht +20 (seit Spielstart). */
    fun points(c: Context, from: Long): Int {
        val fromDate = Instant.ofEpochMilli(from).atZone(ZoneId.systemDefault()).toLocalDate()
        var run = 0; var prev: LocalDate? = null; var pts = 0
        nights(c).forEach { n ->
            run = if (inGoal(n) && prev?.plusDays(1) == n.date) run + 1 else if (inGoal(n)) 1 else 0
            prev = n.date
            if (run >= 3 && !n.date.isBefore(fromDate)) pts += STREAK_POINTS
        }
        return pts
    }

    fun maxStreak(list: List<Night>): Int {
        var run = 0; var best = 0; var prev: LocalDate? = null
        list.forEach { n -> run = if (inGoal(n) && prev?.plusDays(1) == n.date) run + 1 else if (inGoal(n)) 1 else 0; prev = n.date; best = max(best, run) }
        return best
    }

    /** „Uhrwerk“: 5 Abende am Stück höchstens 30 min von der mittleren Zubettgehzeit entfernt. */
    fun clockwork(list: List<Night>): Boolean = list.windowed(5).any { w ->
        w.zipWithNext().all { (a, b) -> a.date.plusDays(1) == b.date } && w.map { bedMinute(it) }.let { m -> val mid = m.sorted()[2]; m.all { abs(it - mid) <= 30 } }
    }

    /** Wochenquest: Nächte dieser Woche mit Einschlafen vor 23 Uhr. */
    fun earlyNights(c: Context, monday: LocalDate): Int = nights(c).count { n ->
        val bed = Instant.ofEpochMilli(n.start).atZone(ZoneId.systemDefault())
        val evening = if (bed.hour < 12) bed.toLocalDate().minusDays(1) else bed.toLocalDate()
        !evening.isBefore(monday) && evening.isBefore(monday.plusDays(7)) && bed.hour in 12..22
    }
}
