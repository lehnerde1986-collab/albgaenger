package de.lehner.albgaenger

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

object YearNav { var open by mutableStateOf(false) }

/** Jahresrückblick: zwischen 15. Dezember und 31. Januar auf der Startseite. */
fun yearReviewYear(today: LocalDate = LocalDate.now()): Int? = when {
    today.monthValue == 12 && today.dayOfMonth >= 15 -> today.year
    today.monthValue == 1 -> today.year - 1
    else -> null
}

private class Slide(val top: String, val big: String, val bottom: String, val colors: List<Color>, val count: Double? = null, val fmt: (Double) -> String = { "" })

@Composable
fun YearReview(store: Store, walks: List<Walk>, progress: Progress, onClose: () -> Unit) {
    val c = LocalContext.current
    val year = yearReviewYear() ?: LocalDate.now().year
    val zone = ZoneId.systemDefault()
    val slides = remember(walks) {
        val ws = walks.filter { Instant.ofEpochMilli(it.start).atZone(zone).year == year }
        val steps = store.dailySteps.filterKeys { it.startsWith("$year-") }.values.sum()
        val km = ws.sumOf { it.km }
        val stroller = ws.filter { it.stroller == 1 }.sumOf { it.km }
        val longest = ws.maxByOrNull { it.km }
        val months = ws.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).monthValue }.mapValues { e -> e.value.sumOf { it.km } }
        val bestM = months.maxByOrNull { it.value }
        val hours = ws.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).hour / 3 }.maxByOrNull { it.value.size }?.key
        val tod = when (hours) { 0, 1 -> "nachts"; 2 -> "ganz früh am Morgen"; 3 -> "morgens"; 4 -> "mittags"; 5 -> "am Nachmittag"; 6 -> "am Abend"; else -> "spätabends" }
        val badges = Collection.entries(store, walks).count { it.state.earned }
        val orte = Orte.result.values.count { it.crossed }
        val de = { d: Double -> "%,d".format(Locale.GERMANY, d.toLong()) }
        val km1 = { d: Double -> "%.1f".format(Locale.GERMANY, d) }
        val P = Color(0xFF00A396); val L = Color(0xFF8E44FF); val K = Color(0xFFFF4FB0); val N = Color(0xFF141A3C)
        listOfNotNull(
            Slide("Dein Albgänger-Jahr", "$year", "Tippen für weiter", listOf(N, Color(0xFF3B1C6E))),
            Slide("Du bist gelaufen", "", "Kilometer – in ${ws.size} Touren", listOf(P, L), km, km1),
            Slide("Das waren", "", "Schritte", listOf(L, K), steps.toDouble(), de),
            if (stroller > 0) Slide("Davon mit Kinderwagen", "", "Kilometer 👶", listOf(K, Color(0xFFFF8A3D)), stroller, km1) else null,
            longest?.let { Slide("Deine längste Tour", "", "Kilometer am " + Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate().let { d -> "${d.dayOfMonth}. ${d.month.getDisplayName(TextStyle.FULL, Locale.GERMANY)}" }, listOf(Color(0xFFE6FF2E), P), it.km, km1) },
            bestM?.let { Slide("Dein stärkster Monat", it.key.let { m -> java.time.Month.of(m).getDisplayName(TextStyle.FULL, Locale.GERMANY) }, km1(it.value) + " km", listOf(P, Color(0xFF2EE6FF))) },
            Slide("Am liebsten unterwegs", tod, "", listOf(N, L)),
            Slide("Gesammelt", "", "Abzeichen-Stufen" + if (orte > 0) " · $orte Ortsteile durchquert" else "", listOf(L, Color(0xFF00F5C8)), badges.toDouble(), de),
            Slide("Danke fürs Laufen,", store.profileName.substringBefore(' ').ifBlank { "Albgänger" } + "!", "Auf ein starkes ${year + 1} 🏔️", listOf(N, Color(0xFF3B1C6E))),
        )
    }
    var i by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().pointerInput(slides) {
        detectTapGestures { o -> if (o.x < size.width * 0.3f) i = (i - 1).coerceAtLeast(0) else if (i < slides.lastIndex) { i++; Haptics.tick(c) } else onClose() }
    }) {
        AnimatedContent(i, transitionSpec = { (fadeIn(tween(400)) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(tween(250)) }, label = "yr") { k ->
            val s = slides[k]
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(s.colors)), contentAlignment = Alignment.Center) {
                Column(Modifier.padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EText(s.top, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
                    if (s.count != null) {
                        val a = remember(k) { Animatable(0f) }
                        LaunchedEffect(k) { a.animateTo(1f, tween(1400)) }
                        EText(s.fmt(s.count * a.value), fontSize = 64.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center)
                    } else EText(s.big, fontSize = 52.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFE6FF2E), textAlign = TextAlign.Center, lineHeight = 56.sp)
                    if (s.bottom.isNotEmpty()) EText(s.bottom, fontSize = 18.sp, color = Color.White, textAlign = TextAlign.Center)
                }
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            slides.indices.forEach { k -> Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = if (k <= i) 0.95f else 0.3f))) }
        }
        EText("✕", fontSize = 22.sp, color = Color.White, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 22.dp, end = 16.dp).clickable { onClose() })
    }
}

/** Karte auf der Startseite, nur zur Rückblick-Zeit. */
@Composable
fun YearReviewCard() {
    val y = yearReviewYear() ?: return
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF8E44FF), Color(0xFFFF4FB0), Color(0xFFFF8A3D))))
        .clickable { YearNav.open = true }.padding(horizontal = 18.dp, vertical = 16.dp)) {
        Column {
            EText("✨ Dein Jahr $y", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            EText("Kilometer, Orte, Abzeichen – dein Rückblick ›", fontSize = 14.sp, color = Color.White.copy(alpha = 0.9f))
        }
    }
}
