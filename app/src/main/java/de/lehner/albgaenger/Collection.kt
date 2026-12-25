package de.lehner.albgaenger

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

// ================================================================ Stufen (Bronze … Diamant) und Sterne

object BadgeTier {
    val names = listOf("Bronze", "Silber", "Gold", "Platin", "Diamant")
    /** Metallring außen: hell, mittel, dunkel. */
    val metal = listOf(
        Triple(Color(0xFFF2C9A0), Color(0xFFC98A4B), Color(0xFF8A5526)),
        Triple(Color(0xFFF4F8FA), Color(0xFFB8C4CC), Color(0xFF6E7E88)),
        Triple(Color(0xFFFFF1A8), Color(0xFFF2C230), Color(0xFFA87C00)),
        Triple(Color(0xFFE8FFFC), Color(0xFF9FE8E0), Color(0xFF2E8C88)),
        Triple(Color(0xFFF3EAFF), Color(0xFFC9A8FF), Color(0xFF6A2FD0)),
    )
    /** Neon-Kern je Stufe: Orange, Cyan, Gelb, Mint, Lila-Pink. */
    val neon = listOf(
        listOf(Color(0xFFFF8A3D), Color(0xFFFF4FB0)),
        listOf(Color(0xFF2EE6FF), Color(0xFF00A396)),
        listOf(Color(0xFFE6FF2E), Color(0xFFFFC93D)),
        listOf(Color(0xFF00F5C8), Color(0xFF00A396)),
        listOf(Color(0xFF8E44FF), Color(0xFFFF4FB0)),
    )
    val text = listOf(Color.White, Ink, Ink, Ink, Color.White)
    fun argb(c: Color): Long {
        val a = (c.alpha * 255).toInt(); val r = (c.red * 255).toInt(); val g = (c.green * 255).toInt(); val b = (c.blue * 255).toInt()
        return (a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }
}

/**
 * Stand eines gestuften Abzeichens. tier = -1 heißt noch nicht geschafft.
 * [need] = wie viele es für den nächsten Schritt (Stufe oder Stern) insgesamt braucht, [from] = wo der aktuelle Schritt begann.
 */
data class TierState(val tier: Int, val stars: Int, val count: Int, val from: Int, val need: Int) {
    val earned get() = tier >= 0
    val fraction get() = if (need <= from) 1f else ((count - from).toFloat() / (need - from)).coerceIn(0f, 1f)
    val key get() = tier * 1000 + stars
    val tierName get() = if (tier < 0) "offen" else BadgeTier.names[tier]
    fun nextText(unit: String = "×"): String = when {
        tier < 0 -> "noch ${need - count}$unit bis Bronze"
        tier < 4 -> "noch ${need - count}$unit bis ${BadgeTier.names[tier + 1]}"
        else -> "noch ${need - count}$unit bis zum nächsten Stern"
    }

    companion object {
        /** Stufen bei [steps] (5 Werte), danach alle [starEvery] ein Stern. */
        fun of(count: Int, steps: IntArray, starEvery: Int): TierState {
            var tier = -1
            for (i in steps.indices) if (count >= steps[i]) tier = i
            if (tier < 4) {
                val from = if (tier < 0) 0 else steps[tier]
                return TierState(tier, 0, count, from, steps[tier + 1])
            }
            val stars = (count - steps[4]) / starEvery
            val from = steps[4] + stars * starEvery
            return TierState(4, stars, count, from, from + starEvery)
        }
        /** Für Prozent-Abzeichen (Straßen eines Ortsteils): 10 / 25 / 50 / 75 / 95 %. */
        fun ofPercent(pct: Int): TierState {
            val steps = intArrayOf(10, 25, 50, 75, 95)
            var tier = -1
            for (i in steps.indices) if (pct >= steps[i]) tier = i
            val from = if (tier < 0) 0 else steps[tier]
            val need = if (tier < 4) steps[tier + 1] else 100
            return TierState(tier, 0, pct, from, need)
        }
    }
}

// ================================================================ Strecken-Abzeichen

object Distances {
    val kms = listOf(5, 10, 15, 20, 25, 30, 35, 40, 50)

    /** Großzügige Staffel: kurze Strecken brauchen mehr Wiederholungen, lange fast keine. */
    fun rule(km: Int): Pair<IntArray, Int> = when (km) {
        5 -> intArrayOf(1, 3, 8, 15, 25) to 5
        10 -> intArrayOf(1, 2, 4, 8, 13) to 4
        15 -> intArrayOf(1, 2, 3, 5, 8) to 3
        20 -> intArrayOf(1, 2, 3, 4, 6) to 2
        else -> intArrayOf(1, 2, 3, 4, 5) to 1
    }

    /** Wie oft eine Strecke geschafft wurde – eine lange Tour zählt für alle kürzeren mit. */
    fun count(walks: List<Walk>, km: Int) = walks.count { it.km >= km - 0.05 }

    fun state(walks: List<Walk>, km: Int): TierState { val (s, e) = rule(km); return TierState.of(count(walks, km), s, e) }

    /** Alle geschafften Strecken plus die nächste noch offene. */
    fun visible(walks: List<Walk>): List<Pair<Int, TierState>> {
        val all = kms.map { it to state(walks, it) }
        val firstOpen = all.indexOfFirst { !it.second.earned }
        return if (firstOpen < 0) all else all.take(firstOpen + 1)
    }
}

// ================================================================ Wetter zur Tourzeit (Open-Meteo, ohne Schlüssel)

object Weather {
    data class W(val rain: Boolean, val snow: Boolean, val tMin: Double, val tMax: Double, val fog: Boolean, val gust: Double)

    data class Kind(val key: String, val name: String, val hint: String, val icon: String, val test: (W) -> Boolean)
    val kinds = listOf(
        Kind("rain", "Regenläufer", "Tour bei Regen", "🌧️") { it.rain && !it.snow },
        Kind("snow", "Schneestapfer", "Tour bei Schneefall", "❄️") { it.snow },
        Kind("frost", "Frostbeule", "Tour bei −5 °C oder kälter", "🥶") { it.tMin <= -5.0 },
        Kind("heat", "Hitzefrei? Nö!", "Tour bei 27 °C oder mehr", "☀️") { it.tMax >= 27.0 },
        Kind("fog", "Nebelgänger", "Tour im Nebel", "🌫️") { it.fog },
        Kind("storm", "Sturmläufer", "Tour bei Böen ab 50 km/h", "💨") { it.gust >= 50.0 },
    )
    private val steps = intArrayOf(1, 3, 6, 10, 15)

    private fun prefs(c: Context) = c.getSharedPreferences("weather", 0)

    fun get(c: Context, id: String): W? = prefs(c).getString(id, null)?.split(";")?.takeIf { it.size >= 6 }?.let {
        W(it[0] == "1", it[1] == "1", it[2].toDouble(), it[3].toDouble(), it[4] == "1", it[5].toDouble())
    }

    fun states(c: Context, walks: List<Walk>): List<Pair<Kind, TierState>> {
        val ws = walks.mapNotNull { get(c, it.id) }
        return kinds.map { k -> k to TierState.of(ws.count(k.test), steps, 5) }
    }

    /** Holt das Wetter für alle Touren, die noch keins haben. Läuft still im Hintergrund. */
    suspend fun fetch(c: Context, store: Store, walks: List<Walk>) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val todo = walks.filter { get(c, it.id) == null && it.end < now - 2 * 3_600_000L }
        if (todo.isEmpty()) return@withContext
        val home = store.home ?: (48.385 to 9.19)
        val zone = ZoneId.of("UTC")
        val first = Instant.ofEpochMilli(todo.minOf { it.start }).atZone(zone).toLocalDate()
        val last = Instant.ofEpochMilli(todo.maxOf { it.end }).atZone(zone).toLocalDate()
        val hours = HashMap<Long, DoubleArray>() // Stunde -> temp, niederschlag, schnee, code, böe
        val vars = "temperature_2m,precipitation,snowfall,weather_code,wind_gusts_10m"
        val recentFrom = LocalDate.now(zone).minusDays(85)
        try {
            if (first.isBefore(recentFrom)) {
                val end = minOf(last, LocalDate.now(zone).minusDays(6))
                read(URL("https://archive-api.open-meteo.com/v1/archive?latitude=${home.first}&longitude=${home.second}" +
                    "&start_date=$first&end_date=$end&hourly=$vars&timezone=UTC"), hours)
            }
            if (!last.isBefore(recentFrom.minusDays(5)))
                read(URL("https://api.open-meteo.com/v1/forecast?latitude=${home.first}&longitude=${home.second}" +
                    "&past_days=92&forecast_days=1&hourly=$vars&timezone=UTC"), hours)
        } catch (_: Exception) { }
        if (hours.isEmpty()) return@withContext
        val ed = prefs(c).edit()
        todo.forEach { w ->
            val a = w.start / 3_600_000L; val b = w.end / 3_600_000L
            val hs = (a..b).mapNotNull { hours[it] }
            if (hs.isEmpty()) return@forEach
            val rain = hs.any { it[1] >= 0.2 && it[0] > 0.5 } || hs.any { it[3].toInt() in 51..67 || it[3].toInt() in 80..82 }
            val snow = hs.any { it[2] > 0.0 } || hs.any { it[3].toInt() in 71..77 || it[3].toInt() in 85..86 }
            val fog = hs.any { it[3].toInt() == 45 || it[3].toInt() == 48 }
            fun b(x: Boolean) = if (x) "1" else "0"
            ed.putString(w.id, listOf(b(rain), b(snow), hs.minOf { it[0] }, hs.maxOf { it[0] }, b(fog), hs.maxOf { it[4] }).joinToString(";"))
        }
        ed.apply()
        Collection.tick++
    }

    private fun read(url: URL, into: HashMap<Long, DoubleArray>) {
        val js = JSONObject(Net.get(url) ?: return)
        val h = js.optJSONObject("hourly") ?: return
        val t = h.getJSONArray("time"); val temp = h.getJSONArray("temperature_2m"); val pr = h.getJSONArray("precipitation")
        val sn = h.getJSONArray("snowfall"); val code = h.getJSONArray("weather_code"); val gust = h.getJSONArray("wind_gusts_10m")
        for (i in 0 until t.length()) {
            if (temp.isNull(i)) continue
            val hour = java.time.LocalDateTime.parse(t.getString(i)).toEpochSecond(java.time.ZoneOffset.UTC) / 3600
            into[hour] = doubleArrayOf(temp.optDouble(i, 0.0), pr.optDouble(i, 0.0), sn.optDouble(i, 0.0), code.optDouble(i, 0.0), gust.optDouble(i, 0.0))
        }
    }
}

object Net {
    /** JSON senden (POST oder PATCH), optional mit Anmeldung. */
    fun json(url: URL, body: String, auth: String? = null, method: String = "POST"): String? = try {
        val con = url.openConnection() as HttpURLConnection
        con.connectTimeout = 15_000; con.readTimeout = 60_000
        if (method == "PATCH") { con.requestMethod = "POST"; con.setRequestProperty("X-HTTP-Method-Override", "PATCH") } else con.requestMethod = method
        con.doOutput = true
        con.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        if (auth != null) con.setRequestProperty("Authorization", auth)
        con.outputStream.use { it.write(body.toByteArray()) }
        if (con.responseCode in 200..299) con.inputStream.bufferedReader().use { it.readText() } else null
    } catch (_: Exception) { null }

    fun get(url: URL, body: String? = null): String? = try {
        val con = url.openConnection() as HttpURLConnection
        con.connectTimeout = 20_000; con.readTimeout = 90_000
        con.setRequestProperty("User-Agent", "Albgaenger/1.0 (private Android-App)")
        if (body != null) {
            con.requestMethod = "POST"; con.doOutput = true
            con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            con.outputStream.use { it.write(("data=" + URLEncoder.encode(body, "UTF-8")).toByteArray()) }
        }
        if (con.responseCode in 200..299) con.inputStream.bufferedReader().use { it.readText() } else null
    } catch (_: Exception) { null }
}

// ================================================================ Orte: Gemeinden und Ortsteile im 15-km-Kreis

object Orte {
    const val RADIUS_M = 15_000
    private val servers = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter",
        "https://overpass.private.coffee/api/interpreter")

    data class Ort(val id: Long, val name: String, val lat: Double, val lon: Double, val gemeinde: String)
    data class Gemeinde(val name: String, val orte: List<Ort>)
    /** Ergebnis je Ortsteil: durchquert? Wie viel Prozent der Straßen gelaufen? null = noch nie in der Nähe. */
    data class OrtState(val ort: Ort, val crossed: Boolean, val pct: Int, val near: Boolean) { val tier get() = TierState.ofPercent(pct) }

    var result by mutableStateOf<Map<Long, OrtState>>(emptyMap())
    var index by mutableStateOf<List<Gemeinde>>(emptyList())
    var loading by mutableStateOf(false)

    private fun dir(c: Context) = File(c.filesDir, "orte").also { it.mkdirs() }

    /** Alle Orte aus allen bisherigen Startpunkten (die Sammlung wird nur größer). */
    fun loadIndex(c: Context): List<Gemeinde> {
        val f = File(dir(c), "index.json")
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val g = arr.getJSONObject(i); val os = g.getJSONArray("orte")
                Gemeinde(g.getString("name"), (0 until os.length()).map { j ->
                    val o = os.getJSONObject(j); Ort(o.getLong("id"), o.getString("name"), o.getDouble("lat"), o.getDouble("lon"), g.getString("name"))
                })
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun saveIndex(c: Context, list: List<Gemeinde>) {
        val arr = JSONArray()
        list.forEach { g ->
            arr.put(JSONObject().put("name", g.name).put("orte", JSONArray().also { a ->
                g.orte.forEach { o -> a.put(JSONObject().put("id", o.id).put("name", o.name).put("lat", o.lat).put("lon", o.lon)) }
            }))
        }
        File(dir(c), "index.json").writeText(arr.toString())
    }

    private fun overpass(q: String): String? {
        for (s in servers) { Net.get(URL(s), q)?.let { if (it.trimStart().startsWith("{")) return it } }
        return null
    }

    /** Lädt die Orte rund um den Startpunkt (einmal je Startpunkt) und fügt sie der Sammlung hinzu. */
    private fun ensureIndex(c: Context, home: Pair<Double, Double>): List<Gemeinde> {
        val key = "%.2f,%.2f".format(java.util.Locale.US, home.first, home.second)
        val p = c.getSharedPreferences("orte", 0)
        val have = loadIndex(c)
        if (p.getStringSet("homes", emptySet())!!.contains(key) && have.isNotEmpty()) return have
        val q = """[out:json][timeout:90];
            rel(around:$RADIUS_M,${home.first},${home.second})["boundary"="administrative"]["admin_level"="8"]->.g;
            foreach.g->.r(.r out tags; .r map_to_area->.a; node(area.a)["place"~"^(town|village|suburb)$"]; out;);"""
        val txt = overpass(q) ?: return have
        val els = JSONObject(txt).optJSONArray("elements") ?: return have
        val found = LinkedHashMap<String, MutableList<Ort>>()
        var cur = ""
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: continue
            val name = tags.optString("name")
            if (e.getString("type") == "relation") { cur = name.removePrefix("Stadt ").removePrefix("Gemeinde "); found.getOrPut(cur) { mutableListOf() } }
            else if (cur.isNotEmpty() && name.isNotEmpty()) found.getOrPut(cur) { mutableListOf() }.add(Ort(e.getLong("id"), name, e.getDouble("lat"), e.getDouble("lon"), cur))
        }
        val merged = LinkedHashMap<String, Gemeinde>()
        have.forEach { merged[it.name] = it }
        found.forEach { (g, os) ->
            if (os.isEmpty()) return@forEach
            val old = merged[g]?.orte.orEmpty()
            merged[g] = Gemeinde(g, (old + os).distinctBy { it.id })
        }
        val list = merged.values.toList()
        saveIndex(c, list)
        p.edit().putStringSet("homes", p.getStringSet("homes", emptySet())!! + key).apply()
        return list
    }

    /** Bebauung (Wohngebiete) und Straßen eines Ortsteils, einmal geladen und gespeichert. */
    private class Detail(val polys: List<List<Pair<Double, Double>>>, val streets: List<Pair<Double, Double>>)

    private fun detail(c: Context, o: Ort, all: List<Ort>): Detail? {
        val f = File(dir(c), "o${o.id}.json")
        val txt = if (f.exists()) f.readText() else {
            val q = """[out:json][timeout:90];
                way(around:1500,${o.lat},${o.lon})["landuse"="residential"]; out geom;
                way(around:1500,${o.lat},${o.lon})["highway"~"^(residential|living_street|unclassified|tertiary|secondary|primary|pedestrian|service|footway)$"]; out geom;"""
            (overpass(q) ?: return null).also { t ->
                if ((JSONObject(t).optJSONArray("elements")?.length() ?: 0) > 0) f.writeText(t)
            }
        }
        val els = try { JSONObject(txt).getJSONArray("elements") } catch (_: Exception) { return null }
        val polys = mutableListOf<List<Pair<Double, Double>>>()
        val lines = mutableListOf<List<Pair<Double, Double>>>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            val g = e.optJSONArray("geometry") ?: continue
            val pts = (0 until g.length()).map { g.getJSONObject(it).let { p -> p.getDouble("lat") to p.getDouble("lon") } }
            if (pts.size < 2) continue
            val tags = e.optJSONObject("tags")
            if (tags?.optString("landuse") == "residential") {
                val cLat = pts.map { it.first }.average(); val cLon = pts.map { it.second }.average()
                val nearest = all.minByOrNull { haversine(it.lat to it.lon, cLat to cLon) }
                if (nearest?.id == o.id && pts.size >= 3) polys += pts
            } else lines += pts
        }
        if (polys.isEmpty()) polys += circle(o.lat, o.lon, 450.0)
        // Straßen alle ~25 m abtasten, nur was in der Bebauung liegt
        val samples = ArrayList<Pair<Double, Double>>()
        lines.forEach { l ->
            for (k in 0 until l.size - 1) {
                val a = l[k]; val b = l[k + 1]
                val d = haversine(a, b); val n = max(1, (d / 25).toInt())
                for (s in 0 until n) {
                    val t = s.toDouble() / n
                    val p = (a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t)
                    if (polys.any { inside(p, it) }) samples += p
                }
            }
        }
        return Detail(polys, samples)
    }

    private fun circle(lat: Double, lon: Double, r: Double): List<Pair<Double, Double>> = (0 until 24).map {
        val a = it / 24.0 * 2 * Math.PI
        (lat + r / 111_000.0 * Math.sin(a)) to (lon + r / (111_000.0 * cos(Math.toRadians(lat))) * Math.cos(a))
    }

    private fun inside(p: Pair<Double, Double>, poly: List<Pair<Double, Double>>): Boolean {
        var c = false; var j = poly.size - 1
        for (i in poly.indices) {
            val (yi, xi) = poly[i]; val (yj, xj) = poly[j]
            if ((yi > p.first) != (yj > p.first) && p.second < (xj - xi) * (p.first - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    private fun cell(p: Pair<Double, Double>) = floor(p.first / 0.0003).toLong() * 10_000_000L + floor(p.second / 0.00045).toLong()

    /** Alles berechnen. Lädt fehlende Daten aus dem Netz (nur für Orte, in deren Nähe schon gelaufen wurde). */
    suspend fun refresh(c: Context, store: Store, walks: List<Walk>) = withContext(Dispatchers.IO) {
        if (loading) return@withContext
        loading = true
        try {
            val home = store.home ?: homePoint(store, walks) ?: (48.39 to 9.18)
            index = loadIndex(c).ifEmpty { emptyList() }
            index = ensureIndex(c, home)
            val all = index.flatMap { it.orte }
            val routes = walks.filter { it.hasRoute }.map { store.route(it.id) }.filter { it.size > 1 }
            // Raster aller Routenpunkte für die Straßen-Abdeckung
            val grid = HashSet<Long>()
            routes.forEach { r -> r.forEach { p -> grid += cell(p) } }
            val out = HashMap<Long, OrtState>()
            all.forEach { o ->
                val near = routes.any { r -> r.any { haversine(it, o.lat to o.lon) < 1500 } }
                if (!near) { out[o.id] = OrtState(o, false, 0, false); return@forEach }
                val d = detail(c, o, all) ?: run { out[o.id] = OrtState(o, false, 0, true); return@forEach }
                // Durchquert: eine Tour, deren Punkte im Ort mindestens die halbe Ortsausdehnung abdecken
                val allPts = d.polys.flatten()
                val span = hypot((allPts.maxOf { it.first } - allPts.minOf { it.first }) * 111_000.0,
                    (allPts.maxOf { it.second } - allPts.minOf { it.second }) * 111_000.0 * cos(Math.toRadians(o.lat)))
                val crossed = routes.any { r ->
                    val ins = r.filter { p -> d.polys.any { inside(p, it) } }
                    ins.size > 3 && hypot((ins.maxOf { it.first } - ins.minOf { it.first }) * 111_000.0,
                        (ins.maxOf { it.second } - ins.minOf { it.second }) * 111_000.0 * cos(Math.toRadians(o.lat))) >= span * 0.5
                }
                val pct = if (d.streets.isEmpty()) 0 else {
                    val hit = d.streets.count { s ->
                        val k = cell(s)
                        (-1..1).any { dy -> (-1..1).any { dx -> (k + dy * 10_000_000L + dx) in grid } }
                    }
                    (hit * 100 / d.streets.size)
                }
                out[o.id] = OrtState(o, crossed, pct, true)
            }
            result = out
            Collection.tick++
        } catch (_: Exception) { } finally { loading = false }
    }
}

// ================================================================ Titel unter dem Namen

object Titles {
    data class T(val name: String, val hint: String, val earned: Boolean)

    fun all(store: Store, walks: List<Walk>, progress: Progress): List<T> {
        val zone = ZoneId.systemDefault()
        fun hour(w: Walk) = Instant.ofEpochMilli(w.start).atZone(zone).hour
        val km = walks.sumOf { it.km }
        val weather = Weather.states(store.context, walks).associate { it.first.key to it.second.count }
        val gemeinden = Orte.index.count { g -> g.orte.isNotEmpty() && g.orte.all { Orte.result[it.id]?.crossed == true } }
        return listOf(
            T("Albgänger", "Immer dabei", true),
            T("Frühaufsteher", "5 Touren vor 7 Uhr", walks.count { hour(it) < 7 } >= 5),
            T("Nachtwanderer", "5 Touren ab 19 Uhr", walks.count { hour(it) >= 19 } >= 5),
            T("Kinderwagen-Profi", "50 km mit Kinderwagen", walks.filter { it.stroller == 1 }.sumOf { it.km } >= 50),
            T("Langstreckler", "Eine Tour über 20 km", walks.any { it.km >= 20 }),
            T("Kilometerfresser", "500 km insgesamt", km >= 500),
            T("Feldweg-König", "50 Touren", walks.size >= 50),
            T("Serienheld", "30 Tage am Stück Tagesziel", store.streak(walks) >= 30),
            T("Ortskundiger", "Einen ganzen Gemeinde-Stempel holen", gemeinden >= 1),
            T("Gipfelstürmer", "Alle Ausflugsziele gestempelt", progress.stamps.size == Places.pois.size),
            T("Regenläufer", "3 Touren bei Regen", (weather["rain"] ?: 0) >= 3),
            T("Schneestapfer", "3 Touren bei Schnee", (weather["snow"] ?: 0) >= 3),
            T("Nebelgänger", "3 Touren im Nebel", (weather["fog"] ?: 0) >= 3),
        )
    }

    fun selected(c: Context) = c.getSharedPreferences("titles", 0).getString("sel", "Albgänger")!!
    fun select(c: Context, name: String) { c.getSharedPreferences("titles", 0).edit().putString("sel", name).apply(); Collection.tick++ }
}

// ================================================================ Alles zusammen (für Feiern und Zähler)

object Collection {
    var tick by mutableIntStateOf(0)

    data class Entry(val key: String, val name: String, val sub: String, val state: TierState, val icon: String)

    /** Alle gestuften Abzeichen mit ihrem Stand. */
    fun entries(store: Store, walks: List<Walk>): List<Entry> {
        val out = mutableListOf<Entry>()
        Distances.kms.forEach { km -> out += Entry("D$km", "$km km", "Touren ab $km km", Distances.state(walks, km), "route") }
        Weather.states(store.context, walks).forEach { (k, s) -> out += Entry("W${k.key}", k.name, k.hint, s, "sun") }
        Orte.result.values.forEach { o ->
            if (o.crossed) out += Entry("O${o.ort.id}", o.ort.name, "Ortsteil durchquert", TierState(maxOf(0, o.tier.tier), 0, o.pct, 0, 0), "home")
        }
        Orte.index.forEach { g ->
            if (g.orte.isNotEmpty() && g.orte.all { Orte.result[it.id]?.crossed == true })
                out += Entry("G${g.name}", g.name, "Alle Ortsteile durchquert", TierState(4, 0, 1, 0, 0), "home")
        }
        out += WeighCoach.badges(store.context, store)
        return out
    }

    fun earnedCount(store: Store, walks: List<Walk>) = entries(store, walks).count { it.state.earned }
}

// ================================================================ Genaue Lage der Ausflugsziele (einmal nachschlagen)

object PoiFix {
    private fun prefs(c: Context) = c.getSharedPreferences("poifix", 0)

    fun load(c: Context) {
        val m = prefs(c).all.mapNotNull { (k, v) -> (v as? String)?.split(",")?.takeIf { it.size == 2 }?.let { k to (it[0].toDouble() to it[1].toDouble()) } }.toMap()
        Places.applyFixes(m)
    }

    suspend fun resolve(c: Context) = withContext(Dispatchers.IO) {
        val p = prefs(c)
        var changed = false
        Places.pois.filter { it.osm.isNotEmpty() && !p.contains(it.name) && !p.contains("tried:" + it.name) }.forEach { poi ->
            val q = "[out:json][timeout:30];${poi.osm}(around:3000,${poi.lat},${poi.lon});out center 5;"
            val txt = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")
                .firstNotNullOfOrNull { Net.get(URL(it), q)?.takeIf { t -> t.trimStart().startsWith("{") } }
            if (txt == null) return@forEach // später nochmal versuchen
            val els = JSONObject(txt).optJSONArray("elements")
            val best = (0 until (els?.length() ?: 0)).mapNotNull { i ->
                val e = els!!.getJSONObject(i)
                val la = e.optDouble("lat", e.optJSONObject("center")?.optDouble("lat") ?: Double.NaN)
                val lo = e.optDouble("lon", e.optJSONObject("center")?.optDouble("lon") ?: Double.NaN)
                if (la.isNaN() || lo.isNaN()) null else la to lo
            }.minByOrNull { haversine(it, poi.lat to poi.lon) }
            if (best != null) { p.edit().putString(poi.name, "${best.first},${best.second}").apply(); changed = true }
            else p.edit().putBoolean("tried:" + poi.name, true).apply()
        }
        if (changed) { load(c); Collection.tick++ }
    }
}
