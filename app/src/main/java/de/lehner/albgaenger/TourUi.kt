package de.lehner.albgaenger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.produceState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun hm(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
private fun grow(delayMs: Int = 0, dur: Int = 900): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(delayMs.toLong()); a.animateTo(1f, tween(dur, easing = FastOutSlowInEasing)) }
    return a.value
}

/** Linien-Diagramm über der Zeit, zeichnet sich von links nach rechts. invert: kleine Werte oben (Tempo). */
@Composable
fun TimeChart(series: List<Pair<Long, Double>>, color: Color, start: Long, end: Long, invert: Boolean = false, fill: Boolean = true,
              pauses: List<Pair<Long, Long>> = emptyList(), marker: Pair<Long, Double>? = null, label: (Double) -> String = { "%.0f".format(it) }) {
    if (series.size < 2) { EText("Keine Daten für diese Tour.", fontSize = 14.sp, color = Muted); return }
    val span = (end - start).coerceAtLeast(1).toFloat()
    val pts = series.map { ((it.first - start) / span).coerceIn(0f, 1f) to it.second }
    Column {
        SmoothChart(listOf(ChartLine(pts, fmt = label)), xLabel = { f -> hm(start + (f * span).toLong()) }, invert = invert, height = 180.dp,
            background = if (pauses.isEmpty()) null else { _, x ->
                pauses.forEach { (a, b) ->
                    val xa = x(((a - start) / span).coerceIn(0f, 1f)); val xb = x(((b - start) / span).coerceIn(0f, 1f))
                    drawRect(Color(0xFFDDE5E8), Offset(xa, 0f), Size((xb - xa).coerceAtLeast(2f), size.height))
                }
            })
        Row(Modifier.fillMaxWidth()) {
            EText(hm(start), fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f))
            EText(hm(end), fontSize = 11.sp, color = Muted)
        }
    }
}

@Composable
private fun PageFrame(title: String, sub: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    androidx.activity.compose.BackHandler { onBack() }
    val a = grow(0, 350)
    Column(
        Modifier.fillMaxSize().background(Ground)
            .clickable0()
            .verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = edge(), vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Pressable(onBack, Modifier.size(44.dp).gloss(Color.White, Ink, radius = 22.dp)) { EText("‹", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink) }
                Spacer(Modifier.width(12.dp))
                Column {
                    EText(title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                    EText(sub, fontSize = 13.sp, color = Muted)
                }
            }
            Column(Modifier.graphicsAlpha(a), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
            Spacer(Modifier.height(40.dp))
        }
    }
}

private fun Modifier.graphicsAlpha(a: Float) = this.graphicsLayer { alpha = a; translationY = (1 - a) * 60f }
@Composable private fun Modifier.clickable0() = this.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}

private fun subOf(w: Walk) = (if (w.running) "Joggen" else "Spaziergang") + " · " +
    Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EE d.M.", Locale.GERMANY)) +
    " · " + "%.2f km".format(Locale.GERMANY, w.km)

/** Kilometer-Zeiten: jeder Kilometer als Balken, schnellster grün, langsamster rot, darunter das Tempo. */
@Composable
fun SplitsPage(w: Walk, s: TourStats, prev: Pair<Walk, TourStats?>? = null, onBack: () -> Unit) {
    PageFrame("Kilometer-Zeiten", subOf(w), onBack) {
        val fast = s.fastest; val slow = s.slowest
        val avg = if (s.splits.sumOf { it.km } > 0) s.moving / s.splits.sumOf { it.km } else 0.0
        Card {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(fast?.let { TourStats.mmss(it.secs) } ?: "–", "schnellster km" + (fast?.let { " (${it.n})" } ?: ""), GreenTint, GreenDark, Modifier.weight(1f))
                Tile(slow?.let { TourStats.mmss(it.secs) } ?: "–", "langsamster km" + (slow?.let { " (${it.n})" } ?: ""), RedTint, Red, Modifier.weight(1f))
                Tile(TourStats.mmss(avg), "Ø pro km", OrangeTint, OrangeDark, Modifier.weight(1f))
            }
        }
        Card {
            EText("Jeder Kilometer", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.height(4.dp))
            EText("Blau = schneller als dein Mittel, rot = langsamer · je kräftiger, desto größer der Unterschied", fontSize = 12.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            val full = s.splits.filter { it.km >= 0.99 }
            val med = full.map { it.pace }.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] }
            val mn = full.minOfOrNull { it.pace } ?: 0.0; val mx = s.splits.maxOfOrNull { it.pace } ?: 1.0
            val hasHr = s.splits.any { it.hr > 0 }; val hasCad = s.splits.any { it.cad > 0 }; val hasEl = s.altSeries.size > 2
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                EText("km", fontSize = 11.sp, color = Muted, modifier = Modifier.width(30.dp), textAlign = TextAlign.End)
                Spacer(Modifier.weight(1f))
                EText("Zeit", fontSize = 11.sp, color = Muted, modifier = Modifier.width(46.dp), textAlign = TextAlign.End)
                if (hasHr) EText("Puls", fontSize = 11.sp, color = Muted, modifier = Modifier.width(36.dp), textAlign = TextAlign.End)
                if (hasCad) EText("Schr./min", fontSize = 10.sp, color = Muted, modifier = Modifier.width(44.dp), textAlign = TextAlign.End, maxLines = 1)
                if (hasEl) EText("Höhe", fontSize = 11.sp, color = Muted, modifier = Modifier.width(42.dp), textAlign = TextAlign.End)
            }
            s.splits.forEachIndexed { i, sp ->
                val g = grow(200 + i * 70, 600)
                val isF = sp == fast; val isS = sp == slow
                val d = sp.pace - med
                val k = (kotlin.math.abs(d) / 72.0).coerceIn(0.0, 1.0).toFloat()
                val col = when {
                    sp.km < 0.99 -> Color(0xFFDADCE0)
                    isF -> Color(0xFF00A396); isS -> Color(0xFFE8336A)
                    d < -3 -> Color(0xFF00A396).copy(alpha = 0.25f + 0.55f * k)
                    d > 3 -> Color(0xFFE8336A).copy(alpha = 0.25f + 0.55f * k)
                    else -> Color(0xFFBDC1C6)
                }
                val frac = if (sp.km < 0.99) (0.25f + 0.75f * sp.km.toFloat()) * 0.5f else (0.4f + 0.6f * ((sp.pace - mn + 20) / (mx - mn + 20)).toFloat()).coerceIn(0.2f, 1f)
                Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                    EText(if (sp.km < 0.99) "%.2f".format(Locale.GERMANY, sp.km) else "${sp.n}", fontSize = 13.sp, color = Muted,
                        modifier = Modifier.width(30.dp), textAlign = TextAlign.End, maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f).height(18.dp)) {
                        Box(Modifier.fillMaxWidth(frac * g).fillMaxHeight().clip(RoundedCornerShape(9.dp)).background(col), contentAlignment = Alignment.CenterEnd) {
                            if ((isF || isS) && g > 0.9f) EText(if (isF) "schnellster" else "langsamster", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                                color = Color.White, maxLines = 1, modifier = Modifier.padding(end = 6.dp))
                        }
                    }
                    EText(TourStats.mmss(sp.secs), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.width(46.dp), textAlign = TextAlign.End)
                    if (hasHr) EText(if (sp.hr > 0) "${sp.hr}" else "–", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Red, modifier = Modifier.width(36.dp), textAlign = TextAlign.End)
                    if (hasCad) EText(if (sp.cad > 0) "${sp.cad}" else "–", fontSize = 13.sp, color = GreenDark, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
                    if (hasEl) EText((if (sp.elev > 0) "+" else if (sp.elev < 0) "−" else "") + "${kotlin.math.abs(sp.elev)} m", fontSize = 12.sp, color = YellowDark,
                        modifier = Modifier.width(42.dp), textAlign = TextAlign.End, maxLines = 1)
                }
            }
        }
        // Tempo-Zonen
        val z = s.paceZones
        if (z.sum() > 60) Card {
            EText("Tempo-Zonen", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            EText("Wie viel Zeit du in welchem Tempo warst – gemessen an deinem Mittel dieser Tour", fontSize = 12.sp, color = Muted)
            Spacer(Modifier.height(10.dp))
            val names = listOf("sehr locker", "gemütlich", "zügig", "flott", "Power")
            val cols = listOf(Color(0xFF9AA0A6), Color(0xFF00A396), Color(0xFF00C2A8), Color(0xFFD4EC00), Color(0xFFE8336A))
            val tot = z.sum()
            val g = grow(200, 900)
            Row(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(13.dp))) {
                z.forEachIndexed { i, v -> if (v > 0) Box(Modifier.weight((v / tot * g).toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(cols[i])) }
                if (g < 1f) Box(Modifier.weight((1 - g).coerceAtLeast(0.001f)).fillMaxHeight().background(Track))
            }
            Spacer(Modifier.height(8.dp))
            z.forEachIndexed { i, v ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(cols[i]))
                    EText("  " + names[i], fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
                    EText("${(v / 60).toInt()} min · ${(v * 100 / tot).toInt()} %", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                }
            }
        }
        Card {
            EText("Tempo-Verlauf", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            EText("min/km · oben = schneller · grau = Pause", fontSize = 12.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            val ser = s.paceSeries.map { it.first to it.second.coerceIn(240.0, 1500.0) }
            TimeChart(ser, Color(0xFF8E44FF), w.start.coerceAtMost(s.pts.first().t), w.end.coerceAtLeast(s.pts.last().t), invert = true,
                pauses = s.pauses, label = { TourStats.mmss(it) })
        }
        if (prev != null) CompareCard(w, s, prev.first, prev.second)
    }
}

/** Puls der Tour: Werte, Verlauf, Zonen. */
@Composable
fun HeartPage(store: Store, w: Walk, s: TourStats, onBack: () -> Unit) {
    PageFrame("Puls", subOf(w) + " · von der Uhr", onBack) {
        if (s.hr.isEmpty()) {
            Card { EText("Für diese Tour sind keine Pulswerte da. Mit dem WHOOP schreibt der Puls-Rekorder sie ab jetzt bei jeder Tour automatisch mit.", fontSize = 15.sp, color = Ink) }
            return@PageFrame
        }
        Card {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("${s.hr.map { it.second }.average().toInt()}", "Ø Puls", RedTint, Red, Modifier.weight(1f))
                Tile("${s.hrMax}", "höchster", RedTint, Red, Modifier.weight(1f))
                Tile("${s.hrMin}", "niedrigster", BlueTint, BlueDark, Modifier.weight(1f))
            }
        }
        Card {
            EText("Puls-Verlauf", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.height(8.dp))
            val ser = smooth(s.hr.map { it.first to it.second.toDouble() }, 150)
            val top = s.hr.maxByOrNull { it.second }
            TimeChart(ser, Color(0xFFE8336A), w.start, w.end, marker = top?.let { it.first to it.second.toDouble() })
        }
        Card {
            EText("Pulszonen", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Spacer(Modifier.height(8.dp))
            val maxHr = 220 - (store.profileAge.takeIf { it in 10..99 } ?: 40)
            val secs = LongArray(4)
            s.hr.forEachIndexed { i, (t, b) ->
                val dt = if (i + 1 < s.hr.size) ((s.hr[i + 1].first - t) / 1000).coerceIn(0, 120) else 5
                val f = b.toDouble() / maxHr
                secs[when { f < 0.55 -> 0; f < 0.65 -> 1; f < 0.80 -> 2; else -> 3 }] += dt
            }
            val total = secs.sum().coerceAtLeast(1)
            listOf("Locker" to Color(0xFF00A396), "Fettverbrennung" to Color(0xFF00C2A8), "Ausdauer" to Color(0xFFD4EC00), "Intensiv" to Color(0xFFE8336A))
                .forEachIndexed { i, (n, c) ->
                    val g = grow(300 + i * 120, 700)
                    val pct = secs[i] * 100 / total
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        EText(n, fontSize = 14.sp, color = Ink, modifier = Modifier.width(120.dp))
                        Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Track)) {
                            Box(Modifier.fillMaxWidth((pct / 100f * g).coerceAtLeast(0.01f)).fillMaxHeight().clip(RoundedCornerShape(7.dp)).background(c))
                        }
                        EText("$pct %", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.width(52.dp), textAlign = TextAlign.End)
                    }
                }
            EText("Zonen aus deinem Alter berechnet (höchster Puls ca. $maxHr).", fontSize = 12.sp, color = Muted)
        }
    }
}

private fun smooth(ser: List<Pair<Long, Double>>, maxPts: Int): List<Pair<Long, Double>> {
    if (ser.size <= maxPts) return ser
    val k = ser.size / maxPts + 1
    return ser.chunked(k).map { c -> c[c.size / 2].first to c.map { it.second }.average() }
}

/** Abschnitt „Mehr zur Tour“ auf der Tour-Seite. */
@Composable
fun MoreAboutTour(w: Walk, s: TourStats) {
    Card {
        EText("Mehr zur Tour", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(10.dp))
        val tiles = mutableListOf<@Composable (Modifier) -> Unit>()
        if (s.hasTrack) {
            val m = (s.moving / 60).toInt()
            tiles += { md -> Tile(if (m >= 60) "%d:%02d h".format(m / 60, m % 60) else "$m min", "in Bewegung", GreenTint, GreenDark, md) }
            tiles += { md -> Tile("${(s.paused / 60).toInt()} min", "Pausen", Track, Ink, md) }
            if (s.maxKmh > 0) tiles += { md -> Tile("%.1f".format(Locale.GERMANY, s.maxKmh), "km/h schnellste", BlueTint, BlueDark, md) }
            if (s.altSeries.isNotEmpty()) {
                tiles += { md -> Tile("+%.0f m".format(s.up), "bergauf", YellowTint, YellowDark, md) }
                tiles += { md -> Tile("−%.0f m".format(s.down), "bergab", YellowTint, YellowDark, md) }
            }
        }
        if (s.cadenceAvg > 0) tiles += { md -> Tile("${s.cadenceAvg}", "Schritte/min", GreenTint, GreenDark, md) }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val sweat by produceState<Energy.Sweat?>(null, w.id) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { try { Energy.tourOrEstimate(ctx, Store(ctx), w) } catch (_: Exception) { null } }
        }
        sweat?.let { sw ->
            if (sw.kcal > 0) tiles += { md -> Tile("%,d".format(Locale.GERMANY, sw.kcal), "kcal Bewegung", Track, Ink, md) }
            tiles += { md -> Tile("ca. " + Energy.liters(sw.lost), "Wasser verloren", BlueTint, BlueDark, md) }
            tiles += { md -> Tile(Energy.liters(sw.drink), "nachtrinken", BlueTint, BlueDark, md) }
        }
        if (tiles.isEmpty()) EText("Für diese Tour gibt es keine Detaildaten. Kilometerzeiten, Pausen und Höhe gibt es bei Touren, die die App selbst aufzeichnet.", fontSize = 14.sp, color = Muted)
        tiles.chunked(3).forEachIndexed { i, row ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { it(Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (s.altSeries.size > 2) Card {
        EText("Höhenprofil", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Spacer(Modifier.height(8.dp))
        TimeChart(s.altSeries, YellowDark, s.altSeries.first().first, s.altSeries.last().first, label = { "%.0f m".format(it) })
    }
    if (s.cadence.count { it.second > 30 } > 3) Card {
        EText("Schrittfrequenz", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        EText("Schritte pro Minute", fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(8.dp))
        TimeChart(smooth(s.cadence.filter { it.second > 30 }, 90), GreenDark, w.start, w.end, fill = false)
    }
}


/** Vergleich mit dem letzten Mal auf derselben Runde. */
@Composable
private fun CompareCard(w: Walk, s: TourStats, p: Walk, ps: TourStats?) {
    Card {
        EText("Gleiche Runde wie am " + Instant.ofEpochMilli(p.start).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d.M.", Locale.GERMANY)),
            fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        EText("Blau = heute, grau = letztes Mal", fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(8.dp))
        val now = if (s.moving > 0) s.moving else (w.end - w.start) / 1000.0
        val then = if (ps != null && ps.moving > 0) ps.moving else (p.end - p.start) / 1000.0
        val paceNow = now / w.km.coerceAtLeast(0.1); val paceThen = then / p.km.coerceAtLeast(0.1)
        // Tempo über die Strecke: beide Kurven übereinander (x = Anteil der Strecke)
        if (ps != null && ps.splits.size >= 2 && s.splits.size >= 2) {
            fun line(sp: List<Split>) = sp.filter { it.km >= 0.99 }.let { l -> l.mapIndexed { i, x -> (if (l.size > 1) i / (l.size - 1f) else 0f) to x.pace } }
            SmoothChart(listOf(ChartLine(line(s.splits), fmt = { TourStats.mmss(it) }), ChartLine(line(ps.splits), Color(0xFFA9B4BA), primary = false, fmt = { TourStats.mmss(it) })),
                xLabel = { f -> "km " + (1 + (f * (s.splits.count { it.km >= 0.99 } - 1)).toInt()) }, invert = true, height = 150.dp)
            Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val d = (paceNow - paceThen) * w.km
            Tile((if (d <= 0) "−" else "+") + TourStats.mmss(kotlin.math.abs(d)), if (d <= 0) "schneller als damals" else "langsamer als damals",
                if (d <= 0) GreenTint else RedTint, if (d <= 0) GreenDark else Red, Modifier.weight(1f))
            if (w.avgHr > 0 && p.avgHr > 0) {
                val h = (w.avgHr - p.avgHr).toInt()
                Tile((if (h > 0) "+" else if (h < 0) "−" else "") + "${kotlin.math.abs(h)}", "Puls Ø " + if (h <= 0) "niedriger" else "höher",
                    if (h <= 0) GreenTint else RedTint, if (h <= 0) GreenDark else Red, Modifier.weight(1f))
            }
        }
        EText("Damals ${TourStats.mmss(paceThen)} min/km, heute ${TourStats.mmss(paceNow)} min/km.", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
    }
}
