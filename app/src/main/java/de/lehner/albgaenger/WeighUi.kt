@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package de.lehner.albgaenger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object WeighNav { var open by mutableStateOf(false); var edit by mutableStateOf<Store.Weight?>(null) }

private val Night1 = Color(0xFF141A3C)
private val Night2 = Color(0xFF3B1C6E)
private val Lilac = Color(0xFFD9D4FF)
private val Pink = Color(0xFFFF4FB0)
private fun de1(v: Double) = "%.1f".format(Locale.GERMANY, v)

/** Kleines Waagen-Symbol für die Leiste unten. */
@Composable
fun ScaleIcon(size: Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val st = Stroke(w * 0.09f, cap = StrokeCap.Round)
        drawRoundRect(color, Offset(w * 0.1f, h * 0.18f), Size(w * 0.8f, h * 0.7f), androidx.compose.ui.geometry.CornerRadius(w * 0.18f), style = st)
        drawArc(color, 200f, 140f, false, Offset(w * 0.28f, h * 0.3f), Size(w * 0.44f, h * 0.4f), style = st)
        drawLine(color, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.6f, h * 0.36f), w * 0.09f, cap = StrokeCap.Round)
    }
}

// ---------------------------------------------------------------- Der Reiter

@Composable
fun WeighTab(store: Store, walks: List<Walk>, progress: Progress) {
    val c = LocalContext.current
    val t = WeighCoach.tick
    LaunchedEffect(Unit) { Lehners.sync(c, store) }
    val ws = remember(t, store.weights.size) { WeighCoach.list(store) }
    val plan = remember(t, ws.size, walks, StepsLive.tick) { WeighCoach.plan(c, store, walks) }
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().padding(horizontal = edge()).padding(top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var gear by remember { mutableStateOf(false) }
        var sel by remember { mutableStateOf("curve") }
        if (ws.isEmpty()) TabHeader("Wiegen", "⚖️", Pink) { HeaderButton("⚙", gear) { Haptics.tick(c); gear = !gear } }
        else OverviewCard("Wiegen", "⚖️", Pink, ws.last().let { "${de1(it.kg)} KG · ${todayKicker()}" }, trailing = { HeaderButton("⚙", gear) { Haptics.tick(c); gear = !gear } }) {
            WeighBento(store, ws, plan) { k -> Haptics.tick(c); if (k == "goal") gear = !gear else sel = if (sel == k && k != "curve") "curve" else k }
            WeighWay(store, ws)
            MiniLinks(listOf("curve" to "📈 Kurve", "diary" to "📖 Tagebuch", "week" to "📅 Wochen") + (if (plan.plateau || plan.tooFast) listOf("tips" to "💡 Tipps") else emptyList()), sel) { Haptics.tick(c); sel = it }
        }
        if (gear) { GoalCard(store); LehnersCard(store) }
        if (ws.isEmpty()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(18.dp)) {
                EText("Noch kein Gewicht eingetragen", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                EText("Trag dein Startgewicht ein, dann geht's los.", fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(10.dp))
                GlowButton("⚖️ Jetzt wiegen") { WeighNav.open = true }
            }
        } else {
            // Details zum angetippten Feld
            when (sel) {
                "stage" -> StagesCard(store, ws)
                "next" -> OnCourseCard(store, walks, plan)
                "tips" -> TipsCard(plan)
                "week" -> WeeklyCard(store)
                "badges" -> BadgesRow(store)
                "diary" -> Timeline(store, walks, ws)
                else -> Banner(store, ws, plan, walks)
            }
        }
        if (Lehners.code(c).isBlank() && !gear) LehnersCard(store)
    }
}

@Composable
private fun Banner(store: Store, ws: List<Store.Weight>, plan: WeighCoach.Plan, walks: List<Walk>) {
    val c = LocalContext.current
    val last = ws.last(); val start = ws.first().kg
    val goal = WeighCoach.goal(c)
    val bio = remember { BioAge.cached(c).lastOrNull()?.second }
    val next = WeighCoach.stages(store, c).firstOrNull { it < ws.minOf { w -> w.kg } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Night1, Night2))).padding(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                EText("DEIN ABSTIEG · ${WeighCoach.fmtDate(WeighCoach.day(last.time))}", fontSize = 11.sp, letterSpacing = 1.sp, color = Color(0xFFB9B3E6))
                Row(verticalAlignment = Alignment.Bottom) {
                    EText(de1(last.kg), fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 46.sp)
                    EText(" kg", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(bottom = 7.dp))
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                EText(WeighCoach.fmtKg(last.kg - start), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
                EText("kg seit Start", fontSize = 12.sp, color = Lilac)
            }
        }
        DescentChart(store, ws, plan, start, goal)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (ws.size >= 2) DarkChip(WeighCoach.fmtKg(plan.perWeek) + " kg/Woche", Color(0xFFE3D6FF))
            if (next != null) DarkChip("noch ${de1(ws.last().kg - next)} kg bis $next", Neon)
            if (bio != null) DarkChip("Bio-Alter ${de1(bio)}", Color(0xFF9FF2E6))
        }
        // Coach
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(listOf(ChartStart, ChartEnd))), contentAlignment = Alignment.Center) {
                ScaleIcon(22.dp, Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp)).background(Color.White.copy(alpha = 0.1f))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp)).padding(12.dp)) {
                EText(plan.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                EText(plan.message, fontSize = 13.sp, color = Lilac, lineHeight = 18.sp)
            }
        }
        val today = LocalDate.now()
        Row(Modifier.padding(start = 50.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!plan.weighedToday) Box(Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable { Haptics.tick(c); WeighNav.open = true }
                .padding(horizontal = 14.dp, vertical = 8.dp)) { EText("Jetzt wiegen", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink) }
            if (plan.bestDay.isAfter(today)) Box(Modifier.clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.14f))
                .clickable { Haptics.tick(c); WeighCoach.remindOn(c, plan.bestDay) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                EText("${plan.bestDay.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.GERMANY)} erinnern ✓", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

@Composable
private fun DarkChip(t: String, col: Color) = EText(t, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = col,
    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 11.dp, vertical = 6.dp))

/** Abstieg vom Gipfel: weiche Trendkurve als Berghang, echte Wiegungen als Punkte, abflachende Prognose mit Fächer. */
@Composable
private fun DescentChart(store: Store, ws: List<Store.Weight>, plan: WeighCoach.Plan, start: Double, goal: Double) {
    val c = LocalContext.current
    val tr = WeighCoach.trend(ws)
    val curve = remember(ws) { WeighCoach.smoothCurve(ws) }
    val fc = remember(ws, Lehners.status) { WeighCoach.forecast(c, store, ws) }
    val day = 86_400_000L
    val t0 = ws.first().time
    val tLast = curve.last().first
    val span = (tLast - t0) / day.toDouble()
    val horizon = (span * 0.4).coerceIn(21.0, 56.0)
    val t1 = tLast + (horizon * day).toLong()
    val endKg = curve.last().second
    val sig = plan.sigma
    fun fKg(d: Double) = endKg + fc.delta(d)
    fun fan(d: Double) = sig * 0.6 + 0.025 * d
    val minShown = minOf(ws.minOf { it.kg }, fKg(horizon) - fan(horizon)) - 1.0
    val bottom = if (minShown - goal < 6) goal - 0.5 else minShown
    val top = maxOf(start, fKg(horizon) + fan(horizon)) + 0.8
    var sel by remember(ws.size) { mutableIntStateOf(-1) }
    var selPos by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val dens = androidx.compose.ui.platform.LocalDensity.current
    Box {
    if (sel in ws.indices) {
        val w = ws[sel]; val prevW = ws.getOrNull(sel - 1)
        val trv = tr[sel].second
        InfoPopup({ sel = -1 }, androidx.compose.ui.unit.IntOffset((selPos.x - with(dens) { 140.dp.toPx() }).toInt().coerceAtLeast(0), (selPos.y + with(dens) { 14.dp.toPx() }).toInt()), Alignment.TopStart) {
            PopTitle("${WeighCoach.fmtDate(WeighCoach.day(w.time))} · ${de1(w.kg)} kg" + (prevW?.let { "  " + WeighCoach.fmtKg(w.kg - it.kg) } ?: ""))
            PopLine("Trend ${de1(trv)} kg · gesamt ${WeighCoach.fmtKg(w.kg - start)} kg")
            if (prevW != null) {
                val days = java.time.temporal.ChronoUnit.DAYS.between(WeighCoach.day(prevW.time), WeighCoach.day(w.time))
                PopLine("📅 $days Tage seit dem Wiegen davor")
            }
        }
    }
    Canvas(Modifier.fillMaxWidth().height(200.dp).padding(vertical = 8.dp).pointerInput(ws.size) {
        detectTapGestures { o ->
            val padL = 6.dp.toPx(); val padR = 10.dp.toPx(); val padT = 18.dp.toPx(); val padB = 10.dp.toPx()
            fun x(t: Long) = padL + (t - t0).toFloat() / (t1 - t0).coerceAtLeast(1) * (size.width - padL - padR)
            fun y(v: Double) = padT + ((top - v) / (top - bottom)).toFloat() * (size.height - padT - padB)
            val i = ws.indices.minByOrNull { kotlin.math.abs(x(ws[it].time) - o.x) } ?: return@detectTapGestures
            sel = i; selPos = androidx.compose.ui.geometry.Offset(x(ws[i].time), y(ws[i].kg))
        }
    }) {
        val w = size.width; val h = size.height
        val padL = 6.dp.toPx(); val padR = 10.dp.toPx(); val padT = 18.dp.toPx(); val padB = 10.dp.toPx()
        fun x(t: Long) = padL + (t - t0).toFloat() / (t1 - t0).coerceAtLeast(1) * (w - padL - padR)
        fun y(v: Double) = padT + ((top - v) / (top - bottom)).toFloat() * (h - padT - padB)
        if (bottom <= goal) drawLine(Pink, Offset(0f, y(goal)), Offset(w, y(goal)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        // Vergangenheit: weiche Kurve
        val line = Path().apply { curve.forEachIndexed { i, (t, v) -> if (i == 0) moveTo(x(t), y(v)) else lineTo(x(t), y(v)) } }
        val lx = x(tLast); val ly = y(endKg)
        val area = Path().apply { addPath(line); lineTo(lx, h); lineTo(x(curve.first().first), h); close() }
        drawPath(area, Brush.verticalGradient(listOf(ChartStart, Color(0xFF00756C).copy(alpha = 0.55f))))
        drawPath(line, ChartStart.copy(alpha = 0.3f), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawPath(line, Neon, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        // Zukunft: Fächer + abflachende Prognose
        val steps = 40
        val up = (0..steps).map { val d = horizon * it / steps; Offset(x(tLast + (d * day).toLong()), y(fKg(d) + fan(d))) }
        val lo = (0..steps).map { val d = horizon * it / steps; Offset(x(tLast + (d * day).toLong()), y(fKg(d) - fan(d))) }
        val fanP = Path().apply { moveTo(up[0].x, up[0].y); up.forEach { lineTo(it.x, it.y) }; lo.reversed().forEach { lineTo(it.x, it.y) }; close() }
        drawPath(fanP, Brush.horizontalGradient(listOf(Neon.copy(alpha = 0.30f), Neon.copy(alpha = 0.06f)), startX = lx, endX = w))
        val fl = Path().apply { (0..steps).forEach { val d = horizon * it / steps; val p = Offset(x(tLast + (d * day).toLong()), y(fKg(d))); if (it == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(fl, Neon.copy(alpha = 0.9f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))))
        ws.forEach { drawCircle(Color.White.copy(alpha = 0.85f), 3.dp.toPx(), Offset(x(it.time), y(it.kg))) }
        drawCircle(Neon, 6.dp.toPx(), Offset(lx, ly)); drawCircle(Ink, 6.dp.toPx(), Offset(lx, ly), style = Stroke(2.dp.toPx()))
        val endP = Offset(x(t1), y(fKg(horizon)))
        drawCircle(Neon, 4.dp.toPx(), endP)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.dp.toPx(); isFakeBoldText = true }
        val cv = drawContext.canvas.nativeCanvas
        p.color = android.graphics.Color.WHITE; cv.drawText("🚩 ${de1(start)} Start", padL, padT - 6.dp.toPx(), p)
        p.color = 0xFFE6FF2E.toInt(); p.textAlign = android.graphics.Paint.Align.RIGHT
        cv.drawText("~${de1(fKg(horizon))}", w, endP.y + (if (fc.rate <= 0) 16.dp.toPx() else -8.dp.toPx()), p)
        if (bottom <= goal) { p.color = 0xFFFF4FB0.toInt(); cv.drawText("🏁 Ziel ${goal.roundToInt()}", w, y(goal) - 4.dp.toPx(), p) }
        if (sel in ws.indices) drawCircle(Neon, 7.dp.toPx(), Offset(x(ws[sel].time), y(ws[sel].kg)), style = Stroke(2.5.dp.toPx()))
    }
    }
    // Prognose in Worten
    val weeks = (horizon / 7).roundToInt()
    val fEnd = fKg(horizon)
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EText("🔮 Prognose in $weeks Wochen", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Lilac, modifier = Modifier.weight(1f))
            EText("~${de1(fEnd)} kg", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (fEnd <= endKg) Neon else Pink)
        }
        val goalDays = if (fc.rate < 0 && goal < endKg) {
            val q = 1 - (goal - endKg) / (fc.rate * fc.tau)
            if (q > 0) -fc.tau * kotlin.math.ln(q) else null
        } else null
        val line2 = when {
            fc.rate > 0.01 -> "Gerade geht die Tendenz nach oben."
            goalDays != null && goalDays < 1500 -> "Ziel ${goal.roundToInt()} kg bei diesem Kurs ca. ${monthText(LocalDate.now().plusDays(goalDays.roundToLong()))}."
            fc.rate < 0 -> "Das Tempo flacht mit der Zeit ab – ganz normal. Dranbleiben hält die Kurve steil."
            else -> "Gerade hält sich dein Gewicht."
        }
        EText(line2, fontSize = 13.sp, color = Color.White, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
        if (fc.intake != null && fc.burn != null) {
            val diff = fc.burn - fc.intake
            EText(if (diff > 0) "🍽️ Eingerechnet: Ø ${fc.intake.roundToInt()} kcal gegessen, ca. ${fc.burn.roundToInt()} verbraucht → ${diff.roundToInt()} kcal Defizit am Tag"
                else "🍽️ Ø ${fc.intake.roundToInt()} kcal gegessen, nur ca. ${fc.burn.roundToInt()} verbraucht → ${(-diff).roundToInt()} kcal zu viel – das zieht die Kurve hoch",
                fontSize = 12.sp, color = if (diff > 0) Lilac else Pink, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** W1: Bento mit Gewicht, Ziel, Tempo, Etappe, nächstem Wiegetag, Abzeichen – groß die stärkste Veränderung. */
@Composable
private fun WeighBento(store: Store, ws: List<Store.Weight>, plan: WeighCoach.Plan, onTap: (String) -> Unit) {
    val c = LocalContext.current
    val cells = remember(WeighCoach.tick, ws.size, plan) {
        val out = mutableListOf<Cell>()
        val w = ws.last(); val prev = ws.getOrNull(ws.size - 2)
        val d = if (prev != null) w.kg - prev.kg else 0.0
        out += Cell("curve", "⚖️", "Gewicht", de1(w.kg), "kg", Neon, -d / 1.0,
            if (prev != null) "${WeighCoach.fmtKg(d)} kg zum letzten Wiegen" else "Startgewicht", d <= 0)
        val goal = WeighCoach.goal(c)
        out += Cell("goal", "🎯", "Ziel", "${goal.roundToInt()}", "kg", Color.White, 0.0, "noch ${de1(w.kg - goal)} kg", true)
        val pw = plan.perWeek
        out += Cell("curve", "📉", "Tempo", WeighCoach.fmtKg(pw), "/Wo", Color(0xFF7BD88F), -pw / 1.2, "kg pro Woche", pw <= 0)
        val st = WeighCoach.stages(store, c); val low = ws.minOf { it.kg }
        st.firstOrNull { it < low }?.let { nx ->
            val need = w.kg - nx
            out += Cell("stage", "🏁", "Etappe", de1(need), "kg", Neon, if (need < 1.0) 1.6 else 0.0, "bis Etappe $nx kg", true)
        }
        val due = plan.bestDay == LocalDate.now() && !plan.weighedToday
        out += Cell("next", "📅", "Nächstes", if (plan.weighedToday && plan.bestDay == LocalDate.now()) "✓" else plan.bestDay.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.GERMANY).take(2),
            "", Color.White, if (due) 2.0 else 0.0, if (due) "Heute lohnt sich Wiegen!" else "nächster guter Wiegetag", true)
        val badges = WeighCoach.badges(c, store).filter { !it.key.startsWith("E") }
        val fresh = badges.any { b -> WeighCoach.reachedOn(c, store, b.key)?.let { it >= LocalDate.now().minusDays(3) } == true }
        out += Cell("badges", "🏅", "Abzeichen", "${badges.count { it.state.earned }}", "", Color(0xFFFF8A3D), if (fresh) 1.2 else 0.0,
            if (fresh) "Neues Abzeichen!" else "fürs Abnehmen", true)
        out
    }
    BentoGrid(cells, "curve", onTap)
}

/** W3: der Weg über die Etappen mit Fortschritt zur nächsten. */
@Composable
private fun WeighWay(store: Store, ws: List<Store.Weight>) {
    val c = LocalContext.current
    val st = WeighCoach.stages(store, c)
    if (st.isEmpty()) return
    val low = ws.minOf { it.kg }; val cur = ws.last().kg
    val nextI = st.indexOfFirst { it < low }.let { if (it < 0) st.lastIndex else it }
    val from = (nextI - 2).coerceAtLeast(0); val show = st.subList(from, (from + 5).coerceAtMost(st.size)).toMutableList()
    if (st.last() !in show) show[show.lastIndex] = st.last()
    EText("DEIN WEG", fontSize = 11.sp, letterSpacing = 1.sp, color = Color(0xFFB9B3E6), modifier = Modifier.padding(top = 14.dp))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        show.forEach { v ->
            val done = low <= v; val next = v == st[nextI]; val goal = v == st.last()
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(when { done -> ChartStart; next -> Neon; goal -> Pink; else -> Color.White.copy(alpha = 0.15f) }),
                    contentAlignment = Alignment.Center) { EText(when { done -> "✓"; goal -> "🏁"; else -> "" }, fontSize = 12.sp, color = Ink, fontWeight = FontWeight.Bold) }
                EText("$v", fontSize = 10.sp, color = Color(0xFFB9B3E6), modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
    val nx = st[nextI]; val top = nx + 5.0
    val frac = ((top - cur) / 5.0).toFloat().coerceIn(0f, 1f)
    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(RoundedCornerShape(99.dp)).background(Brush.horizontalGradient(listOf(ChartStart, Neon))))
    }
    val rate = WeighCoach.rate(ws)
    val need = cur - nx
    EText(buildString {
        append("Noch ${de1(need.coerceAtLeast(0.0))} kg bis zur Etappe $nx")
        if (rate < -0.01 && need > 0) append(" – bei deinem Tempo in ca. ${(need / -rate).roundToInt()} Tagen.") else append(".")
    }, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun StagesCard(store: Store, ws: List<Store.Weight>) {
    val c = LocalContext.current
    val st = WeighCoach.stages(store, c)
    if (st.isEmpty()) return
    val low = ws.minOf { it.kg }
    val nextI = st.indexOfFirst { it < low }
    val rate = WeighCoach.rate(ws)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Night1, Night2))).padding(16.dp)) {
        EText("DEINE ETAPPEN · ${de1(ws.first().kg)} → ${WeighCoach.goal(c).roundToInt()} KG", fontSize = 11.sp, letterSpacing = 1.sp, color = Color(0xFFB9B3E6))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 12.dp), verticalAlignment = Alignment.Top) {
            st.forEachIndexed { i, v ->
                val done = low <= v; val next = i == nextI; val goal = i == st.lastIndex; val hundred = v == 100
                var pop by remember { mutableStateOf(false) }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(44.dp).clickable { Haptics.tick(c); pop = true }) {
                    if (pop) InfoPopup({ pop = false }, androidx.compose.ui.unit.IntOffset(0, -230)) {
                        PopTitle(if (goal) "Zielgewicht $v kg" else "Etappe $v kg")
                        val reached = ws.firstOrNull { it.kg <= v }
                        if (reached != null) PopLine("✅ Geschafft am ${WeighCoach.fmtDate(WeighCoach.day(reached.time))}${WeighCoach.day(reached.time).year} mit ${de1(reached.kg)} kg")
                        else {
                            val need = ws.last().kg - v
                            PopLine("Noch ${de1(need)} kg")
                            if (rate < -0.01) PopLine("Bei ${WeighCoach.fmtKg(rate * 7)} kg/Woche ca. ${monthText(LocalDate.now().plusDays((need / -rate).roundToInt().toLong()))}")
                        }
                        PopLine("Start ${de1(ws.first().kg)} kg · bisher bestes ${de1(low)} kg", Muted)
                    }
                    Box(Modifier.size(if (goal || hundred) 34.dp else 30.dp).clip(CircleShape)
                        .background(when { done -> ChartStart; next -> Neon; goal -> Pink; else -> Color(0xFF2A2F5A) })
                        .let { if (next) it.border(2.dp, Neon, CircleShape) else it }, contentAlignment = Alignment.Center) {
                        EText(when { done -> "✓"; goal -> "🏁"; hundred -> "💯"; else -> "" }, fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    EText("$v", fontSize = 11.sp, color = Lilac, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
        if (nextI >= 0) {
            val need = low - st[nextI]
            val weeks = if (rate < -0.01) (need / (-rate * 7)) else null
            val eta = weeks?.let { LocalDate.now().plusDays((it * 7).roundToInt().toLong()) }
            EText("Nächste Etappe ${st[nextI]} kg · noch ${de1(need)} kg" + (eta?.let { " · bei deinem Tempo ca. ${monthText(it)}" } ?: ""),
                fontSize = 14.sp, color = Color.White, modifier = Modifier.padding(top = 12.dp))
            if (st.contains(100) && low >= 100) EText("Die 100 wird die große Feier: „Zweistellig!“", fontSize = 12.sp, color = Lilac)
        } else EText("Alle Etappen geschafft! 🎉", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Neon, modifier = Modifier.padding(top = 12.dp))
    }
}

private fun monthText(d: LocalDate): String {
    val part = when { d.dayOfMonth <= 10 -> "Anfang"; d.dayOfMonth <= 20 -> "Mitte"; else -> "Ende" }
    return "$part ${d.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.GERMANY)}"
}

/** „Heute auf Kurs“: was die Schritte heute fürs Gewicht bedeuten, und der Streifen bis zum nächsten Wiegetag. */
@Composable
private fun OnCourseCard(store: Store, walks: List<Walk>, plan: WeighCoach.Plan) {
    val c = LocalContext.current
    val today = LocalDate.now()
    val kg = plan.last?.kg ?: return
    val steps = store.stepsOn(today); val goal = store.goalOn(today)
    val kcal = WeighCoach.activeKcal(c, store, today, kg)
    val grams = (kcal / 7.7).roundToInt()
    val reached = steps >= goal
    val tourToday = walks.filter { WeighCoach.day(it.start) == today }.sumOf { it.km }
    val from = WeighCoach.day(plan.last.time).plusDays(1)
    val to = maxOf(plan.bestDay, today)
    val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList().takeLast(10)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EText(if (reached) "Heute auf Kurs ✓" else "Heute: noch ${"%,d".format(Locale.GERMANY, goal - steps)} Schritte", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
            EText("≈ −$grams g", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        EText(
            (if (reached) "Schrittziel voll (${"%,d".format(Locale.GERMANY, steps)})" else "${"%,d".format(Locale.GERMANY, steps)} von ${"%,d".format(Locale.GERMANY, goal)} Schritten") +
                (if (tourToday > 0.5) " + Tour ${de1(tourToday)} km" else "") +
                ". Das sind rund ${"%,d".format(Locale.GERMANY, kcal.roundToInt())} aktive kcal – etwa $grams g Fett, wenn du nicht mehr isst als sonst.",
            fontSize = 13.sp, color = Muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
        if (days.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                days.forEach { d ->
                    val col = when {
                        d == plan.bestDay -> Neon
                        d.isAfter(today) -> Track
                        walks.any { WeighCoach.day(it.start) == d && it.km >= 3 } -> Purple
                        store.stepsOn(d) >= store.goalOn(d) -> ChartStart
                        else -> Track
                    }
                    var pop by remember { mutableStateOf(false) }
                    Column(Modifier.weight(1f).clickable { Haptics.tick(c); pop = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (pop) InfoPopup({ pop = false }, androidx.compose.ui.unit.IntOffset(0, -240)) {
                            if (d == plan.bestDay) PopLine("⚖️ Vorgeschlagener Wiegetag · Coach schätzt ${WeighCoach.fmtKg(plan.expected)} kg", Color(0xFFC2187A))
                            DayInfo(store, walks, d)
                        }
                        Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(col))
                        EText(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.GERMANY).take(2), fontSize = 10.sp, color = Muted)
                    }
                }
            }
            val done = days.filter { !it.isAfter(today) }
            val ok = done.count { store.stepsOn(it) >= store.goalOn(it) }
            EText("Petrol = Ziel geschafft, Lila = Tour, Gelb = Wiegetag." + if (done.isNotEmpty()) " $ok von ${done.size} Tagen auf Kurs." else "",
                fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun TipsCard(plan: WeighCoach.Plan) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).border(2.dp, if (plan.tooFast) Pink else Purple, RoundedCornerShape(24.dp)).padding(16.dp)) {
        if (plan.tooFast) {
            EText("Das geht gerade sehr schnell", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            EText("Über 1 % deines Gewichts pro Woche über mehrere Wochen ist viel. Achte darauf, genug zu essen, vor allem Eiweiß – sonst baut der Körper auch Muskeln ab. Bei Zweifel kurz mit dem Arzt sprechen.",
                fontSize = 13.sp, color = Muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        if (plan.plateau) {
            EText("Ideen gegen das Plateau", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            plan.tips.forEach { EText(it, fontSize = 14.sp, color = Ink, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp)) }
        }
    }
}

@Composable
private fun WeeklyCard(store: Store) {
    val wk = remember(WeighCoach.tick, store.weights.size) { WeighCoach.weekly(store).takeLast(8) }
    if (wk.isEmpty()) return
    val streak = WeighCoach.weekStreak(store)
    val max = wk.maxOf { abs(it.third) }.coerceAtLeast(0.5)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(16.dp)) {
        EText(if (streak >= 2) "$streak Wochen am Stück leichter 🔥" else "Woche für Woche", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(2.dp).background(Ink))
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
            wk.forEach { (d, _, delta) ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = if (delta < 0) Arrangement.Top else Arrangement.Top) {
                    val hgt = (abs(delta) / max * 70).dp.coerceAtLeast(4.dp)
                    if (delta < 0) Box(Modifier.fillMaxWidth(0.75f).height(hgt).clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
                        .background(Brush.verticalGradient(listOf(ChartStart, ChartEnd))))
                    else Box(Modifier.fillMaxWidth(0.75f).height((hgt / 2).coerceAtLeast(4.dp)).clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)).background(Pink.copy(alpha = 0.6f)))
                    EText(WeighCoach.fmtKg(delta), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = if (delta < 0) BlueDark else Color(0xFFC2187A))
                    EText("KW" + d.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR), fontSize = 9.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun BadgesRow(store: Store) {
    val c = LocalContext.current
    val list = remember(WeighCoach.tick, store.weights.size) { WeighCoach.badges(c, store).filter { !it.key.startsWith("E") } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(16.dp)) {
        EText("Abzeichen fürs Abnehmen", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            list.sortedByDescending { it.state.earned }.forEach { e ->
                var pop by remember { mutableStateOf(false) }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(84.dp).clickable { Haptics.tick(c); pop = true }) {
                    if (pop) InfoPopup({ pop = false }, androidx.compose.ui.unit.IntOffset(0, -200)) {
                        PopTitle(e.name + if (e.state.earned) " · ${e.state.tierName}" else "")
                        PopLine(e.sub, Muted)
                        val on = WeighCoach.reachedOn(c, store, e.key)
                        if (on != null) PopLine("✅ Geschafft am ${WeighCoach.fmtDate(on)}${on.year}")
                        else if (!e.state.earned) PopLine("Noch nicht geschafft")
                        if (e.key in setOf("Kserie", "Kbreak", "Kkurs", "Kpunkt")) PopLine("${e.state.count}× · ${e.state.nextText()}")
                    }
                    NeonCrest(e.name.take(6).let { if (e.key.startsWith("Km")) it else when (e.key) { "K100" -> "100"; "Kserie" -> "${e.state.count}×"; "Kbreak" -> "⚡"; "Kkurs" -> "✓"; "Kpunkt" -> "🎯"; "Kziel" -> "🏁"; else -> it } },
                        e.state.tier, e.state.stars, 74.dp, kind = "scale")
                    EText(e.name, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Ink, textAlign = TextAlign.Center, maxLines = 1)
                    EText(e.sub, fontSize = 10.sp, color = Muted, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun Timeline(store: Store, walks: List<Walk>, ws: List<Store.Weight>) {
    val c = LocalContext.current
    if (ws.size < 2) return
    val items = remember(ws.size, WeighCoach.tick) {
        ws.indices.drop(1).reversed().take(12).map { i -> Triple(ws[i], ws[i].kg - ws[i - 1].kg, WeighCoach.explain(c, store, walks, ws[i - 1], ws[i])) }
    }
    EText("Dein Wiege-Tagebuch", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (w, delta, why) ->
            var open by remember(w.time) { mutableStateOf(false) }
            Row {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(18.dp).padding(top = 16.dp)) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (delta <= 0) ChartStart else Pink))
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(CardBg).clickable { open = !open }.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EText("${WeighCoach.fmtDate(WeighCoach.day(w.time))} · ${de1(w.kg)} kg", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
                        EText(WeighCoach.fmtKg(delta), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = if (delta <= 0) BlueDark else Color(0xFFC2187A),
                            modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(if (delta <= 0) Color(0xFFCDF3EC) else Color(0xFFFFD9E4)).padding(horizontal = 9.dp, vertical = 3.dp))
                        Spacer(Modifier.width(6.dp)); FoldArrow(open)
                    }
                    if (open) {
                        val st = remember(w.time) { WeighCoach.windowStats(c, store, walks, ws[ws.indexOf(w) - 1], w) }
                        Column(Modifier.padding(vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).padding(10.dp)) {
                            st.chunked(2).forEach { row ->
                                Row { row.forEach { (a, b) -> Column(Modifier.weight(1f).padding(vertical = 3.dp)) { EText(a, fontSize = 11.sp, color = Muted); EText(b, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink) } } }
                            }
                        }
                    }
                    (if (open) why else why.take(1)).forEach { r ->
                        EText((if (r.good) "✅ " else "💧 ") + r.text, fontSize = 13.sp, color = Muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LehnersCard(store: Store) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf(Lehners.code(c)) }
    var open by remember { mutableStateOf(Lehners.code(c).isBlank()) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(16.dp)) {
        Row(Modifier.clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EText("🍽️ Verbindung zu „Die Lehners“", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                EText(Lehners.status.ifBlank { if (code.isBlank()) "Für Ernährung und gemeinsame Gewichte" else "Code $code" }, fontSize = 12.sp, color = Muted)
            }
            FoldArrow(open)
        }
        if (open) {
            EText("Den Sync-Code findest du in Die Lehners: Zahnrad → „Daten, Sync & Sicherung“.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
            BasicTextField(code, { code = it.uppercase().take(20) }, singleLine = true,
                textStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink, letterSpacing = 2.sp, textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp))
            GlowButton("Verbinden") { Lehners.setCode(c, code); Lehners.status = "Verbinde …"; scope.launch { Lehners.sync(c, store); open = false } }
        }
    }
}

@Composable
private fun GoalCard(store: Store) {
    val c = LocalContext.current
    var g by remember { mutableStateOf(WeighCoach.goal(c).roundToInt().toString()) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        EText("🏁 Zielgewicht", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
        BasicTextField(g, { v -> g = v.filter { it.isDigit() }.take(3); g.toIntOrNull()?.takeIf { it in 40..250 }?.let { WeighCoach.setGoal(c, it.toDouble()) } },
            singleLine = true, textStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink, textAlign = TextAlign.Center),
            modifier = Modifier.width(70.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp))
        EText(" kg", fontSize = 16.sp, color = Muted)
    }
}

// ---------------------------------------------------------------- Das Wiegen selbst (Eintippen → Spannung → Ergebnis)

@Composable
fun WeighIn(store: Store, walks: List<Walk>, onClose: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val editing = remember { WeighNav.edit }
    val ws = remember { WeighCoach.list(store) }
    // Vergleichswert: beim Korrigieren die Wiegung davor, sonst die letzte
    val prev = remember { if (editing != null) ws.lastOrNull { WeighCoach.day(it.time) < WeighCoach.day(editing.time) } else ws.lastOrNull() }
    var input by remember { mutableStateOf("") }
    var phase by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Store.Weight?>(null) }
    val roll = remember { Animatable(0f) }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Night1, Night2)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = edge() + 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth()) {
                EText(if (editing != null) "Korrigieren · ${WeighCoach.fmtDate(WeighCoach.day(editing.time))}" else "Wiegen", fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(1f))
                EText("✕", fontSize = 24.sp, color = Color.White, modifier = Modifier.clickable { onClose() }.padding(4.dp))
            }
            when (phase) {
                0 -> {
                    Spacer(Modifier.weight(0.4f))
                    if (editing != null) EText("Eingetragen war ${de1(editing.kg)} kg – tipp den richtigen Wert ein", fontSize = 14.sp, color = Lilac)
                    else if (prev != null) EText("Zuletzt ${de1(prev.kg)} kg · Coach schätzt ${WeighCoach.fmtKg(WeighCoach.expected(c, store, ws, LocalDate.now()))}",
                        fontSize = 14.sp, color = Lilac)
                    Row(verticalAlignment = Alignment.Bottom) {
                        EText(input.ifEmpty { (editing ?: prev)?.kg?.let { de1(it) } ?: "–" }, fontSize = 76.sp, fontWeight = FontWeight.ExtraBold,
                            color = if (input.isEmpty()) Color.White.copy(alpha = 0.3f) else Color.White)
                        EText(" kg", fontSize = 24.sp, color = Lilac, modifier = Modifier.padding(bottom = 16.dp))
                    }
                    Spacer(Modifier.weight(0.3f))
                    val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", ",", "0", "⌫")
                    keys.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { k ->
                                Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.1f))
                                    .clickable {
                                        Haptics.tick(c)
                                        val dec = input.substringAfter(',', "")
                                        input = when {
                                            k == "⌫" -> input.dropLast(1)
                                            k == "," -> if ("," in input || input.isEmpty()) input else "$input,"
                                            "," in input -> if (dec.isEmpty()) input + k else input
                                            input.length < 3 -> input + k
                                            else -> input
                                        }
                                    }, contentAlignment = Alignment.Center) {
                                    EText(k, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val v = input.replace(',', '.').toDoubleOrNull()
                    if (input.isEmpty()) EText("Tippe dein Gewicht auf den Tasten ein", fontSize = 13.sp, color = Lilac, modifier = Modifier.padding(bottom = 6.dp))
                    GlowButton(if (editing != null) "✏️ Korrektur speichern" else "⚖️ Eintragen", height = 58.dp) {
                        if (v == null || v < 30 || v > 300) { Haptics.thud(c); return@GlowButton }
                        val w = if (editing != null) { store.replaceWeight(editing, v); Store.Weight(editing.time, v) }
                        else Store.Weight(System.currentTimeMillis(), v).also {
                            store.addWeight(v)
                            WeighCoach.afterWeighIn(c, store, if (prev != null) WeighCoach.expected(c, store, ws, LocalDate.now()) else null, prev, it)
                        }
                        WeighCoach.tick++
                        result = w; phase = 1
                        scope.launch { Lehners.sync(c, store) }
                    }
                }
                else -> {
                    val r = result!!
                    val from = prev?.kg ?: r.kg
                    val delta = r.kg - from
                    val pop = remember { Animatable(0f) }
                    // Spannung: Zahl rattert erst wild, läuft dann langsam auf den echten Wert
                    LaunchedEffect(Unit) {
                        var lastStep = 0
                        roll.animateTo(1f, tween(2600, easing = FastOutSlowInEasing)) {
                            val step = (value * 40).toInt()
                            if (step != lastStep) { lastStep = step; Haptics.tick(c) }
                        }
                        Haptics.thud(c)
                        phase = 2
                        pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 260f))
                    }
                    val p = roll.value
                    // Start etwas über dem alten Wert, damit es sichtbar „herunterrattert“
                    val top = maxOf(from, r.kg) + 3.0
                    val shown = if (phase == 2) r.kg else if (p < 0.35f) top - (top - from) * (p / 0.35f) * (0.6 + 0.4 * kotlin.math.sin(p * 90.0).let { it * it })
                        else from + (r.kg - from) * ((p - 0.35f) / 0.65f)
                    val good = delta <= 0.0
                    val wob = rememberInfiniteTransition(label = "w").animateFloat(-6f, 6f, infiniteRepeatable(tween(110, easing = LinearEasing), RepeatMode.Reverse), label = "wo")
                    val glow = rememberInfiniteTransition(label = "g").animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "gl")
                    Spacer(Modifier.weight(0.4f))
                    Box(contentAlignment = Alignment.Center) {
                        if (phase == 2 && good) Box(Modifier.size(210.dp).graphicsLayer { scaleX = glow.value * pop.value; scaleY = glow.value * pop.value }
                            .clip(CircleShape).background(Brush.radialGradient(listOf(Neon.copy(alpha = 0.45f), Color.Transparent))))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.rotate(if (phase == 1) wob.value * (1f - p) else 0f)) { ScaleIcon(64.dp, if (phase == 2 && good) Neon else Color.White) }
                            EText(de1(shown), fontSize = 84.sp, fontWeight = FontWeight.ExtraBold, color = if (phase == 2 && good) Neon else Color.White,
                                modifier = Modifier.graphicsLayer { val s = if (phase == 2) 1f + 0.12f * (1f - pop.value) + 0.06f * pop.value else 1f; scaleX = s; scaleY = s })
                        }
                    }
                    if (phase == 2 && prev != null) {
                        EText(if (good) "${WeighCoach.fmtKg(delta)} kg 🎉" else "${WeighCoach.fmtKg(delta)} kg", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold,
                            color = if (good) Neon else Pink, modifier = Modifier.graphicsLayer { scaleX = 0.3f + 0.7f * pop.value; scaleY = 0.3f + 0.7f * pop.value; alpha = pop.value.coerceIn(0f, 1f) })
                        // Fortschritt zur nächsten 5-kg-Etappe
                        val next = remember { WeighCoach.stages(store, c).firstOrNull { it < r.kg } }
                        if (next != null) {
                            val upper = next + 5.0
                            val frac = ((upper - r.kg) / 5.0).toFloat().coerceIn(0f, 1f)
                            val bar = remember { Animatable(((upper - from) / 5.0).toFloat().coerceIn(0f, 1f)) }
                            LaunchedEffect(Unit) { kotlinx.coroutines.delay(300); bar.animateTo(frac, tween(1200, easing = FastOutSlowInEasing)) }
                            EText("Noch ${de1(r.kg - next)} kg bis zur Etappe $next kg", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(top = 10.dp))
                            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(12.dp).clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.15f))) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(bar.value).clip(RoundedCornerShape(99.dp)).background(Brush.horizontalGradient(listOf(ChartStart, Neon))))
                            }
                        }
                        val why = remember { WeighCoach.explain(c, store, walks, prev, r) }
                        EText(if (good) "Stark! Warum es geklappt hat:" else "Kein Drama – wahrscheinlich Wasser, kein Fett:", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = Color.White, modifier = Modifier.padding(top = 12.dp))
                        why.forEach { EText((if (it.good) "✅ " else "💧 ") + it.text, fontSize = 14.sp, color = Lilac, lineHeight = 19.sp, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }
                        val pw = WeighCoach.rate(WeighCoach.list(store)) * 7
                        if (pw < 0) EText("Dein Trend: ${WeighCoach.fmtKg(pw)} kg pro Woche.", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Neon, modifier = Modifier.padding(top = 8.dp))
                    } else if (phase == 2) EText("Startgewicht eingetragen – los geht's! 🚀", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Neon)
                    Spacer(Modifier.weight(0.5f))
                    if (phase == 2) GlowButton("Fertig", height = 56.dp) { onClose() }
                }
            }
        }
        if (phase == 2 && prev != null && result!!.kg <= prev.kg) WeighConfetti()
    }
}

@Composable
private fun WeighConfetti() {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(3400, easing = LinearEasing)) }
    val parts = remember { List(140) { floatArrayOf(Math.random().toFloat() * 6.283f, 0.4f + Math.random().toFloat(), Math.random().toFloat(), (Math.random() * 5).toFloat()) } }
    val cols = listOf(Neon, ChartStart, Purple, Pink, Color.White)
    Canvas(Modifier.fillMaxSize()) {
        val t = a.value
        val cx = size.width / 2; val cy = size.height * 0.33f
        parts.forEach { (ang, sp, sh, ci) ->
            // Explosion aus der Mitte, danach Schwerkraft
            val dist = size.width * 0.55f * sp * (1f - (1f - t).let { it * it * it })
            val x = cx + kotlin.math.cos(ang) * dist + kotlin.math.sin(t * 9f + sh * 20f) * 14f
            val y = cy + kotlin.math.sin(ang) * dist * 0.8f + t * t * size.height * 0.75f
            val al = (1.25f - t).coerceIn(0f, 1f)
            rotate(t * 720f * (sh - 0.5f), Offset(x, y)) {
                drawRect(cols[ci.toInt()].copy(alpha = al), Offset(x - 6f, y - 9f), Size(12f, 18f))
            }
        }
    }
}
