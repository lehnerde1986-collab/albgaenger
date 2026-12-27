package de.lehner.albgaenger

import androidx.compose.foundation.background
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

    Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.08f))) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = edge(), vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Kopf: Minimieren, Aufnahme-Punkt, Uhrzeit
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pressable({ Live.open = false }, Modifier.gloss(Color.White, Ink, radius = 999.dp)) {
                        Text("‹  Minimieren", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    if (Tracker.announce(c)) {
                        val m = Live.muted
                        Pressable({ Live.muted = !m; Haptics.tick(c); if (!m) Announcer.hushAll() },
                            Modifier.gloss(if (m) InkDark else Color.White, Neon, radius = 999.dp)) {
                            Text(if (m) "🔇 Stumm" else "🔊 Ansage", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (m) Neon else Ink,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Row(Modifier.gloss(Color.White, Ink, radius = 999.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🕒 ", fontSize = 14.sp)
                        Text("$clock Uhr", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Ink)
                    }
                }
                // Live-Karte
                Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(30.dp)).background(CardBg)) {
                    AndroidView(
                        factory = { ctx -> createMap(ctx).also { it.controller.setZoom(17.0) } },
                        update = { m ->
                            m.overlays.clear()
                            var pts = Live.pts.map { GeoPoint(it.first, it.second) }
                            val here = Live.fix?.let { GeoPoint(it.first, it.second) }
                            if (pts.size < 2 && here != null) pts = listOf(here, here)   // Avatar schon vor dem ersten Meter zeigen
                            if (pts.size > 1) m.overlays.add(RouteOverlay(pts, android.graphics.Color.rgb(26, 115, 232), AvatarCache.get(store)))
                            (here ?: pts.lastOrNull())?.let { m.controller.setCenter(it) }
                            m.invalidate()
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    // GPS-Status oben auf der Karte
                    val ok = Live.acc in 0f..30f
                    val fixAge = Live.acc >= 0f
                    Row(Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(999.dp)).background(CardBg)
                        .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(if (ok) Green else if (fixAge) Color(0xFF8E44FF) else Muted))
                        Text(
                            when {
                                ok -> "  GPS bereit · ±%d m".format(Live.acc.toInt())
                                fixAge -> "  GPS wird genauer · ±%d m".format(Live.acc.toInt())
                                else -> "  GPS wird gesucht …"
                            }, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink,
                        )
                    }
                }
                LivePulse(store)
                // Dauer groß
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (paused) Color(0xFF8E44FF) else Red))
                        Text(if (paused) "  Pausiert – geht weiter, sobald du losläufst" else "  Aufnahme läuft", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (paused) Color(0xFF8A5A00) else Red)
                    }
                    Text(if (secs >= 3600) "%d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60) else "%d:%02d".format(secs / 60, secs % 60),
                        fontSize = 64.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                    Text(if (Live.pausedTotal > 0 || paused) "Bewegungszeit (ohne Pausen)" else "Dauer", fontSize = 14.sp, color = Muted)
                }
                // Werte
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("%.2f km".format(Locale.GERMANY, km), "Strecke", BlueTint, BlueDark, Modifier.weight(1f))
                    Tile(if (pace > 0) "%d:%02d".format(pace / 60, pace % 60) else "–", "min/km Tempo", OrangeTint, OrangeDark, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("%,d".format(Locale.GERMANY, Live.steps), "Schritte (Handy)", YellowTint, YellowDark, Modifier.weight(1f))
                    val hr = Live.hr
                    val age = hr?.let { (Live.now - it.second.toEpochMilli()) / 60000 }
                    Tile(hr?.let { "${it.first} ♥" } ?: "–", if (hr == null) "Puls (kommt von der Uhr)" else if (age!! < 1) "Puls · gerade eben" else "Puls · vor $age Min.",
                        Color(0xFFFFD6CF), Color(0xFFC21E52), Modifier.weight(1f))
                }
                // Ort
                if (village != null) Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(Color(village.color)))
                        Text("  ${village.name}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
                        Text("${(after * 100).toInt()} %", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(village.color))
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(12.dp)).background(Track)) {
                        Box(Modifier.fillMaxWidth(after.coerceIn(0.02f, 1f)).height(12.dp).clip(RoundedCornerShape(12.dp)).background(Color(village.color).copy(alpha = 0.45f)))
                        Box(Modifier.fillMaxWidth(before.coerceIn(0.02f, 1f)).height(12.dp).clip(RoundedCornerShape(12.dp)).background(Color(village.color)))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (newCells > 0) "+%d %% in diesem Ort · %.2f km² neue Wege".format(((after - before) * 100).toInt(), newCells * 0.01)
                        else "Bisher keine neuen Wege – probier mal eine andere Straße!",
                        fontSize = 13.sp, color = Muted,
                    )
                }
                // Beenden
                Pressable({ confirm = true }, Modifier.fillMaxWidth().gloss(Red, Red, radius = 999.dp)) {
                    Text("■  Aufnahme beenden", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.padding(vertical = 16.dp))
                }
                Text("Die Aufnahme läuft auch weiter, wenn du minimierst oder die App schließt.", fontSize = 12.sp, color = Muted,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
            }
        }
    }
    if (confirm) PadSheet({ confirm = false }) {
        Text("Aufnahme beenden?", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("%.2f km in %d:%02d Minuten".format(Locale.GERMANY, km, secs / 60, secs % 60), fontSize = 15.sp, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pressable({ confirm = false }, Modifier.weight(1f).gloss(Color(0xFFF1F3F4), Ink, radius = 999.dp)) {
                Text("Weiterlaufen", fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(vertical = 14.dp))
            }
            Pressable({ confirm = false; Tracker.stop(c); Live.since = 0L; Live.open = false }, Modifier.weight(1f).gloss(Red, Red, radius = 999.dp)) {
                Text("Beenden", fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.padding(vertical = 14.dp))
            }
        }
    }
}
