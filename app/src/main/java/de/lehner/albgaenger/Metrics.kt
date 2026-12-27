package de.lehner.albgaenger

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Welche Detailseite offen ist (überall in der App aufrufbar). */
object MetricNav {
    var open by mutableStateOf<String?>(null)
    var level by mutableStateOf(false)
}

/** Eine Kennzahl mit Tageswerten und Erklärung. avg = Zeiträume als Durchschnitt statt Summe. */
class Metric(
    val key: String, val title: String, val unit: String, val goal: Double?, val avg: Boolean,
    val how: String, val day: (LocalDate) -> Double, val fmt: (Double) -> String,
)

object Metrics {
    const val ACTIVE_GOAL = 30
    const val KCAL_GOAL = 500

    private fun de(n: Double) = "%,d".format(Locale.GERMANY, n.roundToInt())

    fun build(c: Context, store: Store, walks: List<Walk>): Map<String, Metric> {
        val zone = ZoneId.systemDefault()
        fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        val byDay = walks.groupBy { day(it.start) }
        val kg = store.weights.lastOrNull()?.kg ?: 80.0
        fun active(d: LocalDate): Double {
            var total = 0L; var a = -1L; var b = -1L
            byDay[d].orEmpty().sortedBy { it.start }.forEach { w ->
                if (w.start > b) { if (b > a) total += b - a; a = w.start; b = w.end } else b = maxOf(b, w.end)
            }
            if (b > a) total += b - a
            return (total / 60000).toDouble()
        }
        val sleep = Sleep.nights(c).associate { it.date to it.asleep.toDouble() }
        val source = "Quelle: die Uhr bzw. App, die an dem Tag die meisten Schritte geliefert hat (Samsung, Google/Pixel oder Handy)."
        return listOf(
            Metric("steps", "Schritte", "Schritte", store.goalOn(java.time.LocalDate.now()).toDouble(), false,
                "Alle Schritte des Tages aus Health Connect. Liefern mehrere Uhren oder das Handy, zählt pro Tag die stärkste Quelle – nie die Summe, damit nichts doppelt kommt. $source",
                { store.stepsOn(it).toDouble() }, { de(it) }),
            Metric("active", "Aktive Minuten", "min", ACTIVE_GOAL.toDouble(), false,
                "Die Zeit aller Spaziergänge und Läufe des Tages. Überlappen sich zwei Aufzeichnungen (z. B. Uhr und eigene GPS-Aufnahme), zählt die Zeit nur einmal.",
                { active(it) }, { "${it.roundToInt()} min" }),
            Metric("kcal", "Aktive Kalorien", "kcal", KCAL_GOAL.toDouble(), false,
                "Geschätzt aus Schritten und deinem Gewicht (${"%.1f".format(Locale.GERMANY, kg)} kg): Schritte × Gewicht × 0,0005. Der Grundumsatz ist nicht dabei – nur was du durch Bewegung zusätzlich verbrauchst.",
                { store.stepsOn(it) * kg * 0.0005 }, { "${de(it)} kcal" }),
            Metric("km", "Kilometer", "km", null, false,
                "Aus deinen Schritten berechnet: Schritte geteilt durch deine Schritte pro Kilometer (${store.stepsPerKm}). Zählt also auch Wege ohne Aufzeichnung.",
                { store.stepsOn(it).toDouble() / store.stepsPerKm.coerceAtLeast(1) }, { "%.1f km".format(Locale.GERMANY, it) }),
            Metric("tours", "Touren-Kilometer", "km", null, false,
                "Nur aufgezeichnete Spaziergänge und Läufe (Uhr oder eigene GPS-Aufnahme), Kilometer laut Aufzeichnung.",
                { d -> byDay[d].orEmpty().sumOf { it.km } }, { "%.1f km".format(Locale.GERMANY, it) }),
            Metric("sleep", "Schlaf", "h", 7.5 * 60, true,
                "Echte Schlafzeit ohne Wachphasen, aus den Schlafphasen deiner Uhr. Zeiträume zeigen den Durchschnitt pro Nacht.",
                { sleep[it] ?: 0.0 }, { "${(it / 60).toInt()} h %02d".format((it % 60).roundToInt().coerceAtMost(59)) }),
        ).associateBy { it.key }
    }
}

private enum class Period(val label: String) { DAY("Tag"), WEEK("Woche"), MONTH("Monat"), YEAR("Jahr") }

private class Bucket(val label: String, val value: Double, val start: LocalDate, val current: Boolean)

private fun agg(m: Metric, days: List<LocalDate>): Double {
    val v = days.map { m.day(it) }
    return if (m.avg) v.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() } else v.sum()
}

private fun startOf(p: Period, d: LocalDate): LocalDate = when (p) {
    Period.DAY -> d
    Period.WEEK -> d.with(DayOfWeek.MONDAY)
    Period.MONTH -> d.withDayOfMonth(1)
    Period.YEAR -> d.withDayOfYear(1)
}

private fun plus(p: Period, d: LocalDate, n: Long): LocalDate = when (p) {
    Period.DAY -> d.plusDays(n); Period.WEEK -> d.plusWeeks(n); Period.MONTH -> d.plusMonths(n); Period.YEAR -> d.plusYears(n)
}

private fun daysIn(a: LocalDate, bExcl: LocalDate): List<LocalDate> {
    val out = ArrayList<LocalDate>(); var d = a
    while (d.isBefore(bExcl)) { out += d; d = d.plusDays(1) }
    return out
}

private fun label(p: Period, d: LocalDate): String = when (p) {
    Period.DAY -> d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2)
    Period.WEEK -> "KW" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    Period.MONTH -> d.month.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(3)
    Period.YEAR -> d.year.toString()
}

private fun buckets(m: Metric, p: Period, n: Int, today: LocalDate): List<Bucket> {
    val cur = startOf(p, today)
    return (n - 1 downTo 0).map { i ->
        val s = plus(p, cur, -i.toLong()); val e = minOf(plus(p, s, 1), today.plusDays(1))
        Bucket(label(p, s), agg(m, daysIn(s, e)), s, i == 0)
    }
}

/** Säulen mit Verlauf, Ziel-Linie und Antippen für den genauen Wert. */
@Composable
private fun MetricBars(m: Metric, list: List<Bucket>, goal: Double?) {
    var sel by remember(list) { mutableIntStateOf(list.lastIndex) }
    val max = (list.maxOfOrNull { it.value } ?: 0.0).coerceAtLeast(goal ?: 0.0).coerceAtLeast(1.0)
    Column {
        val s = list.getOrNull(sel)
        Text(if (s != null) "${s.label}: ${m.fmt(s.value)}" else "", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Purple)
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(top = 6.dp).pointerInput(list) {
            detectTapGestures { o -> sel = (o.x / (size.width / list.size)).toInt().coerceIn(0, list.lastIndex); }
        }) {
            val w = size.width / list.size; val h = size.height
            list.forEachIndexed { i, b ->
                val bh = (b.value / max * h).toFloat().coerceAtLeast(if (b.value > 0) 3f else 0f)
                val x = i * w + w * 0.15f
                val brush = if (i == sel) Brush.verticalGradient(listOf(Neon, ChartStart), startY = h - bh, endY = h)
                    else Brush.verticalGradient(listOf(ChartEnd, ChartStart), startY = h - bh, endY = h)
                drawRoundRect(Color(0xFFDDE5E8), Offset(x, 0f), Size(w * 0.7f, h), CornerRadius(6.dp.toPx()))
                drawRoundRect(brush, Offset(x, h - bh), Size(w * 0.7f, bh), CornerRadius(6.dp.toPx()))
            }
            if (goal != null) {
                val y = (h - goal / max * h).toFloat()
                drawLine(Color(0xFFFF4FB0), Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            list.forEachIndexed { i, b ->
                Text(if (list.size <= 14 || i % 2 == 0) b.label else "", fontSize = 10.sp, color = if (i == sel) Ink else Muted,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Seg(sel: Period, onSel: (Period) -> Unit) {
    val c = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(99.dp)).background(Track).padding(3.dp)) {
        Period.entries.forEach { p ->
            Box(Modifier.weight(1f).clip(RoundedCornerShape(99.dp)).background(if (p == sel) InkDark else Color.Transparent)
                .clickable { onSel(p); Haptics.tick(c) }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                Text(p.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (p == sel) Neon else Muted)
            }
        }
    }
}

private fun changeText(now: Double, before: Double, what: String): Pair<String, Boolean>? {
    if (before <= 0.0) return null
    val pct = ((now - before) / before * 100).roundToInt()
    return (if (pct >= 0) "▲ $pct %" else "▼ ${abs(pct)} %") + " $what" to (pct >= 0)
}

/** ① Jetzt + ② Verlauf – auch als aufklappbare Karte unter dem Banner benutzt. */
@Composable
private fun NowAndTrend(m: Metric, p: Period, today: LocalDate) {
    val cur = startOf(p, today)
    val elapsed = daysIn(cur, today.plusDays(1))
    val now = agg(m, elapsed)
    // fairer Vergleich: gleich viele Tage im Zeitraum davor
    val prevStart = plus(p, cur, -1)
    val before = agg(m, elapsed.indices.map { prevStart.plusDays(it.toLong()) })
    val what = when (p) { Period.DAY -> "zu gestern"; Period.WEEK -> "zur Vorwoche"; Period.MONTH -> "zum Vormonat"; Period.YEAR -> "zum Vorjahr" } +
        if (p != Period.DAY && !m.avg) " (gleich viele Tage)" else ""
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(m.fmt(now), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Text(when (p) {
                Period.DAY -> "heute"
                else -> (if (m.avg) "Ø pro Nacht" else "Ø ${m.fmt(now / elapsed.size)} pro Tag") + " · " + when (p) { Period.WEEK -> "diese Woche"; Period.MONTH -> "diesen Monat"; else -> "dieses Jahr" }
            }, fontSize = 13.sp, color = Muted)
        }
        changeText(now, before, what)?.let { (t, up) ->
            Text(t, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = if (up) BlueDark else Red,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(if (up) Color(0x3366FFE2) else Color(0x33FF6692))
                    .padding(horizontal = 10.dp, vertical = 6.dp).width(130.dp), textAlign = TextAlign.Center)
        }
    }
    Spacer(Modifier.height(8.dp))
    val n = when (p) { Period.DAY -> 14; Period.WEEK -> 12; Period.MONTH -> 12; Period.YEAR -> 3 }
    MetricBars(m, remember(m, p, today) { buckets(m, p, n, today) }, if (p == Period.DAY || m.avg) m.goal else null)
}

/** Kompakte Karte für die Chips oben (Variante A). */
@Composable
fun MetricQuickCard(key: String, store: Store, walks: List<Walk>) {
    val c = LocalContext.current
    val m = remember(walks, StepsLive.tick) { Metrics.build(c, store, walks) }[key] ?: return
    var p by remember { mutableStateOf(Period.WEEK) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg)
        .padding(14.dp).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
            Text("Alle Details ›", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = BlueDark,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable { MetricNav.open = key }.padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Seg(p) { p = it }
        NowAndTrend(m, p, LocalDate.now())
    }
}

/** Volle Detailseite: Jetzt, Verlauf, Vergleich, Rekorde, wie wird gerechnet. */
@Composable
fun MetricPage(key: String, store: Store, walks: List<Walk>, onBack: () -> Unit) {
    val c = LocalContext.current
    val m = remember(walks, key) { Metrics.build(c, store, walks) }[key] ?: return
    var p by remember { mutableStateOf(Period.DAY) }
    val today = LocalDate.now()
    val first = remember(m) {
        val ds = store.dailySteps.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        (ds + walks.map { Instant.ofEpochMilli(it.start).atZone(ZoneId.systemDefault()).toLocalDate() }).minOrNull() ?: today.minusDays(30)
    }
    val allDays = remember(m) { daysIn(first, today.plusDays(1)).map { it to m.day(it) } }
    Box(Modifier.fillMaxSize().background(Ground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = edge(), vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹", fontSize = 32.sp, color = Ink, modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable { onBack() }.padding(horizontal = 10.dp))
                Text(m.title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            }
            Seg(p) { p = it }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(14.dp)) {
                StepLabel("① JETZT  ·  ② VERLAUF")
                NowAndTrend(m, p, today)
            }
            // ③ Vergleich
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(14.dp)) {
                StepLabel("③ VERGLEICH")
                val cur = startOf(p, today)
                fun full(s: LocalDate) = agg(m, daysIn(s, plus(p, s, 1)))
                val prev = full(plus(p, cur, -1))
                val avg4 = (1..4).map { full(plus(p, cur, -it.toLong())) }.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
                val lastYear = agg(m, daysIn(cur.minusYears(1), minOf(plus(p, cur, 1), today.plusDays(1)).minusYears(1)))
                val names = when (p) {
                    Period.DAY -> listOf("Gestern", "Ø letzte 4 Tage", "Vor einem Jahr")
                    Period.WEEK -> listOf("Letzte Woche", "Ø letzte 4 Wochen", "Gleiche Woche 2025")
                    Period.MONTH -> listOf("Letzter Monat", "Ø letzte 4 Monate", "Gleicher Monat Vorjahr")
                    Period.YEAR -> listOf("Letztes Jahr", "Ø letzte Jahre", "–")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(prev, avg4, lastYear).forEachIndexed { i, v ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).padding(8.dp)) {
                            Text(names[i], fontSize = 11.sp, color = Muted, maxLines = 2, lineHeight = 13.sp)
                            Text(if (v > 0) m.fmt(v) else "–", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1)
                        }
                    }
                }
            }
            // ④ Rekorde
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(14.dp)) {
                StepLabel("④ REKORDE")
                val dfmt = DateTimeFormatter.ofPattern("d. MMM yyyy", Locale.GERMANY)
                val bestDay = allDays.maxByOrNull { it.second }
                val weeks = allDays.groupBy { it.first.with(DayOfWeek.MONDAY) }.mapValues { e -> if (m.avg) e.value.map { it.second }.filter { it > 0 }.average().takeIf { !it.isNaN() } ?: 0.0 else e.value.sumOf { it.second } }
                val months = allDays.groupBy { it.first.withDayOfMonth(1) }.mapValues { e -> if (m.avg) e.value.map { it.second }.filter { it > 0 }.average().takeIf { !it.isNaN() } ?: 0.0 else e.value.sumOf { it.second } }
                val bw = weeks.maxByOrNull { it.value }; val bm = months.maxByOrNull { it.value }
                val goalDays = m.goal?.let { g -> allDays.count { it.second >= g } }
                Spacer(Modifier.height(6.dp))
                RecordLine("🏆 Bester Tag", bestDay?.takeIf { it.second > 0 }?.let { m.fmt(it.second) + " · " + it.first.format(dfmt) })
                RecordLine("📅 Beste Woche" + if (m.avg) " (Ø)" else "", bw?.takeIf { it.value > 0 }?.let { m.fmt(it.value) + " · KW " + it.key.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) })
                RecordLine("🗓️ Bester Monat" + if (m.avg) " (Ø)" else "", bm?.takeIf { it.value > 0 }?.let { m.fmt(it.value) + " · " + it.key.month.getDisplayName(TextStyle.FULL, Locale.GERMANY) + " " + it.key.year })
                if (goalDays != null) RecordLine("🎯 Ziel geschafft", "an $goalDays von ${allDays.size} Tagen")
            }
            // ⑤ Wie wird das berechnet?
            var how by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).clickable { how = !how }.padding(14.dp).animateContentSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepLabel("⑤ WIE WIRD DAS BERECHNET?", Modifier.weight(1f))
                    FoldArrow(how)
                }
                if (how) Text(m.how + (m.goal?.let { "\n\nZiel: " + m.fmt(it) + if (m.avg) " pro Nacht" else " pro Tag" } ?: ""),
                    fontSize = 14.sp, color = Ink, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun StepLabel(t: String, modifier: Modifier = Modifier) =
    Text(t, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = Purple, modifier = modifier)

@Composable
private fun RecordLine(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
        Text(value ?: "–", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}

/** Einheitlicher Aufklapp-Pfeil: kleiner Pfeil im grauen Kästchen. */
@Composable
fun FoldArrow(open: Boolean) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "fold")
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Track), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(12.dp).then(Modifier.rotate(turn))) {
            val p = androidx.compose.ui.graphics.Path().apply { moveTo(0f, size.height * 0.3f); lineTo(size.width / 2, size.height * 0.75f); lineTo(size.width, size.height * 0.3f) }
            drawPath(p, Ink, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }
}

// ---------------------------------------------------------------- Serie (Aufklappkarte unter dem Banner)

@Composable
fun StreakQuickCard(store: Store, walks: List<Walk>) {
    val today = LocalDate.now()
    val days = remember(walks, StepsLive.tick) { store.activeDays(walks) }
    val streak = store.streak(walks)
    val best = remember(days) {
        var b = 0; var run = 0; var prev: LocalDate? = null
        days.sorted().forEach { d -> run = if (prev?.plusDays(1) == d) run + 1 else 1; b = maxOf(b, run); prev = d }
        b
    }
    val next = listOf(7, 14, 30, 50, 75, 100, 150, 200, 365, 500).firstOrNull { it > streak } ?: (streak + 100)
    val start = today.with(DayOfWeek.MONDAY).minusWeeks(7)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🔥 Serie: $streak Tage", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
            if (streak > 0 && streak >= best) Text("Rekord!", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = InkDark,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).padding(horizontal = 10.dp, vertical = 4.dp))
        }
        Text("Jeder Tag mit geschafftem Schrittziel zählt. Die letzten 8 Wochen:", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(vertical = 6.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEach { Text(it, fontSize = 10.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
        }
        (0 until 8).forEach { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val d = start.plusWeeks(w.toLong()).plusDays(i.toLong())
                    val col = when { d.isAfter(today) -> Color.Transparent; d in days -> if (d == today) Neon else ChartStart; else -> Track }
                    Box(Modifier.weight(1f).aspectRatio(1.6f).clip(RoundedCornerShape(6.dp)).background(col))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Längste Serie" to "$best Tage", "Nächster Meilenstein" to "$next 🎉 (noch ${next - streak})").forEach { (a, b) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).padding(10.dp)) {
                    Text(a, fontSize = 12.sp, color = Muted); Text(b, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Level-Seite („Warum“-Karte)

@Composable
fun LevelPage(store: Store, progress: Progress, onBack: () -> Unit) {
    val points = progress.points
    val level = Points.level(points)
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    fun month(w: Walk) = Instant.ofEpochMilli(w.start).atZone(zone).toLocalDate().withDayOfMonth(1)
    val thisM = progress.walks.filter { month(it) == today.withDayOfMonth(1) }.sumOf { Points.forWalk(it) }
    val lastM = progress.walks.filter { month(it) == today.withDayOfMonth(1).minusMonths(1) }.sumOf { Points.forWalk(it) }
    val last30 = progress.walks.filter { it.start >= System.currentTimeMillis() - 30L * 86_400_000 }.sumOf { Points.forWalk(it) }
    val need = 500 - points % 500
    val daysToNext = if (last30 > 0) (need / (last30 / 30.0)).roundToInt() else null
    Box(Modifier.fillMaxSize().background(Ground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = edge(), vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹", fontSize = 32.sp, color = Ink, modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable { onBack() }.padding(horizontal = 10.dp))
                Text("Level $level · ${Points.levelName(level)}", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF141A3C), Color(0xFF3B1C6E)))).padding(16.dp)) {
                Text("$points Punkte", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
                Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxWidth(Points.levelProgress(points).coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.horizontalGradient(listOf(ChartStart, ChartEnd, Neon))))
                }
                Text("Noch $need Punkte bis Level ${level + 1} · ${Points.levelName(level + 1)}" +
                    (daysToNext?.let { " · bei deinem Tempo in ca. $it Tagen" } ?: ""), fontSize = 14.sp, color = Color(0xFFD9D4FF))
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(14.dp)) {
                StepLabel("WOHER KOMMEN DIE PUNKTE?")
                Spacer(Modifier.height(8.dp))
                listOf("🚶 Spaziergänge & Läufe" to progress.walkPointsAll, "🏰 Gipfelbuch-Stempel" to progress.stampPoints,
                    "🎁 Wochenquests" to progress.questPoints, "💪 Training" to progress.trainingPoints, "😴 Schlaf" to progress.sleepPoints).chunked(2).forEach { row ->
                    Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (a, b) ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).padding(10.dp)) {
                                Text(a, fontSize = 12.sp, color = Muted); Text("+$b", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(14.dp)) {
                StepLabel("TEMPO")
                Spacer(Modifier.height(6.dp))
                RecordLine("Diesen Monat (Touren)", "+$thisM")
                RecordLine("Letzten Monat (Touren)", "+$lastM")
                RecordLine("Letzte 30 Tage", "+$last30")
                Text("Pro km gibt es 10 Punkte (Joggen 15), ab 7 km pro Tour 5 Extra-Punkte je km. Alle 500 Punkte ein Level.",
                    fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp), lineHeight = 18.sp)
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}
