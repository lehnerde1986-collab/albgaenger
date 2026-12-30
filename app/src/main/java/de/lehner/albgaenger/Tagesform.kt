package de.lehner.albgaenger

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Tagesform 0–100 aus Ruhepuls, HRV, Hauttemperatur und Schlaf – jeweils verglichen mit deinem eigenen Normalwert.
 * Steuert Tipps, Training, Wiege-Tag und wie die Ansagen motivieren.
 */
object Form {
    data class Part(val icon: String, val name: String, val text: String, val bad: Boolean)
    data class Day(val date: String, val score: Int, val parts: List<Part>, val reason: String = "", val ill: Boolean = false, val load: Int = 0) {
        val label get() = if (ill) "Achtung, Infekt möglich" else when { score >= 75 -> "Topform heute"; score >= 55 -> "Gut drauf"; score >= 35 -> "Eher müde heute"; else -> "Erholung nötig" }
        val sub get() = when { score >= 75 -> "Heute ist dein Tag"; score >= 55 -> "Alles im grünen Bereich"; score >= 35 -> "Körper braucht Erholung"; else -> "Heute ganz ruhig angehen" }
        val tips get() = if (ill) listOf("🤧 <b>Tipp:</b> Ruhig machen, viel trinken, früh schlafen – höchstens ein kurzer Spaziergang.", "⚖️ <b>Wiegen:</b> heute auslassen.", "🎯 Schrittziel heute ruhig kleiner – deine Serie bleibt geschützt.") else when {
            score >= 75 -> listOf("🚀 <b>Tipp:</b> Perfekter Tag für eine lange Runde oder ein Rekord-Versuch.", "⚖️ <b>Wiegen:</b> passt heute gut.", "💬 Ansagen feuern dich heute extra an.")
            score >= 55 -> listOf("🚶 <b>Tipp:</b> Ganz normal loslegen – dein Plan passt.", "⚖️ <b>Wiegen:</b> passt.")
            score >= 35 -> listOf("🚶 <b>Tipp:</b> lockere 30 Minuten statt Joggen – zählt trotzdem voll für die Serie.", "⚖️ <b>Wiegen:</b> heute lieber nicht – müde Tage halten Wasser, die Zahl wäre unfair.", "💬 Ansagen bei der Tour ruhiger, ohne Tempo-Druck.")
            else -> listOf("🛋️ <b>Tipp:</b> nur ein kurzer Spaziergang, viel trinken, früh schlafen.", "⚖️ <b>Wiegen:</b> heute auslassen.", "💬 Ansagen ganz ruhig.")
        }
    }

    var tick by mutableIntStateOf(0)
    private fun p(c: Context) = c.getSharedPreferences("form", 0)

    fun today(c: Context): Day? = p(c).getString("day", null)?.let { runCatching {
        val o = JSONObject(it)
        if (o.getString("d") != LocalDate.now().toString()) return null
        val a = o.getJSONArray("p")
        Day(o.getString("d"), o.getInt("s"), (0 until a.length()).map { i -> a.getJSONObject(i).let { x -> Part(x.getString("i"), x.getString("n"), x.getString("t"), x.getBoolean("b")) } },
            o.optString("r"), o.optBoolean("ill"), o.optInt("l"))
    }.getOrNull() }

    fun scoreOn(c: Context): Int? = today(c)?.score
    /** Tagesform der letzten Tage (eigene gespeicherte Werte, sonst WHOOP-Recovery). */
    fun history(c: Context, days: Int = 28): Map<LocalDate, Double> {
        val h = runCatching { JSONObject(p(c).getString("hist", "{}") ?: "{}") }.getOrDefault(JSONObject())
        return (0 until days).mapNotNull { i ->
            val d = LocalDate.now().minusDays(i.toLong())
            val v = if (h.has(d.toString())) h.getDouble(d.toString()) else WhoopApi.get(c, d)?.recovery?.toDouble()
            v?.let { d to it }
        }.toMap()
    }

    /** Anstrengung pro Minute: aus dem Puls der Tour, sonst aus Art und Tempo (Kinderwagen-Tempo zählt höher). */
    fun intensity(w: Walk, rest: Double, maxHr: Int): Double {
        if (w.avgHr in 60..220 && maxHr > rest + 20) {
            val r = ((w.avgHr - rest) / (maxHr - rest)).coerceIn(0.05, 1.0)
            return (r * 0.64 * kotlin.math.exp(1.92 * r) / 0.34).coerceIn(0.6, 4.0)   // Banister-TRIMP, Gehen ≈ 1
        }
        val mins = (w.end - w.start) / 60000.0
        var kmh = if (mins > 1) w.km / (mins / 60) else 0.0
        if (w.stroller == 1) kmh *= 1.18
        return when {
            w.running -> 3.0 + ((kmh - 8).coerceAtLeast(0.0)) * 0.2
            kmh < 4.5 -> 1.0
            kmh < 5.5 -> 1.0 + (kmh - 4.5) * 0.5
            else -> (1.5 + (kmh - 5.5) * 0.3).coerceAtMost(2.2)
        }
    }
    fun load(w: Walk, rest: Double, maxHr: Int) = (w.end - w.start) / 60000.0 * intensity(w, rest, maxHr)

    private fun median(l: kotlin.collections.Collection<Double>) = l.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

    suspend fun refresh(c: Context, store: Store) {
        val h = Health(c, store)
        val today = LocalDate.now()
        var s = 70.0
        val parts = mutableListOf<Part>()
        // Ruhepuls
        val rhr = h.restingHeartRate(35).ifEmpty { h.dailyMinHeartRate(35) }.toMutableMap()
        // Eigene Nachtwerte vom Band haben Vorrang (das WHOOP gibt keinen Ruhepuls weiter)
        (0..35).forEach { i -> val d = today.minusDays(i.toLong()); HrLog.nightRest(c, d)?.let { rhr[d] = it } }
        Mix.rest(c, rhr).forEach { (d, v) -> rhr[d] = v }
        val rNow = rhr[today] ?: rhr[today.minusDays(1)]
        val rBase = median(rhr.filterKeys { it < today.minusDays(1) }.values.map { it.toDouble() })
        if (rNow != null && rBase != null) {
            val d = rNow - rBase
            s -= d * 4
            parts += Part("❤️", "Ruhepuls", if (kotlin.math.abs(d) < 1.5) "normal" else "%+d %s".format(d.roundToInt(), if (d > 0) "über normal" else "unter normal"), d >= 3)
        }
        // HRV
        val hrv = h.hrvDaily(35).toMutableMap()
        (0..35).forEach { i -> val d = today.minusDays(i.toLong()); if (d !in hrv) HrLog.nightHrv(c, d)?.let { hrv[d] = it } }
        Mix.hrv(c, hrv).forEach { (d, v) -> hrv[d] = v }
        val vNow = hrv[today]
        val vBase = median(hrv.filterKeys { it < today }.values)
        if (vNow != null && vBase != null && vBase > 0) {
            val pct = (vNow - vBase) / vBase * 100
            s += pct * 0.6
            parts += Part("〰️", "HRV", if (kotlin.math.abs(pct) < 5) "normal" else "%+d %%".format(pct.roundToInt()), pct <= -10)
        }
        // Hauttemperatur
        h.skinDaily(3)[today]?.let { t ->
            s -= kotlin.math.max(0.0, kotlin.math.abs(t) - 0.15) * 25
            parts += Part("🌡️", "Hauttemperatur", if (kotlin.math.abs(t) < 0.15) "normal" else "%+.1f °C".format(java.util.Locale.GERMANY, t), kotlin.math.abs(t) >= 0.3)
        }
        // Schlaf (Handy/Uhr, sonst WHOOP)
        val wd = WhoopApi.get(c, today)
        val asleep = Mix.avg(Sleep.nights(c).lastOrNull { it.date == today }?.asleep?.toDouble(), wd?.sleepMin?.toDouble())?.toInt()
        asleep?.let { a -> object { val asleep = a } }?.let { n ->
            val hh = n.asleep / 60.0
            s += when { hh < 6 -> -(6 - hh) * 12; hh >= 7 -> 5.0; else -> 0.0 }
            parts += Part("🌙", "Schlaf", "${n.asleep / 60} h ${(n.asleep % 60).toString().padStart(2, '0')}", hh < 6)
        }
        if (parts.isEmpty() && wd?.recovery == null) return
        val own = s.roundToInt().coerceIn(5, 100)
        // Mittelwert aus eigener Messung und WHOOP-Recovery (die Wahrheit liegt meist dazwischen)
        val whoopRec = wd?.recovery
        val score = if (whoopRec != null) ((own + whoopRec) / 2.0).roundToInt().coerceIn(5, 100) else own
        // Belastung: frische Touren gegen deinen 4-Wochen-Schnitt, Abbau je nach Alter
        val age = store.profileAge.takeIf { it in 10..99 } ?: 40
        val maxHr = 220 - age
        val rest = rBase ?: 62.0
        val now = System.currentTimeMillis()
        val walks = store.walks().filter { it.start > now - 28 * 86_400_000L }
        val half = 24.0 + (age - 25).coerceAtLeast(0) * 0.8   // Stunden, bis die Hälfte abgebaut ist
        val acute = walks.sumOf { load(it, rest, maxHr) * Math.pow(0.5, (now - it.end) / 3_600_000.0 / half) }
        val chronic = walks.sumOf { load(it, rest, maxHr) } / 28.0
        val ratio = acute / (chronic * 1.4 + 20)
        val expected = ((ratio - 1) * 20).coerceIn(0.0, 30.0)   // so viel Müdigkeit ist durch Belastung erklärbar
        val deficit = 70 - score
        val skin = parts.firstOrNull { it.name == "Hauttemperatur" }
        val skinHigh = h.skinDaily(3)[today]?.let { it >= 0.5 } == true
        val rhrHigh = rNow != null && rBase != null && rNow - rBase >= 4
        val ill = skinHigh && rhrHigh && expected < 8 || (skinHigh && deficit > 25 && expected < 8)
        val big = walks.filter { it.end > now - 36 * 3_600_000L }.maxByOrNull { load(it, rest, maxHr) }
        val reason = when {
            ill -> "Haut wärmer und Ruhepuls höher, ohne dass du viel gemacht hast – da könnte eine Erkältung kommen."
            deficit > 10 && expected >= deficit * 0.6 && big != null -> "Normal nach ${if (big.running) "dem Joggen" else "%.0f km gestern".format(java.util.Locale.GERMANY, big.km)} – morgen bist du wieder fit."
            deficit > 15 -> "Ungewöhnlich müde ohne große Belastung – Stress oder eine unruhige Nacht?"
            score >= 75 -> "Gut erholt – heute geht was!"
            else -> ""
        }
        if (skin == null && skinHigh) Unit
        val a = JSONArray(); parts.forEach { a.put(JSONObject().put("i", it.icon).put("n", it.name).put("t", it.text).put("b", it.bad)) }
        // Verlauf merken (für die Übersicht)
        val hist = runCatching { JSONObject(p(c).getString("hist", "{}") ?: "{}") }.getOrDefault(JSONObject()).put(today.toString(), score)
        p(c).edit().putString("hist", hist.toString()).apply()
        p(c).edit().putString("day", JSONObject().put("d", today.toString()).put("s", score).put("p", a).put("r", reason).put("ill", ill)
            .put("l", (ratio * 100).roundToInt()).toString()).apply()
        tick++
    }
}

