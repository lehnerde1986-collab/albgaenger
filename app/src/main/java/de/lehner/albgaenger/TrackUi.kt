package de.lehner.albgaenger

import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.scale
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

private fun basePerms(): Array<String> = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

/** Live-Daten der laufenden Aufnahme, alle 2 Sekunden aus dem Hintergrunddienst gelesen. */
object Live {
    /** Ansagen nur für diese Tour stumm (z. B. mit der Familie unterwegs). Bei jeder neuen Tour wieder an. */
    var muted by mutableStateOf(false)
    var since by mutableLongStateOf(0L)
    var meters by mutableFloatStateOf(0f)
    var pts by mutableStateOf<List<Pair<Double, Double>>>(emptyList())
    var now by mutableLongStateOf(System.currentTimeMillis())
    var steps by mutableIntStateOf(0)
    var acc by mutableFloatStateOf(-1f)
    var pausedAt by mutableLongStateOf(0L)
    var pausedTotal by mutableLongStateOf(0L)
    /** Reine Bewegungszeit in Sekunden (ohne Pausen). */
    val movingSecs get() = ((now - since - pausedTotal - (if (pausedAt > 0) now - pausedAt else 0L)) / 1000).coerceAtLeast(0)
    var fix by mutableStateOf<Pair<Double, Double>?>(null)
    var hr by mutableStateOf<Pair<Long, java.time.Instant>?>(null)
    /** Großer Aufnahme-Bildschirm offen? */
    var open by mutableStateOf(false)

    fun refresh(c: android.content.Context) {
        since = Tracker.runningSince(c)
        meters = Tracker.liveMeters(c)
        steps = Tracker.liveSteps(c)
        acc = Tracker.gpsAccuracy(c)
        pausedAt = Tracker.pausedAt(c)
        pausedTotal = Tracker.pausedTotal(c)
        fix = Tracker.gpsFix(c)
        now = System.currentTimeMillis()
        pts = if (since == 0L) emptyList() else try {
            java.io.File(Tracker.dir(c), "$since.part").takeIf { it.exists() }?.readText()?.split(";")?.mapNotNull {
                val p = it.split(","); if (p.size < 2) null else p[0].toDouble() to p[1].toDouble()
            } ?: emptyList()
        } catch (_: Exception) { emptyList() }
    }
}

/** Läuft auf der Karte mit und hält die Live-Daten frisch. */
@Composable
fun LiveTicker() {
    val c = LocalContext.current
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            Live.refresh(c)
            if (Live.since != 0L && n % 20 == 0) Live.hr = Health(c, Store(c)).latestHeartRate()
            n++
            delay(1000)
        }
    }
}

/** Oben links: „Los geht's“ mit Countdown, während der Aufnahme rote Pille mit Kilometern. */
@Composable
fun TrackButton(showButton: Boolean = true) {
    val c = LocalContext.current
    var countdown by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Tracker.hasFineLocation(c)) countdown = true
    }
    // GPS schon während des Countdowns einschalten, damit es beim „Los!“ meist schon bereit ist
    LaunchedEffect(countdown) { if (countdown) Tracker.start(c, manual = true) }
    // Spaziergang von der Startseite „Heute“ angestoßen
    LaunchedEffect(WalkStart.requested) {
        if (WalkStart.requested) { WalkStart.requested = false; if (Live.since == 0L) { if (Tracker.hasFineLocation(c)) countdown = true else launcher.launch(basePerms()) } }
    }
    if (countdown) Countdown { countdown = false; Live.since = maxOf(Live.since, Tracker.runningSince(c), 1L); Live.open = true }
    if (!showButton) return
    if (Live.since == 0L) {
        Pressable({ if (Tracker.hasFineLocation(c)) countdown = true else launcher.launch(basePerms()) },
            Modifier.gloss(Green, Green, radius = 999.dp)) {
            Row(Modifier.padding(start = 12.dp, end = 18.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                    EText("▶", color = Color.White, fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                EText("Los geht's", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
        }
    } else {
        val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "rec")
        val a by pulse.animateFloat(0.35f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(700),
            androidx.compose.animation.core.RepeatMode.Reverse), label = "dot")
        Pressable({ Live.open = true }, Modifier.gloss(Color.White, Red, radius = 999.dp)) {
            Row(Modifier.padding(start = 14.dp, end = 16.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(11.dp).clip(CircleShape).background(Red.copy(alpha = a)))
                Spacer(Modifier.width(8.dp))
                EText((if (Live.pausedAt > 0) "Pause · " else "") + "%.2f km ›".format(Locale.GERMANY, Live.meters / 1000.0), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Red)
            }
        }
    }
}

/** Großer Countdown 3 – 2 – 1 – Los!, mit Vibration bei jeder Zahl. */
@Composable
private fun Countdown(onDone: () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var n by remember { mutableIntStateOf(3) }
    val scale = remember { androidx.compose.animation.core.Animatable(1.6f) }
    LaunchedEffect(Unit) {
        for (i in 3 downTo 0) {
            n = i
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            scale.snapTo(1.7f)
            scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 300f))
            delay(if (i == 0) 500 else 450)
        }
        onDone()
    }
    androidx.compose.ui.window.Dialog({}, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xCC0F1A37)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(220.dp).androidx_scale(scale.value).clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Brush.radialGradient(if (n == 0) listOf(Color(0xFF7BE495), Green) else listOf(Color(0xFF5B93FF), Blue))),
                    contentAlignment = Alignment.Center) {
                    EText(if (n == 0) "Los!" else "$n", color = Color.White, fontSize = if (n == 0) 64.sp else 110.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.padding(top = 24.dp))
                EText(if (n == 0) "Aufnahme läuft – viel Spaß!" else "Gleich geht's los …", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun Modifier.androidx_scale(f: Float) = this.scale(f)



/** Oben rechts: Karte an/aus mit kleinem Kartensymbol. */
@Composable
fun MapToggle(compact: Boolean = false) {
    val on = MapUi.mapOnly
    Pressable({ MapUi.mapOnly = !MapUi.mapOnly }, Modifier.gloss(if (on) Blue else Color.White, Blue, radius = 999.dp)) {
        Row(Modifier.padding(start = if (compact) 10.dp else 12.dp, end = if (compact) 10.dp else 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
                val w = size.width; val h = size.height
                val col = if (on) Color.White else Blue
                if (!on) {
                    // gefaltete Karte mit Pin
                    val p = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * 0.08f, h * 0.22f); lineTo(w * 0.36f, h * 0.12f); lineTo(w * 0.64f, h * 0.22f); lineTo(w * 0.92f, h * 0.12f)
                        lineTo(w * 0.92f, h * 0.80f); lineTo(w * 0.64f, h * 0.90f); lineTo(w * 0.36f, h * 0.80f); lineTo(w * 0.08f, h * 0.90f); close()
                    }
                    drawPath(p, col.copy(alpha = 0.18f))
                    drawPath(p, col, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.07f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    drawLine(col, androidx.compose.ui.geometry.Offset(w * 0.36f, h * 0.12f), androidx.compose.ui.geometry.Offset(w * 0.36f, h * 0.80f), w * 0.05f)
                    drawLine(col, androidx.compose.ui.geometry.Offset(w * 0.64f, h * 0.22f), androidx.compose.ui.geometry.Offset(w * 0.64f, h * 0.90f), w * 0.05f)
                    drawCircle(Red, w * 0.13f, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.45f))
                    drawCircle(Color.White, w * 0.05f, androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.45f))
                } else {
                    // Kästen-Symbol: zwei Karten übereinander
                    val r = androidx.compose.ui.geometry.CornerRadius(w * 0.12f)
                    drawRoundRect(col, androidx.compose.ui.geometry.Offset(w * 0.1f, h * 0.12f), androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.34f), r)
                    drawRoundRect(col.copy(alpha = 0.7f), androidx.compose.ui.geometry.Offset(w * 0.1f, h * 0.56f), androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.32f), r)
                }
            }
            if (!compact) Spacer(Modifier.width(8.dp))
            if (!compact) EText(if (on) "Infos zeigen" else "Nur Karte", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = if (on) Color.White else BlueDark)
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
    // Pause und Ende einstellen
    var pause by remember { mutableStateOf(Tracker.autoPause(c)) }
    var end by remember { mutableStateOf(Tracker.autoEnd(c)) }
    var talk by remember { mutableStateOf(Tracker.announce(c)) }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EText("Ansage jeden Kilometer", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                EText("Strecke, Gesamtzeit, letzter Kilometer, Schritte bis zum Tagesziel und ein paar motivierende Worte – über Kopfhörer oder Lautsprecher", fontSize = 13.sp, color = Muted)
            }
            Switch(talk, { talk = it; Tracker.setAnnounce(c, it); Haptics.tick(c) }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
        }
        if (talk) { ElevenVoiceCard(); CloudVoiceCard(); VoicePicker() }
    }
    HrSensorCard()
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EText("Automatische Pause", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                EText("Pausiert nach ${Tracker.PAUSE_SECS} Sekunden Stehen, geht beim ersten Schritt weiter", fontSize = 13.sp, color = Muted)
            }
            Switch(pause, { pause = it; Tracker.setAutoPause(c, it); Haptics.tick(c) }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
        }
        Spacer(Modifier.padding(top = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EText("Nach langer Pause beenden", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                EText("Steht die Aufnahme ${Tracker.END_MIN} Minuten in der Pause, wird sie gespeichert und beendet", fontSize = 13.sp, color = Muted)
            }
            Switch(end, { end = it; Tracker.setAutoEnd(c, it); Haptics.tick(c) }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
        }
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EText("Automatisch aufzeichnen", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                EText("Startet, sobald du losläufst", fontSize = 13.sp, color = Muted)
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
                EText("Ohne das kann die App nicht aufzeichnen, wenn sie zu ist. Im nächsten Fenster „Immer zulassen“ wählen.", fontSize = 12.sp, color = Muted)
            }
        }
        Spacer(Modifier.padding(top = 10.dp))
        EText(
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
            EText(if (ok) "✓" else "!", color = if (ok) Color.White else Muted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(10.dp))
        EText(label, fontSize = 14.sp, color = Ink, modifier = Modifier.fillMaxWidth())
    }
}


/** Stimme für die Ansagen auswählen, mit Probe hören. */
@Composable
fun VoicePicker() {
    val c = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    var engine by remember { mutableStateOf(Voices.engine(c)) }
    var sel by remember { mutableStateOf(Voices.name(c)) }
    var tts by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    var voices by remember { mutableStateOf<List<android.speech.tts.Voice>>(emptyList()) }
    var engines by remember { mutableStateOf<List<android.speech.tts.TextToSpeech.EngineInfo>>(emptyList()) }
    androidx.compose.runtime.DisposableEffect(open, engine) {
        var t: android.speech.tts.TextToSpeech? = null
        if (open) {
            val l = android.speech.tts.TextToSpeech.OnInitListener { st ->
                if (st == android.speech.tts.TextToSpeech.SUCCESS) {
                    t?.language = java.util.Locale.GERMANY
                    voices = t?.let { Voices.german(it) }.orEmpty(); engines = t?.engines.orEmpty()
                    if (sel == null) voices.firstOrNull { Voices.female(it) == true && !it.isNetworkConnectionRequired }?.let { sel = it.name }
                }
            }
            t = if (engine != null) android.speech.tts.TextToSpeech(c, l, engine) else android.speech.tts.TextToSpeech(c, l)
            tts = t
        }
        onDispose { try { t?.shutdown() } catch (_: Exception) { } }
    }
    Spacer(Modifier.padding(top = 10.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { open = !open }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            EText("Stimme", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
            EText(if (sel != null) "Ausgewählt ✓ · antippen zum Ändern" else "Automatisch: weibliche Stimme", fontSize = 13.sp, color = Muted)
        }
        FoldArrow(open)
    }
    if (open) {
        if (engines.size > 1) Row(Modifier.padding(top = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            engines.forEach { e ->
                val on = (engine ?: tts?.defaultEngine) == e.name
                EText(e.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Ink,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(if (on) Ink else Color.White).clickable { engine = e.name; voices = emptyList() }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        if (voices.isEmpty()) EText("Stimmen werden geladen …", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
        voices.forEachIndexed { i, v ->
            val on = sel == v.name
            Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color(0xFFFFD9EE) else Color.White)
                .clickable { sel = v.name; Voices.set(c, engine ?: tts?.defaultEngine, v.name); Haptics.tick(c) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    EText("Stimme ${i + 1}" + when (Voices.female(v)) { true -> " · weiblich"; false -> " · männlich"; else -> "" } + if (on) " ✓" else "",
                        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                    EText(if (v.isNetworkConnectionRequired) "braucht Internet" else "geht auch offline", fontSize = 12.sp, color = Muted)
                }
                EText("▶ Probe", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable {
                        tts?.let { t -> t.voice = v; t.speak("4 Kilometer geschafft. Schönes Tempo, weiter so!", android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "probe") }
                    }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
    }
}


/** Live-Puls-Sensor koppeln (WHOOP, Brustgurt …). */
@Composable
fun HrSensorCard() {
    val c = androidx.compose.ui.platform.LocalContext.current
    var saved by remember { mutableStateOf(HrSensor.saved(c)) }
    var open by remember { mutableStateOf(false) }
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {
        if (HrSensor.permsOk(c)) { open = true; HrSensor.scan(c, true) }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HrSensor.scan(c, false) } }
    Card {
        Row(Modifier.fillMaxWidth().clickable {
            if (open) { open = false; HrSensor.scan(c, false) }
            else if (HrSensor.permsOk(c)) { open = true; HrSensor.scan(c, true) } else perm.launch(HrSensor.perms())
        }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EText("Live-Puls (WHOOP / Brustgurt)", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
                EText(saved?.let { "Gekoppelt: ${it.second} · wird bei jeder Aufnahme verbunden" } ?: "Für den echten Puls in der Kilometer-Ansage", fontSize = 13.sp, color = Muted)
            }
            FoldArrow(open)
        }
        if (open) {
            EText("In der WHOOP-App „Herzfrequenz übertragen“ einschalten (Geräteeinstellungen). Dann taucht das Band hier auf.", fontSize = 13.sp, color = Muted,
                modifier = Modifier.padding(top = 8.dp))
            if (HrSensor.found.isEmpty()) EText(if (HrSensor.scanning) "Suche …" else "Nichts gefunden", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
            HrSensor.found.forEach { (addr, name) ->
                val on = saved?.first == addr
                Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color(0xFFFFD9EE) else Color.White)
                    .clickable { HrSensor.save(c, addr, name); saved = addr to name; Haptics.tick(c); HrService.ensure(c) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    EText("❤️ $name" + if (on) " ✓" else "", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                }
            }
            if (saved != null) EText("Entkoppeln", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Muted,
                modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(99.dp)).background(Color.White).clickable { HrSensor.save(c, null, null); saved = null; HrService.ensure(c) }.padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}


/** Laura über ElevenLabs: Schlüssel eintragen, Stimme aus dem eigenen Konto laden, Probe hören. */
@Composable
fun ElevenVoiceCard() {
    val c = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var key by remember { mutableStateOf(ElevenVoice.key(c)) }
    var id by remember { mutableStateOf(ElevenVoice.voiceId(c)) }
    var name by remember { mutableStateOf(ElevenVoice.voiceName(c)) }
    var on by remember { mutableStateOf(ElevenVoice.on(c)) }
    var open by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf("") }
    var voices by remember { mutableStateOf<List<ElevenVoice.Voice>>(emptyList()) }
    fun choose(v: ElevenVoice.Voice) { ElevenVoice.setVoice(c, v); id = v.id; name = v.name; on = ElevenVoice.on(c) }
    Spacer(Modifier.padding(top = 10.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Ink else Color.White).clickable { open = !open }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            EText("✨ Laura (ElevenLabs)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (on) Neon else Ink)
            EText(if (on) "An · Stimme $name · sonst übernimmt die bisherige Stimme" else if (key.length <= 20) "Noch kein Schlüssel eingetragen" else if (id.isEmpty()) "Stimme noch nicht geladen" else "Aus",
                fontSize = 13.sp, color = if (on) Color.White else Muted)
        }
        FoldArrow(open)
    }
    if (!open) return
    androidx.compose.material3.OutlinedTextField(key, { key = it.trim(); ElevenVoice.setKey(c, key); on = ElevenVoice.on(c); voices = emptyList(); status = null },
        label = { EText("ElevenLabs-Schlüssel") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        visualTransformation = if (key.length > 20) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)
    EText(if (help) "So bekommst du den Schlüssel ▴" else "So bekommst du den Schlüssel ▾", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BlueDark,
        modifier = Modifier.padding(top = 6.dp).clickable { help = !help }.padding(4.dp))
    if (help) EText("1. elevenlabs.io öffnen und anmelden.\n" +
        "2. Laura in deinen Stimmen speichern („Add to my voices“).\n" +
        "3. Für Laura ist das Starter-Abo nötig.\n" +
        "4. Im Menü „Developers“ → „API Keys“ → „Create Key“.\n" +
        "5. Rechte: „Text to Speech“ an und „Voices“ auf Lesen.\n" +
        "6. Schlüssel kopieren, hier oben einfügen und „Stimmen laden“ tippen.", fontSize = 13.sp, color = Ink, lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(12.dp))
    if (key.length <= 20) return
    if (id.isNotEmpty()) Row(Modifier.padding(top = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        EText("Diese Stimme benutzen", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(on, { ElevenVoice.setOn(c, it); on = ElevenVoice.on(c) })
    }
    status?.let { EText(it, fontSize = 13.sp, color = if (it.startsWith("✓")) GreenDark else Color(0xFFC21E52), modifier = Modifier.padding(top = 4.dp)) }
    EText(if (busy == "liste") "lädt …" else "Stimmen laden", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
        modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(99.dp)).background(Neon).clickable {
            if (busy.isNotEmpty()) return@clickable
            busy = "liste"
            scope.launch {
                val l = ElevenVoice.load(c)
                if (l == null) status = "✗ " + (ElevenVoice.lastError ?: "Hat nicht geklappt")
                else {
                    voices = l.take(12)
                    val laura = l.firstOrNull { it.name.startsWith("Laura", ignoreCase = true) }
                    if (laura != null && id.isEmpty()) choose(laura)
                    status = if (laura != null) "✓ Laura gefunden" else "✗ Laura ist noch nicht in deinen Stimmen gespeichert"
                }
                busy = ""
            }
        }.padding(horizontal = 14.dp, vertical = 9.dp))
    val list = voices.ifEmpty { if (id.isEmpty()) emptyList() else listOf(ElevenVoice.Voice(id, name, "")) }
    list.forEach { v ->
        val sel = id == v.id
        Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (sel) Color(0xFFFFD9EE) else Color.White)
            .clickable { choose(v); Haptics.tick(c) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                EText(v.name + if (sel) " ✓" else "", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                if (v.desc.isNotEmpty()) EText(v.desc, fontSize = 12.sp, color = Muted)
            }
            EText(if (busy == v.id) "lädt …" else "▶ Probe", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable {
                    if (busy.isNotEmpty()) return@clickable
                    busy = v.id
                    scope.launch {
                        val files = ElevenVoice.synthAll(c, listOf("4 Kilometer.", "Gesamtzeit 38 Minuten.", "Oh, schau mal, du bist kurz vor der 5-Kilometer-Marke. Wenn du die erreichst, hast du das nächste Abzeichen!"), v.id)
                        if (files == null) status = "✗ " + (ElevenVoice.lastError ?: "Hat nicht geklappt")
                        else { status = "✓ Schlüssel funktioniert"; Speaker.begin(c); try { Speaker.playFiles(files) } finally { Speaker.end(c) } }
                        busy = ""
                    }
                }.padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

/** Natürliche Google-Stimme: Schlüssel eintragen, Stimme wählen, Probe hören. */
@Composable
fun CloudVoiceCard() {
    val c = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var key by remember { mutableStateOf(CloudVoice.key(c)) }
    var voice by remember { mutableStateOf(CloudVoice.voice(c)) }
    var on by remember { mutableStateOf(CloudVoice.on(c)) }
    var open by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf("") }
    Spacer(Modifier.padding(top = 10.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Ink else Color.White).clickable { open = !open }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            EText("✨ Natürliche Stimme (Google)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (on) Neon else Ink)
            EText(if (on) "An · Stimme $voice · ohne Netz übernimmt die Handy-Stimme" else if (key.length > 20) "Aus" else "Noch kein Schlüssel eingetragen",
                fontSize = 13.sp, color = if (on) Color.White else Muted)
        }
        FoldArrow(open)
    }
    if (!open) return
    androidx.compose.material3.OutlinedTextField(key, { key = it.trim(); CloudVoice.setKey(c, key); on = CloudVoice.on(c) },
        label = { EText("API-Schlüssel") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        visualTransformation = if (key.length > 20) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)
    EText(if (help) "So bekommst du den Schlüssel ▴" else "So bekommst du den Schlüssel ▾", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BlueDark,
        modifier = Modifier.padding(top = 6.dp).clickable { help = !help }.padding(4.dp))
    if (help) EText("1. console.cloud.google.com öffnen und mit deinem Google-Konto anmelden.\n" +
        "2. Oben „Projekt erstellen“, Name z. B. Albgaenger.\n" +
        "3. Abrechnung einrichten (Karte nötig, die erste Million Zeichen pro Monat ist frei).\n" +
        "4. Nach „Cloud Text-to-Speech API“ suchen und „Aktivieren“ tippen.\n" +
        "5. „APIs & Dienste“ → „Anmeldedaten“ → „Anmeldedaten erstellen“ → „API-Schlüssel“.\n" +
        "6. Schlüssel kopieren und hier oben einfügen.", fontSize = 13.sp, color = Ink, lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(12.dp))
    if (key.length > 20) {
        Row(Modifier.padding(top = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            EText("Natürliche Stimme benutzen", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(on, { CloudVoice.setOn(c, it); on = CloudVoice.on(c) })
        }
        status?.let { EText(it, fontSize = 13.sp, color = if (it.startsWith("✓")) GreenDark else Color(0xFFC21E52), modifier = Modifier.padding(top = 4.dp)) }
        CloudVoice.voices.forEach { (v, desc) ->
            val sel = voice == v
            Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (sel) Color(0xFFFFD9EE) else Color.White)
                .clickable { voice = v; CloudVoice.setVoice(c, v); Haptics.tick(c) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    EText(v + if (sel) " ✓" else "", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                    EText(desc, fontSize = 12.sp, color = Muted)
                }
                EText(if (busy == v) "lädt …" else "▶ Probe", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable {
                        if (busy.isNotEmpty()) return@clickable
                        busy = v
                        scope.launch {
                            val files = CloudVoice.synthAll(c, listOf("4 Kilometer.", "Gesamtzeit 38 Minuten.", "Letzter Kilometer 9 Minuten 40.", "Schönes Tempo, weiter so!"), v)
                            if (files == null) status = "✗ " + (CloudVoice.lastError ?: "Hat nicht geklappt")
                            else { status = "✓ Schlüssel funktioniert"; Speaker.begin(c); try { Speaker.playFiles(files) } finally { Speaker.end(c) } }
                            busy = ""
                        }
                    }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
    }
}
