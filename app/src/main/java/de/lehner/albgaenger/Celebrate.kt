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
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
data class Win(val stamp: Boolean, val name: String, val sub: String, val color: Long, val icon: String, val stars: Int = 0, val repeat: Boolean = false, val level: Int = 0, val tier: Int = -1)

object Celebrate {
    val TRAINING_BADGES = setOf("Erstes Training", "Echter Liegestütz", "1 Minute Plank", "10 Trainings") + Sleep.BADGES

    /** Neue Abzeichen, Stempel und Wiederbesuche seit dem letzten Blick. */
    fun check(store: Store, progress: Progress): List<Win> {
        val prefs = store.context.getSharedPreferences("celebrate", 0)
        val badges = progress.allBadges().filter { it.earned }
        val stamps = progress.stamps.keys.map { "${progress.round}:$it" }.toSet()
        val visits = progress.visits
        val seenB = prefs.getStringSet("badges", null)
        val seenS = prefs.getStringSet("stamps", null)
        val seenV = prefs.getString("visits", null)?.split(";")?.filter { "=" in it }
            ?.associate { it.substringBefore("=") to (it.substringAfter("=").toIntOrNull() ?: 0) }
        prefs.edit().putStringSet("badges", badges.map { it.name }.toSet() + (seenB ?: emptySet()))
            .putStringSet("stamps", stamps + (seenS ?: emptySet()))
            .putString("visits", visits.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
        val out = mutableListOf<Win>()
        // Gestufte Abzeichen (Strecken, Wetter, Orte): neue Stufe oder neuer Stern
        val tierNow = Collection.entries(store, progress.walks).filter { it.state.earned }
        val seenT = prefs.getString("tiers", "")!!.split(";").filter { "=" in it }.associate { it.substringBefore("=") to (it.substringAfter("=").toIntOrNull() ?: 0) }
        val baseD = prefs.getBoolean("base2", false)
        val baseW = prefs.getBoolean("baseW", false); val baseO = prefs.getBoolean("baseO", false); val baseK = prefs.getBoolean("baseK", false)
        val hasW = progress.walks.any { Weather.get(store.context, it.id) != null }
        val hasO = Orte.result.isNotEmpty()
        prefs.edit().putString("tiers", (seenT + tierNow.associate { it.key to maxOf(it.state.key, seenT[it.key] ?: -1) }).entries.joinToString(";") { "${it.key}=${it.value}" })
            .putBoolean("baseW", baseW || hasW).putBoolean("baseO", baseO || hasO).putBoolean("baseK", true).apply()
        if (!baseD) {
            // Großer Import der alten Touren: alles still übernehmen, keine Feier-Flut
            prefs.edit().putInt("level", maxOf(Points.level(progress.points), prefs.getInt("level", -1))).putBoolean("base2", store.importDone).apply()
            return out
        }
        tierNow.forEach { e ->
            val cat = e.key.first()
            if ((cat == 'W' && !baseW) || ((cat == 'O' || cat == 'G') && !baseO) || ((cat == 'K' || cat == 'E') && !baseK)) return@forEach
            val old = seenT[e.key] ?: -1
            if (e.state.key > old) {
                val col = BadgeTier.argb(BadgeTier.neon[e.state.tier.coerceIn(0, 4)][0])
                val fixedK = cat == 'E' || (cat == 'K' && e.key in setOf("Km5", "Km10", "Km20", "Km30", "K100", "Kziel"))
                val name = if (cat == 'G') "${e.name} komplett!" else if (fixedK) "${e.name} geschafft!" else "${e.name} · ${e.state.tierName}"
                val sub = when {
                    cat == 'G' -> "Großer Gemeinde-Stempel: alle Ortsteile durchquert"
                    fixedK -> e.sub
                    old >= 0 && e.state.stars > old % 1000 && e.state.tier == old / 1000 -> "Neuer Stern! ${e.sub} · ${e.state.count}×"
                    cat == 'O' -> "${e.sub} · ${e.state.count} % der Straßen"
                    else -> "${e.sub} · ${e.state.count}× geschafft"
                }
                out += Win(false, name, sub, col, e.icon, stars = e.state.stars, tier = e.state.tier.coerceIn(0, 4))
            }
        }
        // Neues Level (beim ersten Mal nach dem Update das aktuelle Level einmal nachträglich zeigen)
        val level = Points.level(progress.points)
        val seenLevel = prefs.getInt("level", -1)
        prefs.edit().putInt("level", maxOf(level, seenLevel)).apply()
        if ((seenLevel == -1 && level >= 2) || (seenLevel in 1 until level)) out += Win(false, "Level $level", Points.levelName(level), 0xFF00A396, "", level = level)
        fun stampWin(n: String, repeat: Boolean): Win {
            val p = Places.pois.first { it.name == n }
            val v = visits[n] ?: 1
            val sub = if (repeat) "Zum ${v}. Mal hier · ein Stern mehr für deinen Stempel"
                else "${progress.stamps.size} von ${Places.pois.size} Ausflugszielen · +${Places.STAMP_POINTS} Punkte"
            return Win(true, n, sub, colorLong(poiColor(p.kind)), p.kind, stars = (v - 1).coerceAtLeast(0), repeat = repeat)
        }
        if (seenB == null || seenS == null) {
            // Beim ersten Start nach dem Update einmal zum Ansehen: neuester Stempel und ein Abzeichen
            progress.stamps.maxByOrNull { it.value }?.key?.let { out += stampWin(it, false) }
            badges.takeLast(1).forEach { b -> out += Win(false, b.name, b.hint, b.color, b.icon, tier = Badge3D.tierOf(b.color)) }
            return out
        }
        Places.pois.forEach { p ->
            val newStamp = p.name in progress.stamps && "${progress.round}:${p.name}" !in seenS
            val more = seenV != null && (visits[p.name] ?: 0) > (seenV[p.name] ?: 0)
            if (newStamp) out += stampWin(p.name, false)
            else if (more && p.name in progress.stamps) out += stampWin(p.name, true)
        }
        badges.filter { it.name !in seenB }.forEach { b -> out += Win(false, b.name, b.hint, b.color, b.icon, tier = Badge3D.tierOf(b.color)) }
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

private val GC = listOf(Color(0xFF00A396), Color(0xFFE8336A), Color(0xFFD4EC00), Color(0xFF00C2A8))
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

/** Großes Feier-Fenster: „Achtung, neue Auszeichnung“, „neuer Stempel“ oder „neuer Stern“. */
@Composable
fun CelebrationOverlay(win: Win, progress: Progress, walks: List<Walk> = emptyList(), onDone: () -> Unit) {
    if (win.level > 0) { LevelUpOverlay(win.level, progress, walks, onDone); return }
    androidx.activity.compose.BackHandler { onDone() }
    val anim = remember(win) { Animatable(0f) }
    val view = LocalView.current
    LaunchedEffect(win) { anim.snapTo(0f); anim.animateTo(30f, tween(30000, easing = LinearEasing)) }
    val t = anim.value
    val hitAt = when { win.repeat -> 1.2f; win.stamp -> 1.35f; else -> 0.95f }
    var buzzed by remember(win) { mutableStateOf(false) }
    if (!buzzed && t >= hitAt) { buzzed = true; view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
    val col = Color(win.color)
    // Wo genau auf dem Bildschirm das Konfetti herkommt (Medaille, Stempel oder neuer Stern)
    var origin by remember(win) { mutableStateOf(Offset.Unspecified) }
    var rootPos by remember { mutableStateOf(Offset.Zero) }

    Box(
        Modifier.fillMaxSize().onGloballyPositioned { rootPos = it.positionInWindow() }
            .background(Color(0xFF0B1A33).copy(alpha = 0.86f * ease(t * 3)))
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        // Lichtstrahlen hinter der Medaille
        if (!win.stamp && origin.isSpecified) Canvas(Modifier.fillMaxSize()) {
            val c = origin - rootPos
            val ro = ease((t - 0.5f) * 2f) * 0.9f
            val r = size.maxDimension * (0.35f + 0.25f * ease((t - 0.5f) * 2f))
            rotate(t * 18f, c) {
                for (i in 0 until 18) {
                    val a0 = (i * 20f) * PI.toFloat() / 180f; val a1 = a0 + 8f * PI.toFloat() / 180f
                    val p = androidx.compose.ui.graphics.Path().apply {
                        moveTo(c.x, c.y); lineTo(c.x + cos(a0) * r, c.y + sin(a0) * r); lineTo(c.x + cos(a1) * r, c.y + sin(a1) * r); close()
                    }
                    drawPath(p, Brush.radialGradient(listOf(Color(0xFFD4EC00).copy(alpha = 0.35f * ro), Color.Transparent), c, r))
                }
            }
            drawCircle(Brush.radialGradient(listOf(Color(0xFFD4EC00).copy(alpha = 0.55f * ro), Color.Transparent), c, 110.dp.toPx()), 110.dp.toPx(), c)
        }

        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Band oben
                val bt = back((t - 0.15f) * 2.2f)
                Box(
                    Modifier.fillMaxWidth().graphicsLayer { translationY = (1f - bt) * -500f }
                        .shadow(12.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp))
                        .background(Brush.horizontalGradient(if (win.stamp) listOf(Color(0xFF00A396), Color(0xFF00C2A8)) else listOf(Color(0xFFE8336A), Color(0xFFD4EC00))))
                        .padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EText(when { win.repeat -> "ACHTUNG · NEUER STERN"; win.stamp -> "ACHTUNG · NEUER STEMPEL"; else -> "ACHTUNG · NEUE AUSZEICHNUNG" },
                        color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, letterSpacing = 1.5.sp, maxLines = 1)
                }
                Spacer(Modifier.height(18.dp))

                if (win.stamp) StampPass(win, progress, t) { origin = it }
                else {
                    Spacer(Modifier.height(30.dp))
                    val ms = back((t - 0.55f) * 1.8f)
                    val spin = (1f - ease((t - 0.55f) * 1.4f)) * 540f
                    if (win.tier >= 0) {
                        // Kristall in echtem 3D: fliegt ein, dreht sich zweimal, federt nach und schwebt dann sanft
                        val turns = ease((t - 0.5f) * 0.8f) * 2f + sin(t * 1.6f) * 0.03f
                        Box(Modifier.size(220.dp).onGloballyPositioned { c -> origin = c.positionInWindow() + Offset(c.size.width / 2f, c.size.height / 2f) }
                            .graphicsLayer { scaleX = ms; scaleY = ms; translationY = sin(t * 2f) * 6f }, contentAlignment = Alignment.Center) {
                            Badge3D.Draw(Badge3D.forName(win.name, win.icon, win.color).first, win.tier, 220.dp, turns)
                        }
                    } else Box(
                        Modifier.size(200.dp).onGloballyPositioned { c -> origin = c.positionInWindow() + Offset(c.size.width / 2f, c.size.height / 2f) }
                            .graphicsLayer { scaleX = ms; scaleY = ms; rotationY = spin; cameraDistance = 30f * density },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2
                            drawCircle(col, r)
                            drawCircle(Color.White, r - 7.dp.toPx())
                            drawCircle(Brush.radialGradient(listOf(lerpC(col, Color.White, 0.45f), col, lerpC(col, Color.Black, 0.25f)), Offset(r * 0.7f, r * 0.6f), r * 1.2f), r - 13.dp.toPx())
                        }
                        Canvas(Modifier.size(110.dp)) { drawBadgeIcon(win.icon, Color.White) }
                    }
                    Spacer(Modifier.height(30.dp))
                }

                // Texte
                val base = when { win.repeat -> 1.5f; win.stamp -> 1.7f; else -> 1.25f }
                if (!win.stamp) {
                    val a = ease((t - base) * 2.5f)
                    EText("ERFOLG FREIGESCHALTET", color = Color(0xFFD4EC00), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp,
                        modifier = Modifier.graphicsLayer { alpha = a; translationY = (1 - a) * 60f })
                }
                Spacer(Modifier.height(10.dp))
                val a2 = ease((t - base - 0.15f) * 2.5f)
                EText(when { win.repeat -> "${win.name} zum ${win.stars + 1}. Mal!"; win.stamp -> "${win.name} gestempelt!"; else -> win.name },
                    color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, lineHeight = 34.sp, modifier = Modifier.graphicsLayer { alpha = a2; translationY = (1 - a2) * 60f })
                val a3 = ease((t - base - 0.35f) * 2.5f)
                Spacer(Modifier.height(6.dp))
                EText(win.sub, color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.graphicsLayer { alpha = a3 })
                if (win.stamp && !win.repeat) {
                    val pb = ease((t - base - 0.5f) * 1.5f)
                    val f = ((progress.stamps.size - 1) + pb) / Places.pois.size
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth(0.8f).height(12.dp).graphicsLayer { alpha = a3 }.clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth(f.coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF00A396), Color(0xFF00C2A8)))))
                    }
                }
                Spacer(Modifier.height(26.dp))
                val bb = ease((t - (if (win.stamp) 2.5f else 2.2f)) * 2.5f)
                Box(
                    Modifier.padding(horizontal = 20.dp).fillMaxWidth()
                        .graphicsLayer { alpha = bb; translationY = (1 - bb) * 80f }
                        .shadow(12.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp)).background(Color.White)
                        .clickable(enabled = bb > 0.3f) { onDone() }.padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) { EText("Weiter", color = Color(0xFF0B1A33), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp) }
            }
        }

        // Konfetti und Funken
        if (origin.isSpecified) Canvas(Modifier.fillMaxSize()) {
            val c = origin - rootPos
            val st = t - hitAt
            if (!win.stamp && st > 0f) for (i in 0 until 14) {
                val a = i / 14f * 2 * PI.toFloat(); val d = (120f + ease(st * 2f) * 70f) * density
                drawCircle(Color.White.copy(alpha = cl(1f - st * 1.6f)), 4f * density, Offset(c.x + cos(a) * d, c.y + sin(a) * d))
            }
            confetti(st, c, if (win.repeat) 50 else 90, 0)
            if (!win.stamp) {
                confetti(st - 0.2f, Offset(30f * density, c.y - 120f * density), 30, 200)
                confetti(st - 0.2f, Offset(size.width - 30f * density, c.y - 120f * density), 30, 400)
            }
        }
    }
}

private fun lerpC(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f)

/** Sterne über dem Stempel – wie über dem Wappen auf dem Trikot. Der neueste fährt von der Seite herein. */
@Composable
fun StampStars(n: Int, size: Dp = 13.dp, slide: Float = 1f, newest: Boolean = false, onNew: ((Offset) -> Unit)? = null) {
    val shown = n.coerceAtMost(5)
    Row(Modifier.height(size + 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        for (i in 0 until shown) {
            val isNew = newest && i == shown - 1
            Canvas(
                Modifier.padding(horizontal = 1.dp).size(size)
                    .then(if (isNew && onNew != null) Modifier.onGloballyPositioned { c -> onNew(c.positionInWindow() + Offset(c.size.width / 2f, c.size.height / 2f)) } else Modifier)
                    .graphicsLayer {
                        if (isNew) {
                            translationX = (1f - slide) * 600f
                            rotationZ = (1f - slide) * 360f
                            alpha = if (slide <= 0f) 0f else 1f
                            val pop = if (slide >= 1f) 1f else 1f + 0.6f * sin(slide * PI.toFloat())
                            scaleX = pop; scaleY = pop
                        }
                    },
            ) { drawStar(Color(0xFFD4EC00), Color(0xFFB87400)) }
        }
        if (n > 5) EText("+${n - 5}", fontSize = (size.value * 0.9f).sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFB87400), modifier = Modifier.padding(start = 2.dp))
    }
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStar(fill: Color, edge: Color) {
    val c = center; val R = size.minDimension / 2; val r = R * 0.45f
    val p = androidx.compose.ui.graphics.Path()
    for (i in 0 until 10) {
        val a = -PI.toFloat() / 2 + i * PI.toFloat() / 5
        val rr = if (i % 2 == 0) R else r
        val x = c.x + cos(a) * rr; val y = c.y + sin(a) * rr
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawPath(p, fill)
    drawPath(p, edge, style = Stroke(size.minDimension * 0.06f))
}

@Composable
private fun StampPass(win: Win, progress: Progress, t: Float, onOrigin: (Offset) -> Unit) {
    val pz = ease((t - 0.25f) * 2.5f)
    val imp = t - 1.35f
    val visits = progress.visits
    Column(
        Modifier.fillMaxWidth().graphicsLayer { translationY = (1 - pz) * 2500f }
            .shadow(18.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)).background(Color(0xFFFBF7EE)).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EText("STEMPELPASS SONNENBÜHL", color = Color(0xFF5B4A2E), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(4.dp))
        Places.pois.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { p ->
                    val isNew = p.name == win.name
                    val got = p.name in progress.stamps
                    val hidden = p.kind == "secret" && !progress.secretRevealed
                    val stars = if (isNew) win.stars else ((visits[p.name] ?: 1) - 1).coerceAtLeast(0)
                    Column(Modifier.weight(1f).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        // Sterne oben drüber
                        if (got) {
                            if (isNew && win.repeat) StampStars(stars, 15.dp, slide = ease((t - 0.9f) / 0.35f), newest = true, onNew = onOrigin)
                            else StampStars(stars, 15.dp)
                        } else Spacer(Modifier.height(17.dp))
                        Box(
                            Modifier.size(92.dp).then(if (isNew && !win.repeat) Modifier.onGloballyPositioned { c -> onOrigin(c.positionInWindow() + Offset(c.size.width / 2f, c.size.height / 2f)) } else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawCircle(Color(0xFFD9CFBD), size.minDimension / 2 - 3.dp.toPx(), style = Stroke(2.dp.toPx(),
                                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))))
                            }
                            val at = progress.stamps[p.name] ?: System.currentTimeMillis()
                            if (got && (!isNew || win.repeat)) StampDisc(p.name, p.kind, poiColor(p.kind), 1f, if (isNew) 6f else -10f + p.name.length * 3f, if (isNew) 0.95f else 0.85f, 0f, 0f, at)
                            if (isNew && !win.repeat && t > 0.95f) {
                                val s = if (imp < 0) 3.2f - 2.2f * ease((t - 0.95f) / 0.4f) else 1f
                                var sx = 0f; var sy = 0f
                                if (imp in 0f..0.4f) { sx = sin(imp * 90f) * 8f * (1 - imp / 0.4f); sy = cos(imp * 70f) * 6f * (1 - imp / 0.4f) }
                                if (imp > 0f) Canvas(Modifier.size(92.dp)) {
                                    val e = ease(imp * 3f)
                                    drawCircle(poiColor(p.kind).copy(alpha = cl(0.8f - imp * 1.5f)), size.minDimension / 2 * (1f + e * 0.6f), style = Stroke(3.dp.toPx()))
                                }
                                StampDisc(p.name, p.kind, poiColor(p.kind), s, 8f, cl((t - 0.95f) * 4f) * 0.9f, sx, sy, at)
                            }
                            if (hidden) EText("?", fontSize = 30.sp, color = Color(0xFFD9CFBD), fontWeight = FontWeight.ExtraBold)
                        }
                        EText(if (hidden) "Geheimtipp" else p.name, fontSize = 12.sp, color = Color(0xFF8A7F6C), fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Runder Stempel: Name und Datum laufen einmal ganz um den Kreis, Symbol in der Mitte. */
@Composable
fun StampDisc(name: String, kind: String, col: Color, s: Float, rot: Float, alpha: Float, dx: Float, dy: Float, at: Long, size: Dp = 92.dp) {
    val day = remember(at) { Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)) }
    Box(Modifier.size(size).graphicsLayer { scaleX = s; scaleY = s; rotationZ = rot; this.alpha = alpha; translationX = dx * density; translationY = dy * density }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            drawCircle(col, r - 3.dp.toPx(), style = Stroke(3.5f.dp.toPx()))
            drawCircle(col, r * 0.52f, style = Stroke(1.5f.dp.toPx()))
            drawIntoCanvas { c ->
                val text = "${name.uppercase(Locale.GERMANY)} · $day · "
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(255, (col.red * 255).toInt(), (col.green * 255).toInt(), (col.blue * 255).toInt())
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
                val rr = r * 0.73f
                val len = (2 * PI * rr).toFloat()
                // Schrift so groß und so weit gesperrt, dass der Text genau einmal rundum reicht
                p.textSize = 10f * density
                val w0 = p.measureText(text)
                p.textSize = (p.textSize * len * 0.80f / w0).coerceAtMost(r * 0.24f)
                val w1 = p.measureText(text)
                p.letterSpacing = ((len - w1) / (text.length * p.textSize)).coerceIn(0f, 0.8f)
                val path = android.graphics.Path().apply { addCircle(r, r, rr, android.graphics.Path.Direction.CW) }
                c.nativeCanvas.drawTextOnPath(text, path, 0f, p.textSize * 0.36f, p)
            }
        }
        Canvas(Modifier.size(size * 0.44f)) { drawBadgeIcon(kind, col) }
    }
}


/** Neues Level: großes Abzeichen mit Zahl, dann Aufschlüsselung, woher die Punkte kommen. */
@Composable
fun LevelUpOverlay(level: Int, progress: Progress, walks: List<Walk>, onDone: () -> Unit) {
    androidx.activity.compose.BackHandler { onDone() }
    val anim = remember(level) { Animatable(0f) }
    val view = LocalView.current
    LaunchedEffect(level) { anim.snapTo(0f); anim.animateTo(30f, tween(30000, easing = LinearEasing)) }
    val t = anim.value
    var buzzed by remember(level) { mutableStateOf(false) }
    if (!buzzed && t >= 1.1f) { buzzed = true; view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val gold = Color(0xFFD4EC00)
    Box(
        Modifier.fillMaxSize().onGloballyPositioned { rootPos = it.positionInWindow() }
            .background(Color(0xFF0B1A33).copy(alpha = 0.9f * ease(t * 3)))
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        if (origin.isSpecified) Canvas(Modifier.fillMaxSize()) {
            val c = origin - rootPos
            val ro = ease((t - 0.6f) * 2f) * 0.9f
            val r = size.maxDimension * 0.6f
            rotate(t * 14f, c) {
                for (i in 0 until 24) {
                    val a0 = (i * 15f) * PI.toFloat() / 180f; val a1 = a0 + 6f * PI.toFloat() / 180f
                    val p = androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y); lineTo(c.x + cos(a0) * r, c.y + sin(a0) * r); lineTo(c.x + cos(a1) * r, c.y + sin(a1) * r); close() }
                    drawPath(p, Brush.radialGradient(listOf(Color(0xFF00A396).copy(alpha = 0.4f * ro), Color.Transparent), c, r))
                }
            }
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val bt = back((t - 0.15f) * 2.2f)
                Box(
                    Modifier.fillMaxWidth().graphicsLayer { translationY = (1f - bt) * -500f }.shadow(12.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF00A396), Color(0xFF8E5CF7)))).padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center,
                ) { EText("ACHTUNG · NEUES LEVEL", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, letterSpacing = 1.5.sp, maxLines = 1) }
                Spacer(Modifier.height(30.dp))
                // Level-Abzeichen: Zahl zählt von der alten zur neuen Stufe hoch
                val ms = back((t - 0.5f) * 1.8f)
                val shown = if (t < 1.1f) level - 1 else level
                Box(
                    Modifier.size(170.dp).onGloballyPositioned { c -> origin = c.positionInWindow() + Offset(c.size.width / 2f, c.size.height / 2f) }
                        .graphicsLayer { scaleX = ms; scaleY = ms; rotationZ = (1f - ease((t - 0.5f) * 1.5f)) * -200f },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2
                        val hex = androidx.compose.ui.graphics.Path()
                        for (i in 0 until 6) { val a = -PI.toFloat() / 2 + i * PI.toFloat() / 3; val x = center.x + cos(a) * r; val y = center.y + sin(a) * r; if (i == 0) hex.moveTo(x, y) else hex.lineTo(x, y) }
                        hex.close()
                        drawPath(hex, Brush.linearGradient(listOf(Color(0xFF6FA8FF), Color(0xFF00A396), Color(0xFF6A3FD8)), Offset.Zero, Offset(size.width, size.height)))
                        drawPath(hex, Color.White, style = Stroke(5.dp.toPx()))
                        // Fortschrittsrand füllt sich beim Aufsteigen
                        val f = cl((t - 0.7f) / 0.4f)
                        drawArc(gold, -90f, 360f * f, false, Offset(14.dp.toPx(), 14.dp.toPx()), Size(size.width - 28.dp.toPx(), size.height - 28.dp.toPx()), style = Stroke(6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                    val pop = if (t in 1.1f..1.4f) 1f + 0.35f * sin((t - 1.1f) / 0.3f * PI.toFloat()) else 1f
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer { scaleX = pop; scaleY = pop }) {
                        EText("LEVEL", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                        EText("$shown", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 64.sp)
                    }
                }
                Spacer(Modifier.height(20.dp))
                val a1 = ease((t - 1.3f) * 2.5f)
                EText("Du bist jetzt „${Points.levelName(level)}“", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = a1; translationY = (1 - a1) * 60f })
                EText("${progress.points} Punkte insgesamt · alle 500 Punkte ein Level", color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp).graphicsLayer { alpha = a1 })
                Spacer(Modifier.height(18.dp))
                // Aufschlüsselung
                val a2 = ease((t - 1.7f) * 2f)
                Column(
                    Modifier.fillMaxWidth().graphicsLayer { alpha = a2; translationY = (1 - a2) * 200f }.clip(RoundedCornerShape(24.dp)).background(Color.White).padding(18.dp),
                ) {
                    EText("So kamen deine Punkte zusammen", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                    Spacer(Modifier.height(10.dp))
                    val rows = listOf(
                        Triple("🚶 Spaziergänge & Läufe", progress.walkPointsAll, Color(0xFF00A396)),
                        Triple("📍 Stempel", progress.stampPoints, Color(0xFFE8336A)),
                        Triple("🎁 Wochenquests", progress.questPoints, Color(0xFFD4EC00)),
                        Triple("💪 Krafttraining", progress.trainingPoints, Color(0xFF00C2A8)),
                        Triple("🌙 Schlaf-Serie", progress.sleepPoints, Color(0xFF6D4AFF)),
                    ).filter { it.second > 0 }
                    val mx = rows.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                    rows.forEachIndexed { i, (n, v, col) ->
                        val g = ease((t - 2.0f - i * 0.15f) * 1.6f)
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            EText(n, fontSize = 14.sp, color = Ink, modifier = Modifier.width(150.dp), maxLines = 1)
                            Box(Modifier.weight(1f).height(12.dp)) {
                                Box(Modifier.fillMaxWidth((v.toFloat() / mx * g).coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(col))
                            }
                            EText("${(v * g).toInt()}", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
                        }
                    }
                    EText("Spaziergang 10 Punkte pro km, Joggen 15, ab dem 7. km +5 extra. Stempel je 150. Bronze, Silber … geben Bonus.",
                        fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
                    // Zuletzt dazu
                    val recent = walks.filter { it.km > 0 }.sortedByDescending { it.start }.take(3)
                    if (recent.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        EText("Zuletzt dazugekommen", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                        recent.forEach { w ->
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                EText(Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("EE d.M.", Locale.GERMANY)) +
                                    " · %.1f km".format(Locale.GERMANY, w.km) + (if (w.running) " gejoggt" else ""), fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                                EText("+${Points.forWalk(w)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00756C))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    EText("Bis Level ${level + 1}: noch ${500 - progress.points % 500} Punkte – ca. ${Points.kmToNext(progress.points)} km",
                        fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00756C))
                }
                Spacer(Modifier.height(22.dp))
                val bb = ease((t - 2.6f) * 2.5f)
                Box(
                    Modifier.padding(horizontal = 20.dp).fillMaxWidth().graphicsLayer { alpha = bb }
                        .shadow(12.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp)).background(Color.White)
                        .clickable(enabled = bb > 0.3f) { onDone() }.padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) { EText("Weiter", color = Color(0xFF0B1A33), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp) }
            }
        }
        if (origin.isSpecified) Canvas(Modifier.fillMaxSize()) {
            val c = origin - rootPos
            confetti(t - 1.1f, c, 110, 7)
            confetti(t - 1.3f, Offset(30f * density, c.y - 100f * density), 35, 300)
            confetti(t - 1.3f, Offset(size.width - 30f * density, c.y - 100f * density), 35, 500)
        }
    }
}
