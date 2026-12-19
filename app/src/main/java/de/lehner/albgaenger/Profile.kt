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
import androidx.compose.ui.graphics.graphicsLayer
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
        val lost = start - cur
        val zone = ZoneId.systemDefault()
        val weeks = max(1.0, (list.last().time - list.first().time) / (7.0 * 86_400_000))
        val perWeek = lost / weeks
        val lastDelta = if (list.size >= 2) list.last().kg - list[list.size - 2].kg else 0.0
        val nextMilestone = (kotlin.math.floor((cur - 0.001) / 5.0) * 5.0)
        val toNext = cur - nextMilestone

        // Zahl zählt beim Öffnen hoch
        val shown = remember(tick) { androidx.compose.animation.core.Animatable(0f) }
        androidx.compose.runtime.LaunchedEffect(tick) {
            shown.snapTo(0f)
            shown.animateTo(lost.toFloat(), androidx.compose.animation.core.tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(if (lost >= 0) "schon geschafft" else "seit Start", fontSize = 13.sp, color = Muted)
                Text(
                    (if (lost >= 0) "−" else "+") + "%.1f kg".format(Locale.GERMANY, kotlin.math.abs(shown.value)),
                    fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = if (lost >= 0) GreenDark else YellowDark,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("aktuell", fontSize = 13.sp, color = Muted)
                Text("%.1f kg".format(Locale.GERMANY, cur), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
        }
        Spacer(Modifier.height(6.dp))
        val cheer = when {
            list.size >= 3 && lastDelta < -0.05 -> "Super gemacht! −%.1f kg seit dem letzten Wiegen.".format(Locale.GERMANY, -lastDelta)
            list.size >= 3 && lastDelta > 0.05 -> "Kein Ding, das schwankt mal. Der Trend zählt, und der zeigt nach unten."
            lost >= 5 -> "Stark! Schon %.1f kg seit dem Start, weiter so!".format(Locale.GERMANY, lost)
            lost > 0 -> "Klasse, du bist auf einem richtig guten Weg."
            else -> "Jeder Spaziergang bringt dich weiter."
        }
        Text(cheer, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (list.size >= 3 && lastDelta > 0.05) YellowDark else GreenDark)
        Spacer(Modifier.height(12.dp))
        WeightChart(store, list, tick)
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFFEF0C7)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Nur noch ", fontSize = 15.sp, color = Ink)
            Text("%.1f kg".format(Locale.GERMANY, toNext), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            Text(" bis zur Fahne bei %.0f kg".format(Locale.GERMANY, nextMilestone), fontSize = 15.sp, color = Ink)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Prognose: wann die nächsten Fahnen fallen
            val today = java.time.LocalDate.now(zone)
            val dfmt = DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY)
            val forecast = if (perWeek > 0.05) listOf(nextMilestone, nextMilestone - 5).map { f ->
                "%.0f kg: ca. %s".format(Locale.GERMANY, f, today.plusDays(((cur - f) / perWeek * 7).toLong().coerceAtLeast(1)).format(dfmt))
            } else listOf("Noch zu wenig Einträge", "für eine Prognose")
            FlipTile(Modifier.weight(1f), GreenTint, GreenDark,
                front = { Tile((if (perWeek >= 0) "−" else "+") + "%.1f kg".format(Locale.GERMANY, kotlin.math.abs(perWeek)), "Schnitt pro Woche", GreenTint, GreenDark, Modifier.fillMaxWidth()) },
                back = { _ -> listOf("Bei dem Tempo:") + forecast })
            val comps = comparisons(lost)
            FlipTile(Modifier.weight(1f), YellowTint, YellowDark,
                front = { Tile("${max(0, (lost / 0.25).toInt())}", "Päckchen Butter", YellowTint, YellowDark, Modifier.fillMaxWidth()) },
                back = { i -> comps[i % comps.size] })
        }
        Text("Tipp auf die Kacheln für mehr", fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(8.dp))
        val fmt = DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY)
        Text("Start %.1f kg am %s · %d Einträge".format(Locale.GERMANY, start, Instant.ofEpochMilli(list.first().time).atZone(zone).format(fmt), list.size),
            fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(10.dp))
        androidx.compose.material3.Button(onClick = onWeigh, modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Green)) {
            Text("Gewicht eintragen", fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Kurve, die sich beim Öffnen zeichnet, mit Fahnen alle 5 kg (erreicht = gold) und deinem Bild am Ende. */
@Composable
fun WeightChart(store: Store, list: List<Store.Weight>, tick: Int) {
    val anim = remember(tick) { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(tick) {
        anim.snapTo(0f)
        anim.animateTo(1f, androidx.compose.animation.core.tween(1600, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val start = list.first().kg
    val hi = list.maxOf { it.kg } + 0.8
    val lo = minOf(list.minOf { it.kg }, kotlin.math.floor((list.last().kg - 0.001) / 5.0) * 5.0) - 0.8
    val flags = generateSequence(kotlin.math.floor(start / 5.0) * 5.0) { it - 5.0 }.takeWhile { it > lo }.toList()
    val chartH = 170.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(chartH)) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val padL = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
        val padR = with(androidx.compose.ui.platform.LocalDensity.current) { 22.dp.toPx() }
        val padV = 18f
        val t0 = list.first().time.toFloat(); val t1 = list.last().time.toFloat()
        fun x(t: Long) = padL + (if (t1 > t0) (t - t0) / (t1 - t0) else 1f) * (wPx - padL - padR)
        fun y(kg: Double) = padV + ((hi - kg) / (hi - lo)).toFloat() * (hPx - 2 * padV)
        Canvas(Modifier.fillMaxWidth().height(chartH)) {
            flags.forEach { f ->
                val reached = list.last().kg <= f
                val fy = y(f)
                val col = if (reached) Color(0xFFF2A600) else Color(0xFFB0B5BC)
                drawLine(col, Offset(46.dp.toPx(), fy), Offset(size.width, fy), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                drawRoundRect(col, Offset(0f, fy - 10.dp.toPx()), androidx.compose.ui.geometry.Size(42.dp.toPx(), 20.dp.toPx()),
                    androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
            }
            if (list.size >= 2) {
                val line = Path(); val area = Path()
                val n = list.size
                val upto = anim.value * (n - 1)
                var lastX = x(list[0].time); var lastY = y(list[0].kg)
                line.moveTo(lastX, lastY); area.moveTo(lastX, size.height); area.lineTo(lastX, lastY)
                for (i in 1 until n) {
                    if (i - 1 > upto) break
                    val f = (upto - (i - 1)).coerceIn(0f, 1f)
                    val px = x(list[i - 1].time) + (x(list[i].time) - x(list[i - 1].time)) * f
                    val py = y(list[i - 1].kg) + (y(list[i].kg) - y(list[i - 1].kg)) * f
                    line.lineTo(px, py); area.lineTo(px, py); lastX = px; lastY = py
                }
                area.lineTo(lastX, size.height); area.close()
                drawPath(area, Green.copy(alpha = 0.14f))
                drawPath(line, Green, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                list.forEachIndexed { i, w -> if (i <= upto && i < n - 1) {
                    drawCircle(Color.White, 5.dp.toPx(), Offset(x(w.time), y(w.kg)))
                    drawCircle(GreenDark, 3.5.dp.toPx(), Offset(x(w.time), y(w.kg)))
                } }
            }
        }
        // Beschriftung der Fahnen
        flags.forEach { f ->
            Text("%.0f".format(Locale.GERMANY, f), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.offset(x = 0.dp,
                    y = with(androidx.compose.ui.platform.LocalDensity.current) { y(f).toDp() } - 7.dp).width(42.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        // Profilbild am aktuellen Punkt
        val d = androidx.compose.ui.platform.LocalDensity.current
        val endX = if (list.size >= 2) x(list.last().time) else wPx / 2
        val endY = y(list.last().kg)
        Box(Modifier.offset(x = with(d) { endX.toDp() } - 17.dp, y = with(d) { endY.toDp() } - 17.dp)
            .graphicsLayer { alpha = ((anim.value - 0.8f) / 0.2f).coerceIn(0f, 1f); scaleX = 0.6f + 0.4f * alpha; scaleY = scaleX }) {
            Avatar(store, 34.dp, ring = Green, tick = tick)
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


/** Lustige Vergleiche für die abgenommenen Kilo. */
fun comparisons(kg: Double): List<List<String>> {
    val k = max(0.0, kg)
    fun f(v: Double) = if (v >= 10) "%.0f".format(Locale.GERMANY, v) else "%.1f".format(Locale.GERMANY, v)
    return listOf(
        listOf("Das sind", "${f(k / 0.25)} Päckchen Butter", "à 250 g"),
        listOf("So viel wie", "${f(k / 13.0)} volle Wasserkästen", "à ca. 13 kg"),
        listOf("So schwer wie", "${f(k / 3.5)} Neugeborene", "à ca. 3,5 kg"),
        listOf("Das entspricht", "${f(k / 7.0)} Bowlingkugeln", "à ca. 7 kg"),
        listOf("Oder", "${f(k / 1.0)} Tüten Milch", "à 1 Liter"),
        listOf("So viel wie", "${f(k / 17.0)} volle Bierkästen", "à ca. 17 kg"),
    )
}

/**
 * Kachel, die sich beim Antippen umdreht wie eine Karte. Hinten stehen mehr Infos,
 * und bei jedem neuen Umdrehen kommt die nächste Seite dran.
 */
@Composable
fun FlipTile(modifier: Modifier, bg: Color, fg: Color, front: @Composable () -> Unit, back: (Int) -> List<String>) {
    var flipped by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(0) }
    val rot by androidx.compose.animation.core.animateFloatAsState(if (flipped) 180f else 0f, androidx.compose.animation.core.tween(450), label = "flip")
    Box(
        modifier.graphicsLayer { rotationY = rot; cameraDistance = 14f * density }
            .clickable { if (flipped) { flipped = false; page++ } else flipped = true },
    ) {
        if (rot <= 90f) front()
        else Box(
            Modifier.matchParentSize().graphicsLayer { rotationY = 180f }.clip(RoundedCornerShape(22.dp))
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(bg, Color.White, 0.3f), bg)))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column {
                back(page).forEachIndexed { i, line ->
                    Text(line, fontSize = if (i == 1) 15.sp else 12.sp, lineHeight = if (i == 1) 17.sp else 14.sp,
                        fontWeight = if (i == 1) FontWeight.ExtraBold else FontWeight.Medium, color = fg, maxLines = 2)
                }
            }
        }
    }
}
