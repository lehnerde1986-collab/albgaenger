package de.lehner.albgaenger

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.min

/**
 * Wochenquests: Jeden Montag drei Aufgaben. Machbar, aber nicht geschenkt.
 * Jede geschaffte Aufgabe bringt 50 Punkte, die volle Truhe nochmal 150.
 */
object Quests {
    const val QUEST_POINTS = 50
    const val CHEST_POINTS = 150

    data class State(val title: String, val value: Double, val target: Double, val label: String) {
        val done get() = value >= target
        val fraction get() = min(1.0, if (target <= 0) 1.0 else value / target).toFloat()
    }

    private class Def(val id: Int, val title: String, val target: Double, val fmt: (Double, Double) -> String, val calc: (Ctx) -> Double)

    private class Ctx(val week: List<Walk>, val newCells: Int, val villagesHit: Int, val zone: ZoneId, val trainings: Int = 0, val levelUps: Int = 0, val early: Int = 0)

    private fun km(v: Double, t: Double) = "%.1f von %.0f km".format(Locale.GERMANY, min(v, t), t)
    private fun count(v: Double, t: Double) = "${min(v, t).toInt()} von ${t.toInt()}"

    private val pool = listOf(
        Def(0, "25 km in dieser Woche", 25.0, ::km) { c -> c.week.sumOf { it.km } },
        Def(1, "3 Touren über 5 km", 3.0, ::count) { c -> c.week.count { it.km >= 5 }.toDouble() },
        Def(2, "Eine Tour über 10 km", 1.0, ::count) { c -> c.week.count { it.km >= 10 }.toDouble() },
        Def(3, "15 km mit Kinderwagen", 15.0, ::km) { c -> c.week.filter { it.stroller == 1 }.sumOf { it.km } },
        Def(4, "An 4 Tagen draußen", 4.0, ::count) { c ->
            c.week.map { Instant.ofEpochMilli(it.start).atZone(c.zone).toLocalDate() }.toSet().size.toDouble()
        },
        Def(5, "30 neue Wegstücke laufen (je ca. 100 m)", 30.0, ::count) { c -> c.newCells.toDouble() },
        Def(6, "In 2 Ortsteilen unterwegs", 2.0, ::count) { c -> c.villagesHit.toDouble() },
        Def(7, "40.000 Schritte auf Touren", 40000.0, { v, t -> "%,d von %,d".format(Locale.GERMANY, min(v, t).toLong(), t.toLong()) }) { c ->
            c.week.sumOf { it.steps }.toDouble()
        },
        Def(8, "Einmal vor 9 Uhr losgehen", 1.0, ::count) { c ->
            c.week.count { Instant.ofEpochMilli(it.start).atZone(c.zone).hour < 9 }.toDouble()
        },
        Def(9, "Zwei Tage hintereinander raus", 2.0, ::count) { c ->
            val days = c.week.map { Instant.ofEpochMilli(it.start).atZone(c.zone).toLocalDate() }.toSortedSet()
            var best = if (days.isEmpty()) 0 else 1
            var run = 1
            var prev: LocalDate? = null
            for (d in days) { run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1; best = maxOf(best, run); prev = d }
            best.toDouble()
        },
        Def(10, "2 Krafttrainings machen", 2.0, ::count) { c -> c.trainings.toDouble() },
        Def(11, "Im Training eine Stufe aufsteigen", 1.0, ::count) { c -> c.levelUps.toDouble() },
        Def(12, "4× vor 23 Uhr eingeschlafen", 4.0, ::count) { c -> c.early.toDouble() },
    )

    fun weekStart(date: LocalDate): LocalDate = date.with(DayOfWeek.MONDAY)
    fun weekKey(monday: LocalDate) = "%d-W%02d".format(monday.get(IsoFields.WEEK_BASED_YEAR), monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    /** Drei Aufgaben pro Woche, immer dieselben für dieselbe Woche, aber jede Woche andere. */
    private fun pick(monday: LocalDate): List<Def> {
        val seed = monday.get(IsoFields.WEEK_BASED_YEAR) * 100L + monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        // Schlaf-Aufgabe erst ab der Woche nach dem 21.12.2026, damit sich laufende Wochen nicht ändern
        val list = if (monday.isAfter(LocalDate.of(2026, 12, 21))) pool else pool.filter { it.id != 12 }
        val shuffled = list.shuffled(java.util.Random(seed * 7919L))
        // nicht zwei reine Kilometer-Aufgaben in derselben Woche
        val out = mutableListOf<Def>()
        for (d in shuffled) {
            if (out.size == 3) break
            if (d.id == 0 && out.any { it.id == 3 }) continue
            if (d.id == 3 && out.any { it.id == 0 }) continue
            if (d.id >= 10 && out.any { it.id >= 10 }) continue
            out.add(d)
        }
        return out
    }

    fun evaluate(store: Store, walks: List<Walk>, monday: LocalDate): List<State> {
        val zone = ZoneId.systemDefault()
        val from = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = monday.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        val game = walks.filter { store.counts(it) }
        val week = game.filter { it.start in from until to }
        val before = HashSet<Long>()
        game.filter { it.start < from && it.hasRoute }.forEach { w -> store.route(w.id).forEach { before.add(Places.cellOf(it.first, it.second)) } }
        val inWeek = HashSet<Long>()
        val villages = HashSet<String>()
        week.filter { it.hasRoute }.forEach { w ->
            store.route(w.id).forEach { p ->
                inWeek.add(Places.cellOf(p.first, p.second))
                Places.villages.forEach { v -> if (haversine(p, v.lat to v.lon) <= v.radiusM) villages.add(v.name) }
            }
        }
        val tw = Training.sessions(store.context).filter { !it.test && it.start in from until to }
        val ctx = Ctx(week, inWeek.count { it !in before }, villages.size, zone, tw.size, tw.sumOf { it.levelUps.size }, Sleep.earlyNights(store.context, monday))
        return pick(monday).map { d -> val v = d.calc(ctx); State(d.title, v, d.target, d.fmt(v, d.target)) }
    }

    /** Bonuspunkte aus allen Wochen seit Spielstart. */
    fun points(store: Store, walks: List<Walk>): Int {
        val zone = ZoneId.systemDefault()
        var monday = weekStart(Instant.ofEpochMilli(store.gameStart).atZone(zone).toLocalDate())
        val now = weekStart(LocalDate.now(zone))
        var sum = 0
        val opened = store.openedChests
        while (!monday.isAfter(now)) {
            val st = evaluate(store, walks, monday)
            sum += st.count { it.done } * QUEST_POINTS
            if (weekKey(monday) in opened) sum += CHEST_POINTS
            monday = monday.plusWeeks(1)
        }
        return sum
    }
}
