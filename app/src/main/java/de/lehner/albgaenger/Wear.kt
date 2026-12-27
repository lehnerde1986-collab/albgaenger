package de.lehner.albgaenger

import android.content.Context
import java.time.LocalDate

/** Was gerade getragen wird: steuert, woher Schlaf und Puls bevorzugt kommen und ob Schritte stundenweise zusammengesetzt werden. */
object Wear {
    val modes = listOf(
        Triple("phone", "📱 Nur Handy", "Schritte, Strecke und Touren kommen vom Handy."),
        Triple("samsung", "⌚ Samsung-Uhr", "Samsung Health führt Uhr und Handy zusammen – wie bisher."),
        Triple("whoop", "🟥 WHOOP-Band", "Schritte vom Handy, Lücken füllt das WHOOP Stunde für Stunde. Schlaf, Ruhepuls und Erholung kommen vom WHOOP, Live-Puls bei jeder Aufnahme."),
    )
    private fun p(c: Context) = c.getSharedPreferences("wear", 0)
    fun mode(c: Context) = p(c).getString("mode", "samsung")!!
    fun since(c: Context): LocalDate = p(c).getString("since", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
    fun set(c: Context, m: String) { if (m != mode(c)) p(c).edit().putString("mode", m).putString("since", LocalDate.now().toString()).apply(); HrService.ensure(c) }
    fun name(c: Context) = modes.firstOrNull { it.first == mode(c) }?.second ?: ""
    /** App, deren Schlaf- und Pulsdaten bevorzugt werden (null = alle). */
    fun pkg(c: Context): String? = when (mode(c)) { "whoop" -> "com.whoop.android"; "samsung" -> Health.SAMSUNG; else -> null }
    val hourly get() = true
}
