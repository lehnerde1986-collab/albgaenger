package de.lehner.albgaenger

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------- Kleines Info-Fenster beim Antippen

/** Weißes Info-Fenster über dem angetippten Element. Wegtippen schließt es. */
@Composable
fun InfoPopup(onDismiss: () -> Unit, offset: IntOffset = IntOffset(0, 0), alignment: Alignment = Alignment.TopCenter, content: @Composable ColumnScope.() -> Unit) {
    Popup(alignment = alignment, offset = offset, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.widthIn(max = 290.dp).shadow(14.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f))
                .clickable { onDismiss() }.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) { content() }
    }
}

@Composable fun PopTitle(t: String) = Text(t, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
@Composable fun PopLine(t: String, color: Color = Ink) = Text(t, fontSize = 13.sp, color = color, lineHeight = 18.sp)

/** Kurzinfo zu einem Tag (für Wochen-Berge und Tagesstreifen). */
@Composable
fun DayInfo(store: Store, walks: List<Walk>, d: LocalDate) {
    val c = LocalContext.current
    val zone = ZoneId.systemDefault()
    val steps = store.stepsOn(d); val goal = store.goalOn(d)
    val ws = walks.filter { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == d }
    val kg = store.weightAt(d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()) ?: 80.0
    val kcal = (steps * kg * 0.0005).roundToInt()
    val night = remember(d) { Sleep.nights(c).firstOrNull { it.date == d } }
    val wd = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.GERMANY)
    PopTitle("$wd, ${d.dayOfMonth}.${d.monthValue}.")
    if (d.isAfter(LocalDate.now())) { PopLine("Noch nicht dran.", Muted); return }
    PopLine("🚶 ${"%,d".format(Locale.GERMANY, steps)} Schritte · " + if (steps >= goal) "Ziel ✓" else "${(steps * 100 / goal.coerceAtLeast(1))} % vom Ziel")
    ws.forEach { w -> PopLine((if (w.running) "🏃 Lauf " else "🗺️ Tour ") + "%.1f km".format(Locale.GERMANY, w.km) + if (w.stroller == 1) " (Kinderwagen)" else "") }
    PopLine("🔥 ca. $kcal aktive kcal")
    if (night != null) PopLine("😴 ${night.asleep / 60} h %02d geschlafen".format(night.asleep % 60))
    WeighCoach.list(store).firstOrNull { WeighCoach.day(it.time) == d }?.let { PopLine("⚖️ Gewogen: %.1f kg".format(Locale.GERMANY, it.kg)) }
}

// ---------------------------------------------------------------- Neuigkeiten (für das Info-Board)

object News {
    data class Item(val time: Long, val icon: String, val title: String, val sub: String, val color: Long)
    private fun prefs(c: Context) = c.getSharedPreferences("news", 0)
    fun add(c: Context, icon: String, title: String, sub: String, color: Long) {
        val a = try { JSONArray(prefs(c).getString("list", "[]")) } catch (_: Exception) { JSONArray() }
        a.put(JSONObject().put("t", System.currentTimeMillis()).put("i", icon).put("h", title).put("s", sub).put("c", color))
        val keep = JSONArray(); (maxOf(0, a.length() - 20) until a.length()).forEach { keep.put(a.get(it)) }
        prefs(c).edit().putString("list", keep.toString()).apply()
    }
    fun recent(c: Context, days: Int = 4): List<Item> = try {
        val a = JSONArray(prefs(c).getString("list", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Item(it.getLong("t"), it.getString("i"), it.getString("h"), it.getString("s"), it.getLong("c")) }
            .filter { it.time >= System.currentTimeMillis() - days * 86_400_000L }.reversed()
    } catch (_: Exception) { emptyList() }
}

// ---------------------------------------------------------------- Info-Board auf der Startseite

@Composable
fun InfoBoard(store: Store, walks: List<Walk>, progress: Progress) {
    val c = LocalContext.current
    val t = StepsLive.tick
    val today = LocalDate.now()
    var hideFocus by remember { mutableStateOf(c.getSharedPreferences("news", 0).getString("hideFocus", "") == today.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // I2 · Fokus-Karte: nur, wenn gerade etwas kippt
        val focus = remember(t, walks) { focusCard(c, store, walks) }
        if (focus != null && !hideFocus) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).border(2.dp, Color(focus.color), RoundedCornerShape(24.dp)).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(focus.title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
                    if (focus.badge.isNotEmpty()) Text(focus.badge, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color(focus.color),
                        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color(focus.color).copy(alpha = 0.15f)).padding(horizontal = 9.dp, vertical = 3.dp))
                }
                Text(focus.text, fontSize = 13.sp, color = Muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(focus.action, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = InkDark,
                        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable { Haptics.tick(c); focus.onAction() }.padding(horizontal = 12.dp, vertical = 7.dp))
                    Text("Heute nicht mehr", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Muted,
                        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.08f)).clickable {
                            c.getSharedPreferences("news", 0).edit().putString("hideFocus", today.toString()).apply(); hideFocus = true
                        }.padding(horizontal = 12.dp, vertical = 7.dp))
                }
            }
        }
        // I3 · Neuigkeiten zum Wischen
        val cards = remember(t, walks, WeighCoach.tick) { newsCards(c, store, walks) }
        if (cards.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cards.forEach { n ->
                Column(Modifier.width(158.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Color(n.color), Color(n.color).copy(alpha = 0.7f))))
                    .padding(12.dp)) {
                    Text(n.icon, fontSize = 22.sp)
                    Text(n.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
                    Text(n.sub, fontSize = 12.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 2, lineHeight = 15.sp)
                }
            }
        }
        // I4 · Wochenrückblick montags und dienstags
        if (today.dayOfWeek == DayOfWeek.MONDAY || today.dayOfWeek == DayOfWeek.TUESDAY) WeekReview(store, walks)
    }
}

private class Focus(val title: String, val text: String, val badge: String, val action: String, val color: Long, val onAction: () -> Unit)

private fun focusCard(c: Context, store: Store, walks: List<Walk>): Focus? {
    val today = LocalDate.now()
    val now = java.time.LocalTime.now()
    val steps = store.stepsOn(today); val goal = store.goalOn(today)
    val streak = store.streak(walks)
    // Serie in Gefahr am Abend
    if (now.hour >= 17 && steps < goal && streak >= 3) return Focus("🔥 Serie in Gefahr", "Noch ${"%,d".format(Locale.GERMANY, goal - steps)} Schritte, dann hält deine Serie von $streak Tagen. Das sind etwa ${((goal - steps) / 110)} Minuten Spaziergang.",
        "$streak Tage", "Los geht's", 0xFFFF8A3D) { WalkStart.requested = true; StartNav.tab = 0 }
    // Wiegetag
    val plan = WeighCoach.plan(c, store, walks)
    if (store.weights.isNotEmpty() && !plan.weighedToday && !plan.bestDay.isAfter(today)) return Focus("⚖️ Heute lohnt sich das Wiegen", plan.message, WeighCoach.fmtKg(plan.expected) + " kg",
        "Jetzt wiegen", 0xFFFF4FB0) { WeighNav.open = true }
    // Schritte sinken
    val last7 = (1..7).map { store.stepsOn(today.minusDays(it.toLong())) }.average()
    val before = (8..28).map { store.stepsOn(today.minusDays(it.toLong())) }.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
    if (before > 3000 && last7 < before * 0.85) {
        val pct = ((1 - last7 / before) * 100).roundToInt()
        return Focus("📉 Deine Schritte sinken", "Letzte 7 Tage Ø ${"%,d".format(Locale.GERMANY, last7.toInt())} statt ${"%,d".format(Locale.GERMANY, before.toInt())}. Kein Drama – eine 20-Minuten-Runde nach dem Essen holt schon viel zurück.",
            "−$pct %", "Runde starten", 0xFFE8336A) { WalkStart.requested = true; StartNav.tab = 0 }
    }
    return null
}

private fun newsCards(c: Context, store: Store, walks: List<Walk>): List<News.Item> {
    val out = mutableListOf<News.Item>()
    out += News.recent(c)
    val streak = store.streak(walks)
    val next = listOf(7, 14, 30, 50, 75, 100, 150, 200, 365).firstOrNull { it > streak }
    if (next != null && next - streak <= 3 && streak > 0) out += News.Item(0, "🔥", "Serie $streak", "noch ${next - streak} Tag${if (next - streak > 1) "e" else ""} bis $next!", 0xFFFF8A3D)
    val plan = WeighCoach.plan(c, store, walks)
    if (store.weights.isNotEmpty() && !plan.weighedToday && plan.bestDay.isAfter(LocalDate.now()) && plan.bestDay <= LocalDate.now().plusDays(2))
        out += News.Item(0, "⚖️", if (plan.bestDay == LocalDate.now().plusDays(1)) "Morgen wiegen" else "Bald wiegen", "Coach schätzt ${WeighCoach.fmtKg(plan.expected)} kg", 0xFF3B1C6E)
    val ws = WeighCoach.list(store)
    val stage = WeighCoach.stages(store, c).firstOrNull { ws.isNotEmpty() && it < ws.minOf { w -> w.kg } }
    if (stage != null && ws.isNotEmpty() && ws.last().kg - stage <= 1.5) out += News.Item(0, "🏁", "Etappe $stage nah", "nur noch %.1f kg".format(Locale.GERMANY, ws.last().kg - stage), 0xFFFF4FB0)
    return out.distinctBy { it.title }.take(6)
}

@Composable
private fun WeekReview(store: Store, walks: List<Walk>) {
    val c = LocalContext.current
    val today = LocalDate.now()
    val mon = today.with(DayOfWeek.MONDAY).minusWeeks(1)
    val prev = mon.minusWeeks(1)
    val zone = ZoneId.systemDefault()
    fun steps(a: LocalDate) = (0..6).sumOf { store.stepsOn(a.plusDays(it.toLong())) }
    fun km(a: LocalDate) = walks.filter { val d = Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate(); !d.isBefore(a) && d.isBefore(a.plusDays(7)) }.sumOf { it.km }
    val nights = Sleep.nights(c)
    fun sleep(a: LocalDate) = nights.filter { !it.date.isBefore(a) && it.date.isBefore(a.plusDays(7)) }.map { it.asleep }.let { if (it.isEmpty()) null else it.average() }
    val ws = WeighCoach.list(store)
    fun wAt(d: LocalDate) = ws.lastOrNull { !WeighCoach.day(it.time).isAfter(d) }?.kg
    val wDelta = wAt(mon.plusDays(6))?.let { a -> wAt(mon.minusDays(1))?.let { b -> a - b } }
    val s1 = steps(mon); val s0 = steps(prev); val k1 = km(mon); val k0 = km(prev); val z1 = sleep(mon); val z0 = sleep(prev)
    fun pct(a: Double, b: Double) = if (b <= 0) "" else ((a - b) / b * 100).roundToInt().let { if (it >= 0) "▲ $it %" else "▼ ${-it} %" }
    val longest = walks.filter { val d = Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate(); !d.isBefore(mon) && d.isBefore(mon.plusDays(7)) }.maxByOrNull { it.km }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF141A3C), Color(0xFF3B1C6E)))).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📅 Deine Woche · KW ${mon.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)}", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(1f))
            Text("Rückblick", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
        }
        val cells = listOf(
            Triple("Schritte", "%,d".format(Locale.GERMANY, s1), pct(s1.toDouble(), s0.toDouble())),
            Triple("Kilometer", "%.1f".format(Locale.GERMANY, k1), pct(k1, k0)),
            Triple("Gewicht", wDelta?.let { WeighCoach.fmtKg(it) + " kg" } ?: "–", ""),
            Triple("Schlaf Ø", z1?.let { "${(it / 60).toInt()} h %02d".format((it % 60).toInt()) } ?: "–", if (z1 != null && z0 != null) (z1 - z0).roundToInt().let { if (it >= 0) "▲ $it min" else "▼ ${-it} min" } else ""),
        )
        cells.chunked(2).forEach { row ->
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (a, b, d) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.1f)).padding(10.dp)) {
                        Text(a, fontSize = 11.sp, color = Color(0xFFB9B3E6))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(b, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            if (d.isNotEmpty()) Text("  $d", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = if (d.startsWith("▲")) Neon else Color(0xFFFF4FB0))
                        }
                    }
                }
            }
        }
        val txt = when {
            s0 > 0 && s1 > s0 * 1.1 -> "Stärker als die Woche davor!"
            s0 > 0 && s1 < s0 * 0.9 -> "Etwas ruhiger als die Woche davor – diese Woche holen wir's zurück."
            else -> "Schön konstant geblieben."
        } + (longest?.let { " Längste Tour: %.1f km.".format(Locale.GERMANY, it.km) } ?: "")
        Text(txt, fontSize = 13.sp, color = Color(0xFFD9D4FF), modifier = Modifier.padding(top = 8.dp))
    }
}

/** Erlaubt Karten außerhalb von MainActivity, den Reiter zu wechseln. */
object StartNav { var tab by mutableIntStateOf(-1) }

/**
 * Schrift des Handys: auf Samsung-Geräten die Systemschrift „SamsungOne“ direkt aus dem System laden
 * (Apps bekommen sonst Roboto), auf anderen Handys einfach die normale Systemschrift.
 */
object PhoneFont {
    fun family(): androidx.compose.ui.text.font.FontFamily {
        try {
            val dir = java.io.File("/system/fonts")
            val files = dir.listFiles()?.filter { it.name.startsWith("SamsungOne", ignoreCase = true) && it.name.endsWith(".ttf") }.orEmpty()
            if (files.isNotEmpty()) {
                fun pick(vararg keys: String) = keys.firstNotNullOfOrNull { k -> files.firstOrNull { it.name.contains(k, ignoreCase = true) } }
                val reg = pick("-400", "Regular", "VF") ?: files.first()
                val med = pick("-500", "Medium") ?: reg
                val bold = pick("-700", "Bold") ?: med
                val heavy = pick("-800", "-900", "Black", "Heavy") ?: bold
                return androidx.compose.ui.text.font.FontFamily(
                    androidx.compose.ui.text.font.Font(reg, androidx.compose.ui.text.font.FontWeight.Normal),
                    androidx.compose.ui.text.font.Font(med, androidx.compose.ui.text.font.FontWeight.Medium),
                    androidx.compose.ui.text.font.Font(med, androidx.compose.ui.text.font.FontWeight.SemiBold),
                    androidx.compose.ui.text.font.Font(bold, androidx.compose.ui.text.font.FontWeight.Bold),
                    androidx.compose.ui.text.font.Font(heavy, androidx.compose.ui.text.font.FontWeight.ExtraBold),
                )
            }
        } catch (_: Exception) { }
        return androidx.compose.ui.text.font.FontFamily.Default
    }
}
