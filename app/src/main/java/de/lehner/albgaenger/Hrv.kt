package de.lehner.albgaenger

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import kotlin.math.roundToInt

/** HRV pro Nacht: WHOOP/Health Connect, ergänzt um die eigenen Nachtwerte vom Band. */
object Hrv {
    var data by mutableStateOf<Map<LocalDate, Double>>(emptyMap())
    private var loadedAt = 0L

    suspend fun load(c: Context, store: Store, force: Boolean = false) {
        if (!force && System.currentTimeMillis() - loadedAt < 10 * 60_000 && data.isNotEmpty()) return
        val m = try { Health(c, store).hrvDaily(400) } catch (_: Exception) { emptyMap() }.toMutableMap()
        (0..40).forEach { i -> val d = LocalDate.now().minusDays(i.toLong()); if (d !in m) HrLog.nightHrv(c, d)?.let { m[d] = it } }
        data = m.toSortedMap(); loadedAt = System.currentTimeMillis()
    }

    /** Normalwert: Median der 30 Nächte davor (ohne die betrachtete Nacht). */
    fun baseline(before: LocalDate): Double? = data.filterKeys { it < before && it >= before.minusDays(30) }.values.sorted().let { if (it.size < 5) null else it[it.size / 2] }
    fun last(): Pair<LocalDate, Double>? = data.entries.lastOrNull()?.toPair()
    fun pct(): Int? { val (d, v) = last() ?: return null; val b = baseline(d) ?: return null; return ((v - b) / b * 100).roundToInt() }
    /** Wie viele Nächte am Stück über normal (mind. +5 %). */
    fun streakAbove(): Int {
        var n = 0
        for ((d, v) in data.entries.reversed()) { val b = baseline(d) ?: break; if (v >= b * 1.05) n++ else break }
        return n
    }

    data class Insight(val icon: String, val text: String, val value: String, val good: Boolean)

    /** Was deine HRV beeinflusst – nur aus deinen eigenen Daten, nur wenn genug Nächte da sind. */
    fun insights(c: Context, store: Store): List<Insight> {
        val out = mutableListOf<Insight>()
        if (data.size < 10) return out
        fun diff(sel: (LocalDate) -> Boolean?): Double? {
            val yes = mutableListOf<Double>(); val no = mutableListOf<Double>()
            data.forEach { (d, v) -> when (sel(d)) { true -> yes += v; false -> no += v; null -> {} } }
            return if (yes.size >= 3 && no.size >= 3) yes.average() - no.average() else null
        }
        fun fmt(x: Double) = "%+d ms".format(x.roundToInt())
        val nights = Sleep.nights(c).associateBy { it.date }
        diff { d -> nights[d]?.let { it.asleep >= 420 } }?.let { out += Insight("🌙", "Nächte über 7 h", "HRV Ø ${fmt(it)}", it >= 0) }
        diff { d -> store.stepsOn(d.minusDays(1)).let { if (it <= 0) null else it >= 12_000 } }?.let { out += Insight("🚶", "Nach Tagen mit 12.000+ Schritten", "HRV ${fmt(it)}", it >= 0) }
        val runs = store.walks().filter { it.running }.map { java.time.Instant.ofEpochMilli(it.start).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.toSet()
        diff { d -> d.minusDays(1) in runs }?.let { out += Insight("🏃", "Nach dem Joggen", "HRV ${fmt(it)}", it >= 0) }
        // Abnahme vs. HRV-Entwicklung in 30 Tagen
        val ws = store.weights
        if (ws.size >= 2) {
            val now = data.filterKeys { it >= LocalDate.now().minusDays(7) }.values.takeIf { it.isNotEmpty() }?.average()
            val then = data.filterKeys { it in LocalDate.now().minusDays(37)..LocalDate.now().minusDays(30) }.values.takeIf { it.isNotEmpty() }?.average()
            val kg = ws.last().kg - ws.first().kg
            if (now != null && then != null && kg < -1) out += Insight("⚖️", "Seit Start %.0f kg".format(java.util.Locale.GERMANY, kg), "HRV ${fmt(now - then)} in 30 Tagen", now >= then)
        }
        return out
    }
}
