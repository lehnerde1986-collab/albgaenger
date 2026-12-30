package de.lehner.albgaenger

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/**
 * Übersicht „Normalbereich“: jeder Wert als Zeile mit deinem persönlichen Normal-Band,
 * Punkt für heute und Pfeil im Vergleich zum Schnitt der letzten 7 Tage.
 */
object Overview {
    /** higher: true = mehr ist besser, false = weniger ist besser, null = neutral */
    data class Metric(
        val key: String, val name: String, val icon: String, val col: Color, val value: String, val unit: String,
        val now: Double?, val hist: Map<LocalDate, Double>, val higher: Boolean?, val fmt: (Double) -> String,
        val fixedBand: Pair<Double, Double>? = null, val bandName: String = "dein Normalbereich", val meaning: String,
        val avgOverride: Double? = null,
    ) {
        private val past get() = hist.filterKeys { it < LocalDate.now() }
        /** Schnitt der letzten 7 Tage (ohne heute). */
        val avg7: Double? get() = avgOverride ?: past.filterKeys { it >= LocalDate.now().minusDays(7) }.values.takeIf { it.size >= 3 }?.average()
        /** Persönliches Normal-Band: mittlere Hälfte der letzten 4 Wochen. */
        val band: Pair<Double, Double>? get() = fixedBand ?: past.values.sorted().takeIf { it.size >= 5 }?.let { v ->
            val lo = v[(v.size * 0.25).toInt()]; val hi = v[((v.size * 0.75).toInt()).coerceAtMost(v.size - 1)]
            if (hi - lo < 1e-6) (lo * 0.97) to (hi * 1.03) else lo to hi
        }
        val arrow: Int get() {
            val a = avg7 ?: return 0; val n = now ?: return 0
            val th = maxOf(abs(a) * 0.04, band?.let { (it.second - it.first) * 0.25 } ?: 0.0, 1e-6)
            return if (n - a > th) 1 else if (a - n > th) -1 else 0
        }
        /** Pfeilfarbe: grün = gute Richtung, orange = ungünstig, lila = neutral */
        val arrowGood: Boolean? get() = if (arrow == 0 || higher == null) null else (arrow > 0) == higher
        val inBand: Boolean? get() { val b = band ?: return null; val n = now ?: return null; return n >= b.first && n <= b.second }
    }

    private val de = Locale.GERMANY
    private fun hm(m: Double) = "%d:%02d".format((m / 60).toInt(), (m % 60).toInt())

    /** Alle Werte für heute samt Verlauf – läuft im Hintergrund (liest Dateien). */
    fun build(c: Context, store: Store, rest: Map<LocalDate, Long>, kcalNow: Pair<Energy.Burn, Int?>?, liveHr: Int?): List<Metric> {
        val today = LocalDate.now()
        val out = mutableListOf<Metric>()
        val w = WhoopApi.recent(c, 30).associateBy { it.date }
        // Erholung
        val fh = Form.history(c)
        Form.today(c)?.let { f ->
            out += Metric("form", "Erholung", "bolt", formColor(f), "${f.score} %", "", f.score.toDouble(), fh + (today to f.score.toDouble()), true, { "%.0f %%".format(de, it) },
                meaning = "Wie bereit dein Körper heute ist – aus Ruhepuls, HRV, Schlaf, Atmung und Hauttemperatur der letzten Nacht. Über 75 ist Topform, unter 35 braucht der Körper Ruhe.")
        }
        // Belastung (Strain 0–21)
        val strain = w.mapNotNull { (d, x) -> x.strain?.let { d to it } }.toMap()
        strain[today]?.let { s ->
            out += Metric("strain", "Belastung", "gauge", Color(0xFFFF4FB0), "%.1f".format(de, s), "von 21", s, strain, null, { "%.1f".format(de, it) },
                meaning = "Wie stark Herz und Kreislauf heute gefordert waren (0–21). Bis 10 ist leicht, 10–14 mittel, ab 14 ein harter Tag. Der Wert steigt im Lauf des Tages.")
        }
        // Schlaf (Mittel aus Handy/Uhr und Band)
        val nights = Sleep.nights(c).associateBy { it.date }
        val sleep = (0 until 30).mapNotNull { i -> val d = today.minusDays(i.toLong())
            Mix.avg(nights[d]?.asleep?.toDouble(), w[d]?.sleepMin?.toDouble())?.let { d to it } }.toMap()
        sleep[today]?.let { m ->
            out += Metric("sleep", "Schlaf", "moon", Color(0xFF6E8BFF), hm(m) + " h", "", m, sleep, true, { hm(it) + " h" },
                meaning = "Wie lange du letzte Nacht wirklich geschlafen hast (ohne Wachphasen). 7–9 Stunden sind ideal – zu wenig Schlaf macht hungriger und bremst die Erholung.")
        }
        // Schritte (heute im Vergleich zum Schnitt bis zur gleichen Uhrzeit)
        val steps = (0 until 30).associate { i -> today.minusDays(i.toLong()).let { it to store.stepsOn(it).toDouble() } }
        val frac = ((java.time.LocalTime.now().toSecondOfDay() / 3600.0 - 6) / 16).coerceIn(0.1, 1.0)
        val sAvg = (1..7).map { steps[today.minusDays(it.toLong())] ?: 0.0 }.average()
        out += Metric("steps", "Schritte", "steps", Neon, "%,d".format(de, (steps[today] ?: 0.0).toInt()), "", steps[today], steps, true, { "%,d".format(de, it.toInt()) },
            fixedBand = (sAvg * frac * 0.8) to (sAvg * frac * 1.2), bandName = "dein Schnitt bis zu dieser Uhrzeit", avgOverride = sAvg * frac,
            meaning = "Deine Schritte heute. Verglichen wird mit dem, was du an den letzten 7 Tagen bis zur gleichen Uhrzeit geschafft hast – so ist der Vergleich auch morgens fair.")
        // Ruhepuls
        val rhr = rest.mapValues { it.value.toDouble() }
        (rhr[today] ?: rhr[today.minusDays(1)])?.let { r ->
            out += Metric("pulse", "Ruhepuls", "heart", Color(0xFFFF4FB0), "%.0f".format(de, r), if (liveHr != null) "jetzt $liveHr" else "bpm", r, rhr, false, { "%.0f".format(de, it) },
                meaning = "Dein Puls im tiefsten Schlaf. Niedriger heißt meist: gut erholt und fitter. Steigt er ein paar Schläge über normal, steckt oft Müdigkeit, Alkohol oder ein Infekt dahinter.")
        }
        // HRV
        Hrv.data[today]?.let { v ->
            out += Metric("hrv", "HRV", "wave", Color(0xFF2EC8AA), "%.0f".format(de, v), "ms", v, Hrv.data, true, { "%.0f ms".format(de, it) },
                meaning = "Wie flexibel dein Herzschlag zwischen zwei Schlägen ist. Höher = entspannter und besser erholt. Der Wert schwankt stark, wichtig ist der Vergleich mit deinem eigenen Normal.")
        }
        // Kalorien-Bilanz
        val kh = (1..13).mapNotNull { i -> val d = today.minusDays(i.toLong())
            FamilyFood.cached(c, d)?.let { e -> d to (e - Energy.day(c, store, d).total).toDouble() } }.toMap()
        kcalNow?.let { (b, e) ->
            if (e != null) {
                val bal = (e - b.total).toDouble()
                out += Metric("kcal", "Kalorien", "flame", Color(0xFFFF8A3D), (if (bal > 0) "+" else "−") + "%,d".format(de, abs(bal).toInt()), "kcal", bal, kh + (today to bal), false,
                    { (if (it > 0) "+" else "−") + "%,d".format(de, abs(it).toInt()) }, fixedBand = -900.0 to -300.0, bandName = "guter Abnehm-Bereich",
                    meaning = "Gegessen minus verbraucht. Heute ist es ein Zwischenstand – bis Mitternacht kommt noch Grundumsatz dazu. 300–900 kcal Minus pro Tag sind ein gesundes Abnehm-Tempo.")
            } else out += Metric("kcal", "Kalorien", "flame", Color(0xFFFF8A3D), "%,d".format(de, b.total), "kcal verbraucht", null, emptyMap(), null, { "%,d".format(de, it.toInt()) },
                meaning = "Was du heute bisher verbraucht hast. Wenn du Essen in der Familien-App einträgst, siehst du hier deine Bilanz.")
        }
        // Gewicht
        val ws = WeighCoach.list(store).associate { WeighCoach.day(it.time) to it.kg }
        ws.entries.lastOrNull()?.let { (d, kg) ->
            val m30 = ws.filterKeys { it >= today.minusDays(30) }
            out += Metric("weight", "Gewicht", "scale", Color(0xFF7BD88F), "%.1f".format(de, kg), "kg", kg, ws, false, { "%.1f kg".format(de, it) },
                fixedBand = (m30.values.minOrNull() ?: kg) to (m30.values.maxOrNull() ?: kg), bandName = "deine Spanne der letzten 4 Wochen",
                avgOverride = ws.filterKeys { it < d && it >= d.minusDays(14) }.values.takeIf { it.isNotEmpty() }?.average(),
                meaning = "Dein letztes Wiegen. Verglichen wird mit dem Schnitt deiner Wiegungen aus den 2 Wochen davor – einzelne Tage schwanken durch Wasser bis zu 1 kg.")
        }
        // Atmung
        val resp = w.mapNotNull { (d, x) -> x.resp?.let { d to it } }.toMap()
        (resp[today] ?: resp[today.minusDays(1)])?.let { r ->
            out += Metric("resp", "Atmung", "lung", Color(0xFF6E8BFF), "%.1f".format(de, r), "/min", r, resp, null, { "%.1f /min".format(de, it) },
                meaning = "Atemzüge pro Minute im Schlaf. Der Wert ist bei jedem sehr stabil – steigt er um 1 oder mehr über dein Normal, ist das oft ein frühes Zeichen für einen Infekt.")
        }
        // Sauerstoff
        val o2 = w.mapNotNull { (d, x) -> x.spo2?.let { d to it } }.toMap()
        (o2[today] ?: o2[today.minusDays(1)])?.let { o ->
            out += Metric("spo2", "Sauerstoff", "drop", Color(0xFF2EC8AA), "%.0f".format(de, o), "%", o, o2, true, { "%.0f %%".format(de, it) },
                fixedBand = 95.0 to 100.0, bandName = "gesunder Bereich",
                meaning = "Wie viel Sauerstoff dein Blut im Schlaf transportiert. 95–100 % ist normal. Dauerhaft darunter wäre etwas für den Arzt.")
        }
        // Hauttemperatur (Abweichung)
        val skin = w.mapNotNull { (d, x) -> x.skinTemp?.let { d to it } }.toMap()
        (skin[today] ?: skin[today.minusDays(1)])?.let { t ->
            out += Metric("skin", "Hauttemp.", "temp", Color(0xFFFF8A3D), "%.1f".format(de, t), "°C", t, skin, null, { "%.1f °C".format(de, it) },
                meaning = "Deine Hauttemperatur im Schlaf. Wichtig ist nur die Abweichung von deinem Normal: mehr als 0,5 °C wärmer kann auf einen Infekt hindeuten.")
        }
        // Bio-Alter
        BioAge.cached(c).let { b -> b.lastOrNull()?.let { (_, v) ->
            out += Metric("bio", "Bio-Alter", "dna", Color(0xFFC9A7FF), "%.1f".format(de, v), "Jahre", v, b.toMap(), false, { "%.1f".format(de, it) },
                meaning = "Wie alt dein Körper nach Fitness-Werten wirkt (Ruhepuls, HRV, Gewicht, Bewegung). Niedriger als dein echtes Alter ist super.")
        } }
        return out
    }

    /** Persönlicher Erklärsatz mit deinen Zahlen. */
    fun explain(m: Metric): String {
        val n = m.now ?: return m.meaning
        val parts = mutableListOf<String>()
        m.avg7?.let { a ->
            val dir = when (m.arrow) { 1 -> "höher als"; -1 -> "niedriger als"; else -> "etwa wie" }
            parts += "Heute ${m.fmt(n)} – $dir dein Schnitt der letzten 7 Tage (${m.fmt(a)})."
        }
        m.band?.let { b ->
            parts += when {
                n < b.first -> "Unter ${m.bandName} (${m.fmt(b.first)} – ${m.fmt(b.second)})."
                n > b.second -> "Über ${m.bandName} (${m.fmt(b.first)} – ${m.fmt(b.second)})."
                else -> "Im ${m.bandName.replaceFirst("dein ", "deinem ").replaceFirst("deine ", "deiner ").replaceFirst("guter ", "guten ").replaceFirst("gesunder ", "gesunden ")} (${m.fmt(b.first)} – ${m.fmt(b.second)})."
            }
        } ?: run { parts += "Dein Normalbereich wird noch gelernt – dafür braucht es ein paar Tage mehr." }
        m.arrowGood?.let { parts += if (it) "Das geht in die gute Richtung. 👍" else "Das ist eher die ungünstige Richtung – kein Drama, aber im Blick behalten." }
        return parts.joinToString(" ")
    }
}

/** Eine Zeile: Name, Wert, Normal-Band mit Punkt, Pfeil zum 7-Tage-Schnitt. */
@Composable
fun NormRow(m: Overview.Metric, open: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Color.White).border(if (open) 2.dp else 1.dp, if (open) m.col else Color(0xFFE3E8EC), shape)
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(InkDark), contentAlignment = Alignment.Center) { LineIcon(m.icon, m.col, 18.dp) }
        Column(Modifier.padding(start = 10.dp).widthIn(min = 92.dp)) {
            EText(m.name, fontSize = 12.sp, color = Muted, maxLines = 1)
            Row(verticalAlignment = Alignment.Bottom) {
                EText(m.value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1)
                if (m.unit.isNotEmpty()) EText(" " + m.unit, fontSize = 11.sp, color = Muted, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
        // Band mit Punkt
        Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(26.dp)) { NormBar(m, Modifier.fillMaxSize()) }
        // Pfeil
        val ac = when (m.arrowGood) { true -> Good; false -> Warn; null -> Color(0xFF9A93D6) }
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(99.dp)).background(ac.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            EText(when (m.arrow) { 1 -> "↑"; -1 -> "↓"; else -> "→" }, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = if (m.arrowGood == null) Color(0xFF6F68B0) else ac)
        }
    }
}

@Composable
private fun NormBar(m: Overview.Metric, modifier: Modifier) {
    val b = m.band; val n = m.now
    Canvas(modifier) {
        val h = 10.dp.toPx(); val y = (size.height - h) / 2
        drawRoundRect(Color(0xFFE6E9F0), Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
        if (b == null || n == null) return@Canvas
        val span = (b.second - b.first).coerceAtLeast(1e-6)
        val lo = minOf(b.first - span * 0.9, n - span * 0.15); val hi = maxOf(b.second + span * 0.9, n + span * 0.15)
        fun x(v: Double) = ((v - lo) / (hi - lo) * size.width).toFloat()
        drawRoundRect(Color(0xFFC8F0D4), Offset(x(b.first), y), Size(x(b.second) - x(b.first), h), CornerRadius(h / 2))
        m.avg7?.let { a -> drawLine(Color(0xFF9A93D6), Offset(x(a), y - 3.dp.toPx()), Offset(x(a), y + h + 3.dp.toPx()), 2.dp.toPx()) }
        val inB = n >= b.first && n <= b.second
        // außerhalb, aber in die gute Richtung (z. B. mehr Schritte) = auch grün
        val col = if (inB || (m.higher != null && (n > b.second) == m.higher)) Good else Warn
        drawCircle(Color.White, 9.dp.toPx(), Offset(x(n), size.height / 2))
        drawCircle(col, 6.5.dp.toPx(), Offset(x(n), size.height / 2))
    }
}

/** Aufgeklappt: Erklärung deiner Werte und Verlauf der letzten 4 Wochen mit Normal-Band. */
@Composable
fun NormDetail(m: Overview.Metric, more: (() -> Unit)?) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color.White).border(1.5.dp, m.col.copy(alpha = 0.6f), shape).padding(14.dp)) {
        EText(Overview.explain(m), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink, lineHeight = 20.sp)
        EText(m.meaning, fontSize = 13.sp, color = Muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
        val pts = m.hist.entries.filter { it.key >= LocalDate.now().minusDays(27) }.sortedBy { it.key }
        if (pts.size >= 2) {
            Spacer(Modifier.height(10.dp))
            EText("Letzte 4 Wochen", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
            val b = m.band
            Canvas(Modifier.fillMaxWidth().height(120.dp).padding(top = 6.dp)) {
                val vals = pts.map { it.value } + listOfNotNull(b?.first, b?.second)
                val lo = vals.min(); val hi = vals.max(); val r = (hi - lo).coerceAtLeast(1e-6)
                val d0 = LocalDate.now().minusDays(27)
                fun x(d: LocalDate) = (java.time.temporal.ChronoUnit.DAYS.between(d0, d).toFloat() / 27f) * size.width
                fun y(v: Double) = (size.height - 6f - ((v - lo) / r * (size.height - 12f))).toFloat()
                b?.let { drawRect(Color(0xFFC8F0D4).copy(alpha = 0.7f), Offset(0f, y(it.second)), Size(size.width, y(it.first) - y(it.second))) }
                m.avg7?.let { a -> drawLine(Color(0xFF9A93D6), Offset(0f, y(a)), Offset(size.width, y(a)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))) }
                val path = Path().apply { pts.forEachIndexed { i, (d, v) -> if (i == 0) moveTo(x(d), y(v)) else lineTo(x(d), y(v)) } }
                drawPath(path, if (m.col == Neon) Color(0xFF9DB000) else m.col, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                pts.forEach { (d, v) -> drawCircle(if (m.col == Neon) Color(0xFF9DB000) else m.col, 2.5.dp.toPx(), Offset(x(d), y(v))) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFC8F0D4))); EText(" ${m.bandName.replaceFirstChar { it.uppercase() }}", fontSize = 11.sp, color = Muted) }
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.width(12.dp).height(2.dp).background(Color(0xFF9A93D6))); EText(" Ø 7 Tage", fontSize = 11.sp, color = Muted) }
            }
        }
        more?.let { f ->
            EText("Mehr dazu ›", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = InkDark,
                modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(99.dp)).background(Neon).clickable(onClick = f).padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}
