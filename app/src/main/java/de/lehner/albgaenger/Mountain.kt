package de.lehner.albgaenger

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** Berge der Alb – jeden Tag ein anderer, mit eigener Form. */
private val peaks = listOf(
    "Roßberg" to 869, "Kornbühl" to 886, "Schloss Lichtenstein" to 817, "Traifelberg" to 811, "Bolberg" to 880,
    "Kalkofen" to 845, "Ruchberg" to 832, "Weinstein" to 825, "Riedernberg" to 858, "Hohfleck" to 872, "Kirchkopf" to 771,
)

/** Kammlinie als Punkte (x 0..1, Höhe 0..1), Gipfel ist der höchste Punkt. */
private fun ridge(day: LocalDate): Pair<List<Pair<Float, Float>>, Int> {
    val r = java.util.Random(day.toEpochDay() * 31 + 7)
    val n = 13
    val summitX = 0.42f + r.nextFloat() * 0.22f
    val pts = (0 until n).map { i ->
        val x = i / (n - 1f)
        val base = 1f - kotlin.math.abs(x - summitX) / maxOf(summitX, 1 - summitX)   // Dach-Form
        val shoulder = 0.18f * sin((x * 3 + r.nextFloat()) * PI.toFloat()) * (0.5f + r.nextFloat() * 0.5f)
        x to (0.18f + 0.62f * base + shoulder * 0.35f).coerceIn(0.06f, 0.82f)
    }.toMutableList()
    val si = pts.indices.minBy { kotlin.math.abs(pts[it].first - summitX) }
    pts[si] = summitX to 0.92f
    pts[0] = 0f to 0.05f + r.nextFloat() * 0.1f
    pts[n - 1] = 1f to 0.05f + r.nextFloat() * 0.15f
    return pts to si
}

private fun skyFor(t: LocalTime): List<Color> = when (t.hour) {
    in 5..8 -> listOf(Color(0xFFFFD8C2), Color(0xFFFFF1E6))
    in 9..16 -> listOf(Color(0xFFCFE8FF), Color(0xFFF2F8FF))
    in 17..19 -> listOf(Color(0xFFFFC7A8), Color(0xFFE9D6FF))
    else -> listOf(Color(0xFF1B2440), Color(0xFF34406A))
}

private fun DrawScope.mountainPath(pts: List<Pair<Float, Float>>, w: Float, h: Float, top: Float): Path = Path().apply {
    moveTo(0f, h)
    pts.forEach { (x, y) -> lineTo(x * w, h - y * (h - top)) }
    lineTo(w, h); close()
}

/** Tagesfortschritt als Berg: füllt sich mit den Schritten, das Profilbild klettert mit, oben die Fahne = Tagesziel. */
@Composable
fun MountainProgress(store: Store, steps: Long, goal: Long, day: LocalDate = LocalDate.now(), height: Dp = 170.dp) {
    val frac = (steps.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val (pts, si) = remember(day) { ridge(day) }
    val peak = remember(day) { peaks[(day.toEpochDay() % peaks.size).toInt()] }
    val backPts = remember(day) { ridge(day.plusDays(100)).first }
    val grow = remember(day) { Animatable(0f) }
    LaunchedEffect(day, frac) { grow.animateTo(frac, tween(1600, easing = FastOutSlowInEasing)) }
    val inf = rememberInfiniteTransition(label = "berg")
    val drift by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(40000, easing = LinearEasing)), label = "wolken")
    val wave by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "fahne")
    val now = remember { LocalTime.now() }
    val night = now.hour !in 5..19
    val sky = skyFor(now)
    val done = frac >= 1f
    var box by remember { mutableStateOf(IntSize.Zero) }
    val dens = LocalDensity.current
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("${(frac * 100).toInt()} %", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F766E))
                Text("%,d von %,d Schritten".format(Locale.GERMANY, steps, goal), fontSize = 14.sp, color = Muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Heute am Berg", fontSize = 11.sp, color = Muted)
                Text("${peak.first} · ${peak.second} m", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp)).onSizeChanged { box = it }) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height; val top = 26.dp.toPx()
                drawRect(Brush.verticalGradient(sky))
                if (night) {
                    val r = java.util.Random(3)
                    repeat(26) { drawCircle(Color.White.copy(alpha = 0.4f + r.nextFloat() * 0.5f), 1.2f.dp.toPx(), Offset(r.nextFloat() * w, r.nextFloat() * h * 0.6f)) }
                    drawCircle(Color(0xFFFFF4C2), 11.dp.toPx(), Offset(w * 0.85f, h * 0.2f))
                } else drawCircle(Color(0xFFFFD166).copy(alpha = if (done) 1f else 0.8f), (if (done) 16 else 12).dp.toPx(), Offset(w * 0.86f, h * 0.22f))
                // Wolken ziehen vorbei
                listOf(0.15f to 0.18f, 0.6f to 0.32f).forEachIndexed { i, (x0, y) ->
                    val x = ((x0 + drift * (0.6f + i * 0.3f)) % 1.3f - 0.15f) * w
                    val c = Color.White.copy(alpha = if (night) 0.18f else 0.85f)
                    drawCircle(c, 10.dp.toPx(), Offset(x, h * y)); drawCircle(c, 14.dp.toPx(), Offset(x + 14.dp.toPx(), h * y - 4.dp.toPx())); drawCircle(c, 10.dp.toPx(), Offset(x + 28.dp.toPx(), h * y))
                }
                // Hinterer Bergrücken
                drawPath(mountainPath(backPts.map { (x, y) -> x to (y * 0.6f + 0.06f) }, w, h, top), Color(0xFF9FB8B1).copy(alpha = if (night) 0.35f else 0.55f))
                val m = mountainPath(pts, w, h, top)
                drawPath(m, if (night) Color(0xFF3A4766) else Color(0xFFE3E7E5))
                val level = h - grow.value * 0.92f * (h - top)
                clipPath(m) {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFF2DD4BF), Color(0xFF0F766E)), startY = level, endY = h), Offset(0f, level), Size(w, h - level))
                    drawLine(Color.White.copy(alpha = 0.7f), Offset(0f, level), Offset(w, level), 2.dp.toPx())
                }
                // Fahne auf dem Gipfel
                val sx = pts[si].first * w; val sy = h - pts[si].second * (h - top)
                drawLine(Ink, Offset(sx, sy), Offset(sx, sy - 24.dp.toPx()), 2.dp.toPx())
                val flutter = if (done) sin(wave * 2 * PI.toFloat()) * 3.dp.toPx() else 0f
                val f = Path().apply { moveTo(sx, sy - 24.dp.toPx()); quadraticTo(sx + 9.dp.toPx(), sy - 22.dp.toPx() + flutter, sx + 18.dp.toPx(), sy - 19.dp.toPx() + flutter); lineTo(sx, sy - 14.dp.toPx()); close() }
                drawPath(f, Color(0xFFFF7A59))
            }
            // Profilbild klettert auf der linken Flanke mit
            if (box.width > 0) {
                val w = box.width.toFloat(); val h = box.height.toFloat(); val top = with(dens) { 26.dp.toPx() }
                val level = h - grow.value * 0.92f * (h - top)
                var px = pts[si].first * w; var py = h - pts[si].second * (h - top)
                for (i in 1..si) {
                    val (x0, y0) = pts[i - 1]; val (x1, y1) = pts[i]
                    val Y0 = h - y0 * (h - top); val Y1 = h - y1 * (h - top)
                    if (level <= Y0 && level >= Y1 || level >= Y0 && level <= Y1) {
                        val t = if (Y1 == Y0) 0f else (level - Y0) / (Y1 - Y0)
                        px = (x0 + (x1 - x0) * t) * w; py = level; break
                    }
                    if (i == 1 && level > Y0) { px = x0 * w; py = Y0; break }
                }
                val a = with(dens) { 30.dp.toPx() }
                Box(Modifier.offset(x = with(dens) { (px - a / 2).toDp() }, y = with(dens) { (py - a - 2).toDp() })) { Avatar(store, 30.dp) }
            }
        }
        if (done) Text("Gipfel erreicht! 🎉", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F766E), modifier = Modifier.padding(top = 6.dp))
    }
}

/** Kleiner Berg für die Wochenübersicht. */
@Composable
fun MiniMountain(day: LocalDate, frac: Float, future: Boolean, modifier: Modifier = Modifier) {
    val (pts, _) = remember(day) { ridge(day) }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val m = mountainPath(pts, w, h, 2f)
        drawPath(m, Color(0xFFE3E7E5))
        if (!future) {
            val level = h - frac.coerceIn(0f, 1f) * 0.92f * (h - 2f)
            clipPath(m) { drawRect(if (frac >= 1f) Color(0xFF0F766E) else Color(0xFF2DD4BF), Offset(0f, level), Size(w, h - level)) }
        }
    }
}
