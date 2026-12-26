package de.lehner.albgaenger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Überschrift N2: dunkles Glas-Banner mit leuchtendem Symbol, Untertitel und rechts Info-Pille oder eigene Knöpfe. */
@Composable
fun TabHeader(title: String, icon: String, col: Color, kicker: String = todayKicker(), info: String? = null, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).shadow(16.dp, shape, ambientColor = col.copy(alpha = 0.5f), spotColor = col.copy(alpha = 0.5f)).clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF141A3C), Color(0xFF3B1C6E))))
        .border(1.5.dp, col.copy(alpha = 0.6f), shape).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).shadow(12.dp, RoundedCornerShape(13.dp), ambientColor = col, spotColor = col).clip(RoundedCornerShape(13.dp)).background(col),
            contentAlignment = Alignment.Center) { Text(icon, fontSize = 21.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 29.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(kicker, fontSize = 12.sp, letterSpacing = 0.5.sp, color = Color(0xFFB9B3E6), maxLines = 1)
        }
        if (info != null) Text(info, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1,
            modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(99.dp)).background(Neon).padding(horizontal = 11.dp, vertical = 6.dp))
        trailing?.invoke(this)
    }
}

/** Runder Neon-Knopf für die Überschrift (Karte, Zahnrad …). */
@Composable
fun HeaderButton(icon: String, on: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.padding(start = 8.dp).size(40.dp).clip(CircleShape).background(if (on) Neon else Color.White.copy(alpha = 0.14f))
        .border(1.5.dp, Neon.copy(alpha = 0.7f), CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(icon, fontSize = 19.sp, color = if (on) Ink else Color.White)
    }
}

fun todayKicker(): String {
    val d = LocalDate.now()
    return d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMANY).uppercase() + " · " + "%d.%d.".format(d.dayOfMonth, d.monthValue)
}
