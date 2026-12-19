package de.lehner.albgaenger

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val StreakRed = Color(0xFFB3261E)
private val StreakTint = Color(0xFFFCE8E6)

/**
 * Serien-Kalender: zeigt pro Monat, an welchen Tagen du unterwegs warst.
 * Die aktuelle Serie ist als Band hinterlegt. Tippt man einen Tag an, stehen darunter
 * die Schritte des Tages und die Aktivitäten; eine Aktivität antippen öffnet die Karte mit Details.
 */
@Composable
fun StreakCalendar(store: Store, walks: List<Walk>, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val byDay = remember(walks) { walks.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() } }
    val active = byDay.keys
    val streak = store.streak(walks)
    val streakDays = remember(walks) {
        val set = HashSet<LocalDate>()
        var d = if (today in active) today else today.minusDays(1)
        while (d in active) { set += d; d = d.minusDays(1) }
        set
    }
    val best = remember(walks) {
        var b = 0; var run = 0; var prev: LocalDate? = null
        active.sorted().forEach { d -> run = if (prev?.plusDays(1) == d) run + 1 else 1; b = maxOf(b, run); prev = d }
        b
    }
    val first = remember(walks) { active.minOrNull()?.let { YearMonth.from(it) } ?: YearMonth.from(today) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var selected by remember { mutableStateOf(if (today in active) today else streakDays.maxOrNull() ?: today) }
    var dir by remember { mutableStateOf(1) }

    PadSheet(onDismiss) {
        // Kopf
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).gloss(StreakTint, StreakRed, radius = 26.dp), contentAlignment = Alignment.Center) {
                Footprints(Modifier.size(28.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (streak == 1) "1 Tag Serie" else "$streak Tage Serie", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = StreakRed)
                Text("Längste Serie: $best ${if (best == 1) "Tag" else "Tage"}", fontSize = 14.sp, color = Muted)
            }
        }
        // Monat wechseln
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val canBack = month > first
            val canNext = month < YearMonth.from(today)
            NavKey("‹", canBack) { dir = -1; month = month.minusMonths(1) }
            Text(
                month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.GERMANY) + " " + month.year,
                fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            NavKey("›", canNext) { dir = 1; month = month.plusMonths(1) }
        }
        // Wochentage
        Row(Modifier.fillMaxWidth()) {
            listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So").forEach {
                Text(it, Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        AnimatedContent(month, transitionSpec = {
            (slideInHorizontally(tween(260)) { it * dir / 3 } + fadeIn(tween(260))) togetherWith (slideOutHorizontally(tween(200)) { -it * dir / 3 } + fadeOut(tween(200)))
        }, label = "monat") { m ->
            MonthGrid(m, today, active, streakDays, selected) { selected = it }
        }
        // Gewählter Tag
        DayInfo(store, selected, byDay[selected].orEmpty(), onOpen)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFFFF8A65), StreakRed))))
            Text("  unterwegs     ", fontSize = 12.sp, color = Muted)
            Box(Modifier.width(22.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(StreakTint))
            Text("  aktuelle Serie", fontSize = 12.sp, color = Muted)
        }
    }
}

@Composable
private fun NavKey(t: String, enabled: Boolean, onClick: () -> Unit) {
    Pressable({ if (enabled) onClick() }, Modifier.size(40.dp).gloss(Color(0xFFF1F3F4), Ink, radius = 20.dp, elevation = if (enabled) 2.dp else 0.dp)) {
        Text(t, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = if (enabled) Ink else Muted.copy(alpha = 0.3f))
    }
}

@Composable
private fun MonthGrid(m: YearMonth, today: LocalDate, active: Set<LocalDate>, streak: Set<LocalDate>, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val first = m.atDay(1)
    val lead = first.dayOfWeek.value - 1           // Montag = 0
    val cells = ((lead + m.lengthOfMonth() + 6) / 7) * 7
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (0 until cells / 7).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { col ->
                    val idx = row * 7 + col - lead
                    val day = if (idx in 0 until m.lengthOfMonth()) first.plusDays(idx.toLong()) else null
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            // Band der aktuellen Serie, verbindet Nachbartage in der Zeile
                            if (day in streak) {
                                val l = col > 0 && day.minusDays(1) in streak && day.dayOfMonth > 1
                                val r = col < 6 && day.plusDays(1) in streak && day.dayOfMonth < m.lengthOfMonth()
                                Row(Modifier.fillMaxWidth().height(36.dp)) {
                                    Box(Modifier.weight(1f).fillMaxSize().background(if (l) StreakTint else Color.Transparent))
                                    Box(Modifier.weight(1f).fillMaxSize().background(if (r) StreakTint else Color.Transparent))
                                }
                                Box(Modifier.size(36.dp).clip(CircleShape).background(StreakTint))
                            }
                            DayCell(day, day in active, day == today, day == selected, day.isAfter(today)) { onPick(day) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, active: Boolean, isToday: Boolean, sel: Boolean, future: Boolean, onClick: () -> Unit) {
    val mod = Modifier.size(36.dp)
    Pressable(onClick, if (sel) mod.border(2.5.dp, Ink, CircleShape).padding(3.dp) else mod) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).then(
                if (active) Modifier.background(Brush.verticalGradient(listOf(Color(0xFFFF8A65), Color(0xFFEA4335), StreakRed)))
                else if (isToday) Modifier.border(2.dp, StreakRed, CircleShape) else Modifier,
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (active) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.45f), 0.5f to Color.Transparent)))
            Text(
                day.dayOfMonth.toString(), fontSize = 14.sp, fontWeight = if (active || isToday) FontWeight.ExtraBold else FontWeight.Medium,
                color = when { active -> Color.White; future -> Muted.copy(alpha = 0.35f); else -> Ink },
            )
        }
    }
}

@Composable
private fun DayInfo(store: Store, day: LocalDate, list: List<Walk>, onOpen: (String) -> Unit) {
    val steps = store.stepsOn(day).takeIf { it > 0 } ?: list.sumOf { it.steps }
    val context = androidx.compose.ui.platform.LocalContext.current
    var showCheck by remember(day) { mutableStateOf(false) }
    var check by remember(day) { mutableStateOf<Health.StepCheck?>(null) }
    var checkErr by remember(day) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(day, showCheck) {
        if (showCheck && check == null) {
            try { check = Health(context, store).checkDay(day) } catch (_: Exception) { checkErr = true }
        }
    }
    val fmt = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY)
    Column(Modifier.fillMaxWidth().gloss(Color(0xFFF6F7F9), Ink, radius = 22.dp, elevation = 2.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(day.format(fmt), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pressable({ showCheck = !showCheck }, Modifier.weight(1f)) {
                Tile("%,d".format(Locale.GERMANY, steps), "Schritte · Herkunft ›", YellowTint, YellowDark, Modifier.fillMaxWidth())
            }
            Tile("%.1f km".format(Locale.GERMANY, list.sumOf { it.km }), if (list.size == 1) "1 Aktivität" else "${list.size} Aktivitäten", BlueTint, BlueDark, Modifier.weight(1f))
        }
        if (showCheck) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Herkunft der Schritte", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                val c = check
                when {
                    checkErr -> Text("Health Connect konnte nicht gelesen werden.", fontSize = 13.sp, color = Red)
                    c == null -> Text("Wird geprüft …", fontSize = 13.sp, color = Muted)
                    else -> {
                        CheckLine("Albgänger (wie Samsung Health)", c.merged, true)
                        c.healthConnect?.let { CheckLine("Zum Vergleich: Minute für Minute höchster Wert", it, false) }
                        Spacer(Modifier.height(4.dp))
                        Text("Einzelne Quellen", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                        c.sources.forEach { (n, v) -> CheckLine(n, v, false) }
                    }
                }
            }
        }
        if (list.isEmpty()) Text(if (day.isAfter(LocalDate.now())) "Dieser Tag kommt noch." else "An diesem Tag kein Spaziergang.", fontSize = 13.sp, color = Muted)
        list.sortedBy { it.start }.forEach { w ->
            Pressable({ onOpen(w.id) }, Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (w.running) Orange else Blue))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        (if (w.running) "Lauf" else "Spaziergang") + " · " + Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")) +
                            " · %.1f km".format(Locale.GERMANY, w.km),
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text("Karte ›", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Blue)
                }
            }
        }
    }
}

@Composable
private fun CheckLine(label: String, n: Long, bold: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = Ink, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f), maxLines = 2)
        Text("%,d".format(Locale.GERMANY, n), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (bold) YellowDark else Ink)
    }
}
