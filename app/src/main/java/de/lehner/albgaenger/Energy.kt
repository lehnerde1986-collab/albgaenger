package de.lehner.albgaenger

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId

/**
 * Schätzungen aus Puls, Gewicht, Alter und Größe:
 * Kalorienverbrauch am Tag, Wasserverlust bei Touren.
 * Keine medizinischen Werte – Richtwerte wie bei WHOOP/Uhren.
 */
object Energy {
    /** Wird erhöht, wenn sich die Essens-Verbindung ändert → Anzeige neu laden. */
    var tick by androidx.compose.runtime.mutableIntStateOf(0)
    data class Burn(val bmr: Int, val active: Int, val total: Int, val hrMinutes: Int)

    private fun prefs(c: Context) = c.getSharedPreferences("energy", 0)
    private fun kg(store: Store) = store.weights.lastOrNull()?.kg ?: 100.0
    private fun age(store: Store) = store.profileAge.takeIf { it in 14..99 } ?: 40
    private fun cm(store: Store) = store.profileHeight.takeIf { it in 120..230 } ?: 180

    /** Grundumsatz nach Mifflin-St Jeor (Mann). */
    fun bmr(store: Store): Double = 10 * kg(store) + 6.25 * cm(store) - 5 * age(store) + 5

    /** kcal pro Minute aus dem Puls (Keytel et al. 2005, Mann). */
    private fun keytel(hr: Int, kg: Double, age: Int) = ((-55.0969 + 0.6309 * hr + 0.1988 * kg + 0.2017 * age) / 4.184).coerceAtLeast(0.0)

    private fun restHr(c: Context, d: LocalDate): Int =
        (HrLog.nightRest(c, d) ?: HrLog.nightRest(c, d.minusDays(1)))?.toInt() ?: 60

    /** Bewegungs-Kalorien aus Pulsminuten zwischen a und b (nur Minuten deutlich über Ruhepuls). */
    private fun activeFromHr(c: Context, store: Store, hr: List<Pair<Long, Int>>, rest: Int): Double {
        val w = kg(store); val a = age(store); val base = bmr(store) / 1440.0
        return hr.filter { it.second >= maxOf(rest + 35, 90) }.sumOf { (keytel(it.second, w, a) - base).coerceAtLeast(0.0) }
    }

    /** Grundumsatz, der heute bis Mitternacht noch dazukommt. */
    fun restOfDay(store: Store): Int {
        val now = java.time.LocalTime.now().toSecondOfDay() / 60
        return (bmr(store) * (1440 - now) / 1440.0).toInt().coerceAtLeast(0)
    }

    /** Verbrauch eines Tages (heute: bis jetzt). */
    fun day(c: Context, store: Store, d: LocalDate, extraHr: List<Pair<Long, Int>> = emptyList()): Burn {
        val z = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val dayStart = d.atStartOfDay(z).toInstant().toEpochMilli()
        val mins = if (d == LocalDate.now()) ((now - dayStart) / 60_000).toInt().coerceIn(1, 1440) else 1440
        val bmr = bmr(store) * mins / 1440.0
        val hr = HrLog.merge(extraHr, HrLog.day(c, d).map { it.first to it.second })
        val hrActive = activeFromHr(c, store, hr, restHr(c, d))
        // Schritte als Untergrenze (falls das Band nicht getragen wurde)
        val stepActive = store.stepsOn(d) * 0.00045 * kg(store)
        val active = maxOf(hrActive, stepActive)
        // Abgeschlossene Tage: Mittelwert aus eigener Rechnung und WHOOP-Tagesverbrauch
        val w = if (d.isBefore(LocalDate.now())) WhoopApi.get(c, d)?.kcal?.takeIf { it > 800 } else null
        val f = if (w != null) ((bmr + active) + w) / 2 / (bmr + active) else 1.0
        return Burn((bmr * f).toInt(), (active * f).toInt(), ((bmr + active) * f).toInt(), hr.size)
    }

    /** Faktor, um unsere Schätzung an den WHOOP-Tagesverbrauch anzugleichen (1.0 = keine Daten). */
    fun whoopFactor(c: Context): Double = 1.0

    /** Nach dem WHOOP-Abruf: Median aus WHOOP-kcal / unsere kcal über abgeschlossene Tage (WHOOP-Tag ≈ Kalendertag). */
    fun learnWhoop(c: Context, store: Store) {
        prefs(c).edit().putFloat("whoopF", 1f).apply()
        val r = (1..21).mapNotNull { i ->
            val d = LocalDate.now().minusDays(i.toLong())
            val w = WhoopApi.get(c, d)?.kcal?.takeIf { it > 800 } ?: return@mapNotNull null
            if (HrLog.day(c, d).size < 600) return@mapNotNull null // nur Tage mit fast durchgehenden Banddaten
            val ours = day(c, store, d).total.takeIf { it > 800 } ?: return@mapNotNull null
            w.toDouble() / ours
        }.sorted()
        val f = if (r.size >= 4) r[r.size / 2].coerceIn(0.85, 1.15) else 1.0
        prefs(c).edit().putFloat("whoopF", f.toFloat()).apply()
    }

    // ------------------------------------------------------------ Wasserverlust bei Touren

    /** Schweiß-Faktor (Liter pro 1000 kcal Bewegung) je nach Außentemperatur. */
    private fun heat(t: Double): Double {
        val pts = listOf(-10.0 to 0.5, 0.0 to 0.6, 10.0 to 0.8, 20.0 to 1.1, 30.0 to 1.5, 40.0 to 1.8)
        if (t <= pts.first().first) return pts.first().second
        pts.zipWithNext().forEach { (p, q) -> if (t <= q.first) return p.second + (q.second - p.second) * (t - p.first) / (q.first - p.first) }
        return pts.last().second
    }

    data class Sweat(val lost: Double, val drink: Double, val tempC: Double?, val kcal: Int)

    /** Wasserverlust einer Tour: aus Pulsminuten der Tour, sonst aus Strecke und Gewicht. */
    fun sweat(c: Context, store: Store, start: Long, end: Long, meters: Double, running: Boolean, tempC: Double?, stroller: Boolean = false): Sweat {
        val d = java.time.Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate()
        val hr = (HrLog.day(c, d) + HrLog.day(c, d.plusDays(1))).filter { it.first in start..end }.map { it.first to it.second }
        val mins = ((end - start) / 60_000).coerceAtLeast(1)
        val w = kg(store); val a = age(store); val base = bmr(store) / 1440.0
        val fromHr = hr.filter { it.second >= 80 }.sumOf { (keytel(it.second, w, a) - base).coerceAtLeast(0.0) }
        val fromDist = meters / 1000 * w * (if (running) 0.95 else 0.55) * (if (stroller) 1.1 else 1.0)
        // Puls ist genauer für die Anstrengung, wird aber auf ein plausibles Band um die Strecken-Schätzung begrenzt
        val kcal = if (hr.size >= mins / 2 && fromDist > 0) fromHr.coerceIn(fromDist * 0.8, fromDist * 1.25) else if (hr.size >= mins / 2) fromHr else maxOf(fromHr, fromDist)
        val t = tempC ?: 10.0
        val lost = (kcal / 1000 * heat(t) + mins / 60.0 * 0.05) * factor(c)
        val drink = (Math.round(lost * 1.25 * 10) / 10.0).coerceAtLeast(0.2)
        return Sweat(lost, drink, tempC, kcal.toInt())
    }

    /** Durchschnittspuls einer Tour aus den eigenen Bandwerten (0 = keine). */
    fun avgHr(c: Context, w: Walk): Int {
        val d = java.time.Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).toLocalDate()
        val hr = (HrLog.day(c, d) + HrLog.day(c, d.plusDays(1))).filter { it.first in w.start..w.end }
        return if (hr.size >= 5) hr.map { it.second }.average().toInt() else 0
    }

    /** Persönliche Schwitzrate (aus Wiegen vor und nach Touren gelernt). */
    fun factor(c: Context) = prefs(c).getFloat("sweatF", 1f).toDouble().coerceIn(0.5, 2.5)

    fun saveTour(c: Context, start: Long, s: Sweat) =
        prefs(c).edit().putString("t_$start", "${s.lost};${s.drink};${s.tempC ?: ""};${s.kcal}").apply()
    /** Gespeicherter Wert einer selbst aufgezeichneten Tour (Start ±15 Min.). */
    fun tour(c: Context, w: Walk): Sweat? {
        val e = prefs(c).all.entries.firstOrNull { (k, _) -> k.startsWith("t_") && kotlin.math.abs((k.drop(2).toLongOrNull() ?: 0L) - w.start) < 15 * 60_000L } ?: return null
        return (e.value as? String)?.split(";")?.takeIf { it.size >= 4 }?.let {
            Sweat(it[0].toDoubleOrNull() ?: return null, it[1].toDoubleOrNull() ?: return null, it[2].toDoubleOrNull(), it[3].toIntOrNull() ?: 0)
        }
    }

    /** Für eine Tour (z. B. in der Tour-Übersicht): gespeicherten Wert nehmen oder nachrechnen. */
    fun tourOrEstimate(c: Context, store: Store, w: Walk): Sweat =
        tour(c, w) ?: sweat(c, store, w.start, w.end, w.distanceM, w.running, Weather.get(c, w.id)?.let { (it.tMin + it.tMax) / 2 }, w.stroller == 1)

    /** Wiegen direkt vor (bis 3 h) und nach (bis 90 Min.) einer Tour → echte Schwitzrate lernen. */
    fun calibrate(c: Context, store: Store, walks: List<Walk>) {
        val p = prefs(c)
        val ws = store.weights
        walks.filter { it.end > System.currentTimeMillis() - 14 * 86_400_000L && !p.getBoolean("cal_${it.id}", false) }.forEach { w ->
            val before = ws.lastOrNull { it.time in (w.start - 3 * 3_600_000L)..w.start } ?: return@forEach
            val after = ws.firstOrNull { it.time in w.end..(w.end + 90 * 60_000L) } ?: return@forEach
            val est = tourOrEstimate(c, store, w).lost / factor(c)
            val real = before.kg - after.kg
            p.edit().putBoolean("cal_${w.id}", true).apply()
            if (est < 0.1 || real !in 0.05..3.0) return@forEach
            val f = (real / est).coerceIn(0.5, 2.5)
            val old = factor(c)
            p.edit().putFloat("sweatF", (old * 0.6 + f * 0.4).toFloat()).apply()
        }
    }

    /** Aktuelle Außentemperatur (Open-Meteo), offline null. */
    fun tempNow(store: Store): Double? = try {
        val home = store.home ?: (48.385 to 9.19)
        val con = URL("https://api.open-meteo.com/v1/forecast?latitude=${home.first}&longitude=${home.second}&current=temperature_2m")
            .openConnection() as HttpURLConnection
        con.connectTimeout = 4000; con.readTimeout = 4000
        JSONObject(con.inputStream.bufferedReader().readText()).getJSONObject("current").getDouble("temperature_2m")
    } catch (_: Exception) { null }

    fun liters(l: Double): String = "%.1f".format(java.util.Locale.GERMANY, l) + " l"
    /** Sprechbar: „einen halben Liter“, „0,3 Liter“ … */
    fun litersSpoken(l: Double): String = when {
        kotlin.math.abs(l - 0.5) < 0.05 -> "einen halben Liter"
        kotlin.math.abs(l - 1.0) < 0.05 -> "einen Liter"
        kotlin.math.abs(l - 1.5) < 0.05 -> "anderthalb Liter"
        else -> "%.1f".format(java.util.Locale.GERMANY, l).replace(",0", "") + " Liter"
    }
}

/**
 * Gegessene Kalorien aus der Familien-App „Die Lehners“ (nur lesen).
 * Liegen in Firestore unter data/users/<Sync-Code>/lehners/meals.
 */
object FamilyFood {
    private const val KEY = "AIzaSyD-pc_cVDkRvFKmc-fibCA6bK98a7pmWMY"
    private const val DB = "https://firestore.googleapis.com/v1/projects/dart5-6abbc/databases/(default)/documents"
    private fun prefs(c: Context) = c.getSharedPreferences("family", 0)

    /** Ein Code für alles: auch der Wiege-Abgleich (Gewicht-Reiter) nutzt ihn. */
    fun code(c: Context): String? = prefs(c).getString("code", null)?.takeIf { it.isNotBlank() } ?: Lehners.code(c).takeIf { it.isNotBlank() }
    fun setCode(c: Context, v: String?) {
        prefs(c).edit().putString("code", v?.trim()?.uppercase() ?: "").remove("member").remove("token").apply()
        if (v != null && Lehners.code(c).isBlank()) Lehners.setCode(c, v)
        if (v == null) Lehners.setCode(c, "")
    }

    /** Zuletzt geholter Wert eines Tages (auch offline). */
    fun cached(c: Context, d: LocalDate): Int? = prefs(c).getInt("k_$d", -1).takeIf { it >= 0 }

    private fun http(url: String, body: String? = null, token: String? = null): String {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 6000; con.readTimeout = 8000
        if (token != null) con.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            con.requestMethod = "POST"; con.doOutput = true
            con.setRequestProperty("Content-Type", "application/json")
            con.outputStream.use { it.write(body.toByteArray()) }
        }
        if (con.responseCode !in 200..299) throw java.io.IOException("HTTP ${con.responseCode}")
        return con.inputStream.bufferedReader().readText()
    }

    private fun token(c: Context): String {
        val p = prefs(c)
        val t = p.getString("token", null); val at = p.getLong("tokenAt", 0)
        if (t != null && System.currentTimeMillis() - at < 50 * 60_000L) return t
        val r = JSONObject(http("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$KEY", "{\"returnSecureToken\":true}"))
        val nt = r.getString("idToken")
        p.edit().putString("token", nt).putLong("tokenAt", System.currentTimeMillis()).apply()
        return nt
    }

    private fun value(v: JSONObject?): Any? = when {
        v == null -> null
        v.has("stringValue") -> v.getString("stringValue")
        v.has("integerValue") -> v.getString("integerValue").toDoubleOrNull()
        v.has("doubleValue") -> v.getDouble("doubleValue")
        v.has("booleanValue") -> v.getBoolean("booleanValue")
        v.has("arrayValue") -> v.getJSONObject("arrayValue").optJSONArray("values")?.let { a -> (0 until a.length()).mapNotNull { value(a.getJSONObject(it)) } } ?: emptyList<Any>()
        else -> null
    }
    private fun num(v: Any?) = when (v) { is Double -> v; is String -> v.replace(',', '.').toDoubleOrNull() ?: 0.0; else -> 0.0 }

    /** Wer bin ich in der Familien-App? (Mitglied mit meinem Vornamen, sonst m1) */
    private fun member(c: Context, store: Store, code: String, tok: String): String {
        prefs(c).getString("member", null)?.let { return it }
        val first = store.profileName.trim().substringBefore(' ').lowercase()
        val q = "{\"structuredQuery\":{\"from\":[{\"collectionId\":\"members\"}],\"select\":{\"fields\":[{\"fieldPath\":\"name\"}]}}}"
        val a = JSONArray(http("$DB/data/users/$code/lehners:runQuery", q, tok))
        var id = "m1"
        for (i in 0 until a.length()) {
            val doc = a.getJSONObject(i).optJSONObject("document") ?: continue
            val name = (value(doc.optJSONObject("fields")?.optJSONObject("name")) as? String ?: "").lowercase()
            if (first.isNotEmpty() && name.startsWith(first)) { id = doc.getString("name").substringAfterLast('/'); break }
        }
        prefs(c).edit().putString("member", id).apply()
        return id
    }

    /** Gegessene kcal eines Tages holen (null = nicht verbunden oder offline ohne Zwischenstand). */
    suspend fun fetch(c: Context, store: Store, d: LocalDate): Int? = withContext(Dispatchers.IO) {
        val code = code(c) ?: return@withContext null
        try {
            val tok = token(c)
            val me = member(c, store, code, tok)
            val q = JSONObject().put("structuredQuery", JSONObject()
                .put("from", JSONArray().put(JSONObject().put("collectionId", "meals")))
                .put("select", JSONObject().put("fields", JSONArray().apply { listOf("kcal", "portion", "members", "kind", "pending").forEach { put(JSONObject().put("fieldPath", it)) } }))
                .put("where", JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", "date"))
                    .put("op", "EQUAL").put("value", JSONObject().put("stringValue", d.toString())))))
            val a = JSONArray(http("$DB/data/users/$code/lehners:runQuery", q.toString(), tok))
            var sum = 0.0; var n = 0
            for (i in 0 until a.length()) {
                val f = a.getJSONObject(i).optJSONObject("document")?.optJSONObject("fields") ?: continue
                val kind = value(f.optJSONObject("kind"))
                if (kind == "drink" || kind == "med" || value(f.optJSONObject("pending")) == true) continue
                val mem = value(f.optJSONObject("members")) as? List<*> ?: continue
                if (me !in mem) continue
                val p = num(value(f.optJSONObject("portion"))).takeIf { it > 0 } ?: 1.0
                sum += num(value(f.optJSONObject("kcal"))) * p; n++
            }
            // kein Eintrag an dem Tag = nicht erfasst (nicht 0 kcal gegessen)
            val k = if (n == 0) -2 else sum.toInt()
            prefs(c).edit().putInt("k_$d", k).apply()
            k.takeIf { it >= 0 }
        } catch (_: Exception) { cached(c, d) }
    }

    /** Verbindung prüfen: gibt es unter dem Code überhaupt Mitglieder? */
    suspend fun test(c: Context, store: Store, code: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val tok = token(c)
            val q = "{\"structuredQuery\":{\"from\":[{\"collectionId\":\"members\"}],\"select\":{\"fields\":[{\"fieldPath\":\"name\"}]},\"limit\":1}}"
            JSONArray(http("$DB/data/users/${code.trim().uppercase()}/lehners:runQuery", q, tok)).let { a -> (0 until a.length()).any { a.getJSONObject(it).has("document") } }
        } catch (_: Exception) { false }
    }
}
