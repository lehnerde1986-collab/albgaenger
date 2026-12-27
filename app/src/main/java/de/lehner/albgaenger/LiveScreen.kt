package de.lehner.albgaenger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.util.GeoPoint
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Aufnahme-Modus: großer Bildschirm mit Live-Karte, Dauer, Strecke, Tempo, Schritten, Puls
 * und dem Fortschritt im Ort, in dem man gerade läuft. „Minimieren“ führt zurück in die App,
 * „Beenden“ stoppt die Aufnahme (mit Rückfrage).
 */
@Composable
fun LiveScreen(store: Store, progress: Progress) {
    val c = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val secs = Live.movingSecs
    val paused = Live.pausedAt > 0
    val km = Live.meters / 1000.0
    val pace = if (km > 0.05) (secs / km).toInt() else 0
    val clock = Instant.ofEpochMilli(Live.now).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
    val last = Live.pts.lastOrNull()

    // Ort, in dem man gerade läuft, und wie viel dort heute dazukam
    val village = last?.let { Places.nearestVillage(it.first, it.second) }
    val liveCells = remember(Live.pts.size) { Live.pts.map { Places.cellOf(it.first, it.second) }.toSet() }
    val before = village?.let { v -> progress.villages.firstOrNull { it.first.name == v.name }?.second } ?: 0f
    val after = village?.let { v -> Places.villageProgress(progress.discovered + liveCells).firstOrNull { it.first.name == v.name }?.second } ?: 0f
    val newCells = (liveCells - progress.discovered).size

    val dark = Color(0xFF0E1230)
    val glass = Color(0xFF1A2050)
    val lila = Color(0xFFB9B3E6)
    // Eigener, fester Bildschirm (nichts scheint durch)
    Box(Modifier.fillMaxSize().background(dark)
        .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Neon-Karte von oben
            Box(Modifier.fillMaxWidth().height(380.dp)) {
                NeonLiveMap(store, Live.pts, Live.fix, Modifier.fillMaxSize())
                Box(Modifier.fillMaxWidth().height(110.dp).align(Alignment.BottomCenter)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, dark))))
                Row(Modifier.statusBarsPadding().padding(horizontal = edge() + 6.dp, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Minimieren", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(dark.copy(alpha = 0.85f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(99.dp)).clickable { Live.open = false }.padding(horizontal = 16.dp, vertical = 10.dp))
                    Spacer(Modifier.weight(1f))
                    Text("$clock Uhr", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(dark.copy(alpha = 0.85f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(99.dp)).padding(horizontal = 16.dp, vertical = 10.dp))
                }
                val ok = Live.acc in 0f..30f
                val fixAge = Live.acc >= 0f
                Row(Modifier.align(Alignment.BottomStart).padding(start = edge() + 6.dp, bottom = 16.dp).clip(RoundedCornerShape(99.dp)).background(dark.copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (ok) Color(0xFF7BD88F) else if (fixAge) Color(0xFFFFB36B) else lila))
                    Text(when { ok -> "  GPS bereit · ±%d m".format(Live.acc.toInt()); fixAge -> "  GPS wird genauer · ±%d m".format(Live.acc.toInt()); else -> "  GPS wird gesucht …" },
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = edge() + 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Status + große Strecke
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(11.dp).clip(CircleShape).background(if (paused) Color(0xFFFFB36B) else Color(0xFFFF4FB0)))
                    Text(if (paused) "  PAUSIERT – geht weiter, sobald du losläufst" else "  AUFNAHME LÄUFT", fontSize = 13.sp, letterSpacing = 1.sp,
                        fontWeight = FontWeight.ExtraBold, color = if (paused) Color(0xFFFFB36B) else Color(0xFFFF4FB0))
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("%.2f".format(Locale.GERMANY, km), fontSize = 76.sp, fontWeight = FontWeight.Black, color = Neon, lineHeight = 76.sp)
                    Text(" km", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = lila, modifier = Modifier.padding(bottom = 12.dp))
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 10.dp)) {
                        Text(if (secs >= 3600) "%d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60) else "%d:%02d".format(secs / 60, secs % 60),
                            fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text(if (Live.pausedTotal > 0 || paused) "Bewegungszeit" else "Dauer", fontSize = 13.sp, color = lila)
                    }
                }
                // Werte
                val hr = HrSensor.live() ?: Live.hr?.first?.toInt()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveStat("Tempo", if (pace > 0) "%d:%02d".format(pace / 60, pace % 60) else "–", "min/km", Color(0xFF4FE3D1), glass, Modifier.weight(1f))
                    LiveStat("Puls", hr?.toString() ?: "–", if (hr != null) "bpm" else "kein Band", Color(0xFFFF4FB0), glass, Modifier.weight(1f))
                    LiveStat("Schritte", "%,d".format(Locale.GERMANY, Live.steps), "Handy", Neon, glass, Modifier.weight(1f))
                }
                // Pulszone, wenn das Band verbunden ist
                HrSensor.live()?.let { bpm ->
                    val maxHr = 220 - (store.profileAge.takeIf { it in 10..99 } ?: 40)
                    val (zone, zc) = hrZone(bpm, maxHr)
                    val idx = ((bpm.toDouble() / maxHr - 0.5) / 0.1).toInt().coerceIn(0, 4)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(glass).padding(14.dp)) {
                        Row { Text("PULSZONE", fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold, color = lila, modifier = Modifier.weight(1f))
                            Text(zone, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = zc) }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(Color(0xFF00A396), Color(0xFF7BD88F), Neon, Color(0xFFFF8A3D), Color(0xFFFF4FB0)).forEachIndexed { i, z ->
                                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(z.copy(alpha = if (i == idx) 1f else 0.25f)))
                            }
                        }
                    }
                }
                // Ort
                if (village != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(glass).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(Color(village.color)))
                        Text("  ${village.name}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(1f))
                        Text("${(after * 100).toInt()} %", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f))) {
                        Box(Modifier.fillMaxWidth(after.coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(10.dp)).background(Neon.copy(alpha = 0.45f)))
                        Box(Modifier.fillMaxWidth(before.coerceIn(0.02f, 1f)).height(10.dp).clip(RoundedCornerShape(10.dp)).background(Neon))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(if (newCells > 0) "+%d %% in diesem Ort · %.2f km² neue Wege".format(((after - before) * 100).toInt(), newCells * 0.01)
                        else "Bisher keine neuen Wege – probier mal eine andere Straße!", fontSize = 13.sp, color = lila)
                }
                // Steuerung: Ansage an/aus + Stopp
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (Tracker.announce(c)) {
                        val m = Live.muted
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(99.dp)).background(if (m) glass else Neon)
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(99.dp))
                            .clickable { Live.muted = !m; Haptics.tick(c); if (!m) Announcer.hushAll() }.padding(vertical = 9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (m) "Ton: AUS" else "Ton: AN", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = if (m) Color.White else InkDark)
                            Text(if (m) "tippen = einschalten" else "tippen = stumm", fontSize = 11.sp, color = if (m) lila else InkDark.copy(alpha = 0.7f))
                        }
                    }
                    Column(Modifier.weight(1.4f).clip(RoundedCornerShape(99.dp)).background(Color(0xFFE8336A)).clickable { confirm = true }.padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Stopp", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Color.White)
                    }
                }
                Text("Die Aufnahme läuft auch weiter, wenn du minimierst oder die App schließt.", fontSize = 12.sp, color = lila,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp))
            }
        }
        // Rückfrage beim Beenden: eigener, fester Dialog
        if (confirm) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable { confirm = false }, contentAlignment = Alignment.Center) {
            Column(Modifier.padding(24.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color(0xFF1A2050))
                .border(1.5.dp, Neon.copy(alpha = 0.6f), RoundedCornerShape(26.dp))
                .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Aufnahme beenden?", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text("%.2f km in %d:%02d Minuten".format(Locale.GERMANY, km, secs / 60, secs % 60), fontSize = 15.sp, color = lila)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(99.dp)).background(Neon).clickable { confirm = false }.padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) { Text("Weiterlaufen", fontWeight = FontWeight.ExtraBold, color = InkDark) }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(99.dp)).background(Color(0xFFE8336A))
                        .clickable { confirm = false; Tracker.stop(c); Live.since = 0L; Live.open = false }.padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) { Text("Beenden", fontWeight = FontWeight.ExtraBold, color = Color.White) }
                }
            }
        }
    }
}

@Composable
private fun LiveStat(name: String, value: String, unit: String, col: Color, bg: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(bg).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = col, maxLines = 1)
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
        Text(unit, fontSize = 11.sp, color = Color(0xFFB9B3E6), maxLines = 1)
    }
}
