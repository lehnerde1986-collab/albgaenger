package de.lehner.albgaenger

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Eigene 3D-Symbole im Stil der Emaille-Wandernadeln – ersetzen die Standard-Emojis. */
object Icons3D {
    private val map = mapOf(
        "❤" to R.drawable.ic3d_herz, "🔥" to R.drawable.ic3d_serie, "🎯" to R.drawable.ic3d_ziel, "🌙" to R.drawable.ic3d_nacht, "😴" to R.drawable.ic3d_schlaf,
        "⚖" to R.drawable.ic3d_waage, "🏁" to R.drawable.ic3d_flagge, "🚩" to R.drawable.ic3d_flagge, "🎉" to R.drawable.ic3d_konfetti, "✨" to R.drawable.ic3d_konfetti,
        "💪" to R.drawable.ic3d_training, "🏋" to R.drawable.ic3d_training, "📍" to R.drawable.ic3d_pin, "📅" to R.drawable.ic3d_kalender, "🗓" to R.drawable.ic3d_kalender,
        "🚶" to R.drawable.ic3d_ersterunde, "👣" to R.drawable.ic3d_schritte, "👟" to R.drawable.ic3d_schritte, "🏃" to R.drawable.ic3d_lauf2, "⚡" to R.drawable.ic3d_blitz,
        "🏆" to R.drawable.ic3d_pokal, "🏅" to R.drawable.ic3d_medaille, "⭐" to R.drawable.ic3d_stern, "👶" to R.drawable.ic3d_kiwa, "💡" to R.drawable.ic3d_birne,
        "🚀" to R.drawable.ic3d_rakete, "🏰" to R.drawable.ic3d_lichtenstein, "⛰" to R.drawable.ic3d_berg, "🏔" to R.drawable.ic3d_berg, "☀" to R.drawable.ic3d_sonne,
        "👑" to R.drawable.ic3d_krone, "📈" to R.drawable.ic3d_chart, "📉" to R.drawable.ic3d_chart, "💧" to R.drawable.ic3d_tropfen, "🍽" to R.drawable.ic3d_teller,
        "🎁" to R.drawable.ic3d_geschenk, "⚙" to R.drawable.ic3d_zahnrad, "💬" to R.drawable.ic3d_sprechblase, "🌡" to R.drawable.ic3d_thermo, "🤧" to R.drawable.ic3d_thermo,
        "🌧" to R.drawable.ic3d_regen, "🌦" to R.drawable.ic3d_regen, "❄" to R.drawable.ic3d_schnee, "🌨" to R.drawable.ic3d_schnee, "🥶" to R.drawable.ic3d_kalt,
        "🌫" to R.drawable.ic3d_nebel, "💨" to R.drawable.ic3d_wind, "☁" to R.drawable.ic3d_wolke, "🎨" to R.drawable.ic3d_palette, "⬇" to R.drawable.ic3d_download,
        "🔕" to R.drawable.ic3d_glocke, "🛋" to R.drawable.ic3d_sofa, "📱" to R.drawable.ic3d_handy, "🔒" to R.drawable.ic3d_schloss, "🔮" to R.drawable.ic3d_kugel,
        "✏" to R.drawable.ic3d_stift, "🗂" to R.drawable.ic3d_ordner, "📜" to R.drawable.ic3d_rolle, "🧱" to R.drawable.ic3d_ziegel,
        "⏱" to R.drawable.ic3d_uhr, "⌚" to R.drawable.ic3d_uhr, "⏰" to R.drawable.ic3d_uhr, "📆" to R.drawable.ic3d_kalender,
        "🗺" to R.drawable.ic3d_pin, "🛰" to R.drawable.ic3d_pin, "👍" to R.drawable.ic3d_haken, "💯" to R.drawable.ic3d_stern, "🧠" to R.drawable.ic3d_birne,
        "🦵" to R.drawable.ic3d_lauf2, "🛤" to R.drawable.ic3d_schritte, "📏" to R.drawable.ic3d_chart, "🏘" to R.drawable.ic3d_berg, "📖" to R.drawable.ic3d_kalender, "✅" to R.drawable.ic3d_haken, "🧬" to R.drawable.ic3d_blitz,
    )
    private val cache = HashMap<String, Pair<AnnotatedString, List<String>>>()

    /** Emoji (mit oder ohne Variations-Zeichen) an Position i? Liefert Schlüssel und Länge. */
    private fun at(s: String, i: Int): Pair<String, Int>? {
        val cp = s.codePointAt(i); val n = Character.charCount(cp)
        val key = String(Character.toChars(cp))
        if (key !in map) return null
        var len = n
        if (i + len < s.length && s[i + len] == '\uFE0F') len++
        return key to len
    }

    fun parse(s: String): Pair<AnnotatedString, List<String>> = cache.getOrPut(s) {
        val used = mutableListOf<String>()
        val a = buildAnnotatedString {
            var i = 0
            while (i < s.length) {
                val hit = at(s, i)
                if (hit != null) {
                    used += hit.first
                    appendInlineContent(hit.first, hit.first)
                    i += hit.second
                } else { append(s[i]); i++ }
            }
        }
        if (cache.size > 600) cache.clear()
        a to used
    }

    fun has(s: String) = s.isNotEmpty() && s.any { it.isSurrogate() || it.code in 0x2600..0x27BF || it.code == 0x2B50 || it.code in 0x23E9..0x23FF }

    @Composable
    fun Icon(emoji: String, size: Dp, modifier: Modifier = Modifier) {
        val id = map[emoji.trimEnd('\uFE0F')] ?: return
        Image(painterResource(id), null, modifier.size(size))
    }

    fun inline(keys: List<String>): Map<String, InlineTextContent> = keys.distinct().associateWith { k ->
        InlineTextContent(Placeholder(1.25.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) { Image(painterResource(map[k]!!), null, Modifier.fillMaxSize()) }
    }
}

/** Wie Text – nur werden passende Emojis durch die eigenen 3D-Symbole ersetzt. */
@Composable
fun EText(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null, textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip, letterSpacing: TextUnit = TextUnit.Unspecified, style: TextStyle = LocalTextStyle.current, softWrap: Boolean = true,
) {
    if (!Icons3D.has(text)) {
        Text(text, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, lineHeight = lineHeight, maxLines = maxLines, overflow = overflow, letterSpacing = letterSpacing, style = style, softWrap = softWrap)
        return
    }
    val (a, keys) = remember(text) { Icons3D.parse(text) }
    if (keys.isEmpty()) {
        Text(text, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, lineHeight = lineHeight, maxLines = maxLines, overflow = overflow, letterSpacing = letterSpacing, style = style, softWrap = softWrap)
        return
    }
    val inline = remember(keys) { Icons3D.inline(keys) }
    Text(a, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, lineHeight = lineHeight, maxLines = maxLines, overflow = overflow,
        letterSpacing = letterSpacing, inlineContent = inline, style = style, softWrap = softWrap)
}
