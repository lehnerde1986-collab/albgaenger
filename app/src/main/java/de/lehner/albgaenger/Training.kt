package de.lehner.albgaenger

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Krafttraining: Liegestütze, Plank und Kniebeugen in Stufen.
 * Schafft man zweimal hintereinander alle Sätze einer Stufe, geht es eine Stufe höher.
 */
object Training {
    data class Level(val name: String, val target: Int, val tip: String)
    data class Exercise(val id: String, val name: String, val timed: Boolean, val icon: String, val color: Long, val levels: List<Level>, val testLevel: Int)

    const val SETS = 3
    const val PAUSE_S = 60
    const val POINTS = 40
    const val LEVEL_UP_POINTS = 50

    val exercises = listOf(
        Exercise("push", "Liegestütze", false, "💪", 0xFF00A396, listOf(
            Level("An der Wand", 10, "Hände schulterbreit an die Wand, Körper gerade, Brust zur Wand."),
            Level("An der Tischkante", 10, "Hände auf die Tischkante, Körper gerade wie ein Brett, Brust zur Kante."),
            Level("Auf den Knien", 10, "Knie am Boden, Hüfte nicht abknicken, Brust bis kurz über den Boden."),
            Level("Normal", 8, "Ganzer Körper gerade, Ellbogen leicht nach hinten, Brust fast an den Boden."),
            Level("Eng", 8, "Hände eng unter der Brust, Ellbogen am Körper – fordert die Arme."),
            Level("Einarmig vorbereitend", 6, "Ein Arm weit zur Seite gestreckt, das Gewicht auf den anderen Arm verlagern. Seiten abwechseln."),
        ), testLevel = 1),
        Exercise("plank", "Plank", true, "🧱", 0xFFE8336A, listOf(
            Level("Auf den Knien", 30, "Unterarme und Knie am Boden, Bauch fest, Rücken gerade."),
            Level("Unterarm · 20 s", 20, "Unterarme und Zehen, Körper gerade wie ein Brett, Po nicht hoch."),
            Level("Unterarm · 45 s", 45, "Ruhig weiteratmen, Bauchnabel nach innen ziehen."),
            Level("Unterarm · 60 s", 60, "Eine ganze Minute – Blick zum Boden, Nacken locker."),
            Level("Seitstütz", 30, "Auf einem Unterarm seitlich stützen, Hüfte hoch. Seite pro Satz wechseln."),
            Level("Mit Beinheben", 40, "Im Plank abwechselnd ein Bein kurz anheben, Hüfte bleibt ruhig."),
        ), testLevel = 1),
        Exercise("squat", "Kniebeugen", false, "🦵", 0xFFD4EC00, listOf(
            Level("Auf hohen Stuhl setzen", 12, "Langsam auf einen hohen Stuhl setzen und wieder aufstehen, ohne Hände."),
            Level("Auf Stuhl setzen", 12, "Normaler Stuhl: Po nur kurz antippen, Knie zeigen nach außen."),
            Level("Frei", 15, "Ohne Stuhl, Gewicht auf den Fersen, Rücken gerade."),
            Level("Tief", 15, "So tief, wie es gut geht – Oberschenkel mindestens waagrecht."),
            Level("Ausfallschritt", 10, "Großer Schritt nach vorn, hinteres Knie Richtung Boden. Beine abwechseln."),
            Level("Mit Sprung", 10, "Aus der Kniebeuge kraftvoll hochspringen, weich landen."),
        ), testLevel = 1),
    )

    fun ex(id: String) = exercises.first { it.id == id }

    /** Einstufung aus dem Test: höchste Wiederholungen bzw. Sekunden an der Teststufe. */
    fun levelFromTest(id: String, best: Int): Int = when (id) {
        "push" -> when { best < 8 -> 0; best < 20 -> 1; best < 30 -> 2; else -> 3 }
        "squat" -> when { best < 10 -> 0; best < 20 -> 1; best < 30 -> 2; else -> 3 }
        else -> when { best < 15 -> 0; best < 40 -> 1; best < 75 -> 2; else -> 3 }
    }

    // ---------------------------------------------------------------- Speicher
    data class SetResult(val exercise: String, val level: Int, val values: List<Int>, val success: Boolean)
    data class Session(val start: Long, val end: Long, val results: List<SetResult>, val levelUps: List<String>, val test: Boolean)

    private fun prefs(c: Context) = c.getSharedPreferences("training", Context.MODE_PRIVATE)

    fun level(c: Context, id: String) = prefs(c).getInt("lvl_$id", ex(id).testLevel)
    fun setLevel(c: Context, id: String, v: Int) =
        prefs(c).edit().putInt("lvl_$id", v.coerceIn(0, ex(id).levels.size - 1)).putInt("ok_$id", 0).apply()
    fun okCount(c: Context, id: String) = prefs(c).getInt("ok_$id", 0)
    fun tested(c: Context) = prefs(c).getBoolean("tested", false)

    fun sessions(c: Context): List<Session> = try {
        val a = JSONArray(prefs(c).getString("sessions", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val rs = o.getJSONArray("r")
            Session(o.getLong("s"), o.getLong("e"), (0 until rs.length()).map { j ->
                val r = rs.getJSONObject(j); val v = r.getJSONArray("v")
                SetResult(r.getString("x"), r.getInt("l"), (0 until v.length()).map { v.getInt(it) }, r.getBoolean("ok"))
            }, o.optJSONArray("up")?.let { u -> (0 until u.length()).map { u.getString(it) } } ?: emptyList(), o.optBoolean("t", false))
        }
    } catch (_: Exception) { emptyList() }

    /** Speichert ein Training, wertet Stufen aus und gibt die Aufstiege zurück. */
    fun save(c: Context, start: Long, results: List<SetResult>, test: Boolean): List<String> {
        val ups = mutableListOf<String>()
        val e = prefs(c).edit()
        if (test) {
            results.forEach { r -> e.putInt("lvl_${r.exercise}", levelFromTest(r.exercise, r.values.maxOrNull() ?: 0)).putInt("ok_${r.exercise}", 0) }
            e.putBoolean("tested", true)
        } else results.forEach { r ->
            if (r.success) {
                val ok = okCount(c, r.exercise) + 1
                if (ok >= 2 && r.level < ex(r.exercise).levels.size - 1) {
                    e.putInt("lvl_${r.exercise}", r.level + 1).putInt("ok_${r.exercise}", 0)
                    ups += "${ex(r.exercise).name}: ${ex(r.exercise).levels[r.level + 1].name}"
                } else e.putInt("ok_${r.exercise}", ok)
            } else e.putInt("ok_${r.exercise}", 0)
        }
        val a = try { JSONArray(prefs(c).getString("sessions", "[]")) } catch (_: Exception) { JSONArray() }
        a.put(JSONObject().put("s", start).put("e", System.currentTimeMillis()).put("t", test).put("up", JSONArray(ups)).put("r", JSONArray().apply {
            results.forEach { r -> put(JSONObject().put("x", r.exercise).put("l", r.level).put("v", JSONArray(r.values)).put("ok", r.success)) }
        }))
        e.putString("sessions", a.toString()).apply()
        return ups
    }

    fun points(c: Context): Int = sessions(c).filter { !it.test }.sumOf { POINTS + it.levelUps.size * LEVEL_UP_POINTS }

    fun lastDone(c: Context, id: String): Long? = sessions(c).filter { s -> s.results.any { it.exercise == id } }.maxOfOrNull { it.end }

    // ---------------------------------------------------------------- Vorschlag
    data class Suggestion(val text: String, val exercises: List<String>, val minutes: Int)

    /** Was passt heute? Beine schonen nach viel Gehen, jede Übung erst nach ~48 Stunden wieder. */
    fun suggest(c: Context, store: Store): Suggestion {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val yesterday = store.stepsOn(today.minusDays(1))
        val todaySteps = store.stepsOn(today)
        val rested = exercises.map { it.id }.filter { id -> lastDone(c, id)?.let { now - it > 44 * 3_600_000L } ?: true }
        val legsTired = yesterday >= 20_000 || todaySteps >= 15_000
        val pick = if (legsTired) rested - "squat" else rested
        val mins = pick.size * 4
        val text = when {
            !tested(c) -> "Starte mit dem kurzen Einstufungstest. Dann weiß die App, auf welcher Stufe du einsteigst."
            pick.isEmpty() && rested.isEmpty() -> "Heute ist Ruhetag – deine Muskeln erholen sich vom letzten Training. Ein Spaziergang tut trotzdem gut."
            pick.isEmpty() -> "Nach %,d Schritten dürfen die Beine heute ruhen. Gönn dir einen Ruhetag.".format(java.util.Locale.GERMANY, maxOf(yesterday, todaySteps))
            legsTired -> "Du warst viel unterwegs, die Beine dürfen ruhen. Perfekt für " + names(pick) + ", etwa $mins Minuten."
            pick.size == 3 -> "Heute passt ein ganzes Training: Liegestütze, Plank und Kniebeugen, etwa $mins Minuten."
            else -> "Heute dran: " + names(pick) + ", etwa $mins Minuten."
        }
        return Suggestion(text, if (!tested(c)) exercises.map { it.id } else pick, if (!tested(c)) 6 else mins)
    }

    private fun names(ids: List<String>) = ids.joinToString(" und ") { ex(it).name }

    fun daysTrained(c: Context): Set<LocalDate> = sessions(c).filter { !it.test }.map { Instant.ofEpochMilli(it.start).atZone(ZoneId.systemDefault()).toLocalDate() }.toSet()
}

/** Erinnerung ans Training: nach zwei Tagen ohne Training, abends, und nur, wenn heute noch nicht viel gelaufen wurde. */
object TrainingReminder {
    private const val CHANNEL = "training"

    fun check(context: Context, store: Store) {
        val now = java.time.LocalDateTime.now()
        if (now.hour !in 17..19) return
        val p = context.getSharedPreferences("training", Context.MODE_PRIVATE)
        val day = now.toLocalDate().toString()
        if (p.getString("remindDay", "") == day) return
        val last = Training.sessions(context).filter { !it.test }.maxOfOrNull { it.end } ?: 0L
        if (System.currentTimeMillis() - last < 2 * 86_400_000L) return
        if (store.stepsOn(now.toLocalDate()) >= 15_000) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val s = Training.suggest(context, store)
        if (s.exercises.isEmpty()) return
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, "Training", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val open = android.app.PendingIntent.getActivity(
            context, 8, android.content.Intent(context, MainActivity::class.java).putExtra("training", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(44, android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_albg)
            .setContentTitle("Zeit für ${s.minutes} Minuten Training?")
            .setContentText(s.text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(s.text))
            .setContentIntent(open).setAutoCancel(true).build())
        p.edit().putString("remindDay", day).apply()
    }
}
