package de.lehner.albgaenger

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** Etwas, das gefeiert werden soll: ein neues Abzeichen oder ein neuer Stempel. */
data class Win(val stamp: Boolean, val name: String, val sub: String, val color: Long, val icon: String)

object Celebrate {
    val TRAINING_BADGES = setOf("Erstes Training", "Echter Liegestütz", "1 Minute Plank", "10 Trainings")

    /** Neue Abzeichen und Stempel seit dem letzten Blick. Beim allerersten Mal wird nur gemerkt, nicht gefeiert. */
    fun check(store: Store, progress: Progress): List<Win> {
        val prefs = store.context.getSharedPreferences("celebrate", 0)
        val badges = progress.allBadges().filter { it.earned }
        val stamps = progress.stamps.keys.map { "${progress.round}:$it" }.toSet()
        val seenB = prefs.getStringSet("badges", null)
        val seenS = prefs.getStringSet("stamps", null)
        prefs.edit().putStringSet("badges", badges.map { it.name }.toSet() + (seenB ?: emptySet()))
            .putStringSet("stamps", stamps + (seenS ?: emptySet())).apply()
        // Beim ersten Start nach dem Update einmal zum Ansehen: neuester Stempel und ein Abzeichen
        val first = seenB == null || seenS == null
        val out = mutableListOf<Win>()
        val newStamps = if (first) listOfNotNull(progress.stamps.maxByOrNull { it.value }?.key) else progress.stamps.keys.filter { "${progress.round}:$it" !in seenS!! }
        val newBadges = if (first) badges.takeLast(1) else badges.filter { it.name !in seenB!! }
        newStamps.forEach { n ->
            val p = Places.pois.first { it.name == n }
            out += Win(true, n, "${progress.stamps.size} von ${Places.pois.size} Ausflugszielen · +${Places.STAMP_POINTS} Punkte", colorLong(poiColor(p.kind)), p.kind)
        }
        newBadges.forEach { b -> out += Win(false, b.name, b.hint, b.color, b.icon) }
        return out
    }

    private fun colorLong(c: Color): Long {
        val a = (c.alpha * 255).toInt(); val r = (c.red * 255).toInt(); val g = (c.green * 255).toInt(); val b = (c.blue * 255).toInt()
        return (a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    /** Zu jedem Abzeichen der Spaziergang, mit dem es geschafft wurde (Name -> Walk-ID). */
    suspend fun badgeWalks(store: Store, walks: List<Walk>): Map<String, String> = withContext(Dispatchers.Default) {
        val zone = ZoneId.systemDefault()
        fun day(w: Walk) = Instant.ofEpochMilli(w.start).atZone(zone).toLocalDate()
        fun earned(list: List<Walk>) = Progress(store, list, from = 0L, withPoints = false).badges().filter { it.earned }.map { it.name }.toSet() - TRAINING_BADGES
        val counted = walks.filter { store.counts(it) }.sortedBy { it.start }
        val out = HashMap<String, String>()
        var before = emptySet<String>()
        counted.map { day(it) }.toSortedSet().forEach { d ->
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val now = earned(walks.filter { it.start < end })
            val fresh = now - before
            if (fresh.isNotEmpty()) {
                val dayWalks = counted.filter { day(it) == d }
                if (dayWalks.size == 1) fresh.forEach { out[it] = dayWalks[0].id }
                else {
                    var prev = before
                    dayWalks.forEach { w ->
                        val nowW = earned(walks.filter { it.start <= w.start })
                        (nowW - prev).filter { it in fresh }.forEach { out[it] = w.id }
                        prev = nowW
                    }
                    fresh.filter { it !in out }.forEach { out[it] = dayWalks.last().id }
                }
            }
            before = now
        }
        out
    }
}

// ---------------------------------------------------------------- Animation

private val GC = listOf(Color(0xFF4285F4), Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853))
private fun rnd(i: Int): Float { val x = sin(i * 127.1 + 11.7) * 43758.5453; return (x - floor(x)).toFloat() }
private fun cl(t: Float) = t.coerceIn(0f, 1f)
private fun ease(t: Float) = 1f - (1f - cl(t)).pow(3)
private fun back(t: Float): Float {
    if (t <= 0f) return 0f; if (t >= 1f) return 1f
    val c = 1.9f; val u = t - 1f
    return 1f + (c + 1f) * u * u * u + c * u * u
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.confetti(t: Float, o: Offset, n: Int, seed: Int) {
    if (t < 0f) return
    val s = density
    for (i in 0 until n) {
        val a = rnd(i + seed) * 2 * PI.toFloat()
        val v = (150f + rnd(i + seed + 50) * 300f) * s
        val d = 60f * s + v * t * 0.9f
        val x = o.x + cos(a) * d
        val y = o.y + sin(a) * d - 110f * s * t + 300f * s * t * t
        val w = (5f + rnd(i + seed + 3) * 5f) * s
        val alpha = cl(1.8f - t * 0.6f)
        if (alpha <= 0f) continue
        withTransform({ rotate(rnd(i + seed + 9) * 720f * t, Offset(x, y)) }) {
            drawRect(GC[i % 4].copy(alpha = alpha), Offset(x - w / 2, y - w * 0.22f), Size(w, w * 0.45f))
        }
    }
}

/** Großes Feier-Fenster: „Achtung, neue Auszeichnung“ bzw. „Achtung, neuer Stempel“. */
@Composable
fun CelebrationOverlay(win: Win, progress: Progress, onDone: () -> Unit) {
    androidx.activity.compose.BackHandler { onDone() }
    val anim = remember(win) { Animatable(0f) }
    val view = LocalView.current
    LaunchedEffect(win) {
        anim.snapTo(0f)
        anim.animateTo(30f, tween(30000, easing = LinearEasing))
    }
    val t = anim.value
    val hitAt = if (win.stamp) 1.35f else 0.95f
    var buzzed by remember(win) { mutableStateOf(false) }
    if (!buzzed && t >= hitAt) { buzzed = true; view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
    val col = Color(win.color)

    Box(
        Modifier.fillMaxSize().background(Color(0xFF0B1A33).copy(alpha = 0.86f * ease(t * 3)))
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            val h = maxHeight
            val centerY = if (win.stamp) h * 0.40f else h * 0.36f
            // Lichtstrahlen (nur bei Abzeichen)
            if (!win.stamp) Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, centerY.toPx())
                val ro = ease((t - 0.5f) * 2f) * 0.9f
                val r = size.maxDimension * (0.35f + 0.25f * ease((t - 0.5f) * 2f))
                rotate(t * 18f, c) {
                    for (i in 0 until 18) {
                        val a0 = (i * 20f) * PI.toFloat() / 180f; val a1 = a0 + 8f * PI.toFloat() / 180f
                        val p = androidx.compose.ui.graphics.Path().apply {
                            moveTo(c.x, c.y); lineTo(c.x + cos(a0) * r, c.y + sin(a0) * r); lineTo(c.x + cos(a1) * r, c.y + sin(a1) * r); close()
                        }
                        drawPath(p, Brush.radialGradient(listOf(Color(0xFFFBBC05).copy(alpha = 0.35f * ro), Color.Transparent), c, r))
                    }
                }
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFBBC05).copy(alpha = 0.55f * ro), Color.Transparent), c, 110.dp.toPx()), 110.dp.toPx(), c)
            }

            // Band oben
            val bt = back((t - 0.15f) * 2.2f)
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = 28.dp, start = 20.dp, end = 20.dp).fillMaxWidth()
                    .graphicsLayer { translationY = (1f - bt) * -400f }
                    .shadow(12.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp))
                    .background(Brush.horizontalGradient(if (win.stamp) listOf(Color(0xFF4285F4), Color(0xFF34A853)) else listOf(Color(0xFFEA4335), Color(0xFFFBBC05))))
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (win.stamp) "ACHTUNG · NEUER STEMPEL" else "ACHTUNG · NEUE AUSZEICHNUNG",
                    color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, letterSpacing = 1.5.sp, maxLines = 1)
            }

            if (win.stamp) StampPass(win, progress, t, Modifier.align(Alignment.TopCenter).padding(top = 96.dp))
            else {
                // Medaille
                val ms = back((t - 0.55f) * 1.8f)
                val spin = (1f - ease((t - 0.55f) * 1.4f)) * 540f
                Box(
                    Modifier.align(Alignment.TopCenter).offset(y = centerY - 100.dp).size(200.dp)
                        .graphicsLayer { scaleX = ms; scaleY = ms; rotationY = spin; cameraDistance = 30f * density },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2
                        drawCircle(col, r)
                        drawCircle(Color.White, r - 7.dp.toPx())
                        drawCircle(Brush.radialGradient(listOf(lerpC(col, Color.White, 0.45f), col, lerpC(col, Color.Black, 0.25f)), Offset(r * 0.7f, r * 0.6f), r * 1.2f), r - 13.dp.toPx())
                        // Glanzstreifen
                        val sh = ((t - 1.4f) * 1.2f).mod(2.4f)
                        if (t > 1.4f) {
                            val x = -r + sh * r * 1.6f
                            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent), x, x + 50.dp.toPx()),
                                Offset(x, 0f), Size(50.dp.toPx(), size.height), alpha = cl((r * 2 - 13.dp.toPx() - kotlin.math.abs(x + 25.dp.toPx() - r)) / r))
                        }
                    }
                    Canvas(Modifier.size(110.dp)) { drawBadgeIcon(win.icon, Color.White) }
                }
            }

            // Konfetti und Funken
            Canvas(Modifier.fillMaxSize()) {
                val idx = Places.pois.indexOfFirst { it.name == win.name }.coerceAtLeast(0)
                val c = if (win.stamp) Offset(20.dp.toPx() + (size.width - 40.dp.toPx()) * (if (idx % 2 == 0) 0.25f else 0.75f),
                    (96 + 16 + 30 + (idx / 2) * 112 + 48).dp.toPx()) else Offset(size.width / 2, centerY.toPx())
                val st = t - hitAt
                if (!win.stamp && st > 0f) for (i in 0 until 14) {
                    val a = i / 14f * 2 * PI.toFloat(); val d = (120f + ease(st * 2f) * 70f) * density
                    drawCircle(Color.White.copy(alpha = cl(1f - st * 1.6f)), 4f * density, Offset(c.x + cos(a) * d, c.y + sin(a) * d))
                }
                confetti(st, c, 90, 0)
                if (!win.stamp) {
                    confetti(st - 0.2f, Offset(30f * density, c.y - 120f * density), 30, 200)
                    confetti(st - 0.2f, Offset(size.width - 30f * density, c.y - 120f * density), 30, 400)
                }
            }

            // Texte
            Column(
                Modifier.align(Alignment.TopCenter).offset(y = if (win.stamp) 505.dp else centerY + 125.dp).fillMaxWidth().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val base = if (win.stamp) 1.7f else 1.25f
                if (!win.stamp) {
                    val a = ease((t - base) * 2.5f)
                    Text("ERFOLG FREIGESCHALTET", color = Color(0xFFFBBC05), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp,
                        modifier = Modifier.graphicsLayer { alpha = a; translationY = (1 - a) * 60f })
                }
                val a2 = ease((t - base - 0.15f) * 2.5f)
                Text(if (win.stamp) "${win.name} gestempelt!" else win.name, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, lineHeight = 36.sp, modifier = Modifier.graphicsLayer { alpha = a2; translationY = (1 - a2) * 60f })
                val a3 = ease((t - base - 0.35f) * 2.5f)
                Spacer(Modifier.height(6.dp))
                Text(win.sub, color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.graphicsLayer { alpha = a3 })
                if (win.stamp) {
                    val pb = ease((t - base - 0.5f) * 1.5f)
                    val n = progress.stamps.size; val all = Places.pois.size
                    val f = ((n - 1) + pb) / all
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth(0.8f).height(12.dp).graphicsLayer { alpha = a3 }.clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth(f.coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF4285F4), Color(0xFF34A853)))))
                    }
                }
            }

            // Weiter
            val bb = ease((t - (if (win.stamp) 2.5f else 2.2f)) * 2.5f)
            Box(
                Modifier.align(Alignment.BottomCenter).padding(start = 40.dp, end = 40.dp, bottom = 34.dp).fillMaxWidth()
                    .graphicsLayer { alpha = bb; translationY = (1 - bb) * 80f }
                    .shadow(12.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp)).background(Color.White)
                    .clickable(enabled = bb > 0.3f) { onDone() }.padding(vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Weiter", color = Color(0xFF0B1A33), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp) }
        }
    }
}

private fun lerpC(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f)

@Composable
private fun StampPass(win: Win, progress: Progress, t: Float, modifier: Modifier) {
    val pz = ease((t - 0.25f) * 2.5f)
    val imp = t - 1.35f
    Column(
        modifier.padding(horizontal = 20.dp).fillMaxWidth().graphicsLayer { translationY = (1 - pz) * 2000f }
            .shadow(18.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)).background(Color(0xFFFBF7EE)).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("STEMPELPASS SONNENBÜHL", color = Color(0xFF5B4A2E), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(6.dp))
        Places.pois.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { p ->
                    val isNew = p.name == win.name
                    val got = p.name in progress.stamps
                    val hidden = p.kind == "secret" && !progress.secretRevealed
                    Column(Modifier.weight(1f).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawCircle(Color(0xFFD9CFBD), size.minDimension / 2 - 3.dp.toPx(), style = Stroke(2.dp.toPx(),
                                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))))
                            }
                            if (got && !isNew) StampDisc(p.name, p.kind, poiColor(p.kind), 1f, -10f + p.name.length * 3f, 0.85f, 0f, 0f, progress.stamps[p.name] ?: 0L)
                            if (isNew && t > 0.95f) {
                                val s = if (imp < 0) 3.2f - 2.2f * ease((t - 0.95f) / 0.4f) else 1f
                                var sx = 0f; var sy = 0f
                                if (imp in 0f..0.4f) { sx = sin(imp * 90f) * 8f * (1 - imp / 0.4f); sy = cos(imp * 70f) * 6f * (1 - imp / 0.4f) }
                                if (imp > 0f) Canvas(Modifier.size(84.dp)) {
                                    val e = ease(imp * 3f)
                                    drawCircle(poiColor(p.kind).copy(alpha = cl(0.8f - imp * 1.5f)), size.minDimension / 2 * (1f + e * 0.6f), style = Stroke(3.dp.toPx()))
                                }
                                StampDisc(p.name, p.kind, poiColor(p.kind), s, 8f, cl((t - 0.95f) * 4f) * 0.9f, sx, sy, progress.stamps[p.name] ?: System.currentTimeMillis())
                            }
                            if (hidden) Text("?", fontSize = 30.sp, color = Color(0xFFD9CFBD), fontWeight = FontWeight.ExtraBold)
                        }
                        Text(if (hidden) "Geheimtipp" else p.name, fontSize = 12.sp, color = Color(0xFF8A7F6C), fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun StampDisc(name: String, kind: String, col: Color, s: Float, rot: Float, alpha: Float, dx: Float, dy: Float, at: Long) {
    val day = remember(at) { Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)) }
    Box(Modifier.size(84.dp).graphicsLayer { scaleX = s; scaleY = s; rotationZ = rot; this.alpha = alpha; translationX = dx * density; translationY = dy * density }, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2
        drawCircle(col, r - 3.dp.toPx(), style = Stroke(3.5f.dp.toPx()))
        drawCircle(col, r * 0.55f, style = Stroke(1.5f.dp.toPx()))
        drawIntoCanvas { c ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(255, (col.red * 255).toInt(), (col.green * 255).toInt(), (col.blue * 255).toInt())
                textSize = 7.5f.dp.toPx(); typeface = android.graphics.Typeface.DEFAULT_BOLD; letterSpacing = 0.12f
            }
            val path = android.graphics.Path().apply { addCircle(r, r, r * 0.74f, android.graphics.Path.Direction.CW) }
            c.nativeCanvas.drawTextOnPath("${name.uppercase(Locale.GERMANY)} · $day ·", path, 0f, p.textSize * 0.35f, p)
        }
    }
        Canvas(Modifier.size(40.dp)) { drawBadgeIcon(kind, col) }
    }
}
