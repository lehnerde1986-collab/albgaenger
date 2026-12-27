package de.lehner.albgaenger

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Check-ins: morgens (nach dem Aufwachen bzw. am Wochenende nach der Tour) immer,
 * abends gegen 19:30 nur, wenn etwas zu tun ist. Ergebnis auch als Karte auf Heute.
 */
object CheckIn {
    data class Row(val icon: String, val name: String, val value: String, val amp: Char)
    data class Result(val kind: String, val time: Long, val amp: Char, val title: String, val lines: List<String>, val tip: String, val rows: List<Row>)

    var tick by mutableIntStateOf(0)
    private fun p(c: Context) = c.getSharedPreferences("checkin", 0)

    private fun fmt(n: Number) = "%,d".format(Locale.GERMANY, n.toLong())

    /** Vom Hintergrund-Job alle 30 Minuten aufgerufen. */
    fun maybe(c: Context, store: Store) {
        val now = LocalTime.now(); val today = LocalDate.now()
        val sent = p(c).getString("sent", "") ?: ""
        val weekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
        if ("m$today" !in sent) {
            val wake = Sleep.nights(c).lastOrNull { it.date == today }?.end?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime() }
            val earliest = if (weekend) LocalTime.of(10, 30) else LocalTime.of(7, 0)   // Wochenende: nach der Liefertour
            val due = (wake != null && now >= maxOf(wake.plusMinutes(30), earliest)) || now >= (if (weekend) LocalTime.of(11, 0) else LocalTime.of(8, 30))
            if (due && now < LocalTime.of(12, 0)) { val r = morning(c, store); save(c, r); notify(c, r); mark(c, "m$today") }
        }
        if ("e$today" !in sent && now >= LocalTime.of(19, 30) && now < LocalTime.of(22, 30)) {
            val r = evening(c, store); save(c, r); if (r.amp != 'g') notify(c, r); mark(c, "e$today")
        }
    }

    private fun mark(c: Context, k: String) {
        val old = (p(c).getString("sent", "") ?: "").split(';').filter { it.isNotBlank() }.takeLast(10)
        p(c).edit().putString("sent", (old + k).joinToString(";")).apply()
    }

    private fun stepsRow(store: Store): Row {
        val today = LocalDate.now(); val steps = store.stepsOn(today)
        val frac = ((LocalTime.now().toSecondOfDay() / 3600.0 - 6) / 16).coerceIn(0.1, 1.0)
        val avg = (1..7).map { store.stepsOn(today.minusDays(it.toLong())) }.average()
        val pct = if (avg > 0) ((steps - avg * frac) / (avg * frac) * 100).roundToInt() else 0
        return Row("👟", "Schritte", "${fmt(steps)} · ${if (pct >= 0) "+" else ""}$pct % zur Uhrzeit", if (pct >= -10) 'g' else if (pct >= -35) 'y' else 'r')
    }
    private fun commonRows(c: Context, store: Store): List<Row> = buildList {
        add(stepsRow(store))
        HrSensor.live()?.let { add(Row("❤️", "Puls", "$it · live", 'g')) }
        Form.today(c)?.let { f -> add(Row("⚡", "Tagesform", "${f.score} · ${f.label.substringBefore(" heute")}", if (f.ill || f.score < 35) 'r' else if (f.score < 55) 'y' else 'g')) }
        Hrv.pct()?.let { add(Row("〰️", "HRV", (if (it >= 0) "+" else "") + "$it %", if (it <= -15) 'r' else if (it <= -8) 'y' else 'g')) }
    }

    fun morning(c: Context, store: Store): Result {
        val f = Form.today(c)
        val name = store.profileName.trim().substringBefore(' ').ifEmpty { "Albgänger" }
        val amp = when { f == null -> 'g'; f.ill || f.score < 35 -> 'r'; f.score < 55 -> 'y'; else -> 'g' }
        val night = Sleep.nights(c).lastOrNull { it.date == LocalDate.now() }
        val title = "Guten Morgen, $name – " + when (amp) { 'r' -> if (f?.ill == true) "Achtung, Infekt möglich 🔴" else "Körper braucht Erholung 🔴"; 'y' -> "heute eher ruhig 🟡"; else -> "alles im grünen Bereich 🟢" }
        val bits = listOfNotNull(f?.let { "⚡ Tagesform ${it.score}" }, night?.let { "🌙 ${it.asleep / 60} h ${(it.asleep % 60).toString().padStart(2, '0')}" },
            Hrv.pct()?.let { "〰️ HRV " + (if (it >= 0) "+" else "") + "$it %" })
        val tip = f?.tips?.firstOrNull()?.replace("<b>", "")?.replace("</b>", "")?.substringAfter("Tipp: ")?.substringAfter(":** ") ?: "Starte gut in den Tag – eine kleine Runde am Vormittag macht den Rest leichter."
        return Result("Morgen", System.currentTimeMillis(), amp, title, listOf(bits.joinToString(" · ")), tip.replace(Regex("^[^A-Za-zÄÖÜäöü]+"), ""), commonRows(c, store))
    }

    fun evening(c: Context, store: Store): Result {
        val today = LocalDate.now()
        val steps = store.stepsOn(today); val goal = store.goalOn(today); val left = (goal - steps).coerceAtLeast(0)
        val walks = store.walks(); val streak = store.streak(walks)
        val plan = try { WeighCoach.plan(c, store, walks) } catch (_: Exception) { null }
        val weighTomorrow = plan?.bestDay == today.plusDays(1)
        val mins = (left / 110.0).roundToInt().coerceAtLeast(5)
        val amp = when { left == 0L -> 'g'; streak >= 2 -> 'r'; else -> 'y' }
        val title = when (amp) {
            'g' -> "Abend-Check: Ziel geschafft 🟢"
            'r' -> "Abend-Check: noch ${fmt(left)} bis zur Serie 🔴"
            else -> "Abend-Check: noch ${fmt(left)} bis zum Ziel 🟡"
        }
        val lines = buildList {
            if (amp == 'r') add("🔥 Deine $streak-Tage-Serie reißt sonst heute.")
            if (left > 0) add("≈ $mins Minuten Spaziergang" + if (weighTomorrow) " · morgen guter Wiegetag ⚖️" else "")
            else if (weighTomorrow) add("⚖️ Morgen ist ein guter Wiegetag.")
        }
        val tip = when { left == 0L -> "Stark heute! Gönn dir den Abend."; Form.today(c)?.let { it.ill || it.score < 40 } == true -> "Heute zählt auch eine ganz ruhige Runde – oder lass es gut sein, Erholung geht vor."
            else -> "Eine kurze Runde nach dem Abendessen reicht schon." }
        return Result("Abend", System.currentTimeMillis(), amp, title, lines, tip, commonRows(c, store))
    }

    private fun save(c: Context, r: Result) {
        val o = JSONObject().put("k", r.kind).put("t", r.time).put("a", r.amp.toString()).put("ti", r.title).put("tip", r.tip)
            .put("l", JSONArray(r.lines)).put("r", JSONArray().apply { r.rows.forEach { put(JSONObject().put("i", it.icon).put("n", it.name).put("v", it.value).put("a", it.amp.toString())) } })
        val day = LocalDate.now().toString()
        val amps = (if (p(c).getString("ampDay", "") == day) p(c).getString("amps", "") else "") + r.amp
        p(c).edit().putString("last", o.toString()).putString("ampDay", day).putString("amps", amps).apply()
        tick++
    }

    fun last(c: Context): Result? = p(c).getString("last", null)?.let { s -> runCatching {
        val o = JSONObject(s)
        val ra = o.getJSONArray("r"); val la = o.getJSONArray("l")
        Result(o.getString("k"), o.getLong("t"), o.getString("a")[0], o.getString("ti"), (0 until la.length()).map { la.getString(it) }, o.getString("tip"),
            (0 until ra.length()).map { ra.getJSONObject(it).let { x -> Row(x.getString("i"), x.getString("n"), x.getString("v"), x.getString("a")[0]) } })
    }.getOrNull() }?.takeIf { java.time.Instant.ofEpochMilli(it.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == LocalDate.now() }

    fun ampsToday(c: Context): String = if (p(c).getString("ampDay", "") == LocalDate.now().toString()) p(c).getString("amps", "") ?: "" else ""

    private fun notify(c: Context, r: Result) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("checkin") == null)
            nm.createNotificationChannel(NotificationChannel("checkin", "Check-ins", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 8, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val body = (r.lines + r.tip).joinToString("\n")
        val n = NotificationCompat.Builder(c, "checkin").setSmallIcon(R.drawable.ic_stat_albg).setContentTitle(r.title)
            .setContentText(r.lines.firstOrNull() ?: r.tip).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setColor(when (r.amp) { 'r' -> 0xFFFF4FB0.toInt(); 'y' -> 0xFFE6FF2E.toInt(); else -> 0xFF7BD88F.toInt() })
            .setAutoCancel(true).setContentIntent(open).build()
        try { nm.notify(43, n) } catch (_: Exception) { }
    }
}
