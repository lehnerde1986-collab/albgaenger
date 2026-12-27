package de.lehner.albgaenger

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Kurzer, knackiger Tick wie bei der Apple Watch. */
object Haptics {
    private var vib: Vibrator? = null
    fun thud(c: Context) {
        try {
            val v = vib ?: (if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
                else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)).also { vib = it } ?: return
            if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            else v.vibrate(VibrationEffect.createOneShot(40, 255))
        } catch (_: Exception) { }
    }
    fun tick(c: Context) {
        try {
            val v = vib ?: (if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
                else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)).also { vib = it } ?: return
            if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            else v.vibrate(VibrationEffect.createOneShot(12, 120))
        } catch (_: Exception) { }
    }
}

/** Drückt sich beim Antippen sichtbar ein (kleiner, flacher Schatten, dunkler Glanz) und tickt kurz. */
@Composable
private fun pressState(): Pair<MutableInteractionSource, Float> {
    val c = LocalContext.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    LaunchedEffect(pressed) { if (pressed) Haptics.tick(c) }
    val p by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "press")
    return src to p
}

/**
 * Hauptknopf: glänzende 3D-Glas-Pille im Verlauf Petrol → Lila → Neon, innen helle Pille mit dunkler Schrift.
 */
@Composable
fun GlowButton(text: String, modifier: Modifier = Modifier.fillMaxWidth(), height: Dp = 54.dp, onClick: () -> Unit) {
    val (src, p) = pressState()
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier.height(height)
            .graphicsLayer { scaleX = 1f - 0.04f * p; scaleY = 1f - 0.06f * p; translationY = 2.dp.toPx() * p }
            .shadow((12 - 9 * p).dp, shape, spotColor = ChartEnd, ambientColor = ChartStart)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(ChartStart, ChartEnd, Neon)))
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // Glanz oben (Glas), beim Drücken dunkler
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.55f - 0.4f * p), 0.5f to Color.White.copy(alpha = 0f),
            1f to Color.Black.copy(alpha = 0.10f + 0.15f * p))))
        Box(Modifier.matchParentSize().border(1.dp, Color.White.copy(alpha = 0.12f), shape))
        Box(
            Modifier.padding(5.dp).clip(shape)
                .background(Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.08f))))
                .border(1.dp, Color.White, shape)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Text(text, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1) }
    }
}

/** Nebenknopf: helle Glas-Pille mit Verlaufs-Rand, drückt sich genauso ein. */
@Composable
fun GlassButton(text: String, modifier: Modifier = Modifier.fillMaxWidth(), height: Dp = 48.dp, onClick: () -> Unit) {
    val (src, p) = pressState()
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier.height(height)
            .graphicsLayer { scaleX = 1f - 0.04f * p; scaleY = 1f - 0.06f * p; translationY = 2.dp.toPx() * p }
            .shadow((8 - 6 * p).dp, shape, spotColor = ChartStart.copy(alpha = 0.6f))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.08f).copy(alpha = 1f))))
            .border(2.dp, Brush.horizontalGradient(listOf(ChartStart, ChartEnd)), shape)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.7f - 0.5f * p), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.04f + 0.10f * p))))
        Text(text, color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp))
    }
}


/** Seitenrand der Bildschirme: aufgeklappt (breit) 10 dp, zugeklappt 5 dp. */
@Composable
fun edge(): Dp = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 10.dp else 5.dp
