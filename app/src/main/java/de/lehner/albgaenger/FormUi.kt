package de.lehner.albgaenger

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

private val FNightA = Color(0xFF141A3C)
private val FNightB = Color(0xFF3B1C6E)
private val FLila = Color(0xFFB9B3E6)
private val FOrange = Color(0xFFFF8A3D)
private val FPink = Color(0xFFFF4FB0)
private val FTeal = Color(0xFF00A396)

private fun rich(t: String) = buildAnnotatedString {
    var rest = t
    while (rest.isNotEmpty()) {
        val i = rest.indexOf("<b>")
        if (i < 0) { append(rest); break }
        append(rest.substring(0, i)); val j = rest.indexOf("</b>", i)
        withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(rest.substring(i + 3, if (j < 0) rest.length else j)) }
        rest = if (j < 0) "" else rest.substring(j + 4)
    }
}

fun formColor(d: Form.Day) = when { d.ill -> FPink; d.score >= 75 -> Neon; d.score >= 55 -> FTeal; d.score >= 35 -> FOrange; else -> FPink }

@Composable
private fun NightCard(col: Color, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().shadow(16.dp, shape, ambientColor = col.copy(alpha = 0.45f), spotColor = col.copy(alpha = 0.45f)).clip(shape)
        .background(Brush.linearGradient(listOf(FNightA, FNightB))).border(1.5.dp, col.copy(alpha = 0.65f), shape).padding(16.dp), content = content)
}

/** Tagesform-Karte: Ring 0–100, Erklärung, Gründe, Tipps – bei Infekt-Verdacht mit Frage nach kleinerem Ziel. */
@Composable
fun TagesformCard(store: Store) {
    val c = LocalContext.current
    LaunchedEffect(Unit) { try { Form.refresh(c, store) } catch (_: Exception) { } }
    val d = remember(Form.tick) { Form.today(c) } ?: return
    val col = formColor(d)
    NightCard(col) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val sw = 10.dp.toPx()
                    drawArc(Color.White.copy(alpha = 0.15f), 0f, 360f, false, style = Stroke(sw), topLeft = Offset(sw / 2, sw / 2), size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw))
                    drawArc(col, -90f, 360f * d.score / 100f, false, style = Stroke(sw, cap = StrokeCap.Round), topLeft = Offset(sw / 2, sw / 2), size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw))
                }
                EText("${d.score}", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                EText("DEINE TAGESFORM", fontSize = 11.sp, letterSpacing = 1.sp, color = FLila)
                EText((if (d.ill) "🤧 " else "") + d.label, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = col, lineHeight = 24.sp)
                EText(d.sub, fontSize = 13.sp, color = FLila)
            }
        }
        if (d.reason.isNotEmpty()) EText(d.reason, fontSize = 14.sp, color = Color.White, lineHeight = 19.sp, modifier = Modifier.padding(top = 10.dp))
        Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
            d.parts.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    EText("${p.icon} ${p.name}", fontSize = 14.sp, color = Color.White, modifier = Modifier.weight(1f))
                    EText(p.text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (p.bad) FPink else Neon)
                }
            }
        }
        d.tips.forEach { Text(rich(it), fontSize = 14.sp, color = Color.White, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp)) }
        // Erkältung: Schrittziel freiwillig senken
        val today = LocalDate.now()
        val prefs = c.getSharedPreferences("form", 0)
        var asked by remember { mutableStateOf(prefs.getBoolean("ask_$today", false) || store.dayGoal(today) != null) }
        if (d.ill && !asked) {
            val normal = store.goalOn(today)
            val low = (normal * 0.6 / 500).toInt() * 500
            EText("🎯 Ziel heute auf ${"%,d".format(java.util.Locale.GERMANY, low)} senken? Deine Serie bleibt geschützt.", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = Neon, modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EText("Ja, senken", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon)
                    .clickable { store.setDayGoal(today, low); prefs.edit().putBoolean("ask_$today", true).apply(); asked = true; Haptics.tick(c); WidgetDraw.updateAll(c) }.padding(horizontal = 16.dp, vertical = 9.dp))
                EText("Nein, Ziel bleibt", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.14f))
                    .clickable { prefs.edit().putBoolean("ask_$today", true).apply(); asked = true }.padding(horizontal = 16.dp, vertical = 9.dp))
            }
        } else if (store.dayGoal(today) != null) EText("🎯 Ziel heute: ${"%,d".format(java.util.Locale.GERMANY, store.goalOn(today))} Schritte (gesenkt)", fontSize = 13.sp,
            color = FLila, modifier = Modifier.padding(top = 8.dp).clickable { store.setDayGoal(today, null); asked = true; WidgetDraw.updateAll(c) })
    }
}

fun hrZone(bpm: Int, maxHr: Int): Pair<String, Color> {
    val p = bpm.toDouble() / maxHr
    return when {
        p < 0.5 -> "entspannt" to FTeal
        p < 0.6 -> "Zone 1 · locker" to FTeal
        p < 0.7 -> "Zone 2 · Ausdauer" to Color(0xFF7BD88F)
        p < 0.8 -> "Zone 3 · Fettverbrennung" to Neon
        p < 0.9 -> "Zone 4 · Tempo" to FOrange
        else -> "Zone 5 · Spitze" to FPink
    }
}

/** Puls-Kachel P2: letzter Wert, pochende Herzschlag-Linie, Tagesverlauf minütlich, Ruhe/Tief/Hoch/Schnitt. */
@Composable
fun PulseCard(store: Store) {
    val c = LocalContext.current
    var hr by remember { mutableStateOf<List<Pair<Long, Int>>>(emptyList()) }
    var rest by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        val h = Health(c, store)
        rest = HrLog.nightRest(c, LocalDate.now()) ?: try { h.restingHeartRate(3).let { it[LocalDate.now()] ?: it[LocalDate.now().minusDays(1)] } ?: h.dailyMinHeartRate(2)[LocalDate.now()] } catch (_: Exception) { null }
        hr = HrLog.merge(try { h.hrToday() } catch (_: Exception) { emptyList() }, HrLog.today(c))
        // Danach nur noch Neues nachladen – schnell und sparsam
        while (true) {
            delay(30_000)
            val from = java.time.Instant.ofEpochMilli((hr.lastOrNull()?.first ?: 0L) + 60_000)
            val add = try { h.hrSince(maxOf(from, LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant())) } catch (_: Exception) { emptyList() }
            hr = HrLog.merge(HrLog.merge(hr, emptyList()) + add, HrLog.today(c))
        }
    }
    val live = HrSensor.live()
    // Live-Wert in die Kurve, jede Minute ein Punkt
    LaunchedEffect(live != null) {
        while (HrSensor.live() != null) {
            val m = System.currentTimeMillis() / 60_000 * 60_000
            HrSensor.live()?.let { l -> hr = (hr.filter { it.first != m } + (m to l)).sortedBy { it.first } }
            delay(15_000)
        }
    }
    if (hr.isEmpty() && live == null) return
    if (hr.isEmpty()) hr = listOf(System.currentTimeMillis() to live!!)
    val maxHr = 220 - (store.profileAge.takeIf { it in 10..99 } ?: 40)
    val last = if (live != null) System.currentTimeMillis() else hr.last().first
    val bpm = live ?: hr.last().second
    val (zone, _) = hrZone(bpm, maxHr)
    val ago = ((System.currentTimeMillis() - last) / 60_000).toInt()
    val src = when (Wear.mode(c)) { "whoop" -> "WHOOP"; "samsung" -> "Samsung"; else -> "Health Connect" }
    val beat by rememberInfiniteTransition(label = "ekg").animateFloat(0f, 1f, infiniteRepeatable(tween((60_000 / bpm.coerceIn(40, 200)) * 3, easing = LinearEasing), RepeatMode.Restart), label = "e")
    NightCard(FPink) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EText("❤️ Puls", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = FPink, modifier = Modifier.weight(1f))
            EText(when { live != null -> "● live · $src"; ago < 1 -> "gerade eben · $src"; ago < 90 -> "vor $ago Min. · $src"; else -> "vor ${ago / 60} Std. · $src wartet auf Abgleich" },
                fontSize = 12.sp, color = if (live != null) Neon else FLila)
        }
        // Akku des Bands (nur wenn das Band ihn über Bluetooth herausgibt)
        HrSensor.batteryKnown(c)?.let { b ->
            Text(if (b < 20) "Band-Akku $b % – bitte bald laden" else "Band-Akku $b %", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = if (b < 20) FPink else FLila, modifier = Modifier.padding(top = 2.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            EText("$bpm", fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                EText("bpm", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                EText(zone, fontSize = 12.sp, color = FLila)
                if (live != null && HrSensor.hrv > 0) EText("HRV ${HrSensor.hrv} ms · live", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Neon)
            }
            // Herzschlag-Linie, läuft im Takt des Pulses
            Canvas(Modifier.width(130.dp).height(46.dp)) {
                val w = size.width; val h = size.height; val mid = h * 0.6f
                val period = w / 3f
                val p = Path()
                var x = -period * beat
                p.moveTo(0f, mid)
                while (x < w + period) {
                    val pts = listOf(0f to mid, 0.55f to mid, 0.62f to h * 0.25f, 0.68f to h * 0.95f, 0.74f to 0f, 0.8f to h * 0.8f, 0.86f to mid, 1f to mid)
                    pts.forEach { (fx, y) -> val px = x + fx * period; if (px in 0f..w) p.lineTo(px, y) }
                    x += period
                }
                drawPath(p, FPink.copy(alpha = 0.35f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(p, FPink, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        // Tagesverlauf
        val zone0 = ZoneId.systemDefault()
        val t0 = LocalDate.now().atStartOfDay(zone0).toInstant().toEpochMilli().coerceAtLeast(hr.first().first - 1)
        val lo = (hr.minOf { it.second } - 5).coerceAtLeast(30); val hi = hr.maxOf { it.second } + 5
        Canvas(Modifier.fillMaxWidth().height(64.dp).padding(top = 6.dp)) {
            val span = (hr.last().first - t0).coerceAtLeast(1)
            fun x(t: Long) = (t - t0).toFloat() / span * size.width
            fun y(v: Int) = size.height - (v - lo).toFloat() / (hi - lo) * size.height
            // Lücken (Band nicht abgeglichen) nicht als gerade Linie überbrücken
            val line = Path(); var prevT = 0L
            hr.forEachIndexed { i, (t, v) -> if (i == 0 || t - prevT > 20 * 60_000) line.moveTo(x(t), y(v)) else line.lineTo(x(t), y(v)); prevT = t }

            drawPath(line, Neon, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
            val lp = hr.last()
            drawCircle(FPink, 4.5.dp.toPx(), Offset(x(lp.first), y(lp.second))); drawCircle(Color.White, 4.5.dp.toPx(), Offset(x(lp.first), y(lp.second)), style = Stroke(2.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth()) {
            EText(java.time.Instant.ofEpochMilli(hr.first().first).atZone(zone0).let { "%d Uhr".format(it.hour) }, fontSize = 11.sp, color = FLila, modifier = Modifier.weight(1f))
            EText("jetzt", fontSize = 11.sp, color = FLila)
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            listOf("Ruhe" to (rest?.toString() ?: "–"), "Tief" to "${hr.minOf { it.second }}", "Hoch" to "${hr.maxOf { it.second }}", "Ø heute" to "${hr.map { it.second }.average().toInt()}").forEach { (a, b) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    EText(a, fontSize = 11.sp, color = FLila); EText(b, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
        }
    }
}




/** Check-in-Karte auf Heute: letzte Auswertung des Tages mit Ampel. */
@Composable
fun CheckInCard() {
    val c = LocalContext.current
    val r = remember(CheckIn.tick) { CheckIn.last(c) } ?: return
    // Der Morgen-Check ist nur bis 12 Uhr interessant; danach erst wieder der Abend-Check (ab 19:30)
    if (r.kind == "Morgen" && java.time.LocalTime.now().hour >= 12) return
    val col = when (r.amp) { 'r' -> FPink; 'y' -> Neon; else -> Color(0xFF7BD88F) }
    NightCard(col) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EText("CHECK-IN · ${r.kind.uppercase()} · " + java.time.Instant.ofEpochMilli(r.time).atZone(ZoneId.systemDefault()).toLocalTime().let { "%d:%02d".format(it.hour, it.minute) },
                fontSize = 11.sp, letterSpacing = 1.sp, color = FLila, modifier = Modifier.weight(1f))
        }
        EText(r.title.replace(Regex(" [🟢🟡🔴]$"), ""), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 23.sp, modifier = Modifier.padding(top = 6.dp))
        r.lines.forEach { EText(it, fontSize = 13.sp, color = FLila, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp)) }
        r.rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                EText("${row.icon} ${row.name}", fontSize = 14.sp, color = Color.White, modifier = Modifier.weight(1f))
                EText(row.value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = when (row.amp) { 'r' -> FPink; 'y' -> Neon; else -> Color(0xFF7BD88F) })
            }
        }
        EText("💡 " + r.tip, fontSize = 13.sp, color = FLila, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}


private val FOrangeK = Color(0xFFFF8A3D)

/** Kalorien-Karte: Verbrauch (Grundumsatz + Bewegung aus dem Puls), Gegessenes aus der Familien-App, Bilanz, 7 Tage. */
@Composable
fun KcalCard(store: Store) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    var days by remember { mutableStateOf<List<Triple<LocalDate, Energy.Burn, Int?>>>(emptyList()) }
    LaunchedEffect(Energy.tick) {
        val hc = try { Health(c, store).hrToday() } catch (_: Exception) { emptyList() }
        val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            (6 downTo 0).map { i -> val d = today.minusDays(i.toLong()); Triple(d, Energy.day(c, store, d, if (i == 0) hc else emptyList()), FamilyFood.cached(c, d)) }
        }
        days = list
        if (FamilyFood.code(c) != null) {
            val fresh = (6 downTo 0).map { i -> FamilyFood.fetch(c, store, today.minusDays(i.toLong())) }
            days = list.mapIndexed { i, t -> Triple(t.first, t.second, fresh[i] ?: t.third) }
        }
    }
    if (days.isEmpty()) return
    var pick by remember { mutableStateOf(-1) }
    val idx = if (pick in days.indices) pick else days.lastIndex
    val (selDay, b, eaten) = days[idx]
    val isToday = selDay == today
    val fmt = { n: Int -> "%,d".format(java.util.Locale.GERMANY, n) }
    val signed = { n: Int -> (if (n > 0) "+" else if (n < 0) "−" else "±") + fmt(kotlin.math.abs(n)) }
    NightCard(FOrangeK) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EText("🔥 Kalorien", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = FOrangeK, modifier = Modifier.weight(1f))
            EText(if (isToday) "heute bis jetzt" else selDay.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d. MMMM", java.util.Locale.GERMANY)),
                fontSize = 12.sp, color = FLila, maxLines = 1)
        }
        val bal = eaten?.let { it - b.total }
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
            EText(if (bal != null) signed(bal) else fmt(b.total), fontSize = 46.sp, fontWeight = FontWeight.ExtraBold, color = if (bal != null && bal > 0) FOrangeK else Neon)
            EText(if (bal != null) "  kcal Bilanz" else "  kcal verbraucht", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
        }
        // Heute ist der Tag noch nicht vorbei: Hochrechnung bis Mitternacht (nur Grundumsatz dazu)
        val endBal = if (isToday && eaten != null) eaten - (b.total + Energy.restOfDay(store)) else null
        when {
            endBal != null -> EText("Bis Mitternacht kommen noch ca. ${fmt(Energy.restOfDay(store))} kcal Grundumsatz dazu → voraussichtlich ${signed(endBal)} kcal" +
                (if (endBal <= 0) " – gut für dein Abnehmziel" else ""), fontSize = 12.sp, color = if (endBal <= 0) Neon else FOrangeK)
            bal != null -> EText(if (bal <= 0) "im Minus – gut für dein Abnehmziel" else "im Plus – mehr gegessen als verbraucht", fontSize = 12.sp, color = if (bal <= 0) Neon else FOrangeK)
            !isToday && FamilyFood.code(c) != null -> EText("an diesem Tag kein Essen in der Familien-App eingetragen", fontSize = 12.sp, color = FLila)
        }
        Spacer(Modifier.height(10.dp))
        @Composable fun line(k: String, v: String, col: Color = Color.White) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            EText(k, fontSize = 14.sp, color = FLila, modifier = Modifier.weight(1f)); EText(v, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = col)
        }
        line("Grundumsatz", fmt(b.bmr) + " kcal")
        line("Bewegung (Puls & Schritte)", "+ " + fmt(b.active) + " kcal")
        line("Verbraucht", fmt(b.total) + " kcal", Neon)
        if (eaten != null) line("Gegessen (Familien-App)", fmt(eaten) + " kcal", FOrangeK)
        val wd = remember(WhoopApi.tick, selDay) { WhoopApi.get(c, selDay) }
        wd?.kcal?.takeIf { it > 0 }?.let { line(if (isToday) "Laut WHOOP (seit dem Aufwachen)" else "Verbraucht laut WHOOP", fmt(it) + " kcal") }
        wd?.strain?.let { line("WHOOP-Strain", "%.1f von 21".format(java.util.Locale.GERMANY, it), FPink) }
        val cal = remember(WhoopApi.tick) { Energy.whoopFactor(c) }
        if (cal != 1.0) EText("Unsere Schätzung ist an deine WHOOP-Werte angeglichen (×%.2f).".format(java.util.Locale.GERMANY, cal), fontSize = 11.sp, color = FLila)
        // 7 Tage – antippen zeigt den Tag oben
        Spacer(Modifier.height(12.dp))
        val anyBal = days.any { it.third != null }
        EText((if (anyBal) "Bilanz der letzten 7 Tage" else "Verbrauch der letzten 7 Tage") + " · Tag antippen", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = FLila)
        val vals = days.map { (_, bb, e) -> if (e != null) (e - bb.total) else if (anyBal) null else bb.total }
        val mx = vals.filterNotNull().maxOfOrNull { kotlin.math.abs(it) }?.coerceAtLeast(1)?.toFloat() ?: 1f
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            days.forEachIndexed { i, (d, _, _) ->
                val v = vals[i]
                val sel = i == idx
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                    .clickable { pick = i }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val col = when { v == null -> Color.White.copy(alpha = 0.25f); !anyBal -> Color.White.copy(alpha = 0.45f); v <= 0 -> Neon; else -> FOrangeK }
                    // Zahl über dem Balken
                    EText(when { v == null -> "–"; !anyBal -> "%.1fk".format(java.util.Locale.GERMANY, v / 1000.0); else -> (if (v > 0) "+" else "−") + fmt(kotlin.math.abs(v)) },
                        fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = if (v == null) FLila else col, maxLines = 1, softWrap = false)
                    Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height(if (v == null) 3.dp else (56 * kotlin.math.abs(v) / mx).coerceAtLeast(3f).dp).clip(RoundedCornerShape(5.dp)).background(col))
                    }
                    EText(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.GERMANY).take(2), fontSize = 10.sp,
                        fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Normal, color = if (sel) Color.White else FLila, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
        // Schnitt der abgeschlossenen Tage (heute zählt erst, wenn er vorbei ist)
        val past = days.filter { it.first < today && it.third != null }.map { it.third!! - it.second.total }
        if (past.isNotEmpty()) {
            val avg = past.average().toInt()
            val kgWeek = avg * 7 / 7700.0
            val (verdict, vc) = when {
                avg <= -300 -> "auf gutem Weg 👍" to Neon
                avg < 0 -> "leichtes Minus – es geht langsam voran" to Neon
                else -> "im Plus – so nimmt man eher zu" to FOrangeK
            }
            Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EText("Ø pro Tag (${past.size} ${if (past.size == 1) "Tag" else "Tage"})", fontSize = 13.sp, color = FLila, modifier = Modifier.weight(1f))
                    EText("${signed(avg)} kcal", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = vc)
                }
                EText(verdict + " · entspricht ca. " + "%+.1f".format(java.util.Locale.GERMANY, kgWeek).replace("-", "−") + " kg pro Woche",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = vc, modifier = Modifier.padding(top = 2.dp))
                if (past.size < days.count { it.first < today }) EText("Tage ohne Essens-Eintrag zählen nicht mit.", fontSize = 11.sp, color = FLila, modifier = Modifier.padding(top = 2.dp))
            }
        }
        // Verbindung zur Familien-App
        Spacer(Modifier.height(12.dp))
        val code = remember(Energy.tick) { FamilyFood.code(c) }
        if (code == null) {
            var input by remember { mutableStateOf("") }
            var msg by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            EText("Essen aus der Familien-App übernehmen: Sync-Code eintragen (steht dort unter Einstellungen, beginnt mit „DL-“).", fontSize = 12.sp, color = FLila)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.text.BasicTextField(input, { input = it.take(20) }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Neon),
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 12.dp, vertical = 10.dp),
                    decorationBox = { inner -> Box { if (input.isEmpty()) EText("DL-XXXX-XXXX", fontSize = 16.sp, color = Color.White.copy(alpha = 0.35f)); inner() } })
                Spacer(Modifier.width(8.dp))
                EText(if (busy) "…" else "Verbinden", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = InkDark, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable(enabled = !busy && input.isNotBlank()) {
                        busy = true; msg = ""
                        scope.launch {
                            if (FamilyFood.test(c, store, input)) { FamilyFood.setCode(c, input); Energy.tick++ }
                            else msg = "Code nicht gefunden oder kein Internet – bitte prüfen."
                            busy = false
                        }
                    }.padding(horizontal = 14.dp, vertical = 10.dp))
            }
            if (msg.isNotEmpty()) EText(msg, fontSize = 12.sp, color = FPink, modifier = Modifier.padding(top = 4.dp))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EText("● Familien-App verbunden", fontSize = 12.sp, color = Neon, modifier = Modifier.weight(1f))
                EText("trennen", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = FLila,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable { FamilyFood.setCode(c, null); Energy.tick++ }.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        EText("Schätzung aus Puls, Gewicht, Alter und Größe" + (if (store.profileHeight !in 120..230) " – trag deine Größe im Profil ein, dann wird es genauer." else "."),
            fontSize = 11.sp, color = FLila.copy(alpha = 0.8f))
    }
}


private val FBlueS = Color(0xFF6E8BFF)

/** Schlaf laut WHOOP: Dauer, Bedarf, Phasen-Balken. */
@Composable
fun WhoopSleepCard() {
    val c = LocalContext.current
    val d = remember(WhoopApi.tick) { WhoopApi.get(c, LocalDate.now())?.takeIf { it.sleepMin != null } ?: WhoopApi.get(c, LocalDate.now().minusDays(1))?.takeIf { it.sleepMin != null } } ?: return
    val hm = { m: Int -> "%d:%02d h".format(m / 60, m % 60) }
    NightCard(FBlueS) {
        EText("😴 Schlaf letzte Nacht · WHOOP", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = FBlueS)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
            EText(hm(d.sleepMin ?: 0), fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
            val need = d.sleepNeedMin
            EText(if (need != null && need > 0) "   von ${hm(need)} Bedarf" + (d.sleepPerf?.let { " · $it %" } ?: "") else (d.sleepPerf?.let { "   Schlafleistung $it %" } ?: ""),
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(bottom = 8.dp))
        }
        val parts = listOf(Triple("Wach", d.awakeMin ?: 0, Color(0xFF8A8AA3)), Triple("Tief", d.deepMin ?: 0, Color(0xFF4650E6)),
            Triple("Leicht", d.lightMin ?: 0, Color(0xFF96AAFF)), Triple("REM", d.remMin ?: 0, Color(0xFFC86EFF))).filter { it.second > 0 }
        val tot = parts.sumOf { it.second }.coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(18.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            parts.forEach { (_, m, col) -> Box(Modifier.weight(m.toFloat() / tot).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(col)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            parts.forEach { (n, m, col) ->
                Column {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(col))
                    EText(n, fontSize = 11.sp, color = FLila)
                    EText(hm(m).removeSuffix(" h"), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
        }
        val extra = listOfNotNull(d.sleepEff?.let { "Effizienz %.0f %%".format(java.util.Locale.GERMANY, it) }, d.resp?.let { "Atmung %.1f/min".format(java.util.Locale.GERMANY, it) })
        if (extra.isNotEmpty()) EText(extra.joinToString(" · "), fontSize = 12.sp, color = FLila, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Frühwarnung: Atmung, Hauttemperatur, Sauerstoff gegen deinen Normalwert. */
@Composable
fun WhoopSignalsCard() {
    val c = LocalContext.current
    val sigs = remember(WhoopApi.tick) { WhoopSignals.signals(c) }
    if (sigs.isEmpty()) return
    val warn = remember(WhoopApi.tick) { WhoopSignals.warning(c) }
    NightCard(FPink) {
        EText("🌡️ Körper-Signale heute Nacht", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = FPink)
        Spacer(Modifier.height(6.dp))
        sigs.forEach { g ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                EText(g.name, fontSize = 14.sp, color = FLila, modifier = Modifier.weight(1.1f))
                EText(g.value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(0.9f))
                EText(g.note, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (g.alarm) FPink else Neon, modifier = Modifier.weight(1.4f))
            }
        }
        EText(warn ?: "Alles im normalen Bereich. Steigen Atmung oder Hauttemperatur deutlich, warne ich dich – oft 1–2 Tage, bevor man sich krank fühlt.",
            fontSize = 12.sp, color = if (warn != null) FPink else FLila, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
