package de.lehner.albgaenger

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Wiege-Coach: schätzt aus Bewegung, Training, Schlaf und (wenn vorhanden) Essen, wie viel seit dem letzten Wiegen
 * wahrscheinlich runter ist, schlägt den besten Wiegetag vor, erkennt Plateaus und erklärt Ergebnisse.
 * Alles nur grobe Schätzung – kein medizinischer Rat.
 */
object WeighCoach {
    var tick by mutableIntStateOf(0)
    private val zone get() = ZoneId.systemDefault()
    fun day(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()

    private fun prefs(c: Context) = c.getSharedPreferences("weigh", 0)
    fun goal(c: Context) = prefs(c).getFloat("goal", 85f).toDouble()
    fun setGoal(c: Context, v: Double) { prefs(c).edit().putFloat("goal", v.toFloat()).apply(); tick++ }

    /** Wiegungen: höchstens eine pro Tag (die letzte des Tages). */
    fun list(store: Store): List<Store.Weight> = store.weights.groupBy { day(it.time) }.map { it.value.last() }.sortedBy { it.time }

    fun start(store: Store) = list(store).firstOrNull()?.kg ?: 0.0

    /** Geglätteter Trend (exponentiell), damit Wassertage die Linie nicht zappeln lassen. */
    fun trend(ws: List<Store.Weight>): List<Pair<Long, Double>> {
        var t = ws.firstOrNull()?.kg ?: return emptyList()
        return ws.map { w -> t += 0.45 * (w.kg - t); w.time to t }
    }

    /** Weiche Kurve für die Grafik: Trend gleichmäßig abgetastet und weichgezeichnet – folgt der Tendenz, nicht jedem Punkt. */
    fun smoothCurve(ws: List<Store.Weight>, n: Int = 120): List<Pair<Long, Double>> {
        val tr = ws.map { it.time to it.kg }
        if (tr.size < 2) return tr
        val t0 = tr.first().first; val t1 = tr.last().first
        val raw = DoubleArray(n) { i ->
            val t = t0 + (t1 - t0) * i / (n - 1)
            val k = tr.indexOfFirst { it.first >= t }.coerceAtLeast(1)
            val (ta, va) = tr[k - 1]; val (tb, vb) = tr[k]
            if (tb == ta) vb else va + (vb - va) * (t - ta).toDouble() / (tb - ta)
        }
        // Gauß-Weichzeichner mit gespiegelten Rändern (Enden bleiben, wo sie hingehören)
        val sig = n / 14.0; val r = (sig * 3).toInt()
        val wts = DoubleArray(r + 1) { kotlin.math.exp(-(it * it) / (2 * sig * sig)) }
        fun at(i: Int): Double = when { i < 0 -> 2 * raw[0] - raw[-i]; i >= n -> 2 * raw[n - 1] - raw[2 * (n - 1) - i]; else -> raw[i] }
        return (0 until n).map { i ->
            var s = 0.0; var ws2 = 0.0
            for (j in -r..r) { val w = wts[kotlin.math.abs(j)]; s += w * at(i + j); ws2 += w }
            (t0 + (t1 - t0) * i / (n - 1)) to s / ws2
        }
    }

    data class Forecast(val rate: Double, val intake: Double?, val burn: Double?, val tau: Double) {
        /** Veränderung nach d Tagen: das Tempo lässt mit der Zeit nach (Körper passt sich an). */
        fun delta(d: Double) = rate * tau * (1 - kotlin.math.exp(-d / tau))
    }

    /** Prognose aus Tempo der letzten Wochen, Bewegung und – wenn vorhanden – Essen aus Die Lehners (letzte 14 Tage). */
    fun forecast(c: Context, store: Store, ws: List<Store.Weight>): Forecast {
        val r0 = rate(ws).coerceIn(-0.35, 0.2)
        val kg = ws.lastOrNull()?.kg ?: return Forecast(r0, null, null, 120.0)
        val today = LocalDate.now()
        val days = (1..14).map { today.minusDays(it.toLong()) }.filter { eatenOn(c, it) != null }
        val b = bmr(store, kg) ?: Energy.bmr(store)
        if (days.size < 4) return Forecast(r0, null, null, 120.0)
        val eat = days.map { eatenOn(c, it)!! }.average()
        val burn = days.map { burnOn(c, store, it, kg, b) }.average()
        val model = -(burn - eat) / 7700.0
        // Je mehr Tage mit Essen erfasst sind, desto mehr zählt die Energiebilanz
        val wM = if (days.size >= 10) 0.65 else 0.5
        return Forecast(((1 - wM) * r0 + wM * model).coerceIn(-0.35, 0.2), eat, burn, 120.0)
    }

    /** kg pro Tag (negativ = abnehmen), aus den letzten 4 Wochen, sonst aus allem. */
    fun rate(ws: List<Store.Weight>): Double {
        if (ws.size < 2) return -0.12
        val cut = ws.last().time - 28L * 86_400_000
        val use = ws.filter { it.time >= cut }.let { if (it.size >= 3) it else ws }
        val xs = use.map { (it.time - use.first().time) / 86_400_000.0 }; val ys = use.map { it.kg }
        val mx = xs.average(); val my = ys.average()
        val den = xs.sumOf { (it - mx) * (it - mx) }
        if (den < 1.0) return (ws.last().kg - ws.first().kg) / max(1.0, (ws.last().time - ws.first().time) / 86_400_000.0)
        return xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den
    }

    /** Typische Schwankung um den Trend (Wasser, Essen im Bauch …). */
    fun sigma(ws: List<Store.Weight>): Double {
        val tr = trend(ws)
        if (ws.size < 4) return 0.6
        val r = ws.indices.map { ws[it].kg - tr[it].second }
        return sqrt(r.sumOf { it * it } / r.size).coerceIn(0.35, 1.2)
    }

    /** Aktive Kalorien eines Tages (Schritte × Gewicht, plus Training). */
    private var trained: Pair<Long, Set<LocalDate>> = 0L to emptySet()
    fun activeKcal(c: Context, store: Store, d: LocalDate, kg: Double): Double {
        if (System.currentTimeMillis() - trained.first > 5000) trained = System.currentTimeMillis() to Training.daysTrained(c)
        val tr = if (d in trained.second) 1 else 0
        // Mit WHOOP-Daten (mind. 5 h am Tag): Bewegung aus dem Puls wie in der Kalorien-Karte
        if (HrLog.day(c, d).size >= 300) return Energy.day(c, store, d).active.toDouble()
        return store.stepsOn(d) * kg * 0.0005 + tr * 150
    }

    /** Gesamtverbrauch eines abgeschlossenen Tages – gleiche Rechnung wie die Kalorien-Karte, ohne Band: Grundumsatz × 1,2 + Bewegung. */
    private fun burnOn(c: Context, store: Store, d: LocalDate, kg: Double, b: Double): Double =
        if (HrLog.day(c, d).size >= 300) Energy.day(c, store, d).total.toDouble() else b * 1.2 + activeKcal(c, store, d, kg)

    /** Gegessen an einem Tag: aus der Familien-App (Wiege-Abgleich oder Kalorien-Karte). */
    private fun eatenOn(c: Context, d: LocalDate): Double? =
        (Lehners.nutrition(c)[d.toString()] ?: FamilyFood.cached(c, d)?.toDouble())?.takeIf { it >= 600 }

    /**
     * Wasser, das der Körper nach viel Belastung oder schlechter Erholung kurzzeitig einlagert (kg, positiv).
     * Verdeckt auf der Waage einen Teil des Fettverlusts – verschwindet nach 2–3 ruhigeren Tagen.
     */
    fun waterHold(c: Context, store: Store, to: LocalDate, kg: Double): Double {
        val today = LocalDate.now()
        if (to.isAfter(today.plusDays(2))) return 0.0
        val base = (3..30).map { activeKcal(c, store, today.minusDays(it.toLong()), kg) }.filter { it > 50 }.let { if (it.isEmpty()) 500.0 else it.average() }
        var h = 0.0
        listOf(1L, 2L).forEach { back ->
            val d = to.minusDays(back)
            if (d.isAfter(today)) return@forEach
            val extra = activeKcal(c, store, d, kg) - 1.6 * base
            if (extra > 0) h += extra / 1000.0 * (if (back == 1L) 0.35 else 0.2)
        }
        val form = try { Form.today(c)?.score } catch (_: Exception) { null }
        if (form != null && form < 40 && !to.isAfter(today.plusDays(1))) h += 0.15
        return h.coerceIn(0.0, 0.7)
    }

    fun bmr(store: Store, kg: Double): Double? {
        val h = store.profileHeight; val a = store.profileAge
        if (h <= 0 || a <= 0) return null
        return 10 * kg + 6.25 * h - 5 * a + 5
    }

    data class Plan(
        val last: Store.Weight?, val expected: Double, val low: Double, val high: Double, val bestDay: LocalDate,
        val plateau: Boolean, val tooFast: Boolean, val perWeek: Double, val sigma: Double,
        val title: String, val message: String, val tips: List<String>, val weighedToday: Boolean,
    )

    /** Erwartete Veränderung (kg, negativ = leichter) vom letzten Wiegen bis zum Tag [to]. */
    fun expected(c: Context, store: Store, ws: List<Store.Weight>, to: LocalDate): Double {
        val last = ws.lastOrNull() ?: return 0.0
        val from = day(last.time)
        val days = ChronoUnit.DAYS.between(from, to).toInt().coerceAtLeast(0)
        if (days == 0) return 0.0
        val r = rate(ws).coerceIn(-0.35, 0.1)
        // Aktivität im Zeitraum im Vergleich zum üblichen Niveau der letzten 4 Wochen
        val today = LocalDate.now()
        val base = (1..28).map { activeKcal(c, store, today.minusDays(it.toLong()), last.kg) }.filter { it > 50 }.let { if (it.isEmpty()) 500.0 else it.average() }
        val b = bmr(store, last.kg) ?: Energy.bmr(store)
        var sum = 0.0
        for (i in 1..days) {
            val d = from.plusDays(i.toLong())
            val past = !d.isAfter(today)
            val act = if (past) activeKcal(c, store, d, last.kg) else base
            val f = (act / base).coerceIn(0.6, 1.5)
            var dayLoss = r * (0.5 + 0.5 * f) // Tempo, angepasst an die Bewegung
            val eat = eatenOn(c, d)
            if (d.isBefore(today) && eat != null) {
                // abgeschlossener Tag: Energiebilanz (verbraucht minus gegessen) zählt stärker als das Tempo
                val model = -(burnOn(c, store, d, last.kg, b) - eat) / 7700.0
                dayLoss = 0.35 * dayLoss + 0.65 * model
            }
            sum += dayLoss
        }
        // kurzfristig eingelagertes Wasser nach viel Belastung/schlechter Erholung
        return sum + waterHold(c, store, to, last.kg)
    }

    fun plan(c: Context, store: Store, walks: List<Walk>): Plan {
        val ws = list(store)
        val last = ws.lastOrNull()
        val today = LocalDate.now()
        val sig = sigma(ws)
        val perWeek = rate(ws) * 7
        val weighedToday = last != null && day(last.time) == today
        val p = prefs(c)
        // Plateau: Trend der letzten 14 Tage kaum gefallen, obwohl genug Wiegungen da sind
        val tr = trend(ws)
        val recent = tr.filter { it.first >= System.currentTimeMillis() - 21L * 86_400_000 }
        val plateau = ws.size >= 4 && recent.size >= 3 && (recent.last().second - recent.first().second) > -0.35 &&
            (recent.last().first - recent.first().first) >= 12L * 86_400_000
        if (plateau && !p.getBoolean("plateau", false)) p.edit().putBoolean("plateau", true).putLong("plateauSince", System.currentTimeMillis()).apply()
        if (!plateau && p.getBoolean("plateau", false)) p.edit().putBoolean("plateau", false).apply()
        val tooFast = last != null && ws.size >= 4 && perWeek < -0.01 * last.kg && (last.time - ws.first().time) > 21L * 86_400_000
        if (last == null) return Plan(null, 0.0, 0.0, 0.0, today, false, false, 0.0, sig, "Los geht's!",
            "Trag dein erstes Gewicht ein. Ab dann sage ich dir, wann sich das Wiegen lohnt.", emptyList(), false)
        // bester Wiegetag: erst wenn das erwartete Minus deutlich größer ist als die Tagesschwankung
        val from = day(last.time)
        val maxDays = if (plateau) (if (System.currentTimeMillis() - p.getLong("plateauSince", 0) > 20L * 86_400_000) 28 else 14) else 7
        var best = from.plusDays(maxDays.toLong())
        for (i in 2..maxDays) {
            val d = from.plusDays(i.toLong())
            if (d.isBefore(today)) continue
            if (-expected(c, store, ws, d) - 0.8 * sig >= 0.15) { best = d; break }
        }
        if (best.isBefore(today)) best = today
        val override = p.getString("remindOn", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeIf { !it.isBefore(today) }
        if (override != null) best = override
        val exp = expected(c, store, ws, best)
        val low = exp - sig * 0.8; val high = exp + sig * 0.8
        val since = walks.filter { it.start >= last.time }
        val km = since.sumOf { it.km }
        val goalDays = (0 until ChronoUnit.DAYS.between(from, today).toInt()).count { store.stepsOn(from.plusDays(it + 1L)) >= store.goalOn(from.plusDays(it + 1L)) }
        val dayName = if (best == today) "heute" else if (best == today.plusDays(1)) "morgen" else
            best.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.GERMANY)
        val title: String; val msg: String
        when {
            weighedToday -> { title = "Heute schon gewogen ✓"; msg = "Nächstes Mal lohnt es sich wahrscheinlich am ${dayName.replaceFirstChar { it.uppercase() }}." }
            plateau -> { title = "Gerade ein Plateau – ganz normal"; msg = "Dein Körper passt sich an. Ich lass dich jetzt mal ${maxDays / 7} Wochen in Ruhe mit der Waage – wieg dich am $dayName (${fmtDate(best)}). Bis dahin zählen die anderen Erfolge." }
            best == today -> { title = if (km > 20 || goalDays >= 4) "Diese Woche war stark!" else "Heute lohnt es sich!"; msg = "%s Ich schätze %s kg. Jetzt ist ein guter Moment.".format(sinceText(km, goalDays), fmtKg(exp)) }
            else -> { title = "Du bist auf Kurs"; msg = "%s Bis $dayName sind wahrscheinlich %s kg drin – dann wiegen.".format(sinceText(km, goalDays), fmtKg(exp)) }
        }
        val hold = waterHold(c, store, best, last.kg)
        val msg2 = if (hold >= 0.2 && !weighedToday) msg + " Nach der vielen Bewegung hält dein Körper gerade etwa %.1f kg Wasser – das ist schon eingerechnet und verschwindet nach ruhigeren Tagen.".format(java.util.Locale.GERMANY, hold) else msg
        return Plan(last, exp, low, high, best, plateau, tooFast, perWeek, sig, title, msg2, tips(c, store, walks, plateau), weighedToday)
    }

    private fun sinceText(km: Double, goalDays: Int) = when {
        km >= 1 && goalDays > 0 -> "%.0f km und %d× Schrittziel seit dem letzten Wiegen.".format(java.util.Locale.GERMANY, km, goalDays)
        km >= 1 -> "%.0f km seit dem letzten Wiegen.".format(java.util.Locale.GERMANY, km)
        goalDays > 0 -> "$goalDays× Schrittziel seit dem letzten Wiegen."
        else -> ""
    }

    fun fmtKg(v: Double) = (if (v <= 0) "−" else "+") + "%.1f".format(java.util.Locale.GERMANY, abs(v))
    fun fmtDate(d: LocalDate) = "${d.dayOfMonth}.${d.monthValue}."

    /** Tipps für Plateaus – aus dem, was in deinen Daten noch Luft hat. */
    fun tips(c: Context, store: Store, walks: List<Walk>, plateau: Boolean): List<String> {
        val out = mutableListOf<String>()
        val cut = System.currentTimeMillis() - 21L * 86_400_000
        val runs = walks.count { it.running && it.start >= cut }
        val trainings = Training.sessions(c).count { !it.test && it.start >= cut }
        val nights = Sleep.nights(c).filter { it.date.isAfter(LocalDate.now().minusDays(14)) }
        val sleepH = if (nights.isEmpty()) null else nights.map { it.asleep }.average() / 60
        val nut = (1..14L).mapNotNull { eatenOn(c, LocalDate.now().minusDays(it)) }
        if (runs < 2) out += "🏃 Bau 1–2× pro Woche kurzes Joggen ein, z. B. 1 Minute joggen, 2 Minuten gehen. Das setzt einen neuen Reiz."
        if (trainings < 4) out += "💪 2× pro Woche Krafttraining (Liegestütze, Kniebeugen, Planks). Muskeln verbrauchen auch in Ruhe Energie."
        if (sleepH != null && sleepH < 6.5) out += "😴 Zuletzt Ø %.1f h Schlaf. Unter 6,5 h steigt der Hunger – jede halbe Stunde mehr hilft.".format(java.util.Locale.GERMANY, sleepH)
        if (nut.isNotEmpty()) out += "🍽️ Laut Ernährung isst du gerade Ø %,d kcal. Rund 300 kcal weniger am Tag bringen wieder Bewegung auf die Waage.".format(java.util.Locale.GERMANY, nut.average().toInt())
        out += "⛰️ Variiere die Touren: mal mit Steigung (Roßberg, Traifelberg) statt flach – gleiche Zeit, mehr Wirkung."
        if (plateau) out += "🧠 Plateaus sind normal und gehen vorbei. Wichtig ist, dranzubleiben – nicht, was die Waage heute sagt."
        return out.take(4)
    }

    data class Reason(val good: Boolean, val text: String)

    /** Mögliche Gründe für ein Ergebnis zwischen zwei Wiegungen. */
    fun explain(c: Context, store: Store, walks: List<Walk>, prev: Store.Weight, cur: Store.Weight): List<Reason> {
        val out = mutableListOf<Reason>()
        val delta = cur.kg - prev.kg
        if (day(cur.time) == LocalDate.now()) Form.today(c)?.let { f ->
            if (f.ill) out += Reason(false, "Infekt-Verdacht heute – der Körper hält dann oft Wasser")
            else if (f.score < 40) out += Reason(false, "Tagesform ${f.score} – müde Tage halten oft Wasser")
        }
        val a = day(prev.time); val b = day(cur.time)
        val days = ChronoUnit.DAYS.between(a, b).toInt().coerceAtLeast(1)
        val win = walks.filter { it.start in prev.time..cur.time }
        val km = win.sumOf { it.km }
        val goalDays = (1..days).count { store.stepsOn(a.plusDays(it.toLong())) >= store.goalOn(a.plusDays(it.toLong())) }
        val runs = win.count { it.running }
        val train = Training.sessions(c).filter { !it.test && it.start in prev.time..cur.time }
        val trainedLate = train.any { cur.time - it.end < 48L * 3_600_000 }
        val nights = Sleep.nights(c).filter { !it.date.isBefore(a) && !it.date.isAfter(b) }
        val shortN = nights.count { it.asleep < 6 * 60 }
        val goodN = nights.count { it.asleep >= 7 * 60 }
        val nut = Lehners.nutrition(c)
        val eaten = (1..days).mapNotNull { nut[a.plusDays(it.toLong()).toString()] }.filter { it >= 600 }
        val dayBefore = nut[b.minusDays(1).toString()]
        if (km >= 1) out += Reason(true, "%.0f km in %d Tagen%s".format(java.util.Locale.GERMANY, km, days, if (runs > 0) ", davon $runs× gejoggt" else ""))
        if (goalDays > 0) out += Reason(true, "$goalDays von $days Tagen Schrittziel geschafft")
        if (goodN >= 2) out += Reason(true, "$goodN Nächte mit 7 h Schlaf oder mehr")
        if (train.isNotEmpty() && !trainedLate) out += Reason(true, "${train.size}× Krafttraining")
        if (eaten.isNotEmpty()) out += Reason(true, "Ø %,d kcal gegessen (laut Die Lehners)".format(java.util.Locale.GERMANY, eaten.average().toInt()))
        if (delta > 0) {
            val bad = mutableListOf<Reason>()
            if (trainedLate) bad += Reason(false, "Krafttraining in den letzten 2 Tagen – Muskeln speichern danach Wasser")
            if (dayBefore != null && eaten.isNotEmpty() && dayBefore > eaten.average() * 1.25) bad += Reason(false, "Am Tag davor deutlich mehr gegessen (%,d kcal) – das ist oft noch Essen und Wasser im Körper".format(java.util.Locale.GERMANY, dayBefore.toInt()))
            if (shortN > 0) bad += Reason(false, "$shortN kurze Nächte unter 6 h – das lässt den Körper Wasser halten")
            if (goalDays * 2 < days) bad += Reason(false, "Weniger Bewegung als sonst")
            if (b.dayOfWeek == DayOfWeek.MONDAY || b.dayOfWeek == DayOfWeek.SUNDAY) bad += Reason(false, "Wochenende – da schwankt es fast immer etwas nach oben")
            bad += Reason(false, "Normale Tagesschwankung: bei dir ±%.1f kg".format(java.util.Locale.GERMANY, sigma(list(store))))
            return bad.take(3) + out.take(1)
        }
        return out.take(3)
    }

    /** Wird nach jedem Wiegen aufgerufen: Punktlandung, Plateau-Brecher, Auf Kurs zählen. */
    fun afterWeighIn(c: Context, store: Store, predicted: Double?, prev: Store.Weight?, cur: Store.Weight) {
        val p = prefs(c); val e = p.edit()
        if (prev != null) {
            val delta = cur.kg - prev.kg
            if (predicted != null && abs(delta - predicted) <= 0.3) e.putInt("bullseye", p.getInt("bullseye", 0) + 1)
            if (p.getBoolean("plateau", false) && delta <= -0.5) e.putInt("breaker", p.getInt("breaker", 0) + 1).putBoolean("plateau", false)
            val a = day(prev.time)
            val seven = (1..7).all { val d = day(cur.time).minusDays(it.toLong()); d.isBefore(a) || store.stepsOn(d) >= store.goalOn(d) }
            if (seven) e.putInt("onTrack", p.getInt("onTrack", 0) + 1)
        }
        e.remove("remindOn").apply()
        tick++
    }

    /** Wann ein festes Abzeichen erreicht wurde (erste Wiegung, die es erfüllt). */
    fun reachedOn(c: Context, store: Store, key: String): LocalDate? {
        val ws = list(store); if (ws.isEmpty()) return null
        val s = ws.first().kg
        val hit: (Store.Weight) -> Boolean = when {
            key.startsWith("Km") -> { w -> s - w.kg >= key.removePrefix("Km").toDouble() }
            key == "K100" -> { w -> w.kg < 100 }
            key == "Kziel" -> { w -> w.kg <= goal(c) }
            key.startsWith("E") -> { w -> w.kg <= key.removePrefix("E").toDouble() }
            else -> return null
        }
        return ws.firstOrNull(hit)?.let { day(it.time) }
    }

    /** Zahlen zum Zeitraum zwischen zwei Wiegungen (für das aufgeklappte Tagebuch). */
    fun windowStats(c: Context, store: Store, walks: List<Walk>, prev: Store.Weight, cur: Store.Weight): List<Pair<String, String>> {
        val a = day(prev.time); val b = day(cur.time)
        val days = ChronoUnit.DAYS.between(a, b).toInt().coerceAtLeast(1)
        val dl = (1..days).map { a.plusDays(it.toLong()) }
        val win = walks.filter { it.start in prev.time..cur.time }
        val steps = dl.map { store.stepsOn(it) }
        val nights = Sleep.nights(c).filter { it.date in dl }
        val train = Training.sessions(c).count { !it.test && it.start in prev.time..cur.time }
        val eat = dl.mapNotNull { Lehners.nutrition(c)[it.toString()] }.filter { it >= 600 }
        val kcal = dl.sumOf { activeKcal(c, store, it, prev.kg) }
        val loc = java.util.Locale.GERMANY
        return listOfNotNull(
            "Zeitraum" to "$days Tage",
            "Touren" to "${win.size} · %.1f km".format(loc, win.sumOf { it.km }),
            "Schritte Ø" to "%,d / Tag".format(loc, steps.average().toInt()),
            "Schrittziel" to "${dl.count { store.stepsOn(it) >= store.goalOn(it) }} von $days Tagen",
            "Aktive kcal" to "%,d gesamt".format(loc, kcal.toInt()),
            "Schlaf Ø" to (if (nights.isEmpty()) "–" else nights.map { it.asleep }.average().let { "${(it / 60).toInt()} h %02d".format((it % 60).toInt()) }),
            "Training" to "$train×",
            "Gegessen Ø" to (if (eat.isEmpty()) "nicht erfasst" else "%,d kcal (${eat.size} Tage)".format(loc, eat.average().toInt())),
            "Ergebnis" to fmtKg(cur.kg - prev.kg) + " kg",
            "Pro Woche" to fmtKg((cur.kg - prev.kg) / days * 7) + " kg",
        )
    }

    fun remindOn(c: Context, d: LocalDate) { prefs(c).edit().putString("remindOn", d.toString()).apply(); tick++ }
    fun counter(c: Context, k: String) = prefs(c).getInt(k, 0)

    /** Etappen in 5-kg-Schritten vom Start bis zum Ziel. */
    fun stages(store: Store, c: Context): List<Int> {
        val s = start(store); val g = goal(c)
        if (s <= 0) return emptyList()
        val out = mutableListOf<Int>()
        var v = (s / 5).toInt() * 5
        if (v >= s) v -= 5
        while (v > g + 0.01) { out += v; v -= 5 }
        out += g.toInt()
        return out
    }

    /** Wochen-Ergebnisse: letzte Wiegung je Woche minus die der Vorwoche. */
    fun weekly(store: Store): List<Triple<LocalDate, Double, Double>> {
        val byWeek = list(store).groupBy { day(it.time).with(DayOfWeek.MONDAY) }.toSortedMap()
        val keys = byWeek.keys.toList()
        return keys.indices.drop(1).map { i -> Triple(keys[i], byWeek[keys[i]]!!.last().kg, byWeek[keys[i]]!!.last().kg - byWeek[keys[i - 1]]!!.last().kg) }
    }

    fun weekStreak(store: Store): Int {
        var n = 0
        for (w in weekly(store).reversed()) { if (w.third < 0) n++ else break }
        return n
    }

    /** Abzeichen fürs Abnehmen (für Sammlung, Feiern und Reiter). */
    fun badges(c: Context, store: Store): List<Collection.Entry> {
        val ws = list(store); if (ws.isEmpty()) return emptyList()
        val s = ws.first().kg; val lo = ws.minOf { it.kg }; val lost = s - lo
        val g = goal(c)
        fun fixed(key: String, name: String, sub: String, tier: Int, ok: Boolean, count: Int = if (ok) 1 else 0) =
            Collection.Entry(key, name, sub, TierState(if (ok) tier else -1, 0, count, 0, 1), "scale")
        val out = mutableListOf(
            fixed("Km5", "−5 kg", "Erste 5 kg geschafft", 0, lost >= 5),
            fixed("Km10", "−10 kg", "Minus 10", 1, lost >= 10),
            fixed("Km20", "−20 kg", "Minus 20", 2, lost >= 20),
            fixed("Km30", "−30 kg", "Minus 30", 3, lost >= 30),
        )
        if (s >= 100) out += fixed("K100", "100", "Zweistellig! Unter 100 kg", 4, lo < 100)
        out += Collection.Entry("Kserie", "Wiege-Serie", "Wochen am Stück leichter", TierState.of(weekStreakMax(store), intArrayOf(1, 2, 4, 6, 10), 4), "scale")
        out += Collection.Entry("Kbreak", "Plateau-Brecher", "Nach Stillstand wieder runter", TierState.of(counter(c, "breaker"), intArrayOf(1, 2, 3, 5, 8), 3), "scale")
        out += Collection.Entry("Kkurs", "Auf Kurs", "7 Tage Schrittziel vor dem Wiegen", TierState.of(counter(c, "onTrack"), intArrayOf(1, 3, 6, 10, 15), 5), "scale")
        out += Collection.Entry("Kpunkt", "Punktlandung", "Coach-Schätzung auf 0,3 kg getroffen", TierState.of(counter(c, "bullseye"), intArrayOf(1, 3, 6, 10, 15), 5), "scale")
        out += fixed("Kziel", "Zielgewicht", "${g.toInt()} kg erreicht", 4, lo <= g)
        stages(store, c).forEach { v -> out += fixed("E$v", "Etappe $v kg", "Unter $v kg", 2, lo <= v) }
        return out
    }

    private fun weekStreakMax(store: Store): Int {
        var b = 0; var n = 0
        weekly(store).forEach { if (it.third < 0) { n++; b = max(b, n) } else n = 0 }
        return b
    }
}

// ================================================================ Verbindung zu „Die Lehners“ (Familien-Datenbank)

object Lehners {
    private const val KEY = "AIzaSyD-pc_cVDkRvFKmc-fibCA6bK98a7pmWMY"
    private const val PROJECT = "dart5-6abbc"
    private const val DOCS = "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents"
    var status by androidx.compose.runtime.mutableStateOf("")

    private fun prefs(c: Context) = c.getSharedPreferences("lehners", 0)
    fun code(c: Context) = prefs(c).getString("code", "")!!.ifBlank { c.getSharedPreferences("family", 0).getString("code", "") ?: "" }
    fun setCode(c: Context, v: String) { prefs(c).edit().putString("code", v.trim().uppercase()).remove("member").apply() }

    /** kcal pro Tag (yyyy-MM-dd) für dich, aus dem Ernährungstagebuch. */
    private var nutCache: Pair<Long, Map<String, Double>> = 0L to emptyMap()
    fun nutrition(c: Context): Map<String, Double> {
        if (System.currentTimeMillis() - nutCache.first < 5000) return nutCache.second
        val m = try { val o = JSONObject(prefs(c).getString("nut", "{}")!!); o.keys().asSequence().associateWith { o.getDouble(it) } } catch (_: Exception) { emptyMap() }
        nutCache = System.currentTimeMillis() to m
        return m
    }

    private fun token(c: Context): String? {
        val p = prefs(c)
        val tok = p.getString("tok", null); val exp = p.getLong("exp", 0)
        if (tok != null && System.currentTimeMillis() < exp - 60_000) return tok
        val ref = p.getString("ref", null)
        val r = (if (ref != null) Net.json(URL("https://securetoken.googleapis.com/v1/token?key=$KEY"), """{"grant_type":"refresh_token","refresh_token":"$ref"}""")?.let { JSONObject(it) }
                ?.let { Triple(it.optString("id_token"), it.optString("refresh_token", ref), it.optLong("expires_in", 3600)) } else null)
            ?: Net.json(URL("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$KEY"), """{"returnSecureToken":true}""")?.let { JSONObject(it) }
                ?.let { Triple(it.optString("idToken"), it.optString("refreshToken"), it.optLong("expiresIn", 3600)) }
            ?: return null
        p.edit().putString("tok", r.first).putString("ref", r.second).putLong("exp", System.currentTimeMillis() + r.third * 1000).apply()
        return r.first
    }

    // Firestore-Werte lesen/schreiben
    private fun value(v: JSONObject): Any? = when {
        v.has("stringValue") -> v.getString("stringValue")
        v.has("integerValue") -> v.getString("integerValue").toDouble()
        v.has("doubleValue") -> v.getDouble("doubleValue")
        v.has("booleanValue") -> v.getBoolean("booleanValue")
        v.has("arrayValue") -> v.getJSONObject("arrayValue").optJSONArray("values")?.let { a -> (0 until a.length()).map { value(a.getJSONObject(it)) } } ?: emptyList<Any?>()
        v.has("mapValue") -> v.getJSONObject("mapValue").optJSONObject("fields")?.let { f -> f.keys().asSequence().associateWith { value(f.getJSONObject(it)) } } ?: emptyMap<String, Any?>()
        else -> null
    }
    private fun num(a: Any?) = when (a) { is Double -> a; is String -> a.replace(',', '.').toDoubleOrNull(); else -> null }

    private fun query(tok: String, code: String, coll: String, fields: List<String>, where: JSONObject?): List<Pair<String, Map<String, Any?>>> {
        val sq = JSONObject().put("from", JSONArray().put(JSONObject().put("collectionId", coll)))
            .put("select", JSONObject().put("fields", JSONArray().also { a -> fields.forEach { a.put(JSONObject().put("fieldPath", it)) } }))
        if (where != null) sq.put("where", where)
        val txt = Net.json(URL("$DOCS/data/users/$code/lehners:runQuery"), JSONObject().put("structuredQuery", sq).toString(), "Bearer $tok") ?: return emptyList()
        val arr = JSONArray(txt)
        return (0 until arr.length()).mapNotNull { i ->
            val d = arr.getJSONObject(i).optJSONObject("document") ?: return@mapNotNull null
            val f = d.optJSONObject("fields") ?: JSONObject()
            d.getString("name").substringAfterLast('/') to f.keys().asSequence().associateWith { value(f.getJSONObject(it)) }
        }
    }

    /** Holt Gewichte und Mahlzeiten, gleicht Gewichte in beide Richtungen ab. */
    suspend fun sync(c: Context, store: Store) = withContext(Dispatchers.IO) {
        val code = code(c); if (code.isBlank()) return@withContext
        try {
            val tok = token(c) ?: run { status = "Keine Verbindung"; return@withContext }
            val members = query(tok, code, "members", listOf("name", "wlog", "weight", "lastWeigh"), null)
            if (members.isEmpty()) { status = "Unter diesem Code keine Familie gefunden"; return@withContext }
            val first = store.profileName.trim().substringBefore(' ').lowercase()
            val p = prefs(c)
            val me = members.firstOrNull { it.first == p.getString("member", null) }
                ?: members.firstOrNull { (it.second["name"] as? String)?.lowercase()?.startsWith(first) == true && first.isNotEmpty() }
                ?: run { status = "Kein Familienmitglied „${store.profileName}“ gefunden"; return@withContext }
            p.edit().putString("member", me.first).apply()
            // Gewichte zusammenführen
            val wlog = (me.second["wlog"] as? List<*>).orEmpty().mapNotNull { e -> (e as? Map<*, *>)?.let { m -> (m["d"] as? String)?.let { d -> num(m["w"])?.let { w -> d to w } } } }
            val mine = WeighCoach.list(store).associate { WeighCoach.day(it.time).toString() to it.kg }
            var added = 0
            wlog.forEach { (d, w) ->
                if (d !in mine) {
                    val t = runCatching { LocalDate.parse(d).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull() ?: return@forEach
                    store.addWeight(w, t); added++
                }
            }
            val theirMap = wlog.toMap()
            if (mine.any { (d, w) -> theirMap[d]?.let { kotlin.math.abs(it - w) > 0.05 } ?: true }) {
                val merged = (wlog.toMap() + mine).toSortedMap().entries.toList().takeLast(80)
                writeWeights(tok, code, me.first, merged.map { it.key to it.value })
            }
            // Mahlzeiten der letzten 120 Tage
            val since = LocalDate.now().minusDays(120).toString()
            val where = JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", "date"))
                .put("op", "GREATER_THAN_OR_EQUAL").put("value", JSONObject().put("stringValue", since)))
            val meals = query(tok, code, "meals", listOf("date", "kcal", "portion", "members", "kind", "pending"), where)
            val perDay = HashMap<String, Double>()
            meals.forEach { (_, m) ->
                val who = (m["members"] as? List<*>).orEmpty()
                if (me.first !in who) return@forEach
                val kind = m["kind"] as? String
                if (kind == "drink" || kind == "med" || m["pending"] == true) return@forEach
                val d = m["date"] as? String ?: return@forEach
                perDay[d] = (perDay[d] ?: 0.0) + (num(m["kcal"]) ?: 0.0) * (num(m["portion"]) ?: 1.0)
            }
            p.edit().putString("nut", JSONObject(perDay as Map<*, *>).toString()).putLong("synced", System.currentTimeMillis()).apply()
            status = "Verbunden ✓ · ${meals.size} Mahlzeiten, ${wlog.size} Wiegungen" + if (added > 0) " · $added neu übernommen" else ""
            WeighCoach.tick++
        } catch (e: Exception) { status = "Fehler: ${e.message?.take(60)}" }
    }

    private fun writeWeights(tok: String, code: String, id: String, list: List<Pair<String, Double>>) {
        val arr = JSONArray()
        list.forEach { (d, w) ->
            arr.put(JSONObject().put("mapValue", JSONObject().put("fields", JSONObject()
                .put("d", JSONObject().put("stringValue", d)).put("w", JSONObject().put("doubleValue", w)))))
        }
        val last = list.lastOrNull() ?: return
        val body = JSONObject().put("fields", JSONObject()
            .put("wlog", JSONObject().put("arrayValue", JSONObject().put("values", arr)))
            .put("weight", JSONObject().put("doubleValue", last.second))
            .put("lastWeigh", JSONObject().put("stringValue", last.first)))
        Net.json(URL("$DOCS/data/users/$code/lehners/members/$id?updateMask.fieldPaths=wlog&updateMask.fieldPaths=weight&updateMask.fieldPaths=lastWeigh"),
            body.toString(), "Bearer $tok", "PATCH")
    }
}
