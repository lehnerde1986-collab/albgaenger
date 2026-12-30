package de.lehner.albgaenger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------- Midnight-Stil: Farben mit Bedeutung

/** Dunkler Grund der ganzen App. */
val MidBg = Color(0xFF0E1230)
val MidBg2 = Color(0xFF3B1C6E)
/** Text auf Neon oder auf hellen Flächen. */
val InkDark = Color(0xFF1E2A33)
val Lila = Color(0xFFB9B3E6)
/** Gut / geschafft. */
val Good = Color(0xFF7BD88F)
/** Herz / Achtung. */
val Alert = Color(0xFFFF4FB0)
val Warn = Color(0xFFFF8A3D)
val SleepBlue = Color(0xFF9FA8FF)
val Violet = Color(0xFFC9A7FF)
val Sky = Color(0xFF2E9BFF)

val Outfit = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal), Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold), Font(R.font.outfit_bold, FontWeight.Bold),
    Font(R.font.outfit_extrabold, FontWeight.ExtraBold), Font(R.font.outfit_black, FontWeight.Black),
)

// ---------------------------------------------------------------- Linien-Symbole (24er-Raster, wie im Entwurf)

private val ICONS = mapOf(
    "steps" to "M7 3c2 0 3 2 3 5s-1 5-3 5-2-2-2-5 0-5 2-5zM16 9c2 0 2.5 2 2.5 4.5S17.5 18 16 18s-2.5-2-2.5-4.5S14 9 16 9zM5 15h4v2.2a2 2 0 0 1-4 0zM13.5 20h4v1.2a2 2 0 0 1-4 0z",
    "heart" to "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z",
    "moon" to "M19 15.5A8 8 0 0 1 8.5 5a7 7 0 1 0 10.5 10.5z",
    "bolt" to "M13 2 5 13h6l-1 9 8-11h-6z",
    "lung" to "M12 3v8M12 11c-1.5 1.5-3 2-4 2M12 11c1.5 1.5 3 2 4 2M8 7C5 7 3 12 3 16c0 3 2 4 4 4 2 0 3-1 3-3v-6M16 7c3 0 5 5 5 9 0 3-2 4-4 4-2 0-3-1-3-3v-6",
    "drop" to "M12 3s6 6.5 6 11a6 6 0 0 1-12 0c0-4.5 6-11 6-11z",
    "temp" to "M10 4a2 2 0 0 1 4 0v10a4 4 0 1 1-4 0zM12 9v8",
    "gauge" to "M4 17a8 8 0 1 1 16 0M12 17l4-6M7 12l1 .6M12 9v1M17 12l-1 .6",
    "wave" to "M2 12h4l2-6 4 12 3-9 2 3h5",
    "scale" to "M5 5h14v14H5zM9 9a3 3 0 0 1 6 0M12 9l1-2",
    "map" to "M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2zM9 4v14M15 6v14",
    "dna" to "M8 3c0 6 8 6 8 12s-8 6-8 6M16 3c0 6-8 6-8 12M9 7h6M9 17h6",
    "dumb" to "M3 10v4M6 8v8M18 8v8M21 10v4M6 12h12",
    "user" to "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0",
    "play" to "M7 4l13 8-13 8z",
    "pin" to "M12 21s-6-5.5-6-11a6 6 0 0 1 12 0c0 5.5-6 11-6 11zM12 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4z",
    "flame" to "M12 22c4 0 7-3 7-7 0-5-5-7-5-12-3 2-5 5-5 8-1-1-2-2-2-4-2 2-2 5-2 8 0 4 3 7 7 7z",
    "clock" to "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 3",
    "trophy" to "M8 4h8v5a4 4 0 0 1-8 0zM8 6H5a3 3 0 0 0 3 4M16 6h3a3 3 0 0 1-3 4M12 13v4M8 21h8M9 17h6",
    "medal" to "M8 3l4 6 4-6M12 21a6 6 0 1 0 0-12 6 6 0 0 0 0 12z",
    "chart" to "M4 20V10M10 20V4M16 20v-7M22 20H2",
    "list" to "M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01",
    "calendar" to "M4 6h16v15H4zM4 10h16M8 3v4M16 3v4",
    "check" to "M4 12l5 5L20 6",
    "gear" to "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19 12l2-1-1-3-2 .3-1.2-1.2L17 5l-3-1-1 2h-2L10 4 7 5l.2 2.1L6 8.3 4 8l-1 3 2 1v1l-2 1 1 3 2-.3 1.2 1.2L7 19l3 1 1-2h2l1 2 3-1-.2-2.1 1.2-1.2 2 .3 1-3-2-1z",
)
private val iconCache = HashMap<String, Path>()

/** Einheitliches Linien-Symbol in Neon/Farbe – ersetzt die Emojis. */
@Composable
fun LineIcon(name: String, color: Color, size: Dp = 20.dp, stroke: Float = 2f, modifier: Modifier = Modifier) {
    val path = remember(name) { iconCache.getOrPut(name) { PathParser().parsePathString(ICONS[name] ?: ICONS["bolt"]!!).toPath() } }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        scale(s, s, pivot = Offset.Zero) { drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

// ---------------------------------------------------------------- Kacheln & Mini-Verläufe

/** Status-Etikett oben rechts in der Kachel (GUT, OPTIMAL, KNAPP …). */
data class Badge(val text: String, val bg: Color, val fg: Color = InkDark)

/** Die eine Kartenart: dunkles Glas, Symbol + Name, Wert, Satz, kleiner Verlauf. */
@Composable
fun MTile(icon: String, col: Color, name: String, value: String, unit: String = "", badge: Badge? = null, sentence: String? = null,
          modifier: Modifier = Modifier, highlight: Boolean = false, chip: String? = null, viz: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.then(if (highlight) Modifier.shadow(14.dp, shape, ambientColor = Neon, spotColor = Neon) else Modifier.shadow(3.dp, shape))
        .clip(shape).background(Color.White)
        .border(if (highlight) 2.dp else 1.dp, if (highlight) Neon else Color(0xFFE3E8EC), shape)
        .clickable(onClick = onClick).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(InkDark), contentAlignment = Alignment.Center) { LineIcon(icon, col, 17.dp) }
            EText("  $name", fontSize = 13.sp, color = Muted, maxLines = 1, modifier = Modifier.weight(1f))
            badge?.let {
                EText(it.text, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = it.fg, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(it.bg).padding(horizontal = 7.dp, vertical = 2.dp))
            }
        }
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
            EText(value, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1)
            if (unit.isNotEmpty()) EText(" $unit", fontSize = 13.sp, color = Muted, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp))
            chip?.let {
                Spacer(Modifier.width(8.dp))
                EText(it, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Neon, maxLines = 1, softWrap = false,
                    modifier = Modifier.padding(bottom = 5.dp).clip(RoundedCornerShape(99.dp)).background(InkDark).padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
        sentence?.let { EText(it, fontSize = 13.sp, color = Muted, maxLines = 2, lineHeight = 16.sp) }
        viz?.let { Spacer(Modifier.height(6.dp)); it() }
    }
}

/** Zwei Kacheln nebeneinander. */
@Composable
fun TileRow(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

@Composable
fun Spark(vals: List<Float>, col: Color, modifier: Modifier = Modifier.fillMaxWidth().height(22.dp)) {
    if (vals.size < 2) return
    Canvas(modifier) {
        val mx = vals.max(); val mn = vals.min(); val r = (mx - mn).coerceAtLeast(0.001f)
        val pts = vals.mapIndexed { i, v -> Offset(i * size.width / (vals.size - 1), size.height - 2f - (v - mn) / r * (size.height - 4f)) }
        val p = Path().apply { pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        drawPath(p, col, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(col, 3.dp.toPx(), pts.last())
    }
}

@Composable
fun MiniBars(vals: List<Float>, col: Color, band: Pair<Float, Float>? = null, modifier: Modifier = Modifier.fillMaxWidth().height(24.dp)) {
    if (vals.isEmpty()) return
    Canvas(modifier) {
        val mx = (vals.max().coerceAtLeast(band?.second ?: 0f) * 1.15f).coerceAtLeast(1f); val bw = size.width / vals.size
        band?.let { (a, b) -> drawRoundRect(Color(0xFF00A396).copy(alpha = 0.25f), Offset(0f, size.height - b / mx * size.height), Size(size.width, (b - a) / mx * size.height), CornerRadius(6f)) }
        vals.forEachIndexed { i, v ->
            val h = (v / mx * size.height).coerceAtLeast(2f)
            drawRoundRect(col.copy(alpha = if (i == vals.lastIndex) 1f else 0.5f), Offset(i * bw + bw * 0.12f, size.height - h), Size(bw * 0.76f, h), CornerRadius(6f))
        }
    }
}

@Composable
fun ProgressLine(frac: Float, col: Color = Neon) {
    Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(99.dp)).background(Color(0xFFE3E8EC))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).clip(RoundedCornerShape(99.dp)).background(col))
    }
}



// ---------------------------------------------------------------- Belastung (7 Tage gegen deine 6-Wochen-Basis)

object Load {
    data class State(val week: Int, val base: Int, val pct: Int, val zone: Int, val days: List<Float>) {
        val known get() = base > 0
        val label get() = if (!known) "NEU" else listOf("ERHOLUNG", "ERHALTEN", "OPTIMAL", "HOCH", "ZU VIEL")[zone]
        val color get() = listOf(Sky, Good, Neon, Warn, Alert)[zone]
    }
    fun state(store: Store): State {
        val age = store.profileAge.takeIf { it in 10..99 } ?: 40
        val maxHr = 220 - age
        val now = java.time.LocalDate.now()
        val z = java.time.ZoneId.systemDefault()
        val walks = store.walks()
        fun dayOf(w: Walk) = java.time.Instant.ofEpochMilli(w.start).atZone(z).toLocalDate()
        val per = walks.filter { dayOf(it) > now.minusDays(42) }.groupBy { dayOf(it) }.mapValues { e -> e.value.sumOf { Form.load(it, 62.0, maxHr) } }
        val week = (0 until 7).sumOf { per[now.minusDays(it.toLong())] ?: 0.0 }
        val base = (0 until 42).sumOf { per[now.minusDays(it.toLong())] ?: 0.0 } / 6.0
        val pct = if (base > 1) (week / base * 100).toInt() else 100
        val zone = when { pct < 50 -> 0; pct < 80 -> 1; pct < 130 -> 2; pct < 160 -> 3; else -> 4 }
        return State(week.toInt(), base.toInt(), pct, zone, (6 downTo 0).map { (per[now.minusDays(it.toLong())] ?: 0.0).toFloat() })
    }
    /** Stunden bis voll erholt – aus der frischen Belastung und dem Abbau je nach Alter. */
    fun hoursToFull(store: Store): Int {
        val age = store.profileAge.takeIf { it in 10..99 } ?: 40
        val half = 24.0 + (age - 25).coerceAtLeast(0) * 0.8
        val now = System.currentTimeMillis()
        val walks = store.walks().filter { it.start > now - 28 * 86_400_000L }
        val acute = walks.sumOf { Form.load(it, 62.0, 220 - age) * Math.pow(0.5, (now - it.end) / 3_600_000.0 / half) }
        val chronic = walks.sumOf { Form.load(it, 62.0, 220 - age) } / 28.0
        val ratio = acute / (chronic * 1.4 + 20)
        return if (ratio <= 1) 0 else (half * kotlin.math.ln(ratio) / kotlin.math.ln(2.0)).toInt()
    }
}

// ---------------------------------------------------------------- Kopf + Wisch-Navigation

/** Die fünf Bereiche zum Wischen (Reiter-Nummern wie bisher). */
val PAGES = listOf("Heute" to 5, "Körper" to 4, "Training" to 6, "Gewicht" to 7, "Karte" to 0)

/** Akkustand des WHOOP-Bands als runder Neon-Punkt links neben „Start“ (nur wenn bekannt). */
@Composable
private fun BandBattery() {
    val c = androidx.compose.ui.platform.LocalContext.current
    val pct = HrSensor.batteryKnown(c) ?: return
    val col = if (pct < 20) Alert else Neon
    Box(Modifier.size(42.dp).clip(CircleShape).background(InkDark), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().padding(2.dp)) {
            val sw = 2.6.dp.toPx()
            drawArc(col.copy(alpha = 0.25f), 0f, 360f, false, topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw), style = Stroke(sw))
            drawArc(col, -90f, 360f * pct / 100f, false, topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
        }
        EText("$pct%", fontSize = if (pct >= 100) 10.sp else 12.sp, fontWeight = FontWeight.ExtraBold, color = col, maxLines = 1)
    }
    Spacer(Modifier.width(8.dp))
}

@Composable
fun TopBar(store: Store, page: Int, onPage: (Int) -> Unit, onMap: () -> Unit, onMe: () -> Unit, onStart: () -> Unit = {}) {
    var tick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); tick++ } }
    val hour = tick.let { java.time.LocalTime.now().hour }
    val today = tick.let { java.time.LocalDate.now() }
    val hello = when (hour) { in 5..10 -> "Morgen,"; in 11..17 -> "Hallo,"; else -> "Abend," }
    val first = store.profileName.trim().substringBefore(' ').ifEmpty { "Albgänger" }
    Column(Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
        .clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF141A3C), MidBg2)))
        .padding(start = edge() + 8.dp, end = edge() + 8.dp, top = 6.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EText(today.format(java.time.format.DateTimeFormatter.ofPattern("EEEE · dd.MM.", java.util.Locale.GERMANY)).uppercase(java.util.Locale.GERMANY),
                        fontSize = 11.sp, letterSpacing = 1.5.sp, color = Lila, maxLines = 1)
                }
                Row { EText("$hello ", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color.White); EText("$first!", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Neon) }
            }
            BandBattery()
            // Start-Knopf (S2): Neon, beim Aufnehmen „Läuft“ zum Zurückkehren
            val rec = Live.since != 0L
            Row(Modifier.height(36.dp).then(if (!rec) Modifier.shadow(12.dp, RoundedCornerShape(99.dp), ambientColor = Neon, spotColor = Neon) else Modifier)
                .clip(RoundedCornerShape(99.dp)).background(if (rec) Alert else Neon).clickable(onClick = onStart).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (rec) Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White)) else LineIcon("play", InkDark, 14.dp, stroke = 2.6f)
                EText(if (rec) " Läuft" else " Start", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (rec) Color.White else InkDark, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(40.dp).clip(CircleShape).background(Neon).padding(2.dp).clickable(onClick = onMe), contentAlignment = Alignment.Center) { Avatar(store, 36.dp, ring = Neon) }
        }
        Row(Modifier.padding(top = 8.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PAGES.forEachIndexed { i, (name, _) ->
                val on = i == page
                EText(name, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (on) InkDark else Color.White, maxLines = 1,
                    modifier = Modifier.then(if (on) Modifier.shadow(10.dp, RoundedCornerShape(99.dp), ambientColor = Neon, spotColor = Neon) else Modifier)
                        .clip(RoundedCornerShape(99.dp)).background(if (on) Neon else Color.White.copy(alpha = 0.12f)).clickable { onPage(i) }
                        .padding(horizontal = 13.dp, vertical = 6.dp))
            }
        }
    }
}




