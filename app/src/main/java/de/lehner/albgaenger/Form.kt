package de.lehner.albgaenger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import kotlin.math.exp

/**
 * Fitness, Ermüdung und Form – wie bei Suunto: Jede Tour/jedes Training gibt Belastung (aus Dauer und Puls).
 * Fitness = 42-Tage-Schnitt, Ermüdung = 7-Tage-Schnitt, Form = Fitness − Ermüdung.
 */
class FormCalc(store: Store, walks: List<Walk>, restHr: Int, maxHr: Int) {
    val days: List<LocalDate>
    val load = HashMap<LocalDate, Double>()
    val fitness = ArrayList<Double>(); val fatigue = ArrayList<Double>(); val form = ArrayList<Double>()

    init {
        val zone = ZoneId.systemDefault()
        walks.forEach { w ->
            val min = (w.end - w.start) / 60000.0
            if (min <= 0 || min > 600) return@forEach
            val l = if (w.avgHr > 0 && maxHr > restHr) {
                val r = ((w.avgHr - restHr).toDouble() / (maxHr - restHr)).coerceIn(0.0, 1.0)
                min * r * 0.64 * exp(1.92 * r)
            } else min * if (w.running) 1.0 else 0.35
            val d = Instant.ofEpochMilli(w.start).atZone(zone).toLocalDate()
            load[d] = (load[d] ?: 0.0) + l
        }
        Training.sessions(store.context).filter { !it.test }.forEach { s ->
            val d = Instant.ofEpochMilli(s.start).atZone(zone).toLocalDate()
            load[d] = (load[d] ?: 0.0) + 15.0
        }
        val today = LocalDate.now()
        val first = (load.keys.minOrNull() ?: today).coerceAtLeast(today.minusDays(365))
        days = generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.toList()
        // Startwert: Schnitt der ersten (bis zu) 6 Wochen, damit die Fitness nicht bei null anfängt
        val seedDays = days.take(42)
        val seed = if (seedDays.isEmpty()) 0.0 else seedDays.sumOf { load[it] ?: 0.0 } / seedDays.size
        var ctl = seed; var atl = seed
        days.forEach { d ->
            val l = load[d] ?: 0.0
            form.add(ctl - atl)   // Form am Morgen: Stand von gestern
            ctl += (l - ctl) / 42.0; atl += (l - atl) / 7.0
            fitness.add(ctl); fatigue.add(atl)
        }
    }

    val formNow get() = form.lastOrNull() ?: 0.0
    val fitnessNow get() = fitness.lastOrNull() ?: 0.0

    /** Genug Daten für eine echte Aussage (mindestens 3 Wochen mit Touren). */
    val enoughData get() = days.size >= 21 && load.size >= 5

    /** 0 = Luft nach oben, 1 = halten, 2 = wirst fitter, 3 = sehr viel. Großzügig: „zu viel“ erst bei deutlich mehr als sonst. */
    fun zone(f: Double, fit: Double): Int {
        val r = if (fit > 1) f / fit else f / 10
        return when { r > 0.15 -> 0; r > -0.15 -> 1; r > -0.50 -> 2; else -> 3 }
    }

    fun weekLoad(monday: LocalDate) = (0 until 7).sumOf { load[monday.plusDays(it.toLong())] ?: 0.0 }
}

private val ZoneNames = listOf("Luft nach oben", "Fitness halten", "Du wirst fitter", "Sehr viel – gönn dir Ruhe")
private val ZoneCols = listOf(Color(0xFFE9DDFF), Color(0xFFE3E8EA), Color(0xFFCDF3EC), Color(0xFFFFD9E4))
private val ZoneInk = listOf(Color(0xFF5B21B6), Color(0xFF5D6E75), Color(0xFF00756C), Color(0xFFC21E52))

@Composable
fun FormSection(store: Store, walks: List<Walk>, restHr: Int, maxHr: Int) {
    val f = remember(walks, restHr) { FormCalc(store, walks.filter { store.counts(it) || it.end > System.currentTimeMillis() - 400L * 86_400_000 }, restHr, maxHr) }
    var range by remember { mutableIntStateOf(90) }
    EText("Form", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    if (f.days.size < 7) { Card { EText("Für die Form braucht die App erst ein paar Tage mit Touren.", fontSize = 14.sp, color = Muted) }; return }
    val z = f.zone(f.formNow, f.fitnessNow)
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EText("Deine Form heute: ", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            if (f.enoughData) EText(ZoneNames[z], fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = ZoneInk[z])
            else EText("noch zu wenig Daten", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Muted)
        }
        EText(if (!f.enoughData) "Nach etwa drei Wochen mit Touren kann die App deine Form einschätzen. Bis dahin: einfach weiter so!" else when (z) {
            0 -> "Da geht noch mehr! Eine längere Runde bringt deine Fitness nach oben."
            1 -> "Du hältst deine Fitness. Mit ein, zwei Extra-Runden wirst du noch fitter."
            2 -> "Stark – du trainierst richtig gut und wirst fitter. Weiter so!"
            else -> "Du hast in den letzten Tagen deutlich mehr gemacht als sonst. Ein ruhigerer Tag hilft dir, danach geht's stark weiter."
        }, fontSize = 14.sp, color = Ink, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(30, 90, 365).forEach { r ->
                EText(if (r == 365) "Jahr" else "$r Tage", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (range == r) Color.White else Ink,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (range == r) Ink else Track)
                        .then(Modifier.clickableNoRipple { range = r }).padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
    }
    val n = minOf(range, f.days.size)
    val fit = f.fitness.takeLast(n); val fat = f.fatigue.takeLast(n); val form = f.form.takeLast(n)
    val p = growAnim(range)
    Card {
        EText("Fitness & Ermüdung", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        val dd = f.days.takeLast(n)
        fun dl(x: Float) = dd[(x * (dd.size - 1)).toInt().coerceIn(0, dd.size - 1)].format(java.time.format.DateTimeFormatter.ofPattern("EE d.M.", java.util.Locale.GERMANY))
        fun pts(v: List<Double>) = v.mapIndexed { i, x -> (if (v.size > 1) i / (v.size - 1f) else 0f) to x }
        SmoothChart(listOf(ChartLine(pts(fit), fmt = { "%.1f".format(java.util.Locale.GERMANY, it) }), ChartLine(pts(fat), Color(0xFFFF4FB0), primary = false, fmt = { "%.1f".format(java.util.Locale.GERMANY, it) })),
            xLabel = ::dl, height = 180.dp, animKey = range)
        Row(Modifier.padding(top = 6.dp)) {
            EText("━ Fitness (6 Wochen)", fontSize = 12.sp, color = Color(0xFF00A396), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            EText("━ Ermüdung (7 Tage)", fontSize = 12.sp, color = Color(0xFFFF4FB0), fontWeight = FontWeight.Bold)
        }
        EText("Steigt die Petrol-Linie, wirst du fitter. Belastung = Dauer × Puls jeder Tour (ohne Puls nach Tempo geschätzt), Krafttraining zählt mit.",
            fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
    Card {
        EText("Form-Verlauf", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        val dd = f.days.takeLast(n)
        fun dl(x: Float) = dd[(x * (dd.size - 1)).toInt().coerceIn(0, dd.size - 1)].format(java.time.format.DateTimeFormatter.ofPattern("EE d.M.", java.util.Locale.GERMANY))
        fun pts(v: List<Double>) = v.mapIndexed { i, x -> (if (v.size > 1) i / (v.size - 1f) else 0f) to x }
        val ref = fit.maxOrNull()?.coerceAtLeast(5.0) ?: 5.0
        val flo = -0.7 * ref; val fhi = 0.3 * ref
        Box(Modifier.fillMaxWidth()) {
            SmoothChart(listOf(ChartLine(pts(form.map { it.coerceIn(flo, fhi) }), fmt = { "%+.1f".format(java.util.Locale.GERMANY, it) })), xLabel = ::dl, height = 180.dp,
                lo = flo, hi = fhi, animKey = range, background = { y, _ ->
                    val bounds = listOf(fhi, 0.15 * ref, -0.15 * ref, -0.50 * ref, flo)
                    for (i in 0 until 4) drawRect(ZoneCols[i], Offset(0f, y(bounds[i])), Size(size.width, y(bounds[i + 1]) - y(bounds[i])))
                })
        }
        // Bereiche als Legende unter dem Diagramm, damit nichts die Kurve verdeckt
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Luft nach oben", "halten", "fitter", "sehr viel").forEachIndexed { i, t ->
                Row(Modifier.weight(1f).clip(RoundedCornerShape(999.dp)).background(ZoneCols[i]).padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    EText(t, fontSize = 10.sp, color = ZoneInk[i], fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
    // Woche gegen 6-Wochen-Schnitt und gegen letzte Woche
    val monday = LocalDate.now().with(DayOfWeek.MONDAY)
    val weeks = (6 downTo 0).map { monday.minusWeeks(it.toLong()) }
    val loads = weeks.map { f.weekLoad(it) }
    val avg6 = loads.dropLast(1).average()
    val last = loads[5]; val now = loads[6]
    // diese Woche hochrechnen auf eine ganze Woche zum fairen Vergleich
    val daysIn = LocalDate.now().dayOfWeek.value
    Card {
        EText("Belastung pro Woche", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(150.dp)) {
            Canvas(Modifier.fillMaxSize().padding(bottom = 18.dp)) {
                val hi = (loads.maxOrNull() ?: 1.0).coerceAtLeast(avg6).coerceAtLeast(1.0) * 1.1
                val bw = size.width / 7
                loads.forEachIndexed { i, v ->
                    val h = (size.height * v / hi * p).toFloat()
                    drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(ChartEnd, ChartStart), startY = size.height - h, endY = size.height), Offset(i * bw + bw * 0.2f, size.height - h), Size(bw * 0.6f, h), CornerRadius(8.dp.toPx()), alpha = if (i == 6) 1f else 0.4f)
                }
                val ay = (size.height * (1 - avg6 / hi)).toFloat()
                drawLine(Color(0xFF00C2A8), Offset(0f, ay), Offset(size.width, ay), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                weeks.forEachIndexed { i, w -> EText(if (i == 6) "diese" else "KW ${w.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}", fontSize = 10.sp, color = Muted,
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center) }
            }
        }
        val vsLast = if (last > 0) ((now / daysIn * 7) / last - 1) * 100 else 0.0
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Tile("%+.0f %%".format(vsLast), "zur letzten Woche (hochgerechnet)", if (vsLast >= 0) GreenTint else YellowTint, if (vsLast >= 0) GreenDark else YellowDark, Modifier.weight(1f))
            Tile("%+.0f %%".format(if (avg6 > 0) ((now / daysIn * 7) / avg6 - 1) * 100 else 0.0), "zum 6-Wochen-Schnitt", BlueTint, BlueDark, Modifier.weight(1f))
        }
        EText("Grüne Linie = Schnitt der letzten 6 Wochen. Mehr als sonst ist gut – erst bei sehr viel mehr warnt die App.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun growAnim(key: Any): Float {
    val a = remember(key) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, androidx.compose.animation.core.tween(1200)) }
    return a.value
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit) = this.clickable(onClick = onClick)
