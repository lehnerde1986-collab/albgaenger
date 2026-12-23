package de.lehner.albgaenger

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max

data class Village(val name: String, val lat: Double, val lon: Double, val color: Long, val radiusM: Double = 700.0)
/** Ausflugsziel. [osm] = Overpass-Filter, mit dem die App die genaue Lage einmal nachschlägt; [radiusM] = wie nah man kommen muss. */
data class Poi(val name: String, val lat: Double, val lon: Double, val kind: String, val radiusM: Double = 150.0, val osm: String = "")

object Places {
    // Die vier Ortsteile von Sonnenbühl (Ortsmitte laut OpenStreetMap)
    val villages = listOf(
        Village("Undingen", 48.39029, 9.18456, 0xFF00A396),
        Village("Erpfingen", 48.35077, 9.19461, 0xFFE8336A),
        Village("Genkingen", 48.40843, 9.18693, 0xFFD4EC00),
        Village("Willmandingen", 48.38165, 9.15178, 0xFF00C2A8),
    )

    // Ausflugsziele für den Stempelpass
    private val base = listOf(
        Poi("Bärenhöhle", 48.37087, 9.21520, "cave"),
        Poi("Nebelhöhle", 48.41719, 9.22094, "cave"),
        Poi("Schloss Lichtenstein", 48.40667, 9.25831, "castle"),
        Poi("Traifelberg", 48.40806, 9.27592, "view"),
        Poi("Roßbergturm", 48.41788, 9.14287, "tower"),
        Poi("Wackerstein", 48.43215, 9.21849, "secret"),
        // Rund um Münsingen-Dottingen
        Poi("Segelflugplatz Eisberg", 48.4115, 9.4420, "plane", 450.0, "nwr[\"aeroway\"=\"aerodrome\"]"),
        Poi("Georgskirche Dottingen", 48.4395, 9.4460, "church", 120.0, "nwr[\"amenity\"=\"place_of_worship\"]"),
        Poi("Höhnriß-Neuben", 48.4430, 9.4455, "view", 350.0, "nwr[\"name\"~\"Höhnriß\"]"),
        Poi("Burgruine Hohenwittlingen", 48.4630, 9.4400, "castle", 150.0, "nwr[\"name\"~\"Hohenwittlingen\"]"),
        Poi("Schloss Münsingen", 48.4130, 9.4948, "castle", 120.0, "nwr[\"name\"~\"Schloss\"][\"historic\"]"),
        Poi("Beutenlay", 48.4040, 9.4960, "view", 450.0, "nwr[\"name\"~\"Beutenlay\"]"),
        Poi("Biosphärenzentrum", 48.4093, 9.5240, "tower", 150.0, "nwr[\"name\"~\"Biosphärenzentrum\"]"),
        Poi("Altes Lager", 48.4167, 9.5361, "castle", 350.0, "nwr[\"name\"~\"Altes Lager\"]"),
        Poi("Gänsewag", 48.4300, 9.5450, "view", 200.0, "nwr[\"name\"~\"Gänsewag\"]"),
        Poi("Gruorn", 48.4494, 9.5038, "church", 200.0, "nwr[\"name\"~\"Stephanus|Schulhaus\"]"),
    )
    /** Ausflugsziele, mit nachgeschlagener genauer Lage, sobald vorhanden. */
    var pois = base
        private set
    fun applyFixes(fix: Map<String, Pair<Double, Double>>) { pois = base.map { p -> fix[p.name]?.let { p.copy(lat = it.first, lon = it.second) } ?: p } }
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
class Progress(private val store: Store, val walks: List<Walk>, chestTick: Int = 0, from: Long = 0L, private val withPoints: Boolean = true) {
    /** Spaziergänge der aktuellen Runde (für Nebel, Stempel, Orte, Abzeichen-Fortschritt). */
    val game = walks.filter { store.counts(it) && it.end >= from }
    val round = store.round
    /** Pro Tag: neu aus dem Nebel geholte Kacheln (je ca. 100 × 100 m). */
    val newCellsByDay = java.util.TreeMap<LocalDate, Int>()
    /** Pro Tag: Stempel, die an dem Tag dazukamen. */
    val stampsByDay = HashMap<LocalDate, MutableList<String>>()
    val discovered: Set<Long>
    val stamps: Map<String, Long> // Name -> Zeitpunkt
    /** Name -> Spaziergang, mit dem der Stempel geholt wurde. */
    val stampWalk = HashMap<String, String>()
    val secretRevealed: Boolean
    val linksDone: Set<Pair<String, String>>
    val villages: List<Pair<Village, Float>>
    val walkPoints: Int
    val questPoints: Int
    val points: Int
    /** Aufschlüsselung der Punkte (über alle Runden, mit Runden-Bonus). */
    val walkPointsAll: Int
    val stampPoints: Int
    val trainingPoints: Int
    val sleepPoints: Int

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
            val day = Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).toLocalDate()
            var fresh = 0
            r.forEach { (lat, lon) -> if (cells.add(Places.cellOf(lat, lon))) fresh++ }
            if (fresh > 0) newCellsByDay[day] = (newCellsByDay[day] ?: 0) + fresh
            Places.pois.forEach { p ->
                if (p.name !in st && r.any { haversine(it, p.lat to p.lon) <= p.radiusM }) {
                    st[p.name] = w.start
                    stampWalk[p.name] = w.id
                    stampsByDay.getOrPut(day) { mutableListOf() }.add(p.name)
                }
            }
        }
        discovered = cells
        stamps = st
        secretRevealed = near || secret.name in st
        linksDone = links
        villages = Places.villageProgress(cells)
        walkPoints = game.sumOf { Points.forWalk(it) }
        questPoints = if (withPoints) Quests.points(store, walks) else 0
        // Punkte über alle Runden, jede Runde mit ihrem Bonus (Bronze +8 %, Silber +16 % …)
        var wp = 0; var sp = 0
        if (withPoints) store.roundBounds().forEach { (a, b, mult) ->
            val inRound = walks.filter { store.counts(it) && it.end >= a && it.end < b }
            val stampCount = if (a == from) stamps.size else Progress(store, inRound, from = a, withPoints = false).stamps.size
            wp += Math.round(inRound.sumOf { Points.forWalk(it) } * mult).toInt()
            sp += Math.round(stampCount * Places.STAMP_POINTS * mult).toInt()
        }
        walkPointsAll = wp; stampPoints = sp
        trainingPoints = if (withPoints) Training.points(store.context) else 0
        sleepPoints = if (withPoints) Sleep.points(store.context, store.gameStart) else 0
        points = if (!withPoints) 0 else wp + sp + questPoints + trainingPoints + sleepPoints
    }

    // ---------------------------------------------------------------- Gesamtfortschritt der Runde
    /** Nebel: 300 Kacheln (rund 3 km²) machen 100 %. */
    val fogPart get() = (discovered.size / FOG_TARGET.toFloat()).coerceIn(0f, 1f)
    /** Orte: ein Ort gilt bei 60 % seiner Fläche als komplett, alle vier zählen gleich. */
    val villagePart get() = Places.villages.map { v -> ((villages.firstOrNull { it.first.name == v.name }?.second ?: 0f) / VILLAGE_FULL).coerceIn(0f, 1f) }.average().toFloat()
    val stampPart get() = stamps.size / Places.pois.size.toFloat()
    val badgePart get() = badges().let { b -> b.count { it.earned } / b.size.toFloat() }
    val percent by lazy { ((villagePart + stampPart + badgePart) / 3f).coerceIn(0f, 1f) }

    /** Entdecker-Serie: Tage am Stück, an denen neue Wege aus dem Nebel geholt wurden. */
    fun discoveryStreak(): Int {
        var d = LocalDate.now()
        if (d !in newCellsByDay) d = d.minusDays(1)
        var n = 0
        while (d in newCellsByDay) { n++; d = d.minusDays(1) }
        return n
    }

    /** Besuche je Ausflugsziel über alle Runden, höchstens einer pro Tag (für die Sterne über dem Stempel). */
    val visits: Map<String, Int> by lazy {
        val zone = ZoneId.systemDefault()
        val m = HashMap<String, MutableSet<LocalDate>>()
        walks.filter { store.counts(it) && it.hasRoute }.forEach { w ->
            val r = store.route(w.id)
            val d = Instant.ofEpochMilli(w.start).atZone(zone).toLocalDate()
            Places.pois.forEach { p -> if (r.any { haversine(it, p.lat to p.lon) <= p.radiusM }) m.getOrPut(p.name) { mutableSetOf() }.add(d) }
        }
        m.mapValues { it.value.size }
    }

    /** Abzeichen für die Anzeige: einmal verdient, immer behalten – über alle Runden. */
    fun allBadges(): List<Badge> = if (round == 0) badges() else Progress(store, walks, from = 0L, withPoints = false).badges()

    companion object {
        const val FOG_TARGET = 300
        const val VILLAGE_FULL = 0.6f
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
        val trainings = Training.sessions(store.context).count { !it.test }
        val nights = Sleep.nights(store.context)
        val streak = maxStreak()
        val km = game.sumOf { it.km }
        val all4 = Places.villages.all { v -> villages.any { it.first.name == v.name } }
        val list = mutableListOf(
            Badge("Erste Runde", "Den ersten Spaziergang machen", game.isNotEmpty(), 0xFF00A396, "walk"),
            Badge("10 km Kinderwagen", "10 km mit Kinderwagen", strollerKm >= 10, 0xFFD4EC00, "stroller"),
            Badge("Frühaufsteher", "Vor 7 Uhr losgehen", game.any { hour(it) < 7 }, 0xFFE8336A, "sun"),
            Badge("3 Tage Serie", "3 Tage am Stück draußen", streak >= 3, 0xFFE8336A, "flame"),
            Badge("Ganz Sonnenbühl", "In allen vier Ortsteilen laufen", all4, 0xFF00C2A8, "home"),
            Badge("Langstrecke", "15 km an einem Stück", game.any { it.km >= 15 }, 0xFF00A396, "route"),
            Badge("Erster Lauf", "Einmal joggen gehen", game.any { it.running }, 0xFFE8336A, "run"),
            Badge("7 Tage Serie", "Eine Woche jeden Tag draußen", streak >= 7, 0xFFD4EC00, "flame"),
            Badge("Nachtwanderer", "Nach 19 Uhr losgehen", game.any { hour(it) >= 19 }, 0xFF16244A, "moon"),
            Badge("100 km gesamt", "100 km im Spiel gelaufen", km >= 100, 0xFF00C2A8, "route"),
            Badge("100 km Kinderwagen", "100 km mit Kinderwagen", strollerKm >= 100, 0xFFD4EC00, "stroller"),
            Badge("Stempelsammler", "Alle Ausflugsziele besuchen", stamps.size == Places.pois.size, 0xFF00A396, "stamp"),
            Badge("25 km Kinderwagen", "25 km mit Kinderwagen", strollerKm >= 25, 0xFFD4EC00, "stroller"),
            Badge("50 km Kinderwagen", "50 km mit Kinderwagen", strollerKm >= 50, 0xFFD4EC00, "stroller"),
            Badge("Kinderwagen-Profi", "10 Touren mit Kinderwagen", game.count { it.stroller == 1 } >= 10, 0xFFD4EC00, "stroller"),
            Badge("Rund um Sonnenbühl", "Alle 4 Verbindungen zwischen den Orten laufen (${linksDone.size}/4)", linksDone.size == Places.links.size, 0xFF00C2A8, "route"),
            Badge("5 km gejoggt", "Einen Lauf über 5 km", game.any { it.running && it.km >= 5 }, 0xFF8E44FF, "run"),
            Badge("Erstes Training", "Ein Krafttraining machen", trainings >= 1, 0xFFE8336A, "flame"),
            Badge("Echter Liegestütz", "Liegestütze auf Stufe „Normal“", Training.level(store.context, "push") >= 3, 0xFF00A396, "run"),
            Badge("1 Minute Plank", "Plank-Stufe „Unterarm · 60 s“", Training.level(store.context, "plank") >= 3, 0xFFE8336A, "flame"),
            Badge("10 Trainings", "Zehnmal Krafttraining", trainings >= 10, 0xFF00C2A8, "flame"),
            Badge("Ausgeschlafen", "7 Nächte am Stück im Schlafziel", Sleep.maxStreak(nights) >= 7, 0xFF6D4AFF, "bed"),
            Badge("Uhrwerk", "5 Abende am Stück zur gleichen Zeit ins Bett (±30 min)", Sleep.clockwork(nights), 0xFF2F80ED, "clock"),
            Badge("Tiefseetaucher", "Über 1:30 h Tiefschlaf in einer Nacht", nights.any { it.deep >= 90 }, 0xFF00A3A3, "wave"),
            Badge("Papa-Nacht überstanden", "4× oder öfter wach und trotzdem über 7 h geschlafen", nights.any { it.wakeups >= 4 && it.asleep >= 420 }, 0xFF8E44FF, "moon"),
            Badge("Schlaf + Schritte", "Am selben Tag Schlafziel und Schrittziel", nights.any { Sleep.inGoal(it) && store.stepsOn(it.date) >= store.goalOn(it.date) }, 0xFFFF5A5F, "flame"),
        )
        return list
    }
}
