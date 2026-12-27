package de.lehner.albgaenger

import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

// ------------------------------------------------------------------ Glanz-Grundlagen

/** Glanz-Fläche wie bei den Kacheln: Verlauf, Lichtstreifen oben, feiner weißer Rand, weicher Schatten. */
fun Modifier.gloss(bg: Color, accent: Color, radius: Dp = 18.dp, elevation: Dp = 4.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    if (bg == Color.White || bg.luminance() > 0.85f) return this.clip(shape).background(Color.White.copy(alpha = 0.08f)).border(1.dp, Color.White.copy(alpha = 0.14f), shape)
    val top = lerp(bg, Color.White, 0.55f)
    val bottom = lerp(bg, accent, 0.06f)
    return this
        .shadow(elevation, shape, ambientColor = accent.copy(alpha = 0.22f), spotColor = accent.copy(alpha = 0.22f))
        .clip(shape)
        .background(Brush.verticalGradient(listOf(top, bg, bottom)))
        .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
}

/** Drückt beim Antippen leicht ein und federt zurück, wie man es von iPhone-Tasten kennt. */
@Composable
fun Pressable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(pressed) { if (pressed) Haptics.tick(ctx) }
    val s by animateFloatAsState(if (pressed) 0.93f else 1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium), label = "press")
    Box(modifier.scale(s).clickable(interactionSource = src, indication = null, onClick = onClick), contentAlignment = Alignment.Center, content = content)
}

// ------------------------------------------------------------------ Felder

/** Weiches Glanz-Feld mit Beschriftung, großer Zahl und Einheit. Antippen öffnet das passende Tastenfeld. */
@Composable
fun GlassField(label: String, value: String, unit: String, accent: Color, modifier: Modifier = Modifier, placeholder: String = "Antippen", onClick: () -> Unit) {
    Pressable(onClick, modifier) {
        Column(Modifier.fillMaxWidth().gloss(Color(0xFFF3F4F6), accent).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value.ifEmpty { placeholder }, fontSize = if (value.isEmpty()) 18.sp else 24.sp, fontWeight = FontWeight.ExtraBold,
                    color = if (value.isEmpty()) Muted.copy(alpha = 0.6f) else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (unit.isNotEmpty() && value.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(unit, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 3.dp), maxLines = 1)
                }
            }
        }
    }
}

/** Glanz-Feld für Text (z. B. Name). Beim Antippen leuchtet ein Ring in der Reiterfarbe. */
@Composable
fun GlassTextField(label: String, value: String, accent: Color, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var focus by remember { mutableStateOf(false) }
    val ring = if (focus) Modifier.border(2.5.dp, accent, RoundedCornerShape(18.dp)) else Modifier
    Column(modifier.fillMaxWidth().gloss(if (focus) Color.White else Color(0xFFF3F4F6), accent).then(ring).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (focus) lerp(accent, Ink, 0.35f) else Muted)
        BasicTextField(
            value, onChange, singleLine = true,
            textStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink),
            cursorBrush = SolidColor(accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focus = it.isFocused },
        )
    }
}

/** Plus/Minus-Feld mit Schnellwahl, ganz ohne Tastatur. Antippen der Zahl öffnet zusätzlich das Zahlenfeld. */
@Composable
fun StepperField(
    label: String, value: Int, unit: String, step: Int, range: IntRange, quick: List<Int>, accent: Color,
    onPad: () -> Unit, onChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Muted)
        Row(Modifier.fillMaxWidth().gloss(Color(0xFFF3F4F6), accent, radius = 22.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundKey("−", Color.White, accent) { onChange((value - step).coerceIn(range)) }
            Pressable(onPad, Modifier.weight(1f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%,d".format(Locale.GERMANY, value), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1)
                    Text(unit, fontSize = 12.sp, color = Muted, maxLines = 1)
                }
            }
            RoundKey("+", accent, Color.White) { onChange((value + step).coerceIn(range)) }
        }
        FlowChips(quick, value, accent) { onChange(it) }
    }
}

@Composable
private fun RoundKey(t: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Pressable(onClick, Modifier.size(46.dp).gloss(bg, if (bg == Color.White) Ink else bg, radius = 23.dp, elevation = 3.dp)) {
        Text(t, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

@Composable
private fun FlowChips(items: List<Int>, sel: Int, accent: Color, onPick: (Int) -> Unit) {
    // Zwei Reihen à zwei, damit nichts abgeschnitten wird – auf Handy und Tablet gleich.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { v ->
                    val on = v == sel
                    Pressable({ onPick(v) }, Modifier.weight(1f).gloss(if (on) accent else lerp(accent, Color.White, 0.85f), accent, radius = 999.dp, elevation = if (on) 3.dp else 1.dp)
                        .padding(vertical = 8.dp)) {
                        Text("%,d".format(Locale.GERMANY, v), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (on) Color.White else lerp(accent, Ink, 0.4f), maxLines = 1)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ------------------------------------------------------------------ Fenster

/** Kompaktes Fenster: höchstens 360 dp breit, mittig, auf Handy und Tablet gleich groß. */
@Composable
fun PadSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { onDismiss() }.systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.padding(16.dp).widthIn(max = 360.dp).fillMaxWidth().heightIn(max = 760.dp)
                    .shadow(24.dp, RoundedCornerShape(32.dp))
                    .clip(RoundedCornerShape(32.dp))
                    .background(Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.08f))))
                    .border(1.dp, Color.White, RoundedCornerShape(32.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun PadKey(t: String, modifier: Modifier, bg: Color = Color(0xFFF1F3F4), fg: Color = Ink, size: Int = 26, onClick: () -> Unit) {
    Pressable(onClick, modifier.height(58.dp).gloss(bg, if (bg == Color(0xFFF1F3F4)) Ink else bg, radius = 18.dp, elevation = 2.dp)) {
        Text(t, fontSize = size.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
    }
}

@Composable
private fun PadButtons(accent: Color, ok: String, onCancel: () -> Unit, onOk: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        extra?.invoke()
        Spacer(Modifier.weight(1f))
        Pressable(onCancel, Modifier.gloss(Color(0xFFF1F3F4), Ink, radius = 999.dp, elevation = 1.dp).padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text("Abbrechen", fontWeight = FontWeight.Bold, color = Ink)
        }
        Pressable(onOk, Modifier.gloss(accent, accent, radius = 999.dp).padding(horizontal = 22.dp, vertical = 12.dp)) {
            Text(ok, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
    }
}

enum class PadMode { INT, DECIMAL, DATE }

/**
 * Eigenes Zahlenfeld mit großen Tasten. DECIMAL hat ein Komma, DATE setzt die Punkte selbst (TT.MM.JJJJ).
 * [hint] zeigt unter der Zahl z. B. die Veränderung zur letzten Woche.
 */
@Composable
fun NumberPadDialog(
    title: String, initial: String, unit: String, accent: Color, mode: PadMode = PadMode.INT, maxLen: Int = 6,
    hint: (String) -> String? = { null }, error: String = "", onDismiss: () -> Unit, onOk: (String) -> Unit,
) {
    var raw by remember { mutableStateOf(if (mode == PadMode.DATE) initial.filter(Char::isDigit) else initial) }
    var fresh by remember { mutableStateOf(true) }
    val shown = if (mode == PadMode.DATE) dateMask(raw) else if (mode == PadMode.INT) raw.toIntOrNull()?.let { "%,d".format(Locale.GERMANY, it) } ?: raw else raw
    fun type(c: Char) {
        var r = if (fresh) "" else raw
        fresh = false
        when (mode) {
            PadMode.DATE -> if (r.length < 8) r += c
            PadMode.DECIMAL -> {
                if (c == ',') { if (!r.contains(',')) r = (r.ifEmpty { "0" }) + "," }
                else if (r.substringAfter(',', "").length < 1 || !r.contains(',')) { if (r.length < maxLen) r += c }
            }
            PadMode.INT -> if (r.length < maxLen) r = (r + c).trimStart('0').ifEmpty { "0" }
        }
        raw = r
    }
    PadSheet(onDismiss) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            Text(shown.ifEmpty { if (mode == PadMode.DATE) "TT.MM.JJJJ" else "0" }, fontSize = if (mode == PadMode.DATE) 40.sp else 50.sp,
                fontWeight = FontWeight.ExtraBold, color = if (shown.isEmpty()) Muted.copy(alpha = 0.4f) else lerp(accent, Ink, 0.25f), maxLines = 1)
            if (unit.isNotEmpty()) { Spacer(Modifier.width(6.dp)); Text(unit, fontSize = 20.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp)) }
        }
        val h = hint(raw)
        val msg = error.ifEmpty { h ?: "" }
        if (msg.isNotEmpty()) Text(msg, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (error.isNotEmpty()) Red else lerp(accent, Ink, 0.3f),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"),
            listOf(if (mode == PadMode.DECIMAL) "," else "", "0", "⌫"))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.forEach { k ->
                        when (k) {
                            "" -> Spacer(Modifier.weight(1f))
                            "⌫" -> PadKey(k, Modifier.weight(1f), bg = Color(0xFFE6E8EB), size = 22) { fresh = false; raw = raw.dropLast(1) }
                            else -> PadKey(k, Modifier.weight(1f)) { type(k[0]) }
                        }
                    }
                }
            }
        }
        PadButtons(accent, "OK", onDismiss, { onOk(if (mode == PadMode.DATE) dateMask(raw) else raw) })
    }
}

private fun dateMask(d: String): String = buildString {
    d.forEachIndexed { i, c -> if (i == 2 || i == 4) append('.'); append(c) }
}

/**
 * Uhrzeit wie im Familienplaner: vier große Ziffern, Zahlenblock, rechts die Minuten 15, 30, 45, 00
 * (ohne Doppelpunkt davor), unten −1h und +1h.
 */
@Composable
fun TimePadDialog(title: String, hour: Int, minute: Int, accent: Color, onDismiss: () -> Unit, onOk: (Int, Int) -> Unit) {
    val d = remember { mutableStateOf("%02d%02d".format(hour, minute).toCharArray().toMutableList()) }
    var pos by remember { mutableStateOf(0) }
    val dark = Color(0xFF16244A)
    fun set(list: MutableList<Char>) { d.value = list.toMutableList() }
    fun digit(n: Char) {
        val l = d.value.toMutableList()
        when (pos) {
            0 -> if (n > '2') { l[0] = '0'; l[1] = n; pos = 2 } else { l[0] = n; if (n == '2' && l[1] > '3') l[1] = '3'; pos = 1 }
            1 -> if (l[0] == '2' && n > '3') return else { l[1] = n; pos = 2 }
            2 -> if (n > '5') { l[2] = '0'; l[3] = n; pos = 0 } else { l[2] = n; pos = 3 }
            else -> { l[3] = n; pos = 0 }
        }
        set(l)
    }
    fun minutes(m: Int) { val l = d.value.toMutableList(); val s = "%02d".format(m); l[2] = s[0]; l[3] = s[1]; set(l); pos = 0 }
    fun shift(by: Int) {
        val l = d.value.toMutableList(); val h = ((("" + l[0] + l[1]).toInt() + by) % 24 + 24) % 24
        val s = "%02d".format(h); l[0] = s[0]; l[1] = s[1]; set(l)
    }
    PadSheet(onDismiss) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            (0..3).forEach { i ->
                if (i == 2) Text(":", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(horizontal = 4.dp))
                val cur = pos == i
                Pressable({ pos = i }, Modifier.padding(horizontal = 3.dp).width(54.dp).height(68.dp)
                    .gloss(if (cur) Color.White else Color(0xFFF1F3F4), accent, radius = 16.dp, elevation = if (cur) 5.dp else 1.dp)
                    .then(if (cur) Modifier.border(2.5.dp, accent, RoundedCornerShape(16.dp)) else Modifier)) {
                    Text(d.value[i].toString(), fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Ink)
                }
            }
        }
        val grid = listOf(listOf("1", "2", "3", "15"), listOf("4", "5", "6", "30"), listOf("7", "8", "9", "45"), listOf("−1h", "0", "+1h", "00"))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            grid.forEachIndexed { ri, r ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.forEachIndexed { ci, k ->
                        when {
                            ci == 3 -> PadKey(k, Modifier.weight(1f), bg = dark, fg = Yellow) { minutes(k.toInt()) }
                            k == "−1h" -> PadKey(k, Modifier.weight(1f), bg = Color(0xFFE6E8EB), size = 18) { shift(-1) }
                            k == "+1h" -> PadKey(k, Modifier.weight(1f), bg = Color(0xFFE6E8EB), size = 18) { shift(1) }
                            else -> PadKey(k, Modifier.weight(1f)) { digit(k[0]) }
                        }
                    }
                }
            }
        }
        PadButtons(accent, "OK", onDismiss, {
            val s = d.value.joinToString("")
            onOk(s.take(2).toInt().coerceIn(0, 23), s.drop(2).toInt().coerceIn(0, 59))
        })
    }
}
