package de.lehner.albgaenger

import android.content.Context
import kotlin.math.max
import kotlin.math.min

/** Ein Punkt der eigenen GPS-Aufnahme mit Zeit und (falls da) Höhe. */
data class TP(val lat: Double, val lon: Double, val t: Long, val alt: Double?)

/** Ein Kilometer: Nummer, Länge in km (letzter ist meist kürzer), Zeit in Bewegung, Ø-Puls. */
data class Split(val n: Int, val km: Double, val secs: Double, val hr: Int) {
    /** Sekunden pro km (auch für das kurze Reststück hochgerechnet). */
    val pace get() = if (km > 0) secs / km else 0.0
}

/** Alle Auswertungen zu einer Tour – soweit Daten da sind. */
class TourStats(
    val pts: List<TP>,
    val hr: List<Pair<Long, Int>>,
    val cadence: List<Pair<Long, Double>>,
) {
    val hasTrack = pts.size >= 5
    val splits = ArrayList<Split>()
    var moving = 0.0; private set          // Sekunden in Bewegung
    var paused = 0.0; private set          // Sekunden Pause
    var maxKmh = 0.0; private set
    var up = 0.0; private set
    var down = 0.0; private set
    /** Tempo-Verlauf: (Zeitpunkt, Sekunden pro km), etwa jede Minute ein Wert. */
    val paceSeries = ArrayList<Pair<Long, Double>>()
    /** Höhe über der Zeit (geglättet). */
    val altSeries = ArrayList<Pair<Long, Double>>()
    /** Pausen als Zeitabschnitte (für graue Markierung). */
    val pauses = ArrayList<Pair<Long, Long>>()

    init {
        if (hasTrack) {
            var dist = 0.0
            var mov = 0.0
            var kmStartMov = 0.0
            var kmStartT = pts[0].t
            var nextKm = 1000.0
            var bucketStartT = pts[0].t; var bucketMov = 0.0; var bucketDist = 0.0
            // für die schnellste Geschwindigkeit: Fenster über mindestens 200 m
            val win = ArrayDeque<Pair<Double, Double>>() // (dist, mov) je Punkt
            win.addLast(0.0 to 0.0)
            for (i in 1 until pts.size) {
                val a = pts[i - 1]; val b = pts[i]
                val dt = (b.t - a.t) / 1000.0
                if (dt <= 0) continue
                val d = haversine(a.lat to a.lon, b.lat to b.lon)
                if (dt > 30 && d / dt < 0.5) { paused += dt; pauses.add(a.t to b.t); continue }
                // Kilometergrenzen überschreiten
                var dd = d; var segStartDist = dist; var segStartMov = mov
                while (dist + dd >= nextKm) {
                    val f = (nextKm - segStartDist) / d
                    val tAt = mov + dt * ((nextKm - dist) / dd) * (dd / d)
                    val movAt = segStartMov + dt * f
                    val wall = a.t + ((b.t - a.t) * f).toLong()
                    splits.add(Split(splits.size + 1, 1.0, movAt - kmStartMov, avgHr(kmStartT, wall)))
                    kmStartMov = movAt; kmStartT = wall
                    nextKm += 1000.0
                }
                dist += d; mov += dt
                win.addLast(dist to mov)
                while (win.size > 2 && dist - win.elementAt(1).first >= 200) win.removeFirst()
                if (dist - win.first().first >= 200) {
                    val v = (dist - win.first().first) / (mov - win.first().second) * 3.6
                    if (v in 0.0..25.0) maxKmh = max(maxKmh, v)
                }
                bucketMov += dt; bucketDist += d
                if (bucketMov >= 60 && bucketDist > 20) {
                    paceSeries.add(b.t to bucketMov / (bucketDist / 1000.0))
                    bucketMov = 0.0; bucketDist = 0.0; bucketStartT = b.t
                }
            }
            moving = mov
            val rest = (dist - (nextKm - 1000.0)) / 1000.0
            if (rest > 0.02) splits.add(Split(splits.size + 1, rest, mov - kmStartMov, avgHr(kmStartT, pts.last().t)))
            // Höhe glätten und Anstieg zählen (erst ab 4 m Änderung)
            val alts = pts.filter { it.alt != null }
            if (alts.size >= 10) {
                val k = 4
                val sm = alts.indices.map { i -> alts.subList(max(0, i - k), min(alts.size, i + k + 1)).map { it.alt!! }.average() }
                var ref = sm[0]
                sm.forEach { h -> if (h - ref >= 4) { up += h - ref; ref = h } else if (ref - h >= 4) { down += ref - h; ref = h } }
                val step = max(1, alts.size / 120)
                for (i in alts.indices step step) altSeries.add(alts[i].t to sm[i])
            }
        }
    }

    private fun avgHr(a: Long, b: Long): Int {
        val v = hr.filter { it.first in a..b }.map { it.second }
        return if (v.isEmpty()) 0 else v.average().toInt()
    }

    val fastest get() = splits.filter { it.km >= 0.99 }.minByOrNull { it.secs }
    val slowest get() = splits.filter { it.km >= 0.99 }.maxByOrNull { it.secs }
    val hrMax get() = hr.maxOfOrNull { it.second } ?: 0
    val hrMin get() = hr.minOfOrNull { it.second } ?: 0
    val cadenceAvg get() = cadence.filter { it.second > 30 }.map { it.second }.average().takeIf { !it.isNaN() }?.toInt() ?: 0

    companion object {
        /** Punkte aller eigenen Aufnahmen, die in die Zeit der Tour fallen. */
        fun points(c: Context, w: Walk): List<TP> {
            val from = w.start - 2 * 60_000L; val to = w.end + 2 * 60_000L
            return Tracker.dir(c).listFiles().orEmpty().filter { it.extension in setOf("done", "txt", "part") }.flatMap { f ->
                try {
                    f.readText().split(";").mapNotNull {
                        val p = it.split(","); if (p.size < 3) null
                        else { val t = p[2].toLongOrNull() ?: return@mapNotNull null
                            if (t !in from..to) null else TP(p[0].toDouble(), p[1].toDouble(), t, p.getOrNull(3)?.toDoubleOrNull()) }
                    }
                } catch (_: Exception) { emptyList() }
            }.sortedBy { it.t }
        }

        suspend fun load(c: Context, store: Store, w: Walk): TourStats {
            val h = Health(c, store)
            val pts = points(c, w)
            return TourStats(pts, h.hrSamples(w.start, w.end), h.stepsPerMinute(w.start, w.end))
        }

        fun mmss(secs: Double): String { val s = secs.toInt(); return "%d:%02d".format(s / 60, s % 60) }
    }
}
