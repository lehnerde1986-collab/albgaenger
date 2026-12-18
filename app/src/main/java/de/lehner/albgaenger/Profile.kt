package de.lehner.albgaenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

// ---------------------------------------------------------------- Profilbild

/** Speichert das gewählte Bild verkleinert und quadratisch als Profilbild. */
fun savePhoto(context: Context, uri: Uri, store: Store): Boolean = try {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (min(opts.outWidth, opts.outHeight) / (sample * 2) >= 320) sample *= 2
    val bmp = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: throw IllegalStateException()
    val side = min(bmp.width, bmp.height)
    val sq = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
    val small = Bitmap.createScaledBitmap(sq, 320, 320, true)
    store.photoFile.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    AvatarCache.clear()
    true
} catch (_: Exception) {
    false
}

object AvatarCache {
    private var bmp: Bitmap? = null
    private var loaded = false
    fun get(store: Store): Bitmap? {
        if (!loaded) {
            bmp = if (store.photoFile.exists()) BitmapFactory.decodeFile(store.photoFile.path) else null
            loaded = true
        }
        return bmp
    }
    fun clear() { loaded = false; bmp = null }
}

/** Rundes Profilbild mit weißem Rand, ohne Bild die Initiale. */
@Composable
fun Avatar(store: Store, size: Dp, ring: Color = Color.White, tick: Int = 0) {
    val img: ImageBitmap? = remember(tick, store.photoFile.lastModified()) { AvatarCache.get(store)?.asImageBitmap() }
    Box(
        Modifier.size(size).clip(CircleShape).background(ring).padding(size * 0.07f).clip(CircleShape).background(BlueTint),
        contentAlignment = Alignment.Center,
    ) {
        if (img != null) Image(img, null, Modifier.size(size), contentScale = ContentScale.Crop)
        else Text(store.profileName.take(1).ifBlank { "A" }.uppercase(), fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold, color = BlueDark)
    }
}

/** Fortschrittsbalken, auf dem das Profilbild mitwandert. */
@Composable
fun AvatarBar(store: Store, fraction: Float, fill: Color, track: Color, height: Dp = 10.dp, tick: Int = 0) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(30.dp)) {
        val f = fraction.coerceIn(0f, 1f)
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(height).clip(RoundedCornerShape(99.dp)).background(track)) {
            Box(Modifier.fillMaxWidth(max(f, 0.02f)).height(height).clip(RoundedCornerShape(99.dp)).background(fill))
        }
        val x = (maxWidth - 30.dp) * f
        Box(Modifier.offset(x = x)) { Avatar(store, 30.dp, tick = tick) }
    }
}

// ---------------------------------------------------------------- Dialoge

private fun num(s: String) = s.trim().replace(',', '.').toDoubleOrNull()

@Composable
fun ProfileDialog(store: Store, onDone: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val first = store.weights.isEmpty()
    var name by remember { mutableStateOf(store.profileName) }
    var birth by remember {
        mutableStateOf(try { java.time.LocalDate.parse(store.profileBirth).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) } catch (_: Exception) { "" })
    }
    var height by remember { mutableStateOf(if (store.profileHeight > 0) store.profileHeight.toString() else "") }
    var start by remember { mutableStateOf("") }
    var now by remember { mutableStateOf("") }
    var photoTick by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { if (savePhoto(context, uri, store)) photoTick++ else err = "Bild konnte nicht geladen werden." }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (store.hasProfile) "Profil bearbeiten" else "Profil anlegen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Avatar(store, 72.dp, ring = Blue, tick = photoTick)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("Tipp aufs Bild, um ein Foto auszuwählen.", fontSize = 14.sp, color = Muted)
                }
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(birth, { birth = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, label = { Text("Geburtsdatum") },
                        placeholder = { Text("TT.MM.JJJJ") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1.3f))
                    OutlinedTextField(height, { height = it.filter(Char::isDigit) }, label = { Text("Größe (cm)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                if (first) {
                    Text("Gewicht", fontWeight = FontWeight.SemiBold, color = Ink)
                    OutlinedTextField(start, { start = it }, label = { Text("Startgewicht (kg)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(now, { now = it }, label = { Text("Gewicht heute (kg)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                }
                if (err.isNotEmpty()) Text(err, color = Red, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) { err = "Bitte einen Namen eingeben."; return@TextButton }
                val s = num(start); val n = num(now)
                if (first && s == null) { err = "Bitte das Startgewicht eingeben."; return@TextButton }
                store.profileName = name.trim()
                val bd = try { java.time.LocalDate.parse(birth.trim(), DateTimeFormatter.ofPattern("d.M.yyyy")) } catch (_: Exception) { null }
                if (birth.isNotBlank() && (bd == null || bd.isAfter(java.time.LocalDate.now()))) { err = "Bitte das Geburtsdatum so eingeben: 31.08.1986"; return@TextButton }
                if (bd == null) { err = "Bitte das Geburtsdatum eingeben."; return@TextButton }
                store.profileBirth = bd.toString()
                store.profileHeight = height.toIntOrNull() ?: 0
                if (first && s != null) {
                    val startTime = if (store.oldestSeen > 0) store.oldestSeen else System.currentTimeMillis() - 86_400_000L
                    store.addWeight(s, startTime)
                    if (n != null) store.addWeight(n)
                }
                onDone()
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun WeightDialog(store: Store, onDone: () -> Unit, onDismiss: () -> Unit) {
    var kg by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wiegetag") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Wie viel wiegst du heute?", color = Ink)
                OutlinedTextField(kg, { kg = it }, label = { Text("Gewicht (kg)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                if (err.isNotEmpty()) Text(err, color = Red, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = num(kg)
                if (v == null || v < 30 || v > 300) { err = "Bitte ein Gewicht in kg eingeben, z. B. 120,1"; return@TextButton }
                store.addWeight(v)
                onDone()
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Später") } },
    )
}

// ---------------------------------------------------------------- Gewicht & Kalorien

@Composable
fun WeightCard(store: Store, tick: Int, onWeigh: () -> Unit) {
    val list = remember(tick) { store.weights }
    Card {
        if (list.isEmpty()) {
            Text("Noch kein Gewicht eingetragen.", fontSize = 15.sp, color = Ink)
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Gewicht eintragen", onWeigh)
            return@Card
        }
        val start = list.first().kg
        val cur = list.last().kg
        val diff = cur - start
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Aktuell", fontSize = 13.sp, color = Muted)
                Text("%.1f kg".format(Locale.GERMANY, cur), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("seit Start", fontSize = 13.sp, color = Muted)
                Text(
                    (if (diff <= 0) "−" else "+") + "%.1f kg".format(Locale.GERMANY, kotlin.math.abs(diff)),
                    fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (diff <= 0) GreenDark else Red,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        WeightChart(list)
        Spacer(Modifier.height(6.dp))
        val fmt = DateTimeFormatter.ofPattern("d.M.", Locale.GERMANY)
        Row(Modifier.fillMaxWidth()) {
            Text("Start %.1f kg · %s".format(Locale.GERMANY, start, Instant.ofEpochMilli(list.first().time).atZone(ZoneId.systemDefault()).format(fmt)),
                fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f))
            Text("${list.size} Einträge", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.material3.OutlinedButton(onClick = onWeigh, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("Gewicht eintragen", color = Ink)
        }
    }
}

@Composable
fun WeightChart(list: List<Store.Weight>) {
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        if (list.size < 2) {
            drawCircle(Green, 6.dp.toPx(), center)
            return@Canvas
        }
        val t0 = list.first().time.toFloat(); val t1 = list.last().time.toFloat()
        val lo = list.minOf { it.kg } - 1.0; val hi = list.maxOf { it.kg } + 1.0
        val pad = 8.dp.toPx()
        fun x(t: Long) = pad + (t - t0) / max(1f, t1 - t0) * (size.width - 2 * pad)
        fun y(kg: Double) = pad + ((hi - kg) / (hi - lo)).toFloat() * (size.height - 2 * pad)
        // Startlinie
        val ys = y(list.first().kg)
        drawLine(Color(0xFFB0B5BC), Offset(0f, ys), Offset(size.width, ys), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        // Fläche und Linie
        val line = Path(); val area = Path()
        list.forEachIndexed { i, w ->
            val px = x(w.time); val py = y(w.kg)
            if (i == 0) { line.moveTo(px, py); area.moveTo(px, size.height); area.lineTo(px, py) } else { line.lineTo(px, py); area.lineTo(px, py) }
        }
        area.lineTo(x(list.last().time), size.height); area.close()
        drawPath(area, Green.copy(alpha = 0.12f))
        drawPath(line, Green, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        list.forEach { w ->
            drawCircle(Color.White, 5.dp.toPx(), Offset(x(w.time), y(w.kg)))
            drawCircle(GreenDark, 3.5.dp.toPx(), Offset(x(w.time), y(w.kg)))
        }
    }
}

/**
 * Grobe Kalorien-Schätzung:
 * Touren: Gehen ca. 0,5 kcal je kg Körpergewicht und km, Joggen ca. 1,0, mit Kinderwagen 10 % mehr.
 * Alle Schritte: ca. 0,0005 kcal je kg und Schritt.
 */
object Calories {
    fun forWalk(store: Store, w: Walk): Int {
        val kg = store.weightAt(w.start) ?: return 0
        val f = (if (w.running) 1.0 else 0.5) * (if (w.stroller == 1) 1.1 else 1.0)
        return (kg * w.km * f).toInt()
    }
    fun forSteps(store: Store, steps: Long, at: Long): Int {
        val kg = store.weightAt(at) ?: return 0
        return (steps * kg * 0.0005).toInt()
    }
}

@Composable
fun CaloriesCard(store: Store, walks: List<Walk>, tick: Int) {
    if (store.weights.isEmpty()) return
    val zone = ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    val monday = Quests.weekStart(today).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val week = walks.filter { it.start >= monday }.sumOf { Calories.forWalk(store, it) }
    val month = walks.filter { it.start >= monthStart }.sumOf { Calories.forWalk(store, it) }
    val total = walks.sumOf { Calories.forWalk(store, it) }
    val steps = store.monthlySteps
    val stepsKcal = steps.entries.sumOf { (k, n) ->
        val t = java.time.LocalDate.of(k.substring(0, 4).toInt(), k.substring(5, 7).toInt(), 15).atStartOfDay(zone).toInstant().toEpochMilli()
        Calories.forSteps(store, n, t)
    }
    Card {
        Text("Kalorien (grob geschätzt)", fontSize = 14.sp, color = Muted)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("%,d".format(Locale.GERMANY, week), "kcal diese Woche", RedTint, Red, Modifier.weight(1f))
            Tile("%,d".format(Locale.GERMANY, month), "kcal diesen Monat", YellowTint, YellowDark, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("%,d".format(Locale.GERMANY, total), "kcal auf Touren", BlueTint, BlueDark, Modifier.weight(1f))
            Tile("%,d".format(Locale.GERMANY, stepsKcal), "kcal alle Schritte", GreenTint, GreenDark, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Text("Gerechnet aus Strecke, Schritten und deinem Gewicht. Nur ein Richtwert.", fontSize = 12.sp, color = Muted)
    }
}
