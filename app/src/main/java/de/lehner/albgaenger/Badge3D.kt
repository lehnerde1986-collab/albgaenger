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
    const val FRAMES = 32
    private const val PX = 256
    private val cache = HashMap<String, ImageBitmap>()
    /** Symbol passend zur Art des Abzeichens. */
    fun kind(icon: String) = when (icon) { "route", "pin" -> "pin"; "sun" -> "sun"; "home" -> "home"; "scale" -> "scale"; else -> "pin" }
    /** Farbe der alten Abzeichen → Edelstein-Stufe (Petrol = Mint, Gelb = Gold, Pink = Bronze, Lila = Diamant, Blau = Silber). */
    fun tierOf(color: Long): Int = when ((color and 0xFFFFFF).toInt()) {
        0xD4EC00 -> 2; 0xE8336A, 0xFF5A5F -> 0; 0x8E44FF, 0x6D4AFF -> 4; 0x2F80ED, 0x16244A -> 1; else -> 3
    }
    private fun load(c: android.content.Context, k: String): ImageBitmap? = cache[k] ?: runCatching {
        c.assets.open("badges/badge_$k.webp").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
    }.getOrNull()?.also { cache[k] = it }
    fun strip(c: android.content.Context, kind: String, tier: Int): ImageBitmap? {
        val t = if (tier in 0..4) tier else 5
        return load(c, "${kind}_$t") ?: load(c, "${kind}_3") ?: load(c, "pin_$t")
    }

    /** Zeichnet das Abzeichen; [turns] = Drehung in Umdrehungen (0 = von vorn). */
    @Composable
    fun Draw(kind: String, tier: Int, size: Dp, turns: Float = 0f, modifier: Modifier = Modifier) {
        val c = LocalContext.current
        val img = remember(kind, tier) { strip(c, kind, tier) } ?: return
        Canvas(modifier.size(size)) {
            val f = (((turns % 1f) + 1f) % 1f * FRAMES).toInt().coerceIn(0, FRAMES - 1)
            val d = this.size.minDimension.toInt()
            drawImage(img, IntOffset(f * PX, 0), IntSize(PX, PX), dstSize = IntSize(d, d), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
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
