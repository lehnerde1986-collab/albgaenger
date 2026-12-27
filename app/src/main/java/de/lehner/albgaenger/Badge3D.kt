package de.lehner.albgaenger

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch

/**
 * Kristall-Sechseck in echtem 3D: vorab gerenderte Drehung (32 Bilder je Stufe und Symbol).
 * Stufen 0–4 = Bronze … Diamant, alles darunter = noch offen (grau).
 */
object Badge3D {
    const val FRAMES = 24
    private const val PX = 192
    private val cache = HashMap<String, ImageBitmap>()
    /** Eigenes Symbol + Edelstein-Stufe je Ausflugsziel. */
    private val POI = mapOf(
        "Bärenhöhle" to ("baer" to 0),
        "Nebelhöhle" to ("nebel" to 0),
        "Schloss Lichtenstein" to ("lichtenstein" to 2),
        "Traifelberg" to ("traifelberg" to 3),
        "Roßbergturm" to ("rossberg" to 1),
        "Wackerstein" to ("wacker" to 4),
        "Segelflugplatz Eisberg" to ("segelflug" to 1),
        "Georgskirche Dottingen" to ("kirche" to 4),
        "Höhnriß-Neuben" to ("fernglas" to 3),
        "Burgruine Hohenwittlingen" to ("ruine" to 2),
        "Schloss Münsingen" to ("schloss" to 2),
        "Beutenlay" to ("gipfelkreuz" to 3),
        "Biosphärenzentrum" to ("blatt" to 1),
        "Altes Lager" to ("lager" to 2),
        "Gänsewag" to ("gans" to 3),
        "Gruorn" to ("gruorn" to 4),
        "Geheimtipp" to ("wacker" to 4),
    )
    /** Eigenes Symbol + Edelstein-Stufe je Abzeichen. */
    private val BADGE = mapOf(
        "Erste Runde" to ("ersterunde" to 3),
        "10 km Kinderwagen" to ("kiwa10" to 2),
        "25 km Kinderwagen" to ("kiwa25" to 2),
        "50 km Kinderwagen" to ("kiwa50" to 2),
        "100 km Kinderwagen" to ("kiwa100" to 2),
        "Kinderwagen-Profi" to ("kiwaprofi" to 2),
        "Frühaufsteher" to ("frueh" to 0),
        "Nachtwanderer" to ("nacht" to 4),
        "3 Tage Serie" to ("serie3" to 0),
        "7 Tage Serie" to ("serie7" to 0),
        "Ganz Sonnenbühl" to ("sonnenbuehl" to 3),
        "Rund um Sonnenbühl" to ("rund" to 3),
        "Langstrecke" to ("langstrecke" to 3),
        "Erster Lauf" to ("lauf" to 0),
        "5 km gejoggt" to ("lauf5" to 4),
        "100 km gesamt" to ("ersterunde100" to 3),
        "Stempelsammler" to ("stempel" to 3),
        "Erstes Training" to ("training" to 0),
        "Echter Liegestütz" to ("liegestuetz" to 0),
        "1 Minute Plank" to ("plank60" to 0),
        "10 Trainings" to ("zehn10" to 0),
        "Ausgeschlafen" to ("schlaf" to 4),
        "Uhrwerk" to ("uhrwerk" to 1),
        "Tiefseetaucher" to ("tiefsee" to 1),
        "Papa-Nacht überstanden" to ("papa" to 4),
        "Schlaf + Schritte" to ("schlafschritte" to 3),
    )
    /** Asset und Stufe für ein Abzeichen oder Ausflugsziel nach Namen; sonst nach Art. */
    fun forName(name: String, icon: String, color: Long): Pair<String, Int> = POI[name] ?: BADGE[name] ?: (kind(icon) to tierOf(color))
    fun kind(icon: String) = when (icon) { "route", "pin" -> "pin"; "sun" -> "sun"; "home" -> "home"; "scale" -> "scale"; else -> "pin" }
    /** Farbe der alten Abzeichen → Edelstein-Stufe. */
    fun tierOf(color: Long): Int = when ((color and 0xFFFFFF).toInt()) {
        0xD4EC00 -> 2; 0xE8336A, 0xFF5A5F -> 0; 0x8E44FF, 0x6D4AFF -> 4; 0x2F80ED, 0x16244A -> 1; else -> 3
    }
    private fun load(c: android.content.Context, k: String): ImageBitmap? = cache[k] ?: runCatching {
        c.assets.open("badges/badge_$k.webp").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
    }.getOrNull()?.also { cache[k] = it }
    /** Bildstreifen; für noch offene (tier < 0) wird die erste vorhandene Stufe grau gezeichnet. */
    fun strip(c: android.content.Context, kind: String, tier: Int): ImageBitmap? {
        if (tier in 0..4) load(c, "${kind}_$tier")?.let { return it }
        for (t in 0..4) load(c, "${kind}_$t")?.let { return it }
        return load(c, "pin_${tier.coerceIn(0, 4)}")
    }
    private val grey = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) })

    /** Zeichnet das Abzeichen; [turns] = Drehung in Umdrehungen (0 = von vorn). */
    @Composable
    fun Draw(kind: String, tier: Int, size: Dp, turns: Float = 0f, modifier: Modifier = Modifier) {
        val c = LocalContext.current
        val img = remember(kind, tier) { strip(c, kind, tier) } ?: return
        Canvas(modifier.size(size)) {
            val f = (((turns % 1f) + 1f) % 1f * FRAMES).toInt().coerceIn(0, FRAMES - 1)
            val d = this.size.minDimension.toInt()
            drawImage(img, IntOffset(f * PX, 0), IntSize(PX, PX), dstSize = IntSize(d, d), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                colorFilter = if (tier < 0) grey else null, alpha = if (tier < 0) 0.6f else 1f)
        }
    }

    /** Antippen = zweimal drehen, wischen = mit dem Finger drehen. */
    @Composable
    fun Spinnable(kind: String, tier: Int, size: Dp, spinOnShow: Boolean = false, modifier: Modifier = Modifier) {
        val a = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(spinOnShow) { if (spinOnShow) a.animateTo(2f, tween(1600, easing = FastOutSlowInEasing)) }
        Draw(kind, tier, size, a.value, modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = { scope.launch { a.animateTo(kotlin.math.round(a.value), tween(500, easing = FastOutSlowInEasing)) } },
            ) { _, dx -> scope.launch { a.snapTo(a.value + dx / 600f) } }
        })
    }
}
