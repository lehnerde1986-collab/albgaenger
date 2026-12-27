package de.lehner.albgaenger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------- Rundes Neon-Wappen (W2 + N2)

/** Rundes Wappen: Metallring nach Stufe, Neon-Kern, Sterne oben mittig und symmetrisch. tier < 0 = noch offen. */
@Composable
fun NeonCrest(label: String, tier: Int, stars: Int, size: Dp, icon: String = "", modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val cx = this.size.width / 2; val cy = this.size.height / 2 + this.size.height * 0.06f
            val r = this.size.minDimension * 0.36f
            if (tier < 0) {
                drawCircle(Color(0xFFE3E9EC), r, Offset(cx, cy))
                drawCircle(Color(0xFFA9B6BC), r, Offset(cx, cy), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
            } else {
                val (hi, mid, lo) = BadgeTier.metal[tier]
                drawCircle(Brush.linearGradient(listOf(hi, mid, lo), Offset(cx - r, cy - r), Offset(cx + r, cy + r)), r, Offset(cx, cy))
                drawCircle(lo, r, Offset(cx, cy), style = Stroke(1.5.dp.toPx()))
                val n = BadgeTier.neon[tier]
                drawCircle(Brush.linearGradient(n, Offset(cx - r, cy - r), Offset(cx + r, cy + r)), r * 0.78f, Offset(cx, cy))
                drawCircle(Color.White.copy(alpha = 0.7f), r * 0.78f, Offset(cx, cy), style = Stroke(1.dp.toPx()))
                drawArc(Color.White.copy(alpha = 0.25f), 200f, 110f, false, Offset(cx - r * 0.62f, cy - r * 0.62f),
                    androidx.compose.ui.geometry.Size(r * 1.24f, r * 1.24f), style = Stroke(r * 0.12f))
            }
            // Sterne: erster genau oben, weitere abwechselnd links/rechts, gleichmäßig
            val shown = stars.coerceAtMost(11)
            for (k in 0 until shown) {
                val ang = Math.toRadians(-90.0 + (k - (shown - 1) / 2.0) * 24.0)
                val sx = cx + (r * 1.28f) * cos(ang).toFloat(); val sy = cy + (r * 1.28f) * sin(ang).toFloat()
                val sr = r * 0.17f
                val p = Path()
                for (j in 0 until 10) {
                    val rr = if (j % 2 == 0) sr else sr * 0.45f
                    val a = Math.toRadians(-90.0 + j * 36.0)
                    val x = sx + rr * cos(a).toFloat(); val y = sy + rr * sin(a).toFloat()
                    if (j == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                drawPath(p, Neon); drawPath(p, Ink, style = Stroke(1f))
            }
        }
        Column(Modifier.padding(top = size * 0.12f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon.isNotEmpty()) Text(icon, fontSize = (size.value * 0.15f).sp, lineHeight = (size.value * 0.17f).sp)
            Text(label, fontSize = (size.value * (if (label.length > 5) 0.12f else 0.15f)).sp, fontWeight = FontWeight.ExtraBold,
                color = if (tier < 0) Muted else BadgeTier.text[tier], maxLines = 1, lineHeight = (size.value * 0.17f).sp)
        }
    }
}

/** Eine Zeile der Sammlung (S3): Wappen, Name + Stufe, was als Nächstes fehlt, Balken. */
@Composable
fun CollectionRow(crest: @Composable () -> Unit, title: String, sub: String, fraction: Float, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.08f))
            .let { if (onClick != null) it.clickable { onClick() } else it }.padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        crest()
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 13.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(7.dp).clip(RoundedCornerShape(7.dp)).background(Track)) {
                Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(7.dp).clip(RoundedCornerShape(7.dp))
                    .background(Brush.horizontalGradient(listOf(ChartStart, Neon))))
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, right: String = "") {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
        if (right.isNotEmpty()) Text(right, fontSize = 13.sp, color = Muted)
    }
}

/** Strecken, Orte und Wetter als Liste mit „fast geschafft“ oben. */
@Composable
fun CollectionSections(store: Store, walks: List<Walk>) {
    val c = LocalContext.current
    val t = Collection.tick
    LaunchedEffect(walks) { Weather.fetch(c, store, walks) }
    LaunchedEffect(walks) { Orte.refresh(c, store, walks) }

    // Strecken
    val dist = remember(walks, t) { Distances.visible(walks) }
    SectionTitle("Strecken", "${dist.count { it.second.earned }} von ${Distances.kms.size}")
    dist.sortedWith(compareByDescending<Pair<Int, TierState>> { it.second.earned }.thenByDescending { it.second.fraction }).forEach { (km, s) ->
        CollectionRow({ NeonCrest("$km km", s.tier, s.stars, 64.dp) },
            "$km km · ${s.tierName}" + if (s.stars > 0) " · ${s.stars} ★" else "",
            "${s.count}× geschafft · ${s.nextText()}", s.fraction)
    }

    // Orte
    val res = Orte.result
    val groups = Orte.index
    val visited = groups.filter { g -> g.orte.any { res[it.id]?.near == true } }
    SectionTitle("Orte", if (groups.isEmpty()) "" else "${groups.count { g -> g.orte.isNotEmpty() && g.orte.all { res[it.id]?.crossed == true } }} von ${groups.size} Gemeinden")
    if (groups.isEmpty()) {
        Text(if (Orte.loading) "Orte im 15-km-Kreis werden geladen …" else "Die Orte im 15-km-Kreis um deinen Startpunkt werden beim nächsten Öffnen mit Internet geladen.",
            fontSize = 14.sp, color = Muted)
    }
    visited.sortedByDescending { g -> g.orte.count { res[it.id]?.crossed == true }.toFloat() / g.orte.size }.forEach { g ->
        val done = g.orte.count { res[it.id]?.crossed == true }
        val full = done == g.orte.size
        var open by remember(g.name) { mutableStateOf(false) }
        CollectionRow({ NeonCrest(g.name.take(10), if (full) 4 else -1, 0, 64.dp, "🏔️") },
            g.name + if (full) " · Gemeinde-Stempel" else "",
            "$done von ${g.orte.size} Ortsteilen durchquert" + if (!open) " · antippen" else "",
            done.toFloat() / g.orte.size) { open = !open }
        if (open) Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            g.orte.sortedByDescending { res[it.id]?.pct ?: 0 }.forEach { o ->
                val s = res[o.id]
                val tier = s?.tier
                CollectionRow({ NeonCrest("${s?.pct ?: 0} %", if (s?.crossed == true) maxOf(0, tier?.tier ?: 0) else -1, 0, 54.dp) },
                    o.name + (if (s?.crossed == true) " ✓" else ""),
                    when {
                        s == null || !s.near -> "Noch nie in der Nähe"
                        !s.crossed -> "${s.pct} % der Straßen · einmal ganz durchlaufen für den Stempel"
                        else -> "${s.pct} % der Straßen · ${tier!!.tierName} · " + (if (tier.tier < 4) "ab ${tier.need} % ${BadgeTier.names[tier.tier + 1]}" else "fertig")
                    },
                    tier?.fraction ?: 0f)
            }
        }
    }
    val rest = groups.filter { it !in visited }
    if (rest.isNotEmpty()) Text("Noch offen: " + rest.joinToString(", ") { it.name }, fontSize = 13.sp, color = Muted, lineHeight = 18.sp)

    // Wetter
    val wx = remember(walks, t) { Weather.states(c, walks) }
    SectionTitle("Wetter", "${wx.count { it.second.earned }} von ${wx.size}")
    wx.sortedWith(compareByDescending<Pair<Weather.Kind, TierState>> { it.second.earned }.thenByDescending { it.second.fraction }).forEach { (k, s) ->
        CollectionRow({ NeonCrest("", s.tier, s.stars, 64.dp, k.icon) },
            "${k.name} · ${s.tierName}" + if (s.stars > 0) " · ${s.stars} ★" else "",
            "${k.hint} · ${s.count}× · ${s.nextText()}", s.fraction)
    }
}

// ---------------------------------------------------------------- Titel-Auswahl

@Composable
fun TitleDialog(store: Store, walks: List<Walk>, progress: Progress, onDone: () -> Unit) {
    val c = LocalContext.current
    val list = remember(walks, Collection.tick) { Titles.all(store, walks, progress) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDone) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(CardBg).padding(18.dp)) {
            Text("Dein Titel", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Text("Steht unter deinem Namen auf der Startseite.", fontSize = 13.sp, color = Muted)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                list.forEach { tt ->
                    val sel = Titles.selected(c) == tt.name
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(if (sel) InkDark else Color.White)
                            .clickable(enabled = tt.earned) { Titles.select(c, tt.name); Haptics.tick(c); onDone() }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (tt.earned) "👑" else "🔒", fontSize = 18.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tt.name, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = if (sel) Neon else if (tt.earned) Ink else Muted)
                            Text(tt.hint, fontSize = 12.sp, color = if (sel) Color.White.copy(alpha = 0.7f) else Muted)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Kinderwagen nachtragen (Vorschlag + Abhaken)

@Composable
fun StrollerBackfill(store: Store, walks: List<Walk>, onDone: () -> Unit) {
    val c = LocalContext.current
    val open = remember(walks) { walks.filter { !it.running && it.stroller == 0 && it.km >= 0.5 }.sortedByDescending { it.start } }
    val ticked = remember(walks) {
        val m = mutableStateMapOf<String, Boolean>()
        val all = walks.filter { !it.running }
        val target = all.sumOf { it.km } * 0.25 - all.filter { it.stroller == 1 }.sumOf { it.km }
        var sum = 0.0
        open.sortedByDescending { it.pace }.forEach { w -> val on = sum < target; if (on) sum += w.km; m[w.id] = on }
        m
    }
    val fmt = DateTimeFormatter.ofPattern("EE d.M. · HH:mm", Locale.GERMANY)
    Box(Modifier.fillMaxSize().background(Ground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = edge())) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("‹", fontSize = 30.sp, color = Ink, modifier = Modifier.clickable { onDone() }.padding(end = 12.dp))
                Text("Kinderwagen nachtragen", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            }
            Text("Ich habe die langsameren Spaziergänge vorgehakt, bis es ungefähr ein Viertel deiner Strecke ist. Tipp an, was nicht stimmt.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (open.isEmpty()) Text("Alle Touren sind schon eingetragen. 👍", fontSize = 15.sp, color = Ink)
                open.forEach { w ->
                    val on = ticked[w.id] == true
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (on) Color(0x33FF66BA) else Color.White)
                            .clickable { ticked[w.id] = !on; Haptics.tick(c) }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) Color(0xFFFF4FB0) else Track), contentAlignment = Alignment.Center) {
                            if (on) Text("✓", color = Color.White, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).format(fmt), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text("%.1f km · %d:%02d min/km".format(Locale.GERMANY, w.km, w.pace.toInt(), ((w.pace % 1) * 60).toInt()), fontSize = 13.sp, color = Muted)
                        }
                        Text(if (on) "👶 mit" else "ohne", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Color(0xFFC2187A) else Muted)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            val n = ticked.values.count { it }
            GlowButton("Speichern · $n mit Kinderwagen", height = 56.dp) {
                open.forEach { w -> store.setStroller(w.id, if (ticked[w.id] == true) 1 else 2) }
                c.getSharedPreferences("collection", 0).edit().putBoolean("strollerBackfill", true).apply()
                onDone()
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

object Backfill { var open by mutableStateOf(false) }

fun strollerBackfillDue(c: android.content.Context, walks: List<Walk>) =
    !c.getSharedPreferences("collection", 0).getBoolean("strollerBackfill", false) && walks.count { !it.running && it.stroller == 0 && it.km >= 0.5 } >= 3
