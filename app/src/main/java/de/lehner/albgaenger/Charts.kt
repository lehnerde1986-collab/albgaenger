package de.lehner.albgaenger

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Eine Linie im Diagramm. x läuft von 0 bis 1. primary = Hauptlinie mit Farbverlauf und Fläche. */
class ChartLine(val pts: List<Pair<Float, Double>>, val color: Color = Blue, val primary: Boolean = true, val fmt: (Double) -> String = { "%.0f".format(it) })

val ChartStart = Color(0xFF00A396)
val ChartEnd = Color(0xFF8E44FF)
private val Halo = Color(0xFFEEF2F4)

/** Weiche Linie durch die Punkte (Catmull-Rom). */
fun smoothPath(p: List<Offset>): Path = Path().apply {
    if (p.isEmpty()) return@apply
    moveTo(p[0].x, p[0].y)
    for (i in 1 until p.size) {
        val p0 = p[maxOf(i - 2, 0)]; val p1 = p[i - 1]; val p2 = p[i]; val p3 = p[minOf(i + 1, p.size - 1)]
        cubicTo(p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f, p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f, p2.x, p2.y)
    }
}

/** Text mit hellem Rand (gut lesbar auf Linien und Flächen). */
fun DrawScope.haloText(text: String, x: Float, y: Float, sizeDp: Float, color: Color, bold: Boolean = true, align: android.graphics.Paint.Align = android.graphics.Paint.Align.CENTER) {
    drawIntoCanvas { c ->
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizeDp * density; textAlign = align
            typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
        }
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 5f * density; p.strokeJoin = android.graphics.Paint.Join.ROUND; p.color = Halo.toArgb()
        c.nativeCanvas.drawText(text, x, y, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = color.toArgb()
        c.nativeCanvas.drawText(text, x, y, p)
    }
}

/**
 * Das einheitliche Diagramm der App: weiche Kurve, Farbverlauf Petrol → Lila mit Fläche darunter,
 * gelber Punkt am Ende mit dem aktuellen Wert. Antippen/Wischen: Punkt springt an die Stelle, Wert und Datum stehen frei daneben.
 */
@Composable
fun SmoothChart(
    lines: List<ChartLine>,
    xLabel: (Float) -> String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    height: Dp = 150.dp,
    lo: Double? = null, hi: Double? = null,
    invert: Boolean = false,
    endLabel: Boolean = true,
    animKey: Any = Unit,
    background: (DrawScope.(y: (Double) -> Float, x: (Float) -> Float) -> Unit)? = null,
) {
    val all = lines.flatMap { it.pts }
    if (all.size < 2) return
    val grow = remember(animKey) { Animatable(0f) }
    LaunchedEffect(animKey) { grow.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) }
    var touchX by remember { mutableStateOf<Float?>(null) }
    var release by remember { mutableIntStateOf(0) }
    LaunchedEffect(release) { if (release > 0) { delay(2000); touchX = null } }
    val minV = lo ?: all.minOf { it.second }; val maxV = hi ?: all.maxOf { it.second }
    val span = (maxV - minV).takeIf { it > 0 } ?: 1.0
    val pad = if (lo == null && hi == null) span * 0.12 else 0.0
    Canvas(
        modifier.height(height)
            .pointerInput(lines) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touchX = (down.position.x / size.width).coerceIn(0f, 1f)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        touchX = (c.position.x / size.width).coerceIn(0f, 1f)
                    }
                    release++
                }
            },
    ) {
        val top = 30.dp.toPx(); val bottom = 30.dp.toPx()   // Platz für Werte über/unter den Punkten
        val h = size.height - top - bottom
        fun y(v: Double): Float { val f = ((v - minV + pad) / (span + 2 * pad)).toFloat(); return top + if (invert) f * h else h - f * h }
        fun x(f: Float) = f * size.width
        // feine Hilfslinien
        for (k in 1..3) drawLine(Color(0xFFDDE5E8), Offset(0f, top + h * k / 4), Offset(size.width, top + h * k / 4), 1.dp.toPx())
        background?.invoke(this, ::y, ::x)
        clipRect(right = size.width * grow.value) {
            // Nebenlinien zuerst, Hauptlinie oben drauf
            lines.sortedBy { it.primary }.forEach { l ->
                if (l.pts.size < 2) return@forEach
                val pts = l.pts.map { Offset(x(it.first), y(it.second)) }
                val path = smoothPath(pts)
                if (l.primary) {
                    val area = Path().apply { addPath(path); lineTo(pts.last().x, top + h); lineTo(pts.first().x, top + h); close() }
                    drawPath(area, Brush.verticalGradient(listOf(ChartStart.copy(alpha = 0.36f), ChartEnd.copy(alpha = 0.10f), ChartEnd.copy(alpha = 0f)), startY = top, endY = top + h))
                    drawPath(path, Brush.horizontalGradient(listOf(ChartStart, ChartEnd)), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else drawPath(path, l.color, style = Stroke(2.5f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        val main = lines.firstOrNull { it.primary } ?: lines.first()
        fun dot(o: Offset) {
            drawCircle(Neon.copy(alpha = 0.35f), 11.dp.toPx(), o)
            drawCircle(Ink, 7.dp.toPx(), o); drawCircle(Neon, 4.8f.dp.toPx(), o)
        }
        val tx = touchX
        if (tx != null) {
            val i = main.pts.indices.minBy { abs(main.pts[it].first - tx) }
            val (fx, v) = main.pts[i]
            val o = Offset(x(fx), y(v))
            // Nebenlinien: Wert am eigenen Punkt, über dem Punkt
            lines.filter { it !== main && it.pts.isNotEmpty() }.forEach { l ->
                val j = l.pts.indices.minBy { abs(l.pts[it].first - fx) }
                val so = Offset(x(l.pts[j].first), y(l.pts[j].second))
                drawCircle(Color.White, 5.dp.toPx(), so); drawCircle(l.color, 5.dp.toPx(), so, style = Stroke(2.5f.dp.toPx()))
                haloText(l.fmt(l.pts[j].second), (so.x + 10.dp.toPx()).coerceAtMost(size.width - 24.dp.toPx()), so.y - 8.dp.toPx(), 14f, l.color, align = android.graphics.Paint.Align.LEFT)
            }
            dot(o)
            val cx = o.x.coerceIn(30.dp.toPx(), size.width - 30.dp.toPx())
            val below = o.y + 30.dp.toPx() < size.height
            val vy = if (below) o.y + 28.dp.toPx() else o.y - 22.dp.toPx()
            haloText(main.fmt(v), cx, vy, 18f, ChartStart)
            haloText(xLabel(fx), cx, vy + (if (below) 14 else -20).dp.toPx(), 11f, Muted, bold = false)
        } else if (endLabel && grow.value > 0.98f && main.pts.isNotEmpty()) {
            val (fx, v) = main.pts.last()
            val o = Offset(x(fx), y(v))
            dot(o)
            haloText(main.fmt(v), (o.x - 6.dp.toPx()).coerceAtLeast(24.dp.toPx()), o.y - 16.dp.toPx(), 16f, ChartEnd, align = android.graphics.Paint.Align.RIGHT)
        }
    }
}


/**
 * Der Knopf der App: Pille im Farbverlauf Petrol → Lila → Neon, darin eine helle Pille mit dunkler Schrift (gut lesbar).
 */
@Composable
fun GlowButton(text: String, modifier: Modifier = Modifier.fillMaxWidth(), height: Dp = 54.dp, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        modifier.height(height)
            .androidx_shadow()
            .then(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp)))
            .background(Brush.horizontalGradient(listOf(ChartStart, ChartEnd, Neon)))
            .clickable(onClick = onClick)
            .padding(5.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp)).background(Color.White.copy(alpha = 0.92f))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            androidx.compose.material3.Text(text, color = Ink, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                fontSize = androidx.compose.ui.unit.TextUnit(16f, androidx.compose.ui.unit.TextUnitType.Sp), maxLines = 1)
        }
    }
}

private fun Modifier.androidx_shadow() = this.shadow(10.dp, androidx.compose.foundation.shape.RoundedCornerShape(999.dp), spotColor = ChartEnd, ambientColor = ChartStart)
