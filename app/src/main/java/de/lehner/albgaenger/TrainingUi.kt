@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package de.lehner.albgaenger

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Startet das Training von überall (Heute, Training, Erinnerung). */
object TrainingRun {
    var open by mutableStateOf(false)
    var test by mutableStateOf(false)
    var exercises by mutableStateOf(listOf<String>())
    var tick by mutableIntStateOf(0)        // nach jedem gespeicherten Training hochzählen
    fun start(ids: List<String>, test: Boolean) { exercises = ids; this.test = test; open = true }
}

/** Einmal angestoßen: auf der Karte den Spaziergang-Countdown starten. */
object WalkStart { var requested by mutableStateOf(false) }

// ---------------------------------------------------------------- Reiter „Heute“
@Composable
fun TodayTab(store: Store, progress: Progress, onWalk: () -> Unit, onSleep: () -> Unit = {}, walks: List<Walk> = emptyList(), onBio: () -> Unit = {}, last: Walk? = null, onOpen: (String) -> Unit = {}, onStroller: (String, Int) -> Unit = { _, _ -> }, onBadges: () -> Unit = {}) {
    val c = LocalContext.current
    val now = java.time.LocalDateTime.now()
    val hello = when (now.hour) { in 5..10 -> "Guten Morgen"; in 11..17 -> "Hallo"; else -> "Guten Abend" }
    val name = store.profileName.ifBlank { "" }
    val sug = remember(TrainingRun.tick) { Training.suggest(c, store) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(start = edge(), end = edge(), top = 16.dp, bottom = 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HeroHeader(store, progress, walks, onBio, onMap = { Haptics.tick(c); onWalk() }, onSleep = onSleep)
            CheckInCard()
            InfoBoard(store, walks, progress)
            if (strollerBackfillDue(c, walks)) GlowButton("👶 Kinderwagen bei alten Touren nachtragen") { Backfill.open = true }
            YearReviewCard()
            TodayRings(store)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(Brush.verticalGradient(listOf(CardBg, Color(0xFFE3EEF0))))
                    .border(1.5.dp, Color(0xFFCDEFEA), RoundedCornerShape(32.dp)).padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EText("💡", fontSize = 20.sp)
                    EText("  Vorschlag für heute", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                }
                EText(sug.text, fontSize = 15.sp, color = Ink, modifier = Modifier.padding(vertical = 10.dp))
                if (sug.exercises.isNotEmpty()) BigButton(if (!Training.tested(c)) "▶  Einstufungstest starten" else "▶  Training starten", Color(0xFF00A396)) {
                    TrainingRun.start(sug.exercises, test = !Training.tested(c))
                }
            }
            if (last != null) Box(Modifier.clickable(remember { MutableInteractionSource() }, null) { onOpen(last.id) }) { LastWalkCard(store, last, onStroller) }
        }
    }
}

@Composable
fun BigButton(text: String, color: Color, onClick: () -> Unit) {
    GlowButton(text.replace("▶  ", "▶ "), height = 58.dp, onClick = onClick)
}

// ---------------------------------------------------------------- Reiter „Training“
@Composable
fun TrainingTab(store: Store) {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val t = tick + TrainingRun.tick
    val sessions = remember(t) { Training.sessions(c) }
    val trained = remember(t) { Training.daysTrained(c) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(start = edge(), end = edge(), top = 16.dp, bottom = 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var sel by remember { mutableStateOf("") }
            val form = remember(Form.tick) { Form.today(c) }
            val mon = LocalDate.now().with(DayOfWeek.MONDAY)
            val week = trained.count { it >= mon }
            val lastWeek = trained.count { it >= mon.minusDays(7) && it < mon }
            OverviewCard("Training", "💪", Color(0xFF8E44FF), trailing = { if (form != null) EText("Form ${form.score}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(formColor(form)).padding(horizontal = 11.dp, vertical = 6.dp)) }) {
                // T3: ein Satz, was heute dran ist
                val trainedToday = LocalDate.now() in trained
                val up = Training.exercises.firstOrNull { e -> sessions.lastOrNull { !it.test }?.results?.any { it.exercise == e.id && it.success } == true }
                EText(when {
                    trainedToday -> "Heute schon trainiert ✓ – stark! Jetzt darf der Körper aufbauen."
                    form?.ill == true -> "🤧 Heute kein Training – dein Körper kämpft vermutlich gegen einen Infekt."
                    form != null && form.score < 45 -> "Heute lieber locker: nur Dehnen oder eine leichte Runde."
                    form != null && form.score >= 75 -> "Heute ist Kraft-Tag – Topform, gern eine Stufe höher" + (up?.let { " bei ${it.name}." } ?: ".")
                    week >= 3 -> "Wochenziel geschafft! Ein Bonus-Training geht immer."
                    else -> "Heute ist ein guter Tag für deine Kraft-Runde – ca. ${Training.exercises.size * 4} Minuten."
                }, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 24.sp)
                // Wochentage
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    (0 until 7).forEach { i ->
                        val d = mon.plusDays(i.toLong()); val done = d in trained; val today = d == LocalDate.now()
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(if (done) Color(0xFF8E44FF) else if (today) Neon else Color.White.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center) { EText(if (done) "✓" else if (today) "●" else "", fontSize = 12.sp, color = if (today && !done) Ink else Color.White, fontWeight = FontWeight.Bold) }
                            EText(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2), fontSize = 10.sp, color = Color(0xFFB9B3E6), modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                // T2: Bento – groß die stärkste Veränderung
                val ups = sessions.filter { !it.test && it.start > System.currentTimeMillis() - 30 * 86_400_000L }.sumOf { it.levelUps.size }
                val cells = buildList {
                    add(Cell("week", "🏋️", "Diese Woche", "$week von 3", "", Neon, (week - lastWeek) / 1.0,
                        if (week > lastWeek) "${week - lastWeek} mehr als letzte Woche" else if (week < lastWeek) "${lastWeek - week} weniger als letzte Woche" else "wie letzte Woche", week >= lastWeek))
                    Training.exercises.forEach { e ->
                        val lv = Training.level(c, e.id).coerceIn(0, e.levels.lastIndex)
                        val upNow = sessions.lastOrNull { !it.test }?.levelUps?.any { it.startsWith(e.name) } == true
                        add(Cell("ex_${e.id}", e.icon, e.name, "St. ${lv + 1}", "", Color(e.color), if (upNow) 1.3 else 0.0, if (upNow) "Neue Stufe: ${e.levels[lv].name}!" else e.levels[lv].name, true))
                    }
                    add(Cell("hist", "🎉", "Aufstiege", "$ups", "", Color(0xFFFF8A3D), 0.0, "in 30 Tagen", true))
                    add(Cell("hist", "📜", "Verlauf", "${sessions.count { !it.test }}", "Einh.", Color(0xFF2E9BFF), 0.0, "Trainings gesamt", true))
                }
                BentoGrid(cells, "week") { k -> Haptics.tick(c); sel = if (sel == k) "" else k }
                Spacer(Modifier.height(12.dp))
                BigButton("▶  Training starten · ca. ${Training.exercises.size * 4} Min.", Color(0xFF00A396)) {
                    TrainingRun.start(Training.exercises.map { it.id }, test = !Training.tested(c))
                }
            }
            // Details zum angetippten Feld
            Training.exercises.firstOrNull { sel == "ex_${it.id}" }?.let { e -> ExerciseCard(e) { tick++ } }
            if (sel == "week" || sel == "hist") Unit
            if (!Training.tested(c)) Card(Color(0xFFFFF6DC)) {
                EText("🎯  Einstufungstest", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                EText("Einmal pro Übung so viele saubere Wiederholungen wie möglich (beim Plank so lange wie möglich). Danach weiß die App, auf welcher Stufe du startest. Dauert etwa 6 Minuten.",
                    fontSize = 14.sp, color = Ink, modifier = Modifier.padding(vertical = 8.dp))
                BigButton("▶  Test starten", Color(0xFF8E44FF)) { TrainingRun.start(Training.exercises.map { it.id }, test = true) }
            }
            if (Training.tested(c)) EText("Einstufungstest wiederholen", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BlueDark,
                modifier = Modifier.clickable { TrainingRun.start(Training.exercises.map { it.id }, test = true) }.padding(4.dp))
            if ((sel == "hist" || sel == "week") && sessions.any { !it.test }) {
                EText("Letzte Trainings", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 6.dp))
                sessions.filter { !it.test }.takeLast(6).reversed().forEach { s ->
                    Card {
                        val d = Instant.ofEpochMilli(s.start).atZone(ZoneId.systemDefault())
                        EText(d.format(DateTimeFormatter.ofPattern("EEEE, d. MMM · HH:mm", Locale.GERMANY)), fontSize = 13.sp, color = Muted)
                        s.results.forEach { r ->
                            val e = Training.ex(r.exercise)
                            EText("${e.icon} ${e.name} · ${e.levels[r.level].name}: " + r.values.joinToString(" / ") { if (e.timed) "$it s" else "$it" } + if (r.success) "  ✓" else "",
                                fontSize = 14.sp, color = Ink, modifier = Modifier.padding(top = 3.dp))
                        }
                        s.levelUps.forEach { EText("🎉 Neue Stufe – $it", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GreenDark, modifier = Modifier.padding(top = 3.dp)) }
                    }
                }
            }
            EText("Bei Schmerzen in Gelenken oder Rücken aufhören und eine Stufe leichter machen.", fontSize = 12.sp, color = Muted)
        }
    }
}

@Composable
private fun ExerciseCard(e: Training.Exercise, onChange: () -> Unit) {
    val c = LocalContext.current
    var lvl by remember { mutableIntStateOf(Training.level(c, e.id)) }
    val ok = Training.okCount(c, e.id)
    val col = Color(e.color)
    LaunchedEffect(TrainingRun.tick) { lvl = Training.level(c, e.id) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(col.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { EText(e.icon, fontSize = 24.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                EText(e.name, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                EText("Stufe ${lvl + 1} von ${e.levels.size} · ${e.levels[lvl].name}", fontSize = 13.sp, color = Muted)
            }
            EText("${Training.SETS} × ${e.levels[lvl].target}${if (e.timed) " s" else ""}", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = androidx.compose.ui.graphics.lerp(col, Ink, 0.15f))
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            e.levels.indices.forEach { i -> Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(8.dp)).background(if (i <= lvl) col else Track)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            EText(if (lvl == e.levels.size - 1) "Höchste Stufe erreicht 💪" else if (ok == 1) "Noch 1 gutes Training bis zur nächsten Stufe" else "Noch 2 gute Trainings bis zur nächsten Stufe",
                fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f))
            if (lvl > 0) EText("‹ leichter", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = BlueDark,
                modifier = Modifier.clickable { Training.setLevel(c, e.id, lvl - 1); lvl--; onChange() }.padding(horizontal = 6.dp, vertical = 4.dp))
            if (lvl < e.levels.size - 1) EText("schwerer ›", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = BlueDark,
                modifier = Modifier.clickable { Training.setLevel(c, e.id, lvl + 1); lvl++; onChange() }.padding(horizontal = 6.dp, vertical = 4.dp))
        }
        EText(e.levels[lvl].tip, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
    }
}

// ---------------------------------------------------------------- Training läuft
private enum class Phase { COUNT, WORK, PAUSE, DONE }

@Composable
fun TrainingRunner(store: Store) {
    val c = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val test = TrainingRun.test
    val ids = TrainingRun.exercises
    val sets = if (test) 1 else Training.SETS
    // Ablauf: jede Übung mit ihren Sätzen
    val steps = remember { ids.flatMap { id -> (0 until sets).map { id to it } } }
    val levels = remember { ids.associateWith { if (test) Training.ex(it).testLevel else Training.level(c, it) } }
    val values = remember { mutableStateListOf<Int>() }
    var idx by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf(Phase.COUNT) }
    var count by remember { mutableIntStateOf(3) }
    var reps by remember { mutableIntStateOf(0) }
    var secs by remember { mutableIntStateOf(0) }
    var pause by remember { mutableIntStateOf(Training.PAUSE_S) }
    var running by remember { mutableStateOf(false) }
    var ups by remember { mutableStateOf(listOf<String>()) }
    val started = remember { System.currentTimeMillis() }
    var confirmQuit by remember { mutableStateOf(false) }

    val (exId, setNo) = steps.getOrElse(idx) { steps.last() }
    val e = Training.ex(exId)
    val lvl = levels[exId] ?: 0
    val target = e.levels[lvl].target

    fun finishAll() {
        val results = ids.map { id ->
            val ex = Training.ex(id); val l = levels[id] ?: 0
            val v = steps.indices.filter { steps[it].first == id }.map { values.getOrElse(it) { 0 } }
            Training.SetResult(id, l, v, !test && v.size == sets && v.all { it >= ex.levels[l].target })
        }
        ups = Training.save(c, started, results, test)
        TrainingRun.tick++
        phase = Phase.DONE
    }
    fun record(v: Int) {
        values.add(v)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (idx >= steps.size - 1) finishAll() else { pause = if (test) 45 else Training.PAUSE_S; phase = Phase.PAUSE }
    }
    fun next() { idx++; reps = 0; secs = if (Training.ex(steps[idx].first).timed && !test) Training.ex(steps[idx].first).levels[levels[steps[idx].first] ?: 0].target else 0; running = false; phase = Phase.COUNT; count = 3 }

    // Countdown vor jedem Satz
    LaunchedEffect(phase, idx) {
        if (phase == Phase.COUNT) {
            if (idx == 0) secs = if (e.timed && !test) target else 0
            for (i in 3 downTo 1) { count = i; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); delay(900) }
            phase = Phase.WORK; running = e.timed
        }
    }
    // Timer für Plank (runter beim Training, hoch beim Test)
    LaunchedEffect(phase, running, idx) {
        while (phase == Phase.WORK && running && e.timed) {
            delay(1000)
            if (test) secs++ else {
                secs--
                if (secs <= 0) { running = false; record(target); break }
            }
        }
    }
    // Pause
    LaunchedEffect(phase, idx) {
        while (phase == Phase.PAUSE && pause > 0) { delay(1000); pause-- }
        if (phase == Phase.PAUSE && pause <= 0) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); next() }
    }

    Box(Modifier.fillMaxSize().background(CardBg).clickable(remember { MutableInteractionSource() }, null) {}) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Kopf
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EText("✕", fontSize = 22.sp, color = Muted, modifier = Modifier.clickable { if (phase == Phase.DONE) TrainingRun.open = false else confirmQuit = true }.padding(8.dp))
                    EText(if (phase == Phase.DONE) "Geschafft" else (if (test) "Test · " else "") + "${e.name} · Satz ${setNo + 1} von $sets",
                        fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                    Spacer(Modifier.width(38.dp))
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    steps.indices.forEach { i -> Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(6.dp)).background(if (i < idx || phase == Phase.DONE || (i == idx && phase == Phase.PAUSE)) Color(e.color) else Track)) }
                }
                when (phase) {
                    Phase.COUNT -> {
                        Figure(e.id, lvl, Modifier.fillMaxWidth().height(220.dp))
                        EText(e.levels[lvl].name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Muted, modifier = Modifier.padding(top = 14.dp))
                        EText("$count", fontSize = 120.sp, fontWeight = FontWeight.ExtraBold, color = Color(e.color))
                        EText("Gleich geht's los …", fontSize = 16.sp, color = Muted)
                        EText(e.levels[lvl].tip, fontSize = 14.sp, color = Ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
                    }
                    Phase.WORK -> {
                        Figure(e.id, lvl, Modifier.fillMaxWidth().height(220.dp))
                        EText((if (test) "Teststufe · " else "Stufe ${lvl + 1} · ") + e.levels[lvl].name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Muted, modifier = Modifier.padding(top = 14.dp))
                        if (!e.timed) {
                            EText("$reps", fontSize = 120.sp, fontWeight = FontWeight.ExtraBold, color = Color(e.color),
                                modifier = Modifier.clickable(remember { MutableInteractionSource() }, null) { reps++; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) })
                            EText(if (test) "so viele wie sauber gehen" else "von $target Wiederholungen · Zahl antippen zum Zählen", fontSize = 15.sp, color = Muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 16.dp)) {
                                CircleKey("−", Color(0xFFF1F3F4), Ink) { if (reps > 0) reps-- }
                                CircleKey("+", Color(e.color), Color.White) { reps++; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            }
                            Spacer(Modifier.height(18.dp))
                            BigButton(if (test) "Fertig ✓" else "Satz geschafft ✓", Color(0xFF00C2A8)) { record(reps) }
                        } else {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 10.dp)) {
                                val f = if (test) (secs % 60) / 60f else secs / target.toFloat()
                                RingTimer(f, Color(e.color))
                                EText(if (secs >= 60) "%d:%02d".format(secs / 60, secs % 60) else "$secs", fontSize = 64.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                            }
                            EText(if (test) "So lange halten, wie es sauber geht" else "Sekunden halten", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
                            Spacer(Modifier.height(18.dp))
                            BigButton(if (test) "Stopp ✓" else "Vorzeitig beenden", if (test) Color(0xFF00C2A8) else Color(0xFF9AA0A6)) {
                                running = false; record(if (test) secs else target - secs)
                            }
                        }
                        EText(e.levels[lvl].tip, fontSize = 13.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                    }
                    Phase.PAUSE -> {
                        EText("PAUSE", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Muted, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 20.dp))
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 14.dp)) {
                            RingTimer(pause / (if (test) 45f else Training.PAUSE_S.toFloat()), Color(0xFF00C2A8))
                            EText("%d:%02d".format(pause / 60, pause % 60), fontSize = 58.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                        }
                        val (nId, nSet) = steps[idx + 1]
                        val ne = Training.ex(nId); val nl = levels[nId] ?: 0
                        EText("Als Nächstes: ${ne.name}" + (if (test) "" else " · Satz ${nSet + 1} · ${ne.levels[nl].target}${if (ne.timed) " s" else " ×"}"),
                            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(top = 14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 16.dp)) {
                            Pressable({ pause += 15 }, Modifier.gloss(Color(0xFFF1F3F4), Ink, radius = 999.dp)) {
                                EText("+15 s", fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                            }
                            Pressable({ next() }, Modifier.gloss(Color(0xFF00A396), Color(0xFF00A396), radius = 999.dp)) {
                                EText("Weiter", fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.padding(horizontal = 26.dp, vertical = 12.dp))
                            }
                        }
                    }
                    Phase.DONE -> Summary(test, ids, levels, steps, values, ups, started)
                }
            }
        }
    }
    if (confirmQuit) PadSheet({ confirmQuit = false }) {
        EText("Training abbrechen?", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        EText("Bisher geschaffte Sätze werden nicht gespeichert.", fontSize = 14.sp, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pressable({ confirmQuit = false }, Modifier.weight(1f).gloss(Color(0xFFF1F3F4), Ink, radius = 999.dp)) {
                EText("Weitermachen", fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(vertical = 14.dp))
            }
            Pressable({ confirmQuit = false; TrainingRun.open = false }, Modifier.weight(1f).gloss(Red, Red, radius = 999.dp)) {
                EText("Abbrechen", fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.padding(vertical = 14.dp))
            }
        }
    }
}

@Composable
private fun Summary(test: Boolean, ids: List<String>, levels: Map<String, Int>, steps: List<Pair<String, Int>>, values: List<Int>, ups: List<String>, started: Long) {
    val c = LocalContext.current
    val mins = ((System.currentTimeMillis() - started) / 60000).coerceAtLeast(1)
    EText("🎉", fontSize = 64.sp, modifier = Modifier.padding(top = 20.dp))
    EText(if (test) "Test geschafft!" else "Training geschafft!", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
    Spacer(Modifier.height(14.dp))
    if (test) {
        ids.forEach { id ->
            val e = Training.ex(id); val l = Training.level(c, id)
            Card(Color(0xFFF6F7F9)) {
                EText("${e.icon}  ${e.name}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                EText("Du startest mit Stufe ${l + 1}: ${e.levels[l].name} · ${Training.SETS} × ${e.levels[l].target}${if (e.timed) " s" else ""}", fontSize = 14.sp, color = Ink)
            }
            Spacer(Modifier.height(8.dp))
        }
    } else {
        if (ups.isNotEmpty()) Card(Color(0xFFFFF2C8)) {
            EText("Neue Stufe!", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            ups.forEach { EText("⬆️  $it", fontSize = 15.sp, color = Ink, modifier = Modifier.padding(top = 3.dp)) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("+${Training.POINTS + ups.size * Training.LEVEL_UP_POINTS}", "Punkte", YellowTint, YellowDark, Modifier.weight(1f))
            Tile("$mins Min.", "Dauer", BlueTint, BlueDark, Modifier.weight(1f))
            Tile("${steps.indices.filter { !Training.ex(steps[it].first).timed }.sumOf { values.getOrElse(it) { 0 } }}", "Wdh. gesamt", GreenTint, GreenDark, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        ids.forEach { id ->
            val e = Training.ex(id); val l = levels[id] ?: 0
            val v = steps.indices.filter { steps[it].first == id }.map { values.getOrElse(it) { 0 } }
            val ok = v.all { it >= e.levels[l].target }
            EText("${e.icon} ${e.name}: " + v.joinToString(" / ") { if (e.timed) "$it s" else "$it" } + if (ok) "  ✓ alle geschafft" else "",
                fontSize = 15.sp, color = Ink, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp))
        }
    }
    Spacer(Modifier.height(18.dp))
    BigButton("Fertig", Color(0xFF00A396)) { TrainingRun.open = false }
}

@Composable
private fun CircleKey(t: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Pressable(onClick, Modifier.size(72.dp).gloss(bg, if (bg == Color(0xFFF1F3F4)) Ink else bg, radius = 36.dp)) {
        EText(t, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

@Composable
private fun RingTimer(f: Float, col: Color) {
    Canvas(Modifier.size(220.dp)) {
        val sw = 18.dp.toPx(); val inset = sw / 2
        val box = Size(size.width - sw, size.height - sw)
        drawArc(Track, 0f, 360f, false, Offset(inset, inset), box, style = Stroke(sw))
        drawArc(col, -90f, 360f * f.coerceIn(0.005f, 1f), false, Offset(inset, inset), box, style = Stroke(sw, cap = StrokeCap.Round))
    }
}

// ---------------------------------------------------------------- Übungsbild (bewegte Strichfigur)
@Composable
fun Figure(id: String, level: Int, modifier: Modifier) {
    val anim = rememberInfiniteTransition(label = "fig")
    val k by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "k")
    val col = Color(Training.ex(id).color)
    Box(modifier.clip(RoundedCornerShape(28.dp)).background(col.copy(alpha = 0.08f))) {
        Canvas(Modifier.fillMaxSize().padding(16.dp)) {
            val w = size.width; val h = size.height
            val floor = h * 0.92f
            drawLine(Color(0xFFDADCE0), Offset(0f, floor), Offset(w, floor), 3.dp.toPx())
            val sw = 9.dp.toPx()
            fun limb(a: Offset, b: Offset) = drawLine(col, a, b, sw, cap = StrokeCap.Round)
            fun head(p: Offset) = drawCircle(col, 15.dp.toPx(), p)
            when (id) {
                "push" -> pushFigure(level, k, w, h, floor, ::limb, ::head)
                "plank" -> plankFigure(level, k, w, h, floor, ::limb, ::head)
                else -> squatFigure(level, k, w, h, floor, ::limb, ::head)
            }
        }
    }
}

private fun DrawScope.pushFigure(level: Int, k: Float, w: Float, h: Float, floor: Float, limb: (Offset, Offset) -> Unit, head: (Offset) -> Unit) {
    val feet = Offset(w * 0.18f, floor)
    when (level) {
        0 -> { // Wand
            drawRect(Color(0xFFBDC1C6), Offset(w * 0.78f, 0f), Size(w * 0.05f, floor))
            val hand = Offset(w * 0.77f, h * 0.38f)
            val shoulder = Offset(w * (0.62f + 0.06f * k), h * 0.34f)
            limb(feet.copy(x = w * 0.4f), shoulder); limb(shoulder, Offset((shoulder.x + hand.x) / 2, h * (0.42f - 0.04f * k))); limb(Offset((shoulder.x + hand.x) / 2, h * (0.42f - 0.04f * k)), hand)
            head(Offset(shoulder.x + 14f, shoulder.y - 34f))
        }
        1 -> { // Tischkante
            drawRect(Color(0xFFBDC1C6), Offset(w * 0.68f, h * 0.46f), Size(w * 0.3f, 10f))
            drawRect(Color(0xFFBDC1C6), Offset(w * 0.7f, h * 0.46f), Size(10f, floor - h * 0.46f))
            drawRect(Color(0xFFBDC1C6), Offset(w * 0.94f, h * 0.46f), Size(10f, floor - h * 0.46f))
            val hand = Offset(w * 0.72f, h * 0.46f)
            val shoulder = Offset(w * (0.62f + 0.03f * k), h * (0.34f + 0.1f * k))
            limb(feet, shoulder); limb(shoulder, hand)
            head(Offset(shoulder.x + 22f, shoulder.y - 22f))
        }
        else -> { // Boden (Knie bei Stufe 3)
            val y = floor - h * (0.32f - 0.18f * k)
            val shoulder = Offset(w * 0.7f, y)
            val hand = Offset(w * 0.72f, floor)
            val start = if (level == 2) Offset(w * 0.32f, floor) else feet
            if (level == 2) limb(Offset(w * 0.14f, floor - 30f), start)
            limb(start, shoulder); limb(shoulder, Offset(w * 0.68f, (y + floor) / 2)); limb(Offset(w * 0.68f, (y + floor) / 2), hand)
            if (level == 5) limb(shoulder, Offset(w * 0.92f, floor))
            head(Offset(shoulder.x + 30f, shoulder.y - 10f))
        }
    }
}

private fun DrawScope.plankFigure(level: Int, k: Float, w: Float, h: Float, floor: Float, limb: (Offset, Offset) -> Unit, head: (Offset) -> Unit) {
    val elbow = Offset(w * 0.72f, floor); val shoulder = Offset(w * 0.72f, floor - h * 0.26f)
    val hand = Offset(w * 0.86f, floor)
    limb(elbow, shoulder); limb(elbow, hand)
    val back = if (level == 0) Offset(w * 0.36f, floor) else Offset(w * 0.12f, floor)
    if (level == 0) limb(Offset(w * 0.16f, floor - 28f), back)
    limb(back, shoulder)
    if (level == 5) limb(Offset(w * 0.3f, floor - h * 0.17f), Offset(w * 0.08f, floor - h * (0.17f + 0.15f * k)))
    head(Offset(shoulder.x + 30f, shoulder.y - 8f))
    // Sekunden-Puls: kleine Glanzpunkte über dem Rücken
    drawCircle(Color.White.copy(alpha = 0.6f * k), 6f, Offset((back.x + shoulder.x) / 2, (back.y + shoulder.y) / 2 - 24f))
}

private fun DrawScope.squatFigure(level: Int, k: Float, w: Float, h: Float, floor: Float, limb: (Offset, Offset) -> Unit, head: (Offset) -> Unit) {
    if (level <= 1) {
        val seat = if (level == 0) floor - h * 0.42f else floor - h * 0.34f
        drawRect(Color(0xFFBDC1C6), Offset(w * 0.22f, seat), Size(w * 0.2f, 10f))
        drawRect(Color(0xFFBDC1C6), Offset(w * 0.22f, seat - h * 0.3f), Size(10f, h * 0.3f))
        drawRect(Color(0xFFBDC1C6), Offset(w * 0.24f, seat), Size(8f, floor - seat))
        drawRect(Color(0xFFBDC1C6), Offset(w * 0.39f, seat), Size(8f, floor - seat))
    }
    val depth = when (level) { 0 -> 0.2f; 1 -> 0.26f; 2 -> 0.28f; 3 -> 0.36f; else -> 0.3f }
    val jump = if (level == 5) -h * 0.12f * (1 - k) else 0f
    val hip = Offset(w * (0.4f + 0.05f * k), floor - h * (0.62f - depth * k) + jump)
    val knee = Offset(w * 0.58f, floor - h * 0.3f + jump * 0.5f)
    val foot = Offset(w * 0.52f, floor + jump * 0.2f)
    limb(foot, knee); limb(knee, hip)
    val shoulder = Offset(hip.x + w * 0.06f * k, hip.y - h * 0.3f)
    limb(hip, shoulder); limb(shoulder, Offset(shoulder.x + w * 0.18f, shoulder.y + h * 0.06f))
    if (level == 4) { limb(hip, Offset(w * 0.24f, floor - h * 0.12f)); limb(Offset(w * 0.24f, floor - h * 0.12f), Offset(w * 0.16f, floor)) }
    head(Offset(shoulder.x + 6f, shoulder.y - 34f))
}

// ---------------------------------------------------------------- Kopf der Startseite (Vorschlag B1)
/** Ein Wert in der Übersicht: wie stark er heute von deinem Normalwert abweicht (für die große Kachel). */
data class Cell(val key: String, val icon: String, val name: String, val value: String, val unit: String, val col: Color,
                        val dev: Double, val sentence: String, val good: Boolean, val progress: Float? = null, val live: Boolean = false)

/** Startseite D5: Hallo-Banner mit Bento-Raster. Groß ist immer der Wert mit der stärksten Veränderung. */
@Composable
fun HeroHeader(store: Store, progress: Progress, walks: List<Walk>, onBio: () -> Unit = {}, onMap: (() -> Unit)? = null, onSleep: () -> Unit = {}) {
    var expand by remember { mutableStateOf("") }
    fun toggle(k: String) { expand = if (expand == k) "" else k }
    val c = LocalContext.current
    val t = StepsLive.tick
    val today = LocalDate.now()
    val hour = java.time.LocalTime.now().hour
    val hello = when (hour) { in 5..10 -> "Morgen,"; in 11..17 -> "Hallo,"; else -> "Abend," }
    val first = store.profileName.trim().substringBefore(' ')
    val steps = remember(t) { store.stepsOn(today) }
    val goal = store.goalOn(today)
    val left = (goal - steps).coerceAtLeast(0)
    val streak = remember(t, walks) { store.streak(walks) }
    val level = Points.level(progress.points)
    // Live-Daten: Puls, Ruhepuls, Tagesform
    var hrNow by remember { mutableStateOf<Int?>(null) }
    var rest by remember { mutableStateOf<Map<LocalDate, Long>>(emptyMap()) }
    LaunchedEffect(Unit) {
        val h = Health(c, store)
        try { Form.refresh(c, store) } catch (_: Exception) { }
        val hc = try { h.restingHeartRate(35).ifEmpty { h.dailyMinHeartRate(35) } } catch (_: Exception) { emptyMap() }
        // eigene Nachtwerte vom Band gewinnen (genauer als ein einzelner Tiefstwert)
        rest = hc + kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { (0..34).mapNotNull { d -> today.minusDays(d.toLong()).let { day -> HrLog.nightRest(c, day)?.let { day to it } } }.toMap() }
        while (true) { hrNow = try { h.hrToday().lastOrNull()?.second } catch (_: Exception) { null }; kotlinx.coroutines.delay(60_000) }
    }
    // Live-Puls vom Band, solange die App im Vordergrund ist
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(life) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_START && HrSensor.saved(c) != null) { HrService.ensure(c); HrSensor.connect(c) }
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP && Live.since == 0L) HrSensor.disconnect()
        }
        life.addObserver(obs)
        if (HrSensor.saved(c) != null) HrSensor.connect(c)
        onDispose { life.removeObserver(obs); if (Live.since == 0L) HrSensor.disconnect() }
    }
    val liveHr = HrSensor.live()
    val form = remember(Form.tick) { Form.today(c) }
    LaunchedEffect(Unit) { Hrv.load(c, store) }
    // Kalorien heute: Verbrauch aus Puls/Schritten, Gegessenes aus der Familien-App
    var kcal by remember { mutableStateOf<Pair<Energy.Burn, Int?>?>(null) }
    LaunchedEffect(Energy.tick) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { try { Energy.calibrate(c, store, walks) } catch (_: Exception) { } }
        try { Lehners.sync(c, store) } catch (_: Exception) { } // Essen + Gewichte für die Wiege-Prognose
        try { if (System.currentTimeMillis() - WhoopApi.lastSync(c) > 30 * 60_000L) WhoopApi.sync(c) } catch (_: Exception) { }
        while (true) {
            val hc = try { Health(c, store).hrToday() } catch (_: Exception) { emptyList() }
            val b = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Energy.day(c, store, today, hc) }
            kcal = b to (FamilyFood.cached(c, today))
            val e = FamilyFood.fetch(c, store, today)
            kcal = b to e
            kotlinx.coroutines.delay(5 * 60_000)
        }
    }
    val cells = remember(t, walks, Form.tick, hrNow, rest, WeighCoach.tick, liveHr, Hrv.data, kcal) {
        val out = mutableListOf<Cell>()
        // Schritte: gegen deinen Schnitt zur gleichen Tageszeit
        val avg = (1..7).map { store.stepsOn(today.minusDays(it.toLong())) }.average().coerceAtLeast(1.0)
        val frac = ((java.time.LocalTime.now().toSecondOfDay() / 3600.0 - 6) / 16).coerceIn(0.1, 1.0)
        val sDev = (steps - avg * frac) / (avg * 0.5)
        out += Cell("steps", "👟", "Schritte", "%,d".format(Locale.GERMANY, steps), "", Neon, sDev,
            if (left > 0) "noch %,d · Ziel %,d".format(Locale.GERMANY, left, goal) else "Ziel geschafft! +%,d".format(Locale.GERMANY, steps - goal),
            sDev >= 0, (steps.toFloat() / goal).coerceIn(0f, 1f))
        form?.let { f ->
            out += Cell("form", "⚡", "Form", "${f.score}", "", formColor(f), (f.score - 65) / 18.0, f.label, f.score >= 55 && !f.ill)
        }
        val rNow = rest[today] ?: rest[today.minusDays(1)]
        val rBase = rest.filterKeys { it < today.minusDays(1) }.values.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
        val pDev = if (rNow != null && rBase != null) (rNow - rBase) / 4.0 else 0.0
        if (liveHr != null || hrNow != null || rNow != null) out += Cell("pulse", "❤️", "Puls", (liveHr ?: hrNow ?: rNow)?.toString() ?: "–", if (liveHr != null) "live" else "bpm", Color(0xFFFF4FB0), pDev,
            if (rNow != null && rBase != null) "Ruhe $rNow · ${if (rNow <= rBase) "${rNow - rBase}" else "+${rNow - rBase}"} zu normal" else "aktuell", pDev <= 0, live = liveHr != null)
        val nights = Sleep.nights(c)
        nights.lastOrNull { it.date == today }?.let { n ->
            val base = nights.filter { it.date < today }.takeLast(7).map { it.asleep }.let { if (it.isEmpty()) n.asleep.toDouble() else it.average() }
            val d = (n.asleep - base) / 60.0
            out += Cell("sleep", "🌙", "Schlaf", "${n.asleep / 60}:${(n.asleep % 60).toString().padStart(2, '0')}", if (d >= 0.25) "↑" else if (d <= -0.25) "↓" else "",
                Color(0xFFFF8A3D), d, if (kotlin.math.abs(d) < 0.25) "wie immer" else "%+d Min. zu sonst".format((d * 60).roundToInt()), d >= 0)
        }
        val bio = BioAge.cached(c)
        bio.lastOrNull()?.let { (_, v) ->
            val old = bio.firstOrNull()?.second ?: v
            out += Cell("bio", "🧬", "Bio-Alter", "%.1f".format(Locale.GERMANY, v), "", Color(0xFFC9A7FF), (old - v) / 0.5,
                if (kotlin.math.abs(old - v) < 0.1) "stabil" else "%.1f %s in 30 Tagen".format(Locale.GERMANY, kotlin.math.abs(old - v), if (v < old) "jünger" else "älter"), v <= old)
        }
        Hrv.last()?.let { (_, v) ->
            val p = Hrv.pct()
            out += Cell("hrv", "〰️", "HRV", "${v.roundToInt()}", "ms", Neon, if (p != null && p >= 8) p / 8.0 else 0.0,
                p?.let { if (it >= 8) "$it % über normal – super erholt! 🚀" else if (it <= -8) "${-it} % unter normal" else "im Normalbereich" } ?: "letzte Nacht", (p ?: 0) > -8)
        }
        kcal?.let { (b, e) ->
            val f = { n: Int -> "%,d".format(Locale.GERMANY, n) }
            if (e != null) {
                val bal = e - b.total
                out += Cell("kcal", "🔥", "Kalorien", (if (bal > 0) "+" else "−") + f(kotlin.math.abs(bal)), "kcal", Color(0xFFFF8A3D), 0.0,
                    "${f(b.total)} verbraucht · ${f(e)} gegessen", bal <= 0)
            } else out += Cell("kcal", "🔥", "Kalorien", f(b.total), "kcal", Color(0xFFFF8A3D), 0.0, "verbraucht bis jetzt", true)
        }
        val ws = store.weights
        ws.lastOrNull()?.let { w ->
            val prev = ws.getOrNull(ws.size - 2)
            val d = if (prev != null) w.kg - prev.kg else 0.0
            out += Cell("weight", "⚖️", "Gewicht", "%.1f".format(Locale.GERMANY, w.kg), "", Color(0xFF7BD88F), -d / 1.0,
                if (prev != null) "%+.1f kg zum letzten Wiegen".format(Locale.GERMANY, d) else "Startgewicht", d <= 0)
        }
        out
    }
    // Groß: stärkste Veränderung (bei kaum Bewegung bleiben die Schritte groß)
    val big = cells.maxByOrNull { kotlin.math.abs(it.dev) }?.takeIf { kotlin.math.abs(it.dev) >= 0.6 } ?: cells.first()
    val small = cells.filter { it !== big }
    fun tap(k: String) {
        Haptics.tick(c)
        when (k) {
            "steps" -> MetricNav.open = "steps"
            "form", "pulse", "kcal" -> toggle(k)
            "sleep" -> onSleep()
            "bio" -> onBio()
            "weight" -> StartNav.tab = 7
            "hrv" -> { StatsNav.seg = 8; StartNav.tab = 4 }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Titel, Level, Serie
        var pickTitle by remember { mutableStateOf(false) }
        val title = remember(Collection.tick) { Titles.selected(c) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EText(title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Purple).clickable { pickTitle = true }.padding(horizontal = 12.dp, vertical = 6.dp))
            EText("Level $level ›", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = InkDark, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable { Haptics.tick(c); MetricNav.level = true }.padding(horizontal = 12.dp, vertical = 6.dp))
            Row(Modifier.clip(RoundedCornerShape(99.dp)).background(InkDark)
                .clickable { Haptics.tick(c); toggle("streak") }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                LineIcon("flame", Color(0xFFFFB36B), 15.dp); EText(" $streak Tage", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFFB36B), maxLines = 1)
            }
        }
        if (pickTitle) TitleDialog(store, walks, progress) { pickTitle = false }
        // Kacheln: alles auf einen Blick, die stärkste Veränderung leuchtet
        val order = listOf("form", "steps", "pulse", "hrv", "sleep", "weight", "bio", "kcal")
        val icons = mapOf("form" to "bolt", "steps" to "steps", "pulse" to "heart", "hrv" to "wave", "sleep" to "moon", "weight" to "scale", "bio" to "dna", "kcal" to "flame")
        val sorted = cells.sortedBy { order.indexOf(it.key) }
        val full = remember(Form.tick, walks) { Load.hoursToFull(store) }
        sorted.chunked(2).forEach { row ->
            TileRow {
                row.forEach { cell ->
                    val isForm = cell.key == "form"
                    val badge = when {
                        cell.key == "pulse" && (HrSensor.batteryKnown(c) ?: 100) < 20 -> Badge("AKKU ${HrSensor.batteryKnown(c)} %", Alert, Color.White)
                        cell.key == "pulse" && cell.live -> Badge("LIVE", Alert, Color.White)
                        isForm -> Badge(if (cell.good) "GUT" else "KNAPP", if (cell.good) Good else Warn)
                        cell.key == "steps" && cell.progress != null && cell.progress >= 1f -> Badge("ZIEL", Good)
                        else -> null
                    }
                    MTile(icons[cell.key] ?: "bolt", cell.col, if (isForm) "Erholung" else cell.name, cell.value + if (isForm) " %" else "",
                        if (isForm) "" else cell.unit, badge,
                        if (isForm) (if (full > 0) "voll erholt in $full h" else "voll erholt") else cell.sentence,
                        Modifier.weight(1f), highlight = cell === big && kotlin.math.abs(cell.dev) >= 0.6,
                        chip = if (isForm) remember(WhoopApi.tick) { (WhoopApi.get(c, today) ?: WhoopApi.get(c, today.minusDays(1)))?.recovery?.let { "WHOOP $it %" } } else null,
                        viz = cell.progress?.let { p -> { ProgressLine(p, cell.col) } } ?: if (isForm) ({ ProgressLine(cell.value.toFloatOrNull()?.div(100f) ?: 0f, cell.col) }) else null) { tap(cell.key) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            // Details direkt unter der angetippten Kachel aufklappen
            val keys = row.map { it.key }
            androidx.compose.animation.AnimatedVisibility(expand == "form" && "form" in keys) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { TagesformCard(store); WhoopSignalsCard() } }
            androidx.compose.animation.AnimatedVisibility(expand == "pulse" && "pulse" in keys) { PulseCard(store) }
            androidx.compose.animation.AnimatedVisibility(expand == "kcal" && "kcal" in keys) { KcalCard(store) }
        }
        // Frühwarnung aus WHOOP-Atmung/Hauttemperatur
        val warn = remember(WhoopApi.tick) { WhoopSignals.warning(c) }
        warn?.let { w ->
            EText("⚠️ $w", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, lineHeight = 19.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFE1EF))
                    .border(1.dp, Alert, RoundedCornerShape(14.dp)).clickable { tap("form") }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        // Feiern: HRV mehrere Nächte über normal
        val hs = remember(Hrv.data) { Hrv.streakAbove() }
        if (big.key == "hrv" && hs >= 3) EText("Deine HRV ist seit $hs Nächten über normal – dein Körper steckt das Training gerade richtig gut weg.",
            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink, lineHeight = 19.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFDDF5E2))
                .border(1.dp, Good, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp))
    androidx.compose.animation.AnimatedVisibility(expand == "streak") { StreakQuickCard(store, walks) }

    }
}

@Composable
fun BentoBig(cell: Cell, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.08f))
        .border(1.dp, cell.col.copy(alpha = 0.5f), RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EText("${cell.icon} ${cell.name}", fontSize = 13.sp, color = Color(0xFFB9B3E6), modifier = Modifier.weight(1f), maxLines = 1)
            EText("›", fontSize = 14.sp, color = Color(0xFFB9B3E6))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            EText(cell.value, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = cell.col, maxLines = 1)
            if (cell.unit.isNotEmpty()) EText(" ${cell.unit}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB9B3E6), modifier = Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.weight(1f))
        cell.progress?.let { p ->
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(p).clip(RoundedCornerShape(99.dp)).background(cell.col))
            }
            Spacer(Modifier.height(5.dp))
        }
        EText((if (cell.key != "steps") (if (cell.good) "▲ " else "▼ ") else "") + cell.sentence, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = if (cell.key == "steps") Color(0xFFB9B3E6) else if (cell.good) Color(0xFF7BD88F) else Color(0xFFFF4FB0), maxLines = 2, lineHeight = 15.sp)
    }
}

@Composable
fun BentoSmall(cell: Cell, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f))
        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (cell.live) {
                val beat by androidx.compose.animation.core.rememberInfiniteTransition(label = "hb").animateFloat(1f, 1.35f,
                    androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween((60_000 / (cell.value.toIntOrNull() ?: 70).coerceIn(40, 200)) / 2),
                        androidx.compose.animation.core.RepeatMode.Reverse), label = "b")
                EText(cell.icon, fontSize = 11.sp, modifier = Modifier.graphicsLayer { scaleX = beat; scaleY = beat })
                EText(" ${cell.name}", fontSize = 11.sp, color = Color(0xFFB9B3E6), maxLines = 1)
                EText(" ● LIVE", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Neon, maxLines = 1)
            } else EText("${cell.icon} ${cell.name}", fontSize = 11.sp, color = Color(0xFFB9B3E6), maxLines = 1)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            EText(cell.value, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = cell.col, maxLines = 1)
            if (cell.unit.isNotEmpty() && cell.unit.length <= 3 && !cell.live) EText(" ${cell.unit}", fontSize = 11.sp, color = Color(0xFFB9B3E6), maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
        }
    }
}


