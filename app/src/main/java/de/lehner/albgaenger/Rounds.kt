package de.lehner.albgaenger

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Eine Runde: Name, Farben und Punkte-Bonus. */
data class Tier(val name: String, val c1: Color, val c2: Color, val bonus: Double, val fog: Int)

object Tiers {
    val all = listOf(
        Tier("Normal", Color(0xFF34A853), Color(0xFF0B5FF4), 0.00, android.graphics.Color.argb(215, 196, 202, 211)),
        Tier("Bronze", Color(0xFFE7A86B), Color(0xFFA0592A), 0.08, android.graphics.Color.argb(215, 214, 190, 166)),
        Tier("Silber", Color(0xFFD5DCE3), Color(0xFF7D8A97), 0.16, android.graphics.Color.argb(215, 200, 206, 214)),
        Tier("Gold", Color(0xFFF7D774), Color(0xFFC9951B), 0.24, android.graphics.Color.argb(215, 222, 206, 160)),
        Tier("Platin", Color(0xFFB9E6E6), Color(0xFF4FA3A3), 0.32, android.graphics.Color.argb(215, 176, 210, 210)),
        Tier("Diamant", Color(0xFFB7CCFF), Color(0xFF4B6FE0), 0.40, android.graphics.Color.argb(215, 180, 194, 232)),
    )
    fun of(round: Int) = all[round.coerceIn(0, all.size - 1)]
    fun bonusText(t: Tier) = if (t.bonus == 0.0) "±0 %" else "+%d %%".format((t.bonus * 100).toInt())
}

@Composable
fun PercentRing(f: Float, tier: Tier, size: Dp, stroke: Dp) {
    Canvas(Modifier.size(size)) {
        val sw = stroke.toPx()
        val inset = sw / 2
        val arc = Size(this.size.width - sw, this.size.height - sw)
        drawArc(Color(0xFFE8EAED), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(sw))
        drawArc(Brush.linearGradient(listOf(tier.c1, tier.c2)), -90f, 360f * f.coerceAtLeast(0.01f), false, Offset(inset, inset), arc,
            style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/** Kleine Pille oben rechts auf der Karte: Ring mit Gesamtfortschritt, ab Bronze mit Rundenname. */
@Composable
fun ProgressPill(progress: Progress, onClick: () -> Unit) {
    val tier = Tiers.of(progress.round)
    Pressable(onClick, Modifier.clip(RoundedCornerShape(999.dp)).background(Color.White)) {
        Row(Modifier.padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            PercentRing(progress.percent, tier, 38.dp, 6.dp)
            Spacer(Modifier.width(8.dp))
            Text("${(progress.percent * 100).toInt()} %" + if (progress.round > 0) " · ${tier.name}" else "",
                fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = if (progress.round > 0) tier.c2 else BlueDark, maxLines = 1)
        }
    }
}

/** Was an einem Tag geschafft wurde. */
private data class DayWin(val newCells: Int, val stamps: List<String>, val badges: List<String>, val km: Double)

/** Übersicht: großer Ring, vier Bereiche, Entdecker-Serie, Bonus und Kalender der Erfolge. */
@Composable
fun ProgressSheet(store: Store, walks: List<Walk>, progress: Progress, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    val tier = Tiers.of(progress.round)
    val next = Tiers.all.getOrNull(progress.round + 1)
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    // Abzeichen je Tag erst im Hintergrund ausrechnen (dauert einen Moment)
    var badgeDays by remember { mutableStateOf<Map<LocalDate, List<String>>>(emptyMap()) }
    LaunchedEffect(progress) {
        badgeDays = withContext(Dispatchers.Default) {
            val out = HashMap<LocalDate, List<String>>()
            var before = emptySet<String>()
            val days = progress.game.map { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }.toSortedSet()
            days.forEach { d ->
                val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val now = Progress(store, walks.filter { it.start < end }, from = store.roundStart, withPoints = false).badges().filter { it.earned }.map { it.name }.toSet()
                val fresh = now - before
                if (fresh.isNotEmpty()) out[d] = fresh.toList()
                before = now
            }
            out
        }
    }
    val wins = remember(progress, badgeDays) {
        val byDay = progress.game.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }
        (progress.newCellsByDay.keys + progress.stampsByDay.keys + badgeDays.keys).associateWith { d ->
            DayWin(progress.newCellsByDay[d] ?: 0, progress.stampsByDay[d].orEmpty(), badgeDays[d].orEmpty(), byDay[d].orEmpty().sumOf { it.km })
        }
    }
    val totalBadges = remember(progress) { progress.badges().size.coerceAtLeast(1) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var dir by remember { mutableStateOf(1) }
    var selected by remember { mutableStateOf(wins.keys.maxOrNull() ?: today) }
    val first = YearMonth.from(Instant.ofEpochMilli(store.roundStart).atZone(zone).toLocalDate())

    PadSheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                PercentRing(progress.percent, tier, 104.dp, 12.dp)
                Text("${(progress.percent * 100).toInt()} %", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Sonnenbühl entdeckt", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Text("Runde ${progress.round + 1} · ${tier.name}", fontSize = 14.sp, color = Muted)
                if (next != null) Text("Bei 100 % geht's in die ${next.name}-Runde", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = next.c2)
                else Text("Höchste Runde erreicht!", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tier.c2)
            }
        }
        PartBar("🌫️ Nebel gelüftet", progress.fogPart, Blue, "%.2f von %.0f km²".format(Locale.GERMANY, progress.discovered.size * 0.01, Progress.FOG_TARGET * 0.01))
        PartBar("🏘️ Orte", progress.villagePart, Red, Places.villages.joinToString(" · ") { v ->
            val p = progress.villages.firstOrNull { it.first.name == v.name }?.second ?: 0f
            "${v.name} ${(p / Progress.VILLAGE_FULL * 100).toInt().coerceAtMost(100)}"
        } + " %")
        PartBar("📍 Stempel", progress.stampPart, Color(0xFFF2A600), "${progress.stamps.size} von ${Places.pois.size} Ausflugszielen")
        PartBar("⭐ Abzeichen", progress.badgePart, Green, "${progress.badges().count { it.earned }} von $totalBadges in dieser Runde")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val st = progress.discoveryStreak()
            Tile("🔥 $st ${if (st == 1) "Tag" else "Tage"}", "Entdecker-Serie", OrangeTint, OrangeDark, Modifier.weight(1f))
            Tile(Tiers.bonusText(tier), "Punkte-Bonus", BlueTint, BlueDark, Modifier.weight(1f))
        }
        Text("Ein Serientag zählt, sobald du an dem Tag ein Stück neuen Weg aus dem Nebel holst.", fontSize = 12.sp, color = Muted)

        // Kalender der Erfolge
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundKey("‹", month > first) { dir = -1; month = month.minusMonths(1) }
            Text(month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.GERMANY) + " " + month.year,
                fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            RoundKey("›", month < YearMonth.from(today)) { dir = 1; month = month.plusMonths(1) }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEach {
                Text(it, Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted, textAlign = TextAlign.Center)
            }
        }
        AnimatedContent(month, transitionSpec = {
            (slideInHorizontally(tween(260)) { it * dir / 3 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(200)) { -it * dir / 3 } + fadeOut(tween(200)))
        }, label = "monat") { m -> WinGrid(m, today, wins, selected, tier) { selected = it } }

        val w = wins[selected]
        val dayWalks = progress.game.filter { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == selected }
        Column(Modifier.fillMaxWidth().gloss(Color(0xFFF6F7F9), Ink, radius = 22.dp, elevation = 2.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(selected.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Muted)
            val gain = if (w == null) 0f else (w.newCells / Progress.FOG_TARGET.toFloat() + w.stamps.size / Places.pois.size.toFloat() + w.badges.size / totalBadges.toFloat()) / 4f
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("%.1f km".format(Locale.GERMANY, (w?.newCells ?: 0) * 0.1), "neue Wege", BlueTint, BlueDark, Modifier.weight(1f))
                Tile("+%d %%".format(Math.round(gain * 100)), "Fortschritt", GreenTint, GreenDark, Modifier.weight(1f))
            }
            w?.stamps?.forEach { Text("📍 Stempel $it", fontSize = 14.sp, color = Ink) }
            w?.badges?.forEach { Text("⭐ Abzeichen $it", fontSize = 14.sp, color = Ink) }
            val steps = store.stepsOn(selected)
            if (steps > 0) Text("👣 %,d Schritte".format(Locale.GERMANY, steps), fontSize = 14.sp, color = Ink)
            if (w == null && dayWalks.isEmpty()) Text(if (selected.isAfter(today)) "Dieser Tag kommt noch." else "An diesem Tag nichts Neues entdeckt.", fontSize = 13.sp, color = Muted)
            dayWalks.sortedBy { it.start }.forEach { x ->
                Pressable({ onOpen(x.id) }, Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (x.running) Orange else Blue))
                        Spacer(Modifier.width(10.dp))
                        Text((if (x.running) "Lauf" else "Spaziergang") + " · " + Instant.ofEpochMilli(x.start).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")) +
                            " · %.1f km".format(Locale.GERMANY, x.km), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("Karte ›", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Blue)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text("🟦 neue Wege    📍 Stempel    ⭐ Abzeichen", fontSize = 12.sp, color = Muted)
        }
    }
}

@Composable
private fun PartBar(title: String, f: Float, color: Color, sub: String) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
            Text("${(f * 100).toInt()} %", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = androidx.compose.ui.graphics.lerp(color, Ink, 0.25f))
        }
        Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(10.dp)).background(Track)) {
            Box(Modifier.fillMaxWidth(f.coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(10.dp)).background(color))
        }
        Text(sub, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun RoundKey(t: String, enabled: Boolean, onClick: () -> Unit) {
    Pressable({ if (enabled) onClick() }, Modifier.size(40.dp).gloss(Color(0xFFF1F3F4), Ink, radius = 20.dp, elevation = if (enabled) 2.dp else 0.dp)) {
        Text(t, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = if (enabled) Ink else Muted.copy(alpha = 0.3f))
    }
}

@Composable
private fun WinGrid(m: YearMonth, today: LocalDate, wins: Map<LocalDate, DayWin>, selected: LocalDate, tier: Tier, onPick: (LocalDate) -> Unit) {
    val first = m.atDay(1)
    val lead = first.dayOfWeek.value - 1
    val cells = ((lead + m.lengthOfMonth() + 6) / 7) * 7
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (0 until cells / 7).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { col ->
                    val idx = row * 7 + col - lead
                    val day = if (idx in 0 until m.lengthOfMonth()) first.plusDays(idx.toLong()) else null
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val w = wins[day]
                            val found = w != null && w.newCells > 0
                            val sel = day == selected
                            Pressable({ onPick(day) }, Modifier.size(40.dp).then(if (sel) Modifier.border(2.5.dp, Ink, CircleShape).padding(3.dp) else Modifier)) {
                                Box(
                                    Modifier.fillMaxSize().clip(CircleShape).then(
                                        if (found) Modifier.background(Brush.verticalGradient(listOf(Color(0xFF5B93FF), Blue)))
                                        else if (day == today) Modifier.border(2.dp, Blue, CircleShape) else Modifier,
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (found) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.4f), 0.5f to Color.Transparent)))
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(day.dayOfMonth.toString(), fontSize = 13.sp, fontWeight = if (found) FontWeight.ExtraBold else FontWeight.Medium,
                                            color = when { found -> Color.White; day.isAfter(today) -> Muted.copy(alpha = 0.35f); day == today -> Blue; else -> Ink })
                                        val icons = (if (w?.stamps?.isNotEmpty() == true) "📍" else "") + (if (w?.badges?.isNotEmpty() == true) "⭐" else "")
                                        if (icons.isNotEmpty()) Text(icons, fontSize = 8.sp, lineHeight = 9.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Großer Bildschirm, wenn eine neue Runde beginnt. */
@Composable
fun RoundUpDialog(store: Store, onDone: () -> Unit) {
    val tier = Tiers.of(store.round)
    val scale = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f)) }
    PadSheet(onDone) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(120.dp * scale.value).clip(CircleShape).background(Brush.radialGradient(listOf(tier.c1, tier.c2))), contentAlignment = Alignment.Center) {
                Text("🏅", fontSize = (52 * scale.value).sp)
            }
        }
        Text("SONNENBÜHL 100 % ENTDECKT", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = tier.c2, letterSpacing = 1.5.sp,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Text("${tier.name}-Runde", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Text("Der Nebel kommt zurück. Sammle alles neu und bekomm dafür ${Tiers.bonusText(tier)} Punkte. Level, Punkte und Abzeichen bleiben.",
            fontSize = 15.sp, color = Ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Tiers.all.forEachIndexed { i, t ->
            val cur = i == store.round
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (cur) t.c1.copy(alpha = 0.35f) else Color(0xFFF1F3F4))
                .then(if (cur) Modifier.border(1.5.dp, t.c2, RoundedCornerShape(16.dp)) else Modifier).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(Brush.linearGradient(listOf(t.c1, t.c2))))
                Spacer(Modifier.width(12.dp))
                Text(t.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                Text("${Tiers.bonusText(t)} Punkte" + if (i < store.round) "  ✓" else "", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (i <= store.round) Ink else Muted)
            }
        }
        Pressable(onDone, Modifier.fillMaxWidth().gloss(tier.c2, tier.c2, radius = 999.dp).padding(vertical = 14.dp)) {
            Text("Los geht's", fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
    }
}
