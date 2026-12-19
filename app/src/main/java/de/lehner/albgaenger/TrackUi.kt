package de.lehner.albgaenger

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import kotlinx.coroutines.delay
import java.util.Locale

private fun basePerms(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

/** Knopf auf der Karte: „Los geht's“ startet die Aufnahme, während der Aufnahme Kilometer und „Stopp“. */
@Composable
fun TrackButton() {
    val c = LocalContext.current
    var since by remember { mutableLongStateOf(Tracker.runningSince(c)) }
    var meters by remember { mutableFloatStateOf(Tracker.liveMeters(c)) }
    LaunchedEffect(Unit) { while (true) { since = Tracker.runningSince(c); meters = Tracker.liveMeters(c); delay(2000) } }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Tracker.hasFineLocation(c)) { Tracker.start(c, manual = true); since = System.currentTimeMillis() }
    }
    if (since == 0L) {
        Pressable({ if (Tracker.hasFineLocation(c)) { Tracker.start(c, manual = true); since = System.currentTimeMillis() } else launcher.launch(basePerms()) },
            Modifier.padding(bottom = 8.dp).gloss(Green, Green, radius = 999.dp)) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("▶", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Text("Los geht's", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
        }
    } else {
        Row(Modifier.padding(bottom = 8.dp).gloss(Color.White, Red, radius = 999.dp).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Red))
            Spacer(Modifier.width(8.dp))
            Text("Aufnahme · %.2f km".format(Locale.GERMANY, meters / 1000.0), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Ink)
            Spacer(Modifier.width(10.dp))
            Pressable({ Tracker.stop(c); since = 0L }, Modifier.gloss(Red, Red, radius = 999.dp)) {
                Text("Stopp", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

/** Einstellungen unter „Ich“: automatische Aufzeichnung und die nötigen Erlaubnisse. */
@Composable
fun TrackSettings() {
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var auto by remember { mutableStateOf(Tracker.autoEnabled(c)) }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++; Tracker.register(c) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
        if (Tracker.hasActivityPermission(c) && Tracker.hasFineLocation(c)) { Tracker.setAuto(c, true); auto = true }
    }
    fun enable() {
        val perms = basePerms().toMutableList()
        if (Build.VERSION.SDK_INT >= 29) perms += Manifest.permission.ACTIVITY_RECOGNITION
        if (Tracker.hasActivityPermission(c) && Tracker.hasFineLocation(c)) { Tracker.setAuto(c, true); auto = true } else launcher.launch(perms.toTypedArray())
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Automatisch aufzeichnen", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Startet, sobald du losläufst", fontSize = 13.sp, color = Muted)
            }
            Switch(auto, { on -> if (on) enable() else { Tracker.setAuto(c, false); auto = false } },
                colors = SwitchDefaults.colors(checkedTrackColor = Green))
        }
        if (tick >= 0 && auto) {
            Spacer(Modifier.padding(top = 10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PermLine("Bewegungserkennung", Tracker.hasActivityPermission(c))
                PermLine("Standort", Tracker.hasFineLocation(c))
                PermLine("Standort im Hintergrund („Immer erlauben“)", Tracker.hasBackgroundLocation(c))
            }
            if (!Tracker.hasBackgroundLocation(c) && Build.VERSION.SDK_INT >= 29) {
                Spacer(Modifier.padding(top = 10.dp))
                PrimaryButton("Standort auf „Immer erlauben“ stellen") { bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
                Text("Ohne das kann die App nicht aufzeichnen, wenn sie zu ist. Im nächsten Fenster „Immer zulassen“ wählen.", fontSize = 12.sp, color = Muted)
            }
        }
        Spacer(Modifier.padding(top = 10.dp))
        Text(
            "So funktioniert's: Das Handy merkt, wenn du gehst oder läufst – meist nach ein bis zwei Minuten. Dann zeichnet die App per GPS auf. " +
                "Bleibst du stehen, endet die Aufnahme nach 3 Minuten. Kürzer als 3 Minuten oder 300 m wird verworfen. " +
                "Die Strecke wird an den Spaziergang aus Samsung Health gehängt. Mit „Los geht's“ auf der Karte startest du sie jederzeit von Hand.",
            fontSize = 13.sp, color = Muted,
        )
    }
}

@Composable
private fun PermLine(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(if (ok) Green else Track), contentAlignment = Alignment.Center) {
            Text(if (ok) "✓" else "!", color = if (ok) Color.White else Muted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp, color = Ink, modifier = Modifier.fillMaxWidth())
    }
}
