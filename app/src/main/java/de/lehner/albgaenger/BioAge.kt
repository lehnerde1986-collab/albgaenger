package de.lehner.albgaenger

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/** Ein Einflussfaktor aufs Bio-Alter: negativ = macht jünger. */
data class BioFactor(val name: String, val years: Double, val note: String)

/**
 * Biologisches Alter – ähnlich wie Whoop Age / Garmin Fitnessalter: echtes Alter plus/minus Jahre
 * aus Bewegung, Ruhepuls, Ausdauer (VO2max, falls die Uhr sie liefert), Schlaf, Regelmäßigkeit, Gewicht und Krafttraining.
 * Jeder Tag wird aus den 30 bzw. 14 Tagen davor berechnet, damit der Wert ruhig bleibt.
 */
object BioAge {
    private fun clamp(v: Double, lo: Double, hi: Double) = v.coerceIn(lo, hi)

    class Inputs(val store: Store, val walks: List<Walk>, val rest: Map<LocalDate, Long>, val restIsReal: Boolean,
                 val vo2: List<Pair<Long, Double>>, val nights: List<Night>)

    fun factors(i: Inputs, d: LocalDate): List<BioFactor> {
        val st = i.store
        val zone = ZoneId.systemDefault()
        val out = ArrayList<BioFactor>()
        // Bewegung: Schritte und aktive Minuten der letzten 30 Tage
        val days = (1..30).map { d.minusDays(it.toLong() - 1) }
        val steps = days.map { st.stepsOn(it) }.filter { it > 0 }
        if (steps.size >= 5) {
            val avg = steps.average()
            val minutes = i.walks.filter { val wd = Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate(); wd in days.last()..d }
                .sumOf { (it.end - it.start) / 60000.0 } / 30 * 7
            val y = clamp(-(avg - 7500) / 2500 * 0.5, -2.0, 2.0) + when { minutes >= 300 -> -0.5; minutes >= 150 -> -0.3; minutes < 60 -> 0.5; else -> 0.0 }
            out += BioFactor("Schritte & aktive Minuten", y, "Ø %,d Schritte · %d Min./Woche".format(Locale.GERMANY, avg.toLong(), minutes.toInt()))
        }
        // Ruhepuls
        val rhr = i.rest.filterKeys { it in d.minusDays(13)..d }.values.sorted()
        if (rhr.size >= 3) {
            val v = rhr[rhr.size / 2].toDouble() + if (i.restIsReal) 0 else 10
            out += BioFactor("Ruhepuls", clamp((v - 62) / 4 * 0.4, -1.5, 2.0), "Ø %.0f Schläge/min".format(v) + if (i.restIsReal) "" else " (geschätzt)")
        }
        // Ausdauer – nur wenn die Uhr VO2max liefert
        val dMs = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        i.vo2.lastOrNull { it.first < dMs }?.let { (_, v) ->
            val norm = 47 - 0.32 * (st.profileAge.coerceIn(18, 90) - 20)
            out += BioFactor("Ausdauer (VO2max)", clamp((norm - v) / 3 * 0.5, -2.0, 3.0), "%.1f ml/kg/min (Schnitt für dein Alter ca. %.0f)".format(Locale.GERMANY, v, norm))
        }
        // Schlaf (14 Nächte)
        val ns = i.nights.filter { it.date in d.minusDays(13)..d }
        if (ns.size >= 4) {
            val m = ns.map { it.asleep }.average()
            val y = when { m >= 450 && m <= 570 -> -0.3; m >= 390 -> 0.3; m >= 360 -> 0.6; m < 360 -> 1.0; else -> 0.3 }
            out += BioFactor("Schlaf", y, "Ø ${hhmm(m.toInt())} pro Nacht")
            val reg = Sleep.regularity(ns)
            out += BioFactor("Regelmäßigkeit", when { reg <= 30 -> -0.2; reg <= 60 -> 0.0; else -> 0.4 }, "Zubettgehen ±$reg min")
        }
        // Gewicht / BMI
        val h = st.profileHeight
        val w = st.weights.lastOrNull { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() <= d }
        if (h in 120..230 && w != null) {
            val bmi = w.kg / ((h / 100.0) * (h / 100.0))
            out += BioFactor("Gewicht / BMI", bmiYears(bmi), "%.1f kg · BMI %.1f".format(Locale.GERMANY, w.kg, bmi))
        }
        // Krafttraining (30 Tage)
        val from = d.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()
        val tr = Training.sessions(st.context).count { !it.test && it.start in from until dMs }
        out += BioFactor("Krafttraining", when { tr >= 8 -> -0.4; tr >= 4 -> -0.2; else -> 0.0 }, "$tr Einheiten in 30 Tagen")
        return out
    }

    fun bmiYears(bmi: Double) = when { bmi < 18.5 -> 0.5; bmi < 25 -> -0.3; bmi < 30 -> 0.4; bmi < 35 -> 1.2; bmi < 40 -> 2.0; else -> 2.8 }

    fun value(i: Inputs, d: LocalDate): Double? {
        val age = i.store.profileAge
        if (age !in 10..99) return null
        val f = factors(i, d)
        if (f.size < 3) return null
        return age + f.sumOf { it.years }
    }

    /** Verlauf der letzten [days] Tage (Tage ohne genug Daten fehlen). */
    fun history(i: Inputs, days: Int): List<Pair<LocalDate, Double>> {
        val today = LocalDate.now()
        return (days - 1 downTo 0).mapNotNull { k -> val d = today.minusDays(k.toLong()); value(i, d)?.let { d to it } }
    }

    suspend fun load(c: Context, store: Store, walks: List<Walk>): Inputs = withContext(Dispatchers.IO) {
        val h = Health(c, store)
        val real = h.restingHeartRate(120)
        val restIsReal = real.size >= 3
        val rest = if (restIsReal) real else h.dailyMinHeartRate(120).filterValues { it in 35..120 }
        Inputs(store, walks, rest, restIsReal, h.vo2max(365), Sleep.nights(c))
    }

    // kleiner Speicher, damit „Heute“ sofort etwas zeigt
    fun save(c: Context, hist: List<Pair<LocalDate, Double>>) {
        val a = JSONArray(); hist.forEach { a.put("${it.first}|${it.second}") }
        c.getSharedPreferences("bioage", 0).edit().putString("h", a.toString()).apply()
    }
    fun cached(c: Context): List<Pair<LocalDate, Double>> = try {
        val a = JSONArray(c.getSharedPreferences("bioage", 0).getString("h", "[]"))
        (0 until a.length()).map { a.getString(it).split("|").let { p -> LocalDate.parse(p[0]) to p[1].toDouble() } }
    } catch (_: Exception) { emptyList() }
}

private val BInk = Color(0xFF1E2A33)

/** Karte auf „Heute“: Bio-Alter, Veränderung in 14 Tagen und kleine Kurve. */
@Composable
fun BioAgeCard(store: Store, walks: List<Walk>, onOpen: () -> Unit) {
    val c = LocalContext.current
    var hist by remember { mutableStateOf(BioAge.cached(c)) }
    LaunchedEffect(walks) {
        val i = BioAge.load(c, store, walks)
        val h = withContext(Dispatchers.Default) { BioAge.history(i, 30) }
        if (h.isNotEmpty()) { hist = h; BioAge.save(c, h) }
    }
    val last = hist.takeLast(14)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(CardBg).clickable { onOpen() }.padding(horizontal = 18.dp, vertical = 14.dp)) {
        if (last.isEmpty()) {
            Text("Bio-Alter", fontSize = 13.sp, color = Muted)
            Text(if (store.profileAge !in 10..99) "Trag im Profil dein Alter ein, dann rechnet die App dein Bio-Alter aus."
                else "Wird berechnet, sobald ein paar Tage Schritte, Puls und Schlaf da sind.", fontSize = 14.sp, color = Ink)
            return@Column
        }
        val now = last.last().second; val then = last.first().second; val diff = now - then
        val g = remember { Animatable(0f) }
        LaunchedEffect(Unit) { g.animateTo(1f, tween(1200)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Bio-Alter ›", fontSize = 13.sp, color = Muted)
                Text("%.1f".format(Locale.GERMANY, now), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = Blue)
                Text((if (diff <= 0) "▼ " else "▲ ") + "%.1f".format(Locale.GERMANY, abs(diff)) + " in ${last.size} Tagen", fontSize = 12.sp,
                    fontWeight = FontWeight.Bold, color = if (diff <= 0) BlueDark else Red)
                Text("echt ${store.profileAge}", fontSize = 12.sp, color = Muted)
            }
            Spacer(Modifier.width(12.dp))
            Canvas(Modifier.weight(1f).height(64.dp)) {
                if (last.size < 2) return@Canvas
                val lo = last.minOf { it.second } - 0.2; val hi = last.maxOf { it.second } + 0.2
                fun y(v: Double) = (size.height * (1 - (v - lo) / (hi - lo))).toFloat()
                val p = Path(); last.forEachIndexed { k, (_, v) -> val x = size.width * k / (last.size - 1); if (k == 0) p.moveTo(x, y(v)) else p.lineTo(x, y(v)) }
                clipRect(right = size.width * g.value) { drawPath(p, Blue, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                if (g.value > 0.98f) {
                    val e = Offset(size.width, y(now))
                    drawCircle(BInk, 7.dp.toPx(), e); drawCircle(Neon, 5.dp.toPx(), e)
                }
            }
        }
    }
}

/** Ausführliche Seite in der Statistik. */
@Composable
fun BioAgeSection(store: Store, walks: List<Walk>) {
    val c = LocalContext.current
    var inputs by remember { mutableStateOf<BioAge.Inputs?>(null) }
    var hist by remember { mutableStateOf<List<Pair<LocalDate, Double>>>(emptyList()) }
    var range by remember { mutableIntStateOf(30) }
    LaunchedEffect(walks) { val i = BioAge.load(c, store, walks); inputs = i; hist = withContext(Dispatchers.Default) { BioAge.history(i, 180) } }
    Text("Bio-Alter", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    val i = inputs
    if (i == null) { Card { Text("Wird berechnet …", fontSize = 14.sp, color = Muted) }; return }
    if (hist.isEmpty()) {
        Card { Text(if (store.profileAge !in 10..99) "Trag unter Ich im Profil dein Geburtsjahr bzw. Alter ein." else "Für das Bio-Alter braucht die App erst ein paar Tage mit Schritten, Puls oder Schlaf.", fontSize = 14.sp, color = Ink) }
        return
    }
    val now = hist.last().second
    val week = hist.firstOrNull { it.first >= LocalDate.now().minusDays(7) }?.second ?: now
    val start = hist.first().second
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(BInk).padding(20.dp)) {
        Text("Biologisches Alter", fontSize = 14.sp, color = Color(0xFF9FB3BC))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("%.1f".format(Locale.GERMANY, now), fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, color = Neon, lineHeight = 60.sp)
            Text("  Jahre · echt ${store.profileAge}", fontSize = 15.sp, color = Color(0xFF9FB3BC), modifier = Modifier.padding(bottom = 10.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf((now - week) to "diese Woche", (now - start) to "seit Start").forEach { (d, t) ->
                Text((if (d <= 0) "▼ " else "▲ ") + "%.1f %s".format(Locale.GERMANY, abs(d), t), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                    color = Color.White, modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(if (d <= 0) Blue else Red).padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }
    // Verlauf
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Verlauf", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
            listOf(7 to "Woche", 30 to "Monat", 365 to "Jahr").forEach { (r, n) ->
                Text(n, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (range == r) Color.White else Ink,
                    modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(999.dp)).background(if (range == r) Ink else Track).clickable { range = r }.padding(horizontal = 11.dp, vertical = 7.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        val list = hist.takeLast(range)
        val real = store.profileAge.toDouble()
        val g = remember(range) { Animatable(0f) }
        LaunchedEffect(range) { g.animateTo(1f, tween(1000)) }
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            if (list.size < 2) return@Canvas
            val lo = minOf(list.minOf { it.second }, real) - 0.5; val hi = maxOf(list.maxOf { it.second }, real) + 0.5
            fun y(v: Double) = (size.height * (1 - (v - lo) / (hi - lo))).toFloat()
            drawLine(Purple, Offset(0f, y(real)), Offset(size.width, y(real)), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
            val p = Path(); list.forEachIndexed { k, (_, v) -> val x = size.width * k / (list.size - 1); if (k == 0) p.moveTo(x, y(v)) else p.lineTo(x, y(v)) }
            clipRect(right = size.width * g.value) { drawPath(p, Blue, style = Stroke(3.5f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
        Text("Lila Linie = dein echtes Alter (${store.profileAge})", fontSize = 12.sp, color = Purple, modifier = Modifier.padding(top = 6.dp))
    }
    // Einflüsse
    val f = BioAge.factors(i, LocalDate.now())
    Card {
        Text("Was dein Alter bestimmt", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("Petrol = macht dich jünger · Rot = macht dich älter", fontSize = 12.sp, color = Muted)
        f.forEachIndexed { k, b ->
            val g = remember { Animatable(0f) }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(150L + k * 100); g.animateTo(1f, tween(700)) }
            Column(Modifier.padding(top = 10.dp)) {
                Row {
                    Text(b.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                    Text("%+.1f J".format(Locale.GERMANY, b.years), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (b.years <= 0) BlueDark else Red)
                }
                Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Track)) {
                    val frac = (abs(b.years) / 3.0).coerceIn(0.03, 1.0).toFloat() * 0.5f * g.value
                    Row(Modifier.fillMaxSize()) {
                        if (b.years <= 0) { Spacer(Modifier.weight((0.5f - frac).coerceAtLeast(0.001f))); Box(Modifier.weight(frac.coerceAtLeast(0.001f)).fillMaxHeight().background(Blue)); Spacer(Modifier.weight(0.5f)) }
                        else { Spacer(Modifier.weight(0.5f)); Box(Modifier.weight(frac.coerceAtLeast(0.001f)).fillMaxHeight().background(Red)); Spacer(Modifier.weight((0.5f - frac).coerceAtLeast(0.001f))) }
                    }
                    Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(Ink))
                }
                Text(b.note, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (f.none { it.name.startsWith("Ausdauer") }) Text("Ausdauer (VO2max) fehlt noch – sie kommt dazu, sobald die Uhr sie an Health Connect schickt.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 10.dp))
    }
    // Tipps
    val tips = ArrayList<String>()
    val h = store.profileHeight; val w = store.weights.lastOrNull()
    if (h in 120..230 && w != null) {
        val b1 = w.kg / ((h / 100.0) * (h / 100.0)); val b2 = (w.kg - 5) / ((h / 100.0) * (h / 100.0))
        val gain = BioAge.bmiYears(b1) - BioAge.bmiYears(b2)
        tips += if (gain > 0) "5 kg weniger ≈ −%.1f Jahre".format(Locale.GERMANY, gain) else "Jedes Kilo weniger bringt dich näher an die nächste Stufe"
    }
    f.firstOrNull { it.name == "Schlaf" && it.years > 0 }?.let { tips += "Jede Nacht 7:30 h schlafen ≈ −%.1f Jahre".format(Locale.GERMANY, it.years + 0.3) }
    f.firstOrNull { it.name == "Krafttraining" && it.years > -0.4 }?.let { tips += "2× Krafttraining pro Woche ≈ −%.1f Jahre".format(Locale.GERMANY, 0.4 + it.years) }
    f.firstOrNull { it.name.startsWith("Schritte") && it.years > -2.0 }?.let { tips += "Mehr Schritte und Minuten: bis zu −%.1f Jahre drin".format(Locale.GERMANY, 2.5 + it.years) }
    if (tips.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(CardBg).border(2.dp, Neon, RoundedCornerShape(32.dp)).padding(20.dp)) {
        Text("💡 So wirst du am schnellsten jünger", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        tips.take(3).forEach { Text("• $it", fontSize = 15.sp, color = Ink, modifier = Modifier.padding(top = 6.dp)) }
    }
    Text("Grobe Schätzung nach dem Vorbild von Whoop und Garmin – kein medizinischer Wert.", fontSize = 12.sp, color = Muted)
}
