package de.lehner.albgaenger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val SleepInk = Color(0xFF4A2C82)
val SleepTint = Color(0xFFE5DEFA)
private val CDeep = Color(0xFF3B1F78); private val CLight = Color(0xFF7C5CD6); private val CRem = Color(0xFFA78BFA); private val CAwake = Color(0xFFD4EC00)

fun hhmm(min: Int) = "${min / 60} h %02d".format(min % 60)
private fun clock(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
private fun anim(delay: Int = 0, dur: Int = 900): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(delay.toLong()); a.animateTo(1f, tween(dur, easing = FastOutSlowInEasing)) }
    return a.value
}

@Composable
fun ScoreRing(score: Int, size: androidx.compose.ui.unit.Dp, stroke: androidx.compose.ui.unit.Dp, p: Float = 1f) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx(); val r = this.size.minDimension / 2 - s / 2
            drawCircle(SleepTint, r, style = Stroke(s))
            drawArc(SleepInk, -90f, 360f * score / 100f * p, false, Offset(s / 2, s / 2), Size(r * 2, r * 2), style = Stroke(s, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(score * p).toInt()}", fontSize = (size.value * 0.27f).sp, fontWeight = FontWeight.ExtraBold, color = SleepInk)
            if (size >= 100.dp) Text("Schlafwert", fontSize = 11.sp, color = Muted)
        }
    }
}

/** Kachel „Schlaf letzte Nacht“ auf Heute – mit kleinem Ring; Mond hüpft rein, wenn das Ziel erreicht ist. */
@Composable
fun SleepTile(modifier: Modifier, onOpen: () -> Unit) {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val night = remember(tick) { Sleep.nights(c).lastOrNull()?.takeIf { it.date >= LocalDate.now().minusDays(1) } }
    val all = remember(tick) { Sleep.nights(c) }
    LaunchedEffect(Unit) { if (Sleep.refresh(c, Store(c))) tick++ }
    val moon = remember { Animatable(0f) }
    LaunchedEffect(night) { if (night != null && Sleep.inGoal(night)) { kotlinx.coroutines.delay(400); moon.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 120f)) } }
    Box(modifier.clip(RoundedCornerShape(22.dp)).clickable { onOpen() }) {
        Tile(night?.let { hhmm(it.asleep) } ?: "–", night?.let { "Schlaf · " + Sleep.scoreText(Sleep.score(it, all)) + " ›" } ?: "Schlaf letzte Nacht", SleepTint, SleepInk, Modifier.fillMaxWidth())
        if (night != null) Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) {
            ScoreRing(Sleep.score(night, all), 34.dp, 4.dp)
            if (Sleep.inGoal(night)) Text("🌙", fontSize = 18.sp, modifier = Modifier.offset(x = (-26).dp, y = (-2).dp)
                .graphicsLayer { translationY = (1 - moon.value) * 60f; alpha = moon.value.coerceIn(0f, 1f); rotationZ = (1 - moon.value) * -90f })
        }
    }
}

/** Seite zu einer Nacht: Wert, Phasen, Aufwachen, Puls, Sauerstoff. */
@Composable
fun SleepPage(store: Store, date: LocalDate?, connect: () -> Unit, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler { onBack() }
    val c = LocalContext.current
    val all = remember { Sleep.nights(c) }
    val night = remember(date) { (if (date == null) all.lastOrNull() else all.firstOrNull { it.date == date }) }
    var stages by remember { mutableStateOf<List<Triple<Long, Long, Int>>>(emptyList()) }
    var hr by remember { mutableStateOf<List<Pair<Long, Int>>>(emptyList()) }
    var oxy by remember { mutableStateOf<Double?>(null) }
    var oxyOk by remember { mutableStateOf(true) }
    var hrv by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(night) {
        if (night == null) return@LaunchedEffect
        val h = Health(c, store)
        stages = Sleep.dedupe(h.sleepSessions(night.start - 3 * 3_600_000L, night.end + 3_600_000L).orEmpty().filter { it.second > night.start && it.first < night.end }.flatMap { it.third })
        hr = h.hrSamples(night.start, night.end)
        oxy = h.oxygen(night.start, night.end)
        oxyOk = h.hasOxygenPermission()
        hrv = h.hrv(night.start, night.end)
    }
    val a = anim(0, 1200)
    Column(
        Modifier.fillMaxSize().background(Ground).clickable(remember { MutableInteractionSource() }, null) {}
            .verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = edge(), vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Pressable(onBack, Modifier.size(44.dp).gloss(Color.White, Ink, radius = 22.dp)) { Text("‹", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(if (date == null || date == LocalDate.now()) "Schlaf letzte Nacht" else "Schlaf", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                    Text(night?.date?.let { it.minusDays(1).format(DateTimeFormatter.ofPattern("EE", Locale.GERMANY)) + " → " + it.format(DateTimeFormatter.ofPattern("EE d.M.", Locale.GERMANY)) + " · von der Uhr über Samsung" } ?: "",
                        fontSize = 13.sp, color = Muted)
                }
            }
            if (night == null) {
                Card {
                    Text("Keine Schlafdaten gefunden.", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("Samsung Health gibt den Schlaf nur weiter, wenn die Uhr nachts getragen wird und die App die Erlaubnis hat.", fontSize = 14.sp, color = Muted)
                    Spacer(Modifier.height(8.dp)); PrimaryButton("Schlaf freigeben", connect)
                }
                return@Column
            }
            val sc = Sleep.score(night, all)
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScoreRing(sc, 120.dp, 12.dp, a)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(hhmm(night.asleep), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = SleepInk)
                        Text("geschlafen · Ziel ${hhmm(Sleep.GOAL_MIN)}–${hhmm(Sleep.GOAL_MAX)}", fontSize = 13.sp, color = Muted)
                        Text(Sleep.scoreText(sc), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SleepInk, modifier = Modifier.padding(top = 2.dp))
                        Spacer(Modifier.height(6.dp))
                        Text("${clock(night.start)} eingeschlafen", fontSize = 14.sp, color = Ink)
                        Text("${clock(night.end)} aufgewacht", fontSize = 14.sp, color = Ink)
                    }
                }
            }
            if (night.hasStages) Card {
                Text("Schlafphasen", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Spacer(Modifier.height(8.dp))
                if (stages.isNotEmpty()) {
                    val lanes = listOf("Wach", "REM", "Leicht", "Tief")
                    Row {
                        Column(Modifier.width(48.dp).height(132.dp), verticalArrangement = Arrangement.SpaceAround) { lanes.forEach { Text(it, fontSize = 11.sp, color = Muted) } }
                        Canvas(Modifier.weight(1f).height(132.dp)) {
                            val t0 = stages.first().first; val t1 = stages.last().second.coerceAtLeast(t0 + 1)
                            val lh = size.height / 4
                            for (i in 0 until 4) drawLine(Track, Offset(0f, lh * i + lh / 2), Offset(size.width, lh * i + lh / 2), 1.dp.toPx())
                            clipRect(right = size.width * a) {
                                stages.forEach { (s, e, t) ->
                                    val lane = when { Sleep.isAwake(t) -> 0; t == Sleep.REM -> 1; t == Sleep.DEEP -> 3; else -> 2 }
                                    val col = when (lane) { 0 -> CAwake; 1 -> CRem; 3 -> CDeep; else -> CLight }
                                    val x = (s - t0).toFloat() / (t1 - t0) * size.width; val w = ((e - s).toFloat() / (t1 - t0) * size.width).coerceAtLeast(2.dp.toPx())
                                    drawRoundRect(col, Offset(x, lh * lane + lh * 0.18f), Size(w, lh * 0.64f), CornerRadius(5.dp.toPx()))
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 48.dp)) {
                        Text(clock(stages.first().first), fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text(clock(stages.last().second), fontSize = 11.sp, color = Muted)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                val tot = (night.deep + night.light + night.rem + night.awake).coerceAtLeast(1)
                listOf(Triple("Tiefschlaf", night.deep, CDeep), Triple("Leichtschlaf", night.light, CLight), Triple("REM", night.rem, CRem), Triple("Wach", night.awake, CAwake))
                    .forEachIndexed { i, (n, m, col) ->
                        val g = anim(300 + i * 120, 700)
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(n, fontSize = 14.sp, color = Ink, modifier = Modifier.width(104.dp))
                            Box(Modifier.weight(1f).height(12.dp)) {
                                Box(Modifier.fillMaxWidth((m.toFloat() / tot * 1.6f).coerceIn(0.02f, 1f) * g).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(col))
                            }
                            Text(hhmm(m) + " · ${m * 100 / tot} %", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                        }
                    }
            }
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(if (night.hasStages) "${night.wakeups}×" else "–", "wach geworden", SleepTint, SleepInk, Modifier.weight(1f))
                    Tile(hr.minOfOrNull { it.second }?.toString() ?: "–", "tiefster Puls", RedTint, Red, Modifier.weight(1f))
                    Tile(oxy?.let { "%.0f %%".format(it) } ?: "–", "Sauerstoff Ø", BlueTint, BlueDark, Modifier.weight(1f))
                }
                hrv?.let { v ->
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tile("%.0f ms".format(v), "HRV (Erholung) – höher ist besser", GreenTint, GreenDark, Modifier.weight(1f))
                    }
                }
                if (!oxyOk) {
                    Spacer(Modifier.height(8.dp))
                    Text("Für den Sauerstoffwert braucht die App noch die Erlaubnis.", fontSize = 13.sp, color = Muted)
                    Spacer(Modifier.height(6.dp)); PrimaryButton("Sauerstoff freigeben", connect)
                } else if (oxy == null) Text("Sauerstoff: die Uhr hat in dieser Nacht keinen Wert geschickt.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
            }
            if (hr.size > 5) Card {
                Text("Puls in der Nacht", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Spacer(Modifier.height(8.dp))
                val k = (hr.size / 120 + 1)
                TimeChart(hr.chunked(k).map { ch -> ch[ch.size / 2].first to ch.map { it.second }.average() }, Color(0xFFE8336A), night.start, night.end)
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** Bereich „Schlaf“ im Reiter Statistik. */
@Composable
fun SleepStats(onNight: (LocalDate) -> Unit, connect: () -> Unit) {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { if (Sleep.refresh(c, Store(c))) tick++ }
    val all = remember(tick) { Sleep.nights(c) }
    val today = LocalDate.now()
    Text("Schlaf", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    if (all.isEmpty()) {
        Card {
            Text("Noch keine Schlafdaten. Samsung Health gibt sie weiter, wenn die Uhr nachts getragen wird und die App die Erlaubnis hat.", fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp)); PrimaryButton("Schlaf freigeben", connect)
        }
        return
    }
    val week = all.filter { it.date > today.minusDays(7) }
    Card {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(if (week.isEmpty()) "–" else hhmm(week.map { it.asleep }.average().toInt()), "Ø letzte 7 Nächte", SleepTint, SleepInk, Modifier.weight(1f))
            Tile("${week.count { Sleep.inGoal(it) }} von ${week.size}", "Nächte im Ziel", GreenTint, GreenDark, Modifier.weight(1f))
            Tile("±${Sleep.regularity(all.filter { it.date > today.minusDays(14) })} min", "Regelmäßigkeit", YellowTint, YellowDark, Modifier.weight(1f))
        }
    }
    // Serie
    val streak = Sleep.streak(all)
    Card {
        Text("🌙 Schlaf-Serie", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until 7) {
                val on = i < streak.coerceAtMost(7)
                val g = anim(100 + i * 90, 500)
                Box(Modifier.weight(1f).height(38.dp).graphicsLayer { scaleX = if (on) g else 1f; scaleY = if (on) g else 1f }.clip(RoundedCornerShape(12.dp))
                    .background(if (on) SleepInk else Track), contentAlignment = Alignment.Center) { if (on) Text("🌙", fontSize = 16.sp) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(if (streak > 0) "$streak ${if (streak == 1) "Nacht" else "Nächte"} am Stück im Ziel (${hhmm(Sleep.GOAL_MIN)}–${hhmm(Sleep.GOAL_MAX)})" else "Noch keine Serie – Ziel: ${hhmm(Sleep.GOAL_MIN)} bis ${hhmm(Sleep.GOAL_MAX)}",
            fontSize = 15.sp, color = Ink)
        Text("Ab der 3. Nacht am Stück gibt es pro Nacht +${Sleep.STREAK_POINTS} Punkte.", fontSize = 12.sp, color = Muted)
    }
    // Dauer pro Nacht
    var mode by remember { mutableIntStateOf(0) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Schlafdauer", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
            listOf("Woche", "Monat").forEachIndexed { i, n ->
                Text(n, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (mode == i) Color.White else Ink,
                    modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(999.dp)).background(if (mode == i) InkDark else Track).clickable { mode = i }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        val n = if (mode == 0) 7 else 30
        val days = (n - 1 downTo 0).map { today.minusDays(it.toLong()) }
        val byDate = all.associateBy { it.date }
        val mx = (days.mapNotNull { byDate[it]?.asleep }.maxOrNull() ?: 0).coerceAtLeast(Sleep.GOAL_MAX + 60).toFloat()
        val g = anim(100, 900)
        key(mode) {
            Box(Modifier.fillMaxWidth().height(170.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val h = size.height
                    val y1 = h - h * Sleep.GOAL_MAX / mx; val y0 = h - h * Sleep.GOAL_MIN / mx
                    drawRoundRect(Color(0xFFCDF3EC), Offset(0f, y1), Size(size.width, y0 - y1), CornerRadius(6.dp.toPx()))
                    val bw = size.width / n
                    days.forEachIndexed { i, d ->
                        val v = byDate[d]?.asleep ?: return@forEachIndexed
                        val bh = h * v / mx * g
                        val col = when { v in Sleep.GOAL_MIN..Sleep.GOAL_MAX -> SleepInk; v > Sleep.GOAL_MAX -> CRem; else -> Color(0xFFC9B8F5) }
                        drawRoundRect(col, Offset(i * bw + bw * 0.18f, h - bh), Size(bw * 0.64f, bh), CornerRadius(bw * 0.25f))
                    }
                }
                Row(Modifier.fillMaxSize()) { days.forEach { d -> Box(Modifier.weight(1f).fillMaxHeight().clickable(enabled = byDate[d] != null) { onNight(d) }) } }
            }
        }
        if (mode == 0) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            days.forEach { d -> Text(d.format(DateTimeFormatter.ofPattern("EE", Locale.GERMANY)).take(2), fontSize = 12.sp, color = if (d == today) Ink else Muted,
                modifier = Modifier.weight(1f), textAlign = TextAlign.Center) }
        }
        Text("Grünes Band = Ziel ${hhmm(Sleep.GOAL_MIN)}–${hhmm(Sleep.GOAL_MAX)} · Balken antippen für die Nacht", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
    // Schlafenszeiten
    val last14 = all.filter { it.date > today.minusDays(14) }
    if (last14.size >= 2) Card {
        Text("Schlafenszeiten · ${last14.size} Nächte", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        val g = anim(150, 900)
        Canvas(Modifier.fillMaxWidth().height((last14.size * 12 + 6).dp)) {
            // Fenster 20 Uhr bis 12 Uhr
            fun x(t: Long): Float { val z = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()); val m = ((z.hour + 4) % 24) * 60 + z.minute; return size.width * m / (16 * 60f) }
            for (h in listOf(4, 8, 12)) drawLine(Track, Offset(size.width * h / 16f, 0f), Offset(size.width * h / 16f, size.height), 1.dp.toPx())
            last14.forEachIndexed { i, n ->
                val a = x(n.start); val b = x(n.end).coerceAtLeast(a + 4f)
                drawRoundRect(SleepInk.copy(alpha = 0.8f), Offset(a, i * 12.dp.toPx() + 3.dp.toPx()), Size((b - a) * g, 7.dp.toPx()), CornerRadius(3.5f.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth()) { listOf("20 Uhr", "0 Uhr", "4 Uhr", "8 Uhr", "12 Uhr").forEach { Text(it, fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f)) } }
        Text("Je gerader die Balken untereinander, desto regelmäßiger.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
    }
    // Trend Tiefschlaf / REM
    val now30 = all.filter { it.hasStages && it.date > today.minusDays(30) }
    val prev30 = all.filter { it.hasStages && it.date <= today.minusDays(30) && it.date > today.minusDays(60) }
    if (now30.size >= 3) Card {
        Text("Tiefschlaf & REM · Trend", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(6.dp))
        listOf(Triple("Tiefschlaf", { n: Night -> n.deep }, CDeep), Triple("REM", { n: Night -> n.rem }, CRem)).forEach { (name, f, col) ->
            val v = now30.map(f).average().toInt(); val p = if (prev30.size >= 3) prev30.map(f).average().toInt() else -1
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 14.sp, color = Ink, modifier = Modifier.width(96.dp))
                Box(Modifier.weight(1f).height(12.dp)) { Box(Modifier.fillMaxWidth((v / 150f).coerceIn(0.05f, 1f)).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(col)) }
                Text(hhmm(v), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(horizontal = 8.dp))
                Text(when { p < 0 -> ""; v > p + 5 -> "▲"; v < p - 5 -> "▼"; else -> "●" }, color = when { p < 0 -> Muted; v > p + 5 -> GreenDark; v < p - 5 -> Red; else -> Muted }, fontWeight = FontWeight.ExtraBold)
            }
        }
        Text("Ø letzte 30 Nächte im Vergleich zu den 30 davor.", fontSize = 12.sp, color = Muted)
    }
}
