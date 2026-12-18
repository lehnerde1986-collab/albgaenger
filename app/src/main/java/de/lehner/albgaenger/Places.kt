package de.lehner.albgaenger

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max

data class Village(val name: String, val lat: Double, val lon: Double, val color: Long, val radiusM: Double = 700.0)
data class Poi(val name: String, val lat: Double, val lon: Double, val kind: String)

object Places {
    // Die vier Ortsteile von Sonnenbühl (Ortsmitte laut OpenStreetMap)
    val villages = listOf(
        Village("Undingen", 48.39029, 9.18456, 0xFF4285F4),
        Village("Erpfingen", 48.35077, 9.19461, 0xFFEA4335),
        Village("Genkingen", 48.40843, 9.18693, 0xFFFBBC05),
        Village("Willmandingen", 48.38165, 9.15178, 0xFF34A853),
    )

    // Ausflugsziele für den Stempelpass
    val pois = listOf(
        Poi("Bärenhöhle", 48.37087, 9.21520, "cave"),
        Poi("Nebelhöhle", 48.41719, 9.22094, "cave"),
        Poi("Schloss Lichtenstein", 48.40667, 9.25831, "castle"),
        Poi("Traifelberg", 48.40806, 9.27592, "view"),
        Poi("Roßbergturm", 48.41788, 9.14287, "tower"),
        Poi("Wackerstein", 48.43215, 9.21849, "secret"),
    )
    const val SECRET_REVEAL_M = 1000.0

    /** Verbindungen zwischen den Ortsteilen fürs Abzeichen „Rund um Sonnenbühl“. */
    val links = listOf("Undingen" to "Genkingen", "Undingen" to "Willmandingen", "Undingen" to "Erpfingen", "Genkingen" to "Willmandingen")

    const val STAMP_RADIUS_M = 150.0
    const val STAMP_POINTS = 150

    fun cellOf(lat: Double, lon: Double): Long {
        val y = floor(lat / 0.0009).toLong()
        val x = floor(lon / 0.00135).toLong()
        return y * 1_000_000L + x
    }

    /** Alle Kacheln eines Ortsteils (Kreis um die Ortsmitte). */
    private val villageCells: Map<String, Set<Long>> by lazy {
        villages.associate { v ->
            val cells = HashSet<Long>()
            val dLat = v.radiusM / 111_000.0
            val dLon = v.radiusM / (111_000.0 * cos(Math.toRadians(v.lat)))
            var lat = v.lat - dLat
            while (lat <= v.lat + dLat) {
                var lon = v.lon - dLon
                while (lon <= v.lon + dLon) {
                    if (haversine(v.lat to v.lon, lat to lon) <= v.radiusM) cells.add(cellOf(lat, lon))
                    lon += 0.00135 / 2
                }
                lat += 0.0009 / 2
            }
            v.name to cells
        }
    }

    /** Fortschritt pro Ortsteil, nur für Ortsteile, in denen schon gelaufen wurde. */
    fun villageProgress(discovered: Set<Long>): List<Pair<Village, Float>> =
        villages.mapNotNull { v ->
            val all = villageCells[v.name] ?: return@mapNotNull null
            val hit = all.count { it in discovered }
            if (hit == 0) null else v to hit.toFloat() / all.size
        }

    /** Der Ortsteil, der einem Punkt am nächsten liegt (bis 2 km), sonst null. */
    fun nearestVillage(lat: Double, lon: Double): Village? =
        villages.minByOrNull { haversine(it.lat to it.lon, lat to lon) }
            ?.takeIf { haversine(it.lat to it.lon, lat to lon) < 2000 }
}

/** Alles, was sich aus den gezählten Spaziergängen ergibt. */
class Progress(store: Store, walks: List<Walk>, chestTick: Int = 0) {
    val game = walks.filter { store.counts(it) }
    val discovered: Set<Long>
    val stamps: Map<String, Long> // Name -> Zeitpunkt
    val secretRevealed: Boolean
    val linksDone: Set<Pair<String, String>>
    val villages: List<Pair<Village, Float>>
    val walkPoints: Int
    val questPoints: Int
    val points: Int

    init {
        val cells = HashSet<Long>()
        val st = HashMap<String, Long>()
        var near = false
        val links = HashSet<Pair<String, String>>()
        val secret = Places.pois.first { it.kind == "secret" }
        game.filter { it.hasRoute }.sortedBy { it.start }.forEach { w ->
            val r = store.route(w.id)
            if (!near && r.any { haversine(it, secret.lat to secret.lon) <= Places.SECRET_REVEAL_M }) near = true
            val hit = Places.villages.filter { v -> r.any { haversine(it, v.lat to v.lon) <= v.radiusM } }.map { it.name }.toSet()
            Places.links.forEach { l -> if (l.first in hit && l.second in hit) links.add(l) }
            r.forEach { (lat, lon) -> cells.add(Places.cellOf(lat, lon)) }
            Places.pois.forEach { p ->
                if (p.name !in st && r.any { haversine(it, p.lat to p.lon) <= Places.STAMP_RADIUS_M }) st[p.name] = w.start
            }
        }
        discovered = cells
        stamps = st
        secretRevealed = near || secret.name in st
        linksDone = links
        villages = Places.villageProgress(cells)
        walkPoints = game.sumOf { Points.forWalk(it) }
        questPoints = Quests.points(store, walks)
        points = walkPoints + stamps.size * Places.STAMP_POINTS + questPoints
    }

    val strollerKm get() = game.filter { it.stroller == 1 }.sumOf { it.km }

    fun maxStreak(): Int {
        val zone = ZoneId.systemDefault()
        val days = game.map { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }.toSortedSet()
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in days) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            best = max(best, run)
            prev = d
        }
        return best
    }

    private fun hour(w: Walk) = Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).hour

    data class Badge(val name: String, val hint: String, val earned: Boolean, val color: Long, val icon: String)

    fun badges(): List<Badge> {
        val streak = maxStreak()
        val km = game.sumOf { it.km }
        val all4 = Places.villages.all { v -> villages.any { it.first.name == v.name } }
        val list = mutableListOf(
            Badge("Erste Runde", "Den ersten Spaziergang machen", game.isNotEmpty(), 0xFF4285F4, "walk"),
            Badge("10 km Kinderwagen", "10 km mit Kinderwagen", strollerKm >= 10, 0xFFFBBC05, "stroller"),
            Badge("Frühaufsteher", "Vor 7 Uhr losgehen", game.any { hour(it) < 7 }, 0xFFEA4335, "sun"),
            Badge("3 Tage Serie", "3 Tage am Stück draußen", streak >= 3, 0xFFEA4335, "flame"),
            Badge("Ganz Sonnenbühl", "In allen vier Ortsteilen laufen", all4, 0xFF34A853, "home"),
            Badge("Langstrecke", "15 km an einem Stück", game.any { it.km >= 15 }, 0xFF4285F4, "route"),
            Badge("Erster Lauf", "Einmal joggen gehen", game.any { it.running }, 0xFFEA4335, "run"),
            Badge("7 Tage Serie", "Eine Woche jeden Tag draußen", streak >= 7, 0xFFFBBC05, "flame"),
            Badge("Nachtwanderer", "Nach 19 Uhr losgehen", game.any { hour(it) >= 19 }, 0xFF16244A, "moon"),
            Badge("100 km gesamt", "100 km im Spiel gelaufen", km >= 100, 0xFF34A853, "route"),
            Badge("100 km Kinderwagen", "100 km mit Kinderwagen", strollerKm >= 100, 0xFFFBBC05, "stroller"),
            Badge("Stempelsammler", "Alle Ausflugsziele besuchen", stamps.size == Places.pois.size, 0xFF4285F4, "stamp"),
            Badge("25 km Kinderwagen", "25 km mit Kinderwagen", strollerKm >= 25, 0xFFFBBC05, "stroller"),
            Badge("50 km Kinderwagen", "50 km mit Kinderwagen", strollerKm >= 50, 0xFFFBBC05, "stroller"),
            Badge("Kinderwagen-Profi", "10 Touren mit Kinderwagen", game.count { it.stroller == 1 } >= 10, 0xFFFBBC05, "stroller"),
            Badge("Rund um Sonnenbühl", "Alle 4 Verbindungen zwischen den Orten laufen (${linksDone.size}/4)", linksDone.size == Places.links.size, 0xFF34A853, "route"),
            Badge("5 km gejoggt", "Einen Lauf über 5 km", game.any { it.running && it.km >= 5 }, 0xFFFF7A00, "run"),
        )
        return list
    }
}
