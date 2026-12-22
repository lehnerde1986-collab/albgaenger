package de.lehner.albgaenger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale

// Google-Farben für alle Statistiken
private val GBlue = Color(0xFF4285F4)
private val GRed = Color(0xFFEA4335)
private val GYellow = Color(0xFFFBBC05)
private val GGreen = Color(0xFF34A853)
private val GBlueT = Color(0xFFDCE8FD)
private val GRedT = Color(0xFFFCE0DC)
private val GYellowT = Color(0xFFFEF0C7)
private val GGreenT = Color(0xFFD7F0DF)

private const val ACTIVE_GOAL = 30      // aktive Minuten pro Tag
private const val KCAL_GOAL = 500       // Aktiv-Kalorien pro Tag
private const val WEEK_MINUTES = 150    // WHO-Empfehlung pro Woche

private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
private fun fmt(n: Long) = "%,d".format(Locale.GERMANY, n)

/** Alles, was der Fitness-Reiter aus den gespeicherten Daten ausrechnet. */
private class FitCalc(val store: Store, walks: List<Walk>) {
    val today: LocalDate = LocalDate.now()
    val all = walks
    val kg = store.weights.lastOrNull()?.kg ?: 80.0
    fun steps(d: LocalDate) = store.stepsOn(d)
    fun activeMin(d: LocalDate): Int {
        // Zeiträume zusammenführen, damit sich überlappende Einträge nicht doppelt zählen
        var total = 0L; var curA = -1L; var curB = -1L
        all.filter { day(it.start) == d }.sortedBy { it.start }.forEach { w ->
            if (w.start > curB) { if (curB > curA) total += curB - curA; curA = w.start; curB = w.end } else curB = maxOf(curB, w.end)
        }
        if (curB > curA) total += curB - curA
        return (total / 60000).toInt()
    }
    fun intenseMin(d: LocalDate) = all.filter { day(it.start) == d && (it.running || (it.km > 0.3 && (it.end - it.start) / 60000.0 / it.km <= 11.5)) }
        .sumOf { (it.end - it.start) / 60000 }.toInt()
    fun kcal(d: LocalDate) = (steps(d) * kg * 0.0005).toInt()
    fun km(d: LocalDate) = steps(d).toDouble() / store.stepsPerKm.coerceAtLeast(1)
    fun daysBack(n: Int) = (0 until n).map { today.minusDays(it.toLong()) }.reversed()
    fun avg(list: List<Double>) = list.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
}

@Composable
fun FitnessTab(store: Store, walks: List<Walk>, connect: () -> Unit, onActivities: () -> Unit = {}) {
    val c = LocalContext.current
    val f = remember(walks) { FitCalc(store, walks) }
    var hrDaily by remember { mutableStateOf<Map<LocalDate, Long>>(emptyMap()) }
    var zones by remember { mutableStateOf(LongArray(4)) }
    var sleep by remember { mutableStateOf<Map<LocalDate, Long>?>(emptyMap()) }
    val maxHr = 220 - (store.profileAge.takeIf { it in 10..99 } ?: 40)
    var seg by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(walks) {
        val h = Health(c, store)
        hrDaily = h.dailyMinHeartRate(365).filterValues { it in 35..120 }
        zones = h.heartZones(walks.filter { day(it.start) >= f.today.minusDays(30) }, maxHr)
        sleep = h.sleepNights(8)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Statistik", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Überblick", "Verlauf", "Herz", "Rekorde", "Körper").forEachIndexed { i, n ->
                    val on = seg == i
                    Text(n, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Ink,
                        modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (on) Ink else Color.White)
                            .clickable { seg = i }.padding(horizontal = 16.dp, vertical = 10.dp))
                }
                Text("Aktivitäten ›", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1A73E8),
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(Color(0xFFE8F0FE))
                        .clickable { onActivities() }.padding(horizontal = 16.dp, vertical = 10.dp))
            }
            when (seg) {
                0 -> { RingsCard(f); MinutesCard(f); TrendsCard(f, hrDaily, limit = 3) { seg = 1 } }
                1 -> { HistoryCard(f); TrendsCard(f, hrDaily) }
                2 -> HeartCard(hrDaily, zones, maxHr)
                3 -> RecordsCard(f)
                else -> BodyCard(f, sleep, connect)
            }
        }
    }
}

// ---------------------------------------------------------------- 1 · Ringe
@Composable
private fun RingsCard(f: FitCalc) {
    val goal = f.store.dailyGoal
    val s = f.steps(f.today); val a = f.activeMin(f.today); val k = f.kcal(f.today)
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Rings(listOf(s.toFloat() / goal to GBlue, a.toFloat() / ACTIVE_GOAL to GRed, k.toFloat() / KCAL_GOAL to GYellow), 150.dp, 15.dp)
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RingLine("Schritte", "${fmt(s)} / ${fmt(goal.toLong())}", GBlue)
                RingLine("Aktive Minuten", "$a / $ACTIVE_GOAL", GRed)
                RingLine("Kalorien", "$k / $KCAL_GOAL kcal", Color(0xFFC98F00))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Diese Woche", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp))
        val monday = f.today.with(DayOfWeek.MONDAY)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (0 until 7).forEach { i ->
                val d = monday.plusDays(i.toLong())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (d.isAfter(f.today)) Rings(listOf(0f to GBlue, 0f to GRed, 0f to GYellow), 38.dp, 4.dp)
                    else Rings(listOf(f.steps(d).toFloat() / f.store.goalOn(d) to GBlue, f.activeMin(d).toFloat() / ACTIVE_GOAL to GRed, f.kcal(d).toFloat() / KCAL_GOAL to GYellow), 38.dp, 4.dp)
                    Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2), fontSize = 12.sp, color = if (d == f.today) Ink else Muted,
                        fontWeight = if (d == f.today) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun RingLine(label: String, value: String, color: Color) {
    Column {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = color)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}

/** Konzentrische Ringe, außen zuerst. Über 100 % läuft der Ring weiter und bekommt einen dunkleren Anfang. */
@Composable
private fun Rings(rings: List<Pair<Float, Color>>, size: Dp, stroke: Dp) {
    Canvas(Modifier.size(size)) {
        val sw = stroke.toPx(); val gap = sw * 0.25f
        rings.forEachIndexed { i, (f, col) ->
            val inset = sw / 2 + i * (sw + gap)
            val box = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            if (box.width <= 0f) return@forEachIndexed
            drawArc(col.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), box, style = Stroke(sw))
            if (f > 0f) drawArc(col, -90f, 360f * f.coerceAtMost(1f).coerceAtLeast(0.02f), false, Offset(inset, inset), box, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}

// ---------------------------------------------------------------- 2 · Bewegungsminuten
@Composable
private fun MinutesCard(f: FitCalc) {
    val monday = f.today.with(DayOfWeek.MONDAY)
    val days = (0 until 7).map { monday.plusDays(it.toLong()) }
    val week = days.filter { !it.isAfter(f.today) }.sumOf { f.activeMin(it) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("BEWEGUNGSMINUTEN DIESE WOCHE", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$week", fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, color = GBlue)
                    Text("  von $WEEK_MINUTES Min." + if (week >= WEEK_MINUTES) " ✓" else "", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            Box(contentAlignment = Alignment.Center) {
                Rings(listOf(week.toFloat() / WEEK_MINUTES to GBlue), 84.dp, 11.dp)
                Text("${week * 100 / WEEK_MINUTES} %", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = GBlue)
            }
        }
        Text("Die Weltgesundheitsorganisation empfiehlt mindestens 150 Minuten Bewegung pro Woche. Rot = zügig (unter 11:30 min/km oder Laufen).",
            fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(12.dp))
        val vals = days.map { if (it.isAfter(f.today)) 0f to 0f else f.activeMin(it).toFloat() to f.intenseMin(it).toFloat() }
        val mx = (vals.maxOfOrNull { it.first } ?: 0f).coerceAtLeast(30f)
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val bw = size.width / 7f
            vals.forEachIndexed { i, (all, hard) ->
                val x = i * bw + bw * 0.2f; val w = bw * 0.6f
                val h = size.height * all / mx; val hh = size.height * hard / mx
                drawRoundRect(GBlueT, Offset(x, 0f), Size(w, size.height), CornerRadius(w / 3))
                if (h > 0) drawRoundRect(GBlue, Offset(x, size.height - h), Size(w, h), CornerRadius(w / 3))
                if (hh > 0) drawRoundRect(GRed, Offset(x, size.height - hh), Size(w, hh), CornerRadius(w / 3))
            }
        }
        DayLabels(days)
    }
}

@Composable
private fun DayLabels(days: List<LocalDate>) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        days.forEach { Text(it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2), Modifier.weight(1f), fontSize = 12.sp, color = Muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
    }
}

// ---------------------------------------------------------------- 3 · Verlauf
@Composable
private fun HistoryCard(f: FitCalc) {
    var mode by remember { mutableIntStateOf(0) }   // 0 Woche, 1 Monat, 2 Jahr
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Woche", "Monat", "Jahr").forEachIndexed { i, t ->
            Pressable({ mode = i }, Modifier.gloss(if (mode == i) Ink else Color.White, Ink, radius = 999.dp, elevation = if (mode == i) 3.dp else 1.dp)) {
                Text(t, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (mode == i) Color.White else Ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
    }
    // Werte und Vorperiode
    val bars: List<Pair<String, Long>>; val avgNow: Double; val avgPrev: Double; val label: String
    when (mode) {
        0, 1 -> {
            val n = if (mode == 0) 7 else 30
            val ds = f.daysBack(n)
            bars = ds.map { (if (mode == 0) it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2) else if (it.dayOfMonth % 5 == 0) "${it.dayOfMonth}." else "") to f.steps(it) }
            avgNow = f.avg(ds.filter { it != f.today }.map { f.steps(it).toDouble() })
            avgPrev = f.avg(ds.map { it.minusDays(n.toLong()) }.map { f.steps(it).toDouble() })
            label = if (mode == 0) "zur Vorwoche" else "zum Vormonat"
        }
        else -> {
            val ms = (11 downTo 0).map { YearMonth.from(f.today).minusMonths(it.toLong()) }
            val m = f.store.monthlySteps
            bars = ms.map { it.month.getDisplayName(TextStyle.NARROW, Locale.GERMANY) to (m["%d-%02d".format(it.year, it.monthValue)] ?: 0L) / it.lengthOfMonth() }
            avgNow = f.avg(bars.map { it.second.toDouble() })
            avgPrev = f.avg(ms.map { it.minusYears(1) }.map { ((m["%d-%02d".format(it.year, it.monthValue)] ?: 0L) / it.lengthOfMonth()).toDouble() })
            label = "zum Vorjahr"
        }
    }
    Card {
        Text("SCHRITTE · Ø PRO TAG", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmt(avgNow.toLong()), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            if (avgPrev > 0) {
                val d = ((avgNow - avgPrev) / avgPrev * 100).toInt()
                Text("  ${if (d >= 0) "▲" else "▼"} ${kotlin.math.abs(d)} % $label", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = if (d >= 0) GGreen else GRed, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        val goal = f.store.dailyGoal.toFloat()
        val mx = (bars.maxOfOrNull { it.second } ?: 0L).toFloat().coerceAtLeast(goal * 1.1f)
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val bw = size.width / bars.size
            bars.forEachIndexed { i, (_, v) ->
                val w = bw * if (bars.size > 12) 0.7f else 0.6f
                val x = i * bw + (bw - w) / 2
                val h = size.height * v / mx
                if (h > 0) drawRoundRect(if (v >= goal) GBlue else GBlue.copy(alpha = 0.4f), Offset(x, size.height - h), Size(w, h), CornerRadius(w / 3))
            }
            val gy = size.height * (1 - goal / mx)
            drawLine(GRed, Offset(0f, gy), Offset(size.width, gy), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            bars.forEach { Text(it.first, Modifier.weight(1f), fontSize = 11.sp, color = Muted, maxLines = 1, softWrap = false,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        Text("Rote Linie: Tagesziel ${fmt(goal.toLong())} Schritte", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
    val sum = bars.sumOf { it.second } * (if (mode == 2) 30 else 1)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("%.1f km".format(Locale.GERMANY, sum.toDouble() / f.store.stepsPerKm), "Strecke", GBlueT, BlueDark, Modifier.weight(1f))
        Tile(fmt((sum * f.kg * 0.0005).toLong()), "kcal", GYellowT, YellowDark, Modifier.weight(1f))
    }
}

// ---------------------------------------------------------------- 4 · Trends
@Composable
private fun TrendsCard(f: FitCalc, hr: Map<LocalDate, Long>, limit: Int = 99, onAll: (() -> Unit)? = null) {
    fun avgDays(n: Int, v: (LocalDate) -> Double) = f.avg(f.daysBack(n).filter { it != f.today }.map(v))
    data class T(val name: String, val now: Double, val year: Double, val text: String, val higherIsBetter: Boolean)
    // Gehtempo in Minuten pro km: Gesamtzeit durch Gesamtstrecke, nur Spaziergänge mit plausiblem Tempo (5–30 min/km)
    val paceOf = { from: LocalDate ->
        val ok = f.all.filter { !it.running && it.km > 0.5 && day(it.start) >= from }
            .filter { val p = (it.end - it.start) / 60000.0 / it.km; p in 5.0..30.0 }
        val km = ok.sumOf { it.km }
        if (km <= 0) 0.0 else ok.sumOf { (it.end - it.start) / 60000.0 } / km
    }
    // Aktive Minuten pro Woche: alle Tage zählen mit (auch Tage ohne Spaziergang), erst ab dem ersten Spaziergang
    val firstDay = f.all.minOfOrNull { day(it.start) }
    val weekMin = { n: Int ->
        val days = f.daysBack(n).filter { it != f.today && (firstDay == null || !it.isBefore(firstDay)) }
        if (days.isEmpty()) 0.0 else days.sumOf { f.activeMin(it).toDouble() } / days.size * 7
    }
    val list = listOf(
        T("Schritte pro Tag", avgDays(90) { f.steps(it).toDouble() }, avgDays(365) { f.steps(it).toDouble() }, fmt(avgDays(90) { f.steps(it).toDouble() }.toLong()), true),
        T("Strecke pro Tag", avgDays(90) { f.km(it) }, avgDays(365) { f.km(it) }, "%.1f km".format(Locale.GERMANY, avgDays(90) { f.km(it) }), true),
        T("Gehtempo", paceOf(f.today.minusDays(90)), paceOf(f.today.minusDays(365)), paceOf(f.today.minusDays(90)).let { if (it <= 0) "–" else "%d:%02d min/km".format(it.toInt(), ((it - it.toInt()) * 60).toInt()) }, false),
        T("Aktive Minuten pro Woche", weekMin(90), weekMin(365), "${weekMin(90).toInt()} Min.", true),
        T("Ruhepuls (tiefster)", f.avg(hr.filterKeys { it >= f.today.minusDays(90) }.values.map { it.toDouble() }), f.avg(hr.values.map { it.toDouble() }),
            f.avg(hr.filterKeys { it >= f.today.minusDays(90) }.values.map { it.toDouble() }).let { if (it <= 0) "–" else "${it.toInt()}" }, false),
        T("Gewicht", f.store.weights.lastOrNull()?.kg ?: 0.0, f.store.weights.firstOrNull { it.time >= System.currentTimeMillis() - 365L * 86400000 }?.kg ?: 0.0,
            f.store.weights.lastOrNull()?.let { "%.1f kg".format(Locale.GERMANY, it.kg) } ?: "–", false),
    )
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Trends", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
        if (onAll != null) Text("Alle Trends ›", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1A73E8), modifier = Modifier.clickable { onAll() }.padding(6.dp))
    }
    Text("Letzte 90 Tage im Vergleich zum ganzen Jahr", fontSize = 13.sp, color = Muted)
    list.take(limit).forEach { t ->
        val diff = if (t.now <= 0 || t.year <= 0) 0.0 else (t.now - t.year) / t.year
        val up = diff > 0.02; val down = diff < -0.02
        val good = (up && t.higherIsBetter) || (down && !t.higherIsBetter)
        val col = when { !up && !down -> Muted; good -> GGreen; else -> GRed }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(when { !up && !down -> Track; good -> GGreenT; else -> GRedT }), contentAlignment = Alignment.Center) {
                    Text(if (up) "▲" else if (down) "▼" else "●", color = col, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("Ø ${t.text}", fontSize = 13.sp, color = Muted)
                }
                Text(if (!up && !down) "gleich" else if (good) "besser" else "schlechter", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = col)
            }
        }
    }
}

// ---------------------------------------------------------------- 5 · Herz
@Composable
private fun HeartCard(hr: Map<LocalDate, Long>, zones: LongArray, maxHr: Int) {
    Text("Herz", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    Card {
        val last = hr.toSortedMap().entries.toList().takeLast(60)
        val now = last.takeLast(7).map { it.value }.average().takeIf { !it.isNaN() }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("RUHEPULS · TIEFSTER WERT (Ø 7 TAGE)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(now?.toInt()?.toString() ?: "–", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = GRed)
                    Text("  Schläge/min", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            val first = last.take(7).map { it.value }.average()
            if (now != null && !first.isNaN() && last.size > 14) {
                val d = (now - first).toInt()
                Text(if (d <= 0) "▼ ${-d} seit ${last.first().key.format(DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY))}" else "▲ $d",
                    fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (d <= 0) GGreen else GRed, modifier = Modifier.padding(bottom = 10.dp))
            }
        }
        if (last.size > 1) {
            val vals = last.map { it.value.toFloat() }
            val lo = vals.min() - 3; val hi = vals.max() + 3
            Canvas(Modifier.fillMaxWidth().height(100.dp)) {
                val p = Path()
                vals.forEachIndexed { i, v -> val x = size.width * i / (vals.size - 1); val y = size.height * (1 - (v - lo) / (hi - lo)); if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
                drawPath(p, GRed, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
        } else Text("Noch keine Pulsdaten. Sie kommen von der Uhr über Samsung Health.", fontSize = 13.sp, color = Muted)
        Text("Niedrigster Puls pro Tag. Sinkt er über Wochen, wirst du fitter.", fontSize = 12.sp, color = Muted)
    }
    Card {
        Text("Pulszonen bei Spaziergängen · 30 Tage", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp))
        val total = zones.sum().coerceAtLeast(1)
        val names = listOf(
            Triple("Locker", "unter ${(maxHr * 0.55).toInt()}", GBlue), Triple("Fettverbrennung", "${(maxHr * 0.55).toInt()}–${(maxHr * 0.65).toInt()}", GGreen),
            Triple("Ausdauer", "${(maxHr * 0.65).toInt()}–${(maxHr * 0.8).toInt()}", GYellow), Triple("Intensiv", "über ${(maxHr * 0.8).toInt()}", GRed),
        )
        names.forEachIndexed { i, (n, r, col) ->
            val p = zones[i].toFloat() / total
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(n, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("  $r", fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f))
                Text("${(p * 100).toInt()} % · ${zones[i] / 60} Min.", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(10.dp)).background(Track)) {
                if (p > 0) Box(Modifier.fillMaxWidth(p.coerceAtLeast(0.02f)).height(10.dp).clip(RoundedCornerShape(10.dp)).background(col))
            }
        }
        Text("Zonen aus 220 minus Alter (max. Puls $maxHr).", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
    }
}

// ---------------------------------------------------------------- 6 · Rekorde
@Composable
private fun RecordsCard(f: FitCalc) {
    val dfmt = DateTimeFormatter.ofPattern("d. MMM yyyy", Locale.GERMANY)
    val daily = f.store.dailySteps.mapNotNull { (k, v) -> try { LocalDate.parse(k) to v } catch (_: Exception) { null } }
    val bestDay = daily.maxByOrNull { it.second }
    val longest = f.all.maxByOrNull { it.km }
    val fastest = f.all.filter { it.km >= 1.0 && (it.end - it.start) / 1000.0 / it.km >= 180 }.minByOrNull { (it.end - it.start) / it.km }
    val weeks = daily.groupBy { it.first.get(IsoFields.WEEK_BASED_YEAR) * 100 + it.first.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) }.mapValues { e -> e.value.sumOf { it.second } }
    val bestWeek = weeks.maxByOrNull { it.value }
    val kmDay = f.all.groupBy { day(it.start) }.mapValues { e -> e.value.sumOf { it.km } }.maxByOrNull { it.value }
    // längste Serie (Tagesziel erreicht)
    val ok = daily.filter { it.second >= f.store.goalOn(it.first) }.map { it.first }.sorted()
    var best = 0; var run = 0; var prev: LocalDate? = null; var bestEnd: LocalDate? = null
    ok.forEach { d -> run = if (prev?.plusDays(1) == d) run + 1 else 1; if (run > best) { best = run; bestEnd = d }; prev = d }

    Text("Bestleistungen", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    val rows = listOfNotNull(
        bestDay?.let { Rec("🏆", "Meiste Schritte an einem Tag", fmt(it.second), it.first.format(dfmt), GYellowT, YellowDark) },
        longest?.let { Rec("🛤️", "Längster Spaziergang", "%.1f km".format(Locale.GERMANY, it.km), day(it.start).format(dfmt), GBlueT, BlueDark) },
        kmDay?.let { Rec("📏", "Meiste Kilometer an einem Tag", "%.1f km".format(Locale.GERMANY, it.value), it.key.format(dfmt), GBlueT, BlueDark) },
        fastest?.let { val p = (fastest.end - fastest.start) / 1000.0 / fastest.km; Rec("⚡", "Schnellstes Tempo (ab 1 km)", "%d:%02d min/km".format((p / 60).toInt(), (p % 60).toInt()), day(it.start).format(dfmt), GRedT, Color(0xFFB3261E)) },
        if (best > 0) Rec("🔥", "Längste Serie (Tagesziel)", "$best Tage", bestEnd?.let { "bis " + it.format(dfmt) } ?: "", GRedT, Color(0xFFB3261E)) else null,
        bestWeek?.let { Rec("📅", "Beste Woche", fmt(it.value) + " Schritte", "KW ${it.key % 100}", GGreenT, GreenDark) },
    )
    rows.forEach { r ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(r.bg), contentAlignment = Alignment.Center) { Text(r.icon, fontSize = 22.sp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.name, fontSize = 13.sp, color = Muted)
                    Text(r.value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = r.fg)
                }
                Text(r.date, fontSize = 12.sp, color = Muted)
            }
        }
    }
}

private data class Rec(val icon: String, val name: String, val value: String, val date: String, val bg: Color, val fg: Color)

// ---------------------------------------------------------------- 7 · Körper & Schlaf
@Composable
private fun BodyCard(f: FitCalc, sleep: Map<LocalDate, Long>?, connect: () -> Unit) {
    Text("Körper", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    val w = f.store.weights
    if (w.isNotEmpty()) Card {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("GEWICHT", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                Text("%.1f kg".format(Locale.GERMANY, w.last().kg), fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = GGreen)
            }
            val d = w.last().kg - w.first().kg
            Text("%+.1f kg seit Start".format(Locale.GERMANY, d), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (d <= 0) GGreen else GRed,
                modifier = Modifier.padding(bottom = 8.dp))
        }
        if (w.size > 1) {
            val lo = w.minOf { it.kg } - 1; val hi = w.maxOf { it.kg } + 1
            val t0 = w.first().time; val t1 = w.last().time.coerceAtLeast(t0 + 1)
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                val p = Path()
                w.forEachIndexed { i, x -> val px = size.width * (x.time - t0) / (t1 - t0); val py = size.height * (1 - ((x.kg - lo) / (hi - lo)).toFloat()); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }
                drawPath(p, GGreen, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
    val lastNight = sleep?.get(f.today) ?: sleep?.get(f.today.minusDays(1))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(fmt(f.kcal(f.today).toLong()), "kcal heute (aktiv, ca.)", GYellowT, YellowDark, Modifier.weight(1f))
        Tile(lastNight?.let { "${it / 60} h %02d".format(it % 60) } ?: "–", "Schlaf letzte Nacht", Color(0xFFE5DEFA), Color(0xFF4A2C82), Modifier.weight(1f))
    }
    Card {
        Text("Schlaf · letzte 7 Nächte", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        when {
            sleep == null -> {
                Text("Für Schlafdaten braucht die App noch die Erlaubnis in Health Connect.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(vertical = 8.dp))
                PrimaryButton("Schlaf freigeben", connect)
            }
            sleep.isEmpty() -> Text("Keine Schlafdaten gefunden. Samsung Health gibt sie nur weiter, wenn die Uhr nachts getragen wird.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
            else -> {
                val days = (6 downTo 0).map { f.today.minusDays(it.toLong()) }
                val vals = days.map { (sleep[it] ?: 0L).toFloat() }
                val mx = (vals.maxOrNull() ?: 0f).coerceAtLeast(480f)
                Spacer(Modifier.height(10.dp))
                Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                    val bw = size.width / 7f
                    vals.forEachIndexed { i, v ->
                        val x = i * bw + bw * 0.2f; val bwid = bw * 0.6f; val h = size.height * v / mx
                        if (h > 0) drawRoundRect(GBlue, Offset(x, size.height - h), Size(bwid, h), CornerRadius(bwid / 3))
                    }
                    val gy = size.height * (1 - 420f / mx)
                    drawLine(GGreen, Offset(0f, gy), Offset(size.width, gy), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)))
                }
                DayLabels(days)
                Text("Grüne Linie: 7 Stunden", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** Die Ringe für die Startseite „Heute“. */
@Composable
fun TodayRings(store: Store) { RingsCard(remember { FitCalc(store, store.walks()) }) }
