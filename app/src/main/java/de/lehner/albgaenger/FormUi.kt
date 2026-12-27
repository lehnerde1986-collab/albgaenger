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
                Text("${d.score}", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("DEINE TAGESFORM", fontSize = 11.sp, letterSpacing = 1.sp, color = FLila)
                Text((if (d.ill) "🤧 " else "") + d.label, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = col, lineHeight = 24.sp)
                Text(d.sub, fontSize = 13.sp, color = FLila)
            }
        }
        if (d.reason.isNotEmpty()) Text(d.reason, fontSize = 14.sp, color = Color.White, lineHeight = 19.sp, modifier = Modifier.padding(top = 10.dp))
        Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
            d.parts.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("${p.icon} ${p.name}", fontSize = 14.sp, color = Color.White, modifier = Modifier.weight(1f))
                    Text(p.text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (p.bad) FPink else Neon)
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
            Text("🎯 Ziel heute auf ${"%,d".format(java.util.Locale.GERMANY, low)} senken? Deine Serie bleibt geschützt.", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = Neon, modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ja, senken", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = InkDark, modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon)
                    .clickable { store.setDayGoal(today, low); prefs.edit().putBoolean("ask_$today", true).apply(); asked = true; Haptics.tick(c); WidgetDraw.updateAll(c) }.padding(horizontal = 16.dp, vertical = 9.dp))
                Text("Nein, Ziel bleibt", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.14f))
                    .clickable { prefs.edit().putBoolean("ask_$today", true).apply(); asked = true }.padding(horizontal = 16.dp, vertical = 9.dp))
            }
        } else if (store.dayGoal(today) != null) Text("🎯 Ziel heute: ${"%,d".format(java.util.Locale.GERMANY, store.goalOn(today))} Schritte (gesenkt)", fontSize = 13.sp,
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
            Text("❤️ Puls", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = FPink, modifier = Modifier.weight(1f))
            Text(when { live != null -> "● live · $src"; ago < 1 -> "gerade eben · $src"; ago < 90 -> "vor $ago Min. · $src"; else -> "vor ${ago / 60} Std. · $src wartet auf Abgleich" },
                fontSize = 12.sp, color = if (live != null) Neon else FLila)
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text("$bpm", fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text("bpm", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text(zone, fontSize = 12.sp, color = FLila)
                if (live != null && HrSensor.hrv > 0) Text("HRV ${HrSensor.hrv} ms · live", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Neon)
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
            Text(java.time.Instant.ofEpochMilli(hr.first().first).atZone(zone0).let { "%d Uhr".format(it.hour) }, fontSize = 11.sp, color = FLila, modifier = Modifier.weight(1f))
            Text("jetzt", fontSize = 11.sp, color = FLila)
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            listOf("Ruhe" to (rest?.toString() ?: "–"), "Tief" to "${hr.minOf { it.second }}", "Hoch" to "${hr.maxOf { it.second }}", "Ø heute" to "${hr.map { it.second }.average().toInt()}").forEach { (a, b) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(a, fontSize = 11.sp, color = FLila); Text(b, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
        }
    }
}

/** Live-Puls während der Aufnahme (Bluetooth), mit Zonen-Balken. */
@Composable
fun LivePulse(store: Store) {
    val bpm = HrSensor.live() ?: return
    val maxHr = 220 - (store.profileAge.takeIf { it in 10..99 } ?: 40)
    val (zone, col) = hrZone(bpm, maxHr)
    val idx = ((bpm.toDouble() / maxHr - 0.5) / 0.1).toInt().coerceIn(0, 4)
    Card { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("LIVE VOM BAND", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
        Text("❤️ $bpm", fontSize = 60.sp, fontWeight = FontWeight.ExtraBold, color = FPink)
        Text(zone, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(FTeal, Color(0xFF7BD88F), Neon, FOrange, FPink).forEachIndexed { i, z ->
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(z.copy(alpha = if (i == idx) 1f else 0.3f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
            listOf("locker", "Ausdauer", "Fett", "Tempo", "Spitze").forEach { Text(it, fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f)) }
        }
    } }
}


/** Check-in-Karte auf Heute: letzte Auswertung des Tages mit Ampel. */
@Composable
fun CheckInCard() {
    val c = LocalContext.current
    val r = remember(CheckIn.tick) { CheckIn.last(c) } ?: return
    val col = when (r.amp) { 'r' -> FPink; 'y' -> Neon; else -> Color(0xFF7BD88F) }
    val amps = remember(CheckIn.tick) { CheckIn.ampsToday(c) }
    NightCard(col) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("CHECK-IN · ${r.kind.uppercase()} · " + java.time.Instant.ofEpochMilli(r.time).atZone(ZoneId.systemDefault()).toLocalTime().let { "%d:%02d".format(it.hour, it.minute) },
                fontSize = 11.sp, letterSpacing = 1.sp, color = FLila, modifier = Modifier.weight(1f))
            (0 until 2).forEach { i ->
                val a = amps.getOrNull(i)
                Box(Modifier.padding(start = 4.dp).size(10.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(when (a) { 'r' -> FPink; 'y' -> Neon; 'g' -> Color(0xFF7BD88F); else -> Color.White.copy(alpha = 0.25f) }))
            }
        }
        Text(r.title.replace(Regex(" [🟢🟡🔴]$"), ""), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 23.sp, modifier = Modifier.padding(top = 6.dp))
        r.lines.forEach { Text(it, fontSize = 13.sp, color = FLila, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp)) }
        r.rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text("${row.icon} ${row.name}", fontSize = 14.sp, color = Color.White, modifier = Modifier.weight(1f))
                Text(row.value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = when (row.amp) { 'r' -> FPink; 'y' -> Neon; else -> Color(0xFF7BD88F) })
            }
        }
        Text("💡 " + r.tip, fontSize = 13.sp, color = FLila, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}
