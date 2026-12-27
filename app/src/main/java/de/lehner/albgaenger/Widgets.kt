package de.lehner.albgaenger

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Kompaktes Widget (4×2): Schrittring, Kilometer, Serie, Level. */
class KombiWidgetSmall : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { WidgetDraw.update(context, manager, it, false) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = WidgetDraw.update(context, manager, id, false)
    override fun onEnabled(context: Context) = StepsWorker.schedule(context)
}

/** Großes Widget (4×4): wie das kompakte, dazu die Mini-Nebelkarte. */
class KombiWidgetLarge : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { WidgetDraw.update(context, manager, it, true) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = WidgetDraw.update(context, manager, id, true)
    override fun onEnabled(context: Context) = StepsWorker.schedule(context)
}

/** Schritte-Widget „Nachtglas“ (2×2): dunkelblaues Glas, leuchtender gelber Ring, Schritte und km in der Mitte. */
class RingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { WidgetDraw.updateRing(context, manager, it) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = WidgetDraw.updateRing(context, manager, id)
    override fun onEnabled(context: Context) = StepsWorker.schedule(context)
}

/** Holt alle 30 Minuten die Schritte von heute und frischt die Widgets auf. */
class StepsWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val store = Store(applicationContext).also { it.migrateGoal() }
        try { Health(applicationContext, store).syncToday() } catch (_: Exception) { }
        try { Health(applicationContext, store).attachTracks() } catch (_: Exception) { }
        Tracker.register(applicationContext)
        WidgetDraw.updateAll(applicationContext)
        try { WeighReminder.check(applicationContext, store) } catch (_: Exception) { }
        try { TrainingReminder.check(applicationContext, store) } catch (_: Exception) { }
        try { Sleep.refresh(applicationContext, store) } catch (_: Exception) { }
        try { Form.refresh(applicationContext, store) } catch (_: Exception) { }
        try { Hrv.load(applicationContext, store) } catch (_: Exception) { }
        try { CheckIn.maybe(applicationContext, store) } catch (_: Exception) { }
        return Result.success()
    }

    companion object {
        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueue(androidx.work.OneTimeWorkRequestBuilder<StepsWorker>().build())
        }

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "albgaenger-steps", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<StepsWorker>(30, TimeUnit.MINUTES).build(),
            )
        }
    }
}

object WidgetDraw {
    private const val BLUE = 0xFF00A396.toInt()
    private const val BLUE_DARK = 0xFF0A45B0.toInt()
    private const val BLUE_TINT = 0xFFD3E2FF.toInt()
    private const val RED_DARK = 0xFFC21E52.toInt()
    private const val RED_TINT = 0xFFFFD9E4.toInt()

    fun updateAll(context: Context) {
        val m = AppWidgetManager.getInstance(context)
        m.getAppWidgetIds(ComponentName(context, KombiWidgetSmall::class.java)).forEach { update(context, m, it, false) }
        m.getAppWidgetIds(ComponentName(context, KombiWidgetLarge::class.java)).forEach { update(context, m, it, true) }
        m.getAppWidgetIds(ComponentName(context, RingWidget::class.java)).forEach { updateRing(context, m, it) }
    }

    fun updateRing(context: Context, manager: AppWidgetManager, id: Int) {
        val o = manager.getAppWidgetOptions(id)
        val d = context.resources.displayMetrics.density
        val wDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: 160
        val hDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 160
        val side = (minOf(wDp, hDp).coerceAtLeast(100) * minOf(d, 3f)).toInt()
        val bmp = try { renderRing(context, side) } catch (_: Exception) { null }
        val views = RemoteViews(context.packageName, R.layout.widget_image)
        if (bmp != null) views.setImageViewBitmap(R.id.widget_img, bmp)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_root, open)
        manager.updateAppWidget(id, views)
    }

    /** Zeichnet das Nachtglas-Widget als quadratisches Bild. */
    fun renderRing(context: Context, size: Int): Bitmap {
        val store = Store(context)
        val steps = store.todaySteps
        val goal = store.goalOn(java.time.LocalDate.now()).coerceAtLeast(1)
        val km = steps.toDouble() / store.stepsPerKm.coerceAtLeast(1)
        val f = (steps.toFloat() / goal).coerceIn(0f, 1f)
        val done = steps >= goal
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val u = size / 380f                    // Entwurfsmaß: 380 × 380
        val pad = 6f * u
        val box = RectF(pad, pad, size - pad, size - pad)
        val r = 64f * u
        // Glas: kräftiges, leicht durchsichtiges Dunkelblau
        val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(0f, 0f, size * 0.55f, size.toFloat(),
                intArrayOf(Color.argb(199, 42, 63, 117), Color.argb(219, 22, 36, 74), Color.argb(230, 15, 26, 55)),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(box, r, r, glass)
        // Lichtschimmer oben links
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(0f, 0f, size * 0.5f, size * 0.6f,
                Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(box, r, r, shine)
        c.drawRoundRect(box, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.5f * u; color = Color.argb(90, 255, 255, 255)
        })
        // Sterne
        val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        listOf(Triple(70f, 60f, 1.6f), Triple(300f, 74f, 1.3f), Triple(322f, 300f, 1.4f), Triple(55f, 312f, 1.2f), Triple(196f, 28f, 1.1f), Triple(340f, 180f, 1f))
            .forEachIndexed { i, (x, y, rr) -> star.alpha = 140 + i * 15 % 60; c.drawCircle(x * u, y * u, rr * u * 1.2f, star) }
        // Ring
        val cx = size / 2f; val cy = size / 2f; val rad = 135f * u * (380f / 320f) * 0.84f
        val arc = RectF(cx - rad, cy - rad, cx + rad, cy + rad)
        val sw = 22f * u
        c.drawCircle(cx, cy, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = sw; color = Color.argb(46, 255, 255, 255) })
        val sweep = 360f * f.coerceAtLeast(0.015f)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND; color = 0xFFD4EC00.toInt(); alpha = 190
            maskFilter = android.graphics.BlurMaskFilter(9f * u, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        c.drawArc(arc, -90f, sweep, false, glow)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND
            shader = android.graphics.LinearGradient(cx - rad, cy - rad, cx + rad, cy + rad, 0xFFFFE27A.toInt(), 0xFFF5A800.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawArc(arc, -90f, sweep, false, ring)
        if (sweep > 20f) c.drawArc(arc, -86f, sweep - 10f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 5f * u; strokeCap = Paint.Cap.ROUND; color = Color.argb(140, 255, 255, 255)
        })
        // roter Punkt am Ende (wie im Logo)
        val a = Math.toRadians((-90f + sweep).toDouble())
        val ex = cx + rad * Math.cos(a).toFloat(); val ey = cy + rad * Math.sin(a).toFloat()
        c.drawCircle(ex, ey, 14f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFEAF1FF.toInt() })
        c.drawCircle(ex, ey, 9f * u, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (done) 0xFF00C2A8.toInt() else 0xFFE8336A.toInt() })
        // Texte
        val shadow = { p: Paint -> p.setShadowLayer(10f * u, 0f, 2f * u, Color.argb(90, 0, 0, 0)); p }
        val num = shadow(paint(Color.WHITE, 74f * u, true).apply { textAlign = Paint.Align.CENTER; letterSpacing = -0.03f })
        val lab = shadow(paint(0xFFDCE6FF.toInt(), 16f * u, true).apply { textAlign = Paint.Align.CENTER })
        val kmP = shadow(paint(0xFFD4EC00.toInt(), 26f * u, true).apply { textAlign = Paint.Align.CENTER })
        var stepsTxt = "%,d".format(Locale.GERMANY, steps)
        while (num.measureText(stepsTxt) > rad * 1.55f && num.textSize > 30f * u) num.textSize -= 2f * u
        c.drawText(stepsTxt, cx, cy + 6f * u, num)
        c.drawText(if (done) "Ziel geschafft!" else "Schritte", cx, cy + 34f * u, lab)
        c.drawText("%.1f km".format(Locale.GERMANY, km), cx, cy + 68f * u, kmP)
        return b
    }

    fun update(context: Context, manager: AppWidgetManager, id: Int, large: Boolean) {
        val o = manager.getAppWidgetOptions(id)
        val d = context.resources.displayMetrics.density
        val wDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0).takeIf { it > 0 } ?: 340
        val hDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: if (large) 340 else 160
        val scale = minOf(d, 2.5f) // Bitmap nicht zu groß werden lassen
        val bmp = try { render(context, (wDp * scale).toInt().coerceAtLeast(200), (hDp * scale).toInt().coerceAtLeast(100), scale, large) } catch (_: Exception) { null }
        val views = RemoteViews(context.packageName, R.layout.widget_image)
        if (bmp != null) views.setImageViewBitmap(R.id.widget_img, bmp)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.widget_root, open)
        manager.updateAppWidget(id, views)
    }

    private fun paint(color: Int, size: Float = 0f, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; textSize = size
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
    }

    fun render(context: Context, w: Int, h: Int, s: Float, large: Boolean): Bitmap {
        val store = Store(context)
        val walks = store.walks()
        val progress = Progress(store, walks)
        val steps = store.todaySteps
        val goal = store.goalOn(java.time.LocalDate.now()).coerceAtLeast(1)
        val km = steps.toDouble() / store.stepsPerKm.coerceAtLeast(1)
        val streak = store.streak(walks)
        val points = progress.points
        val level = Points.level(points)

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pad = 16f * s
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 30f * s, 30f * s, paint(BLUE_TINT))

        // ---- obere Zeile: Ring + Kilometer + Serie + Level
        val topH = if (large) minOf(h * 0.48f, 170f * s) else h.toFloat()
        val ringD = minOf(topH - 2 * pad, 120f * s)
        val cx = pad + ringD / 2
        val cy = topH / 2
        val stroke = ringD * 0.1f
        val ringR = ringD / 2 - stroke / 2
        val ringRect = RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        c.drawArc(ringRect, 0f, 360f, false, paint(Color.WHITE).apply { style = Paint.Style.STROKE; strokeWidth = stroke })
        val frac = (steps.toFloat() / goal).coerceIn(0f, 1f)
        c.drawArc(ringRect, -90f, 360f * maxOf(frac, 0.01f), false,
            paint(if (frac >= 1f) 0xFF00C2A8.toInt() else BLUE).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND })
        val stepTxt = "%,d".format(Locale.GERMANY, steps)
        val big = paint(BLUE_DARK, ringD * 0.2f, true).apply { textAlign = Paint.Align.CENTER }
        while (big.measureText(stepTxt) > ringD * 0.72f) big.textSize *= 0.92f
        c.drawText(stepTxt, cx, cy + big.textSize * 0.25f, big)
        c.drawText("von " + "%,d".format(Locale.GERMANY, goal), cx, cy + big.textSize * 0.25f + ringD * 0.13f,
            paint(BLUE_DARK, ringD * 0.095f).apply { textAlign = Paint.Align.CENTER })

        val x0 = pad + ringD + 14f * s
        val x1 = w - pad
        val small = paint(BLUE_DARK, 12f * s, true)
        c.drawText("Heute gelaufen", x0, cy - ringD * 0.28f, small)
        val kmP = paint(BLUE_DARK, 30f * s, true)
        c.drawText("%.1f km".format(Locale.GERMANY, km), x0, cy - ringD * 0.28f + 32f * s, kmP)

        // Serie als Pille rechts oben
        val sTxt = "$streak"
        val sP = paint(RED_DARK, 13f * s, true)
        val pillW = sP.measureText(sTxt) + 34f * s
        val pr = RectF(x1 - pillW, cy - ringD * 0.5f, x1, cy - ringD * 0.5f + 26f * s)
        c.drawRoundRect(pr, 13f * s, 13f * s, paint(RED_TINT))
        footprints(c, pr.left + 8f * s, pr.top + 5f * s, 16f * s)
        c.drawText(sTxt, pr.left + 26f * s, pr.top + 18f * s, sP)

        // Level-Balken mit Profilbild
        val ly = cy + ringD * 0.22f
        val lvl = paint(BLUE_DARK, 11f * s, true)
        c.drawText("Level $level · ${Points.levelName(level)}", x0, ly, lvl)
        val pTxt = "${points % 500} / 500"
        c.drawText(pTxt, x1 - lvl.measureText(pTxt), ly, lvl)
        val by = ly + 16f * s
        val bh = 9f * s
        c.drawRoundRect(RectF(x0, by, x1, by + bh), bh, bh, paint(Color.WHITE))
        val lf = Points.levelProgress(points)
        c.drawRoundRect(RectF(x0, by, x0 + maxOf((x1 - x0) * lf, bh), by + bh), bh, bh, paint(BLUE))
        val ar = 13f * s
        avatar(c, store, (x0 + ar + (x1 - x0 - 2 * ar) * lf), by + bh / 2, ar, s)

        if (large) miniMap(c, store, walks, progress, pad, topH, w - pad, h - pad, s)
        return bmp
    }

    private fun footprints(c: Canvas, x: Float, y: Float, size: Float) {
        val u = size / 20f
        val r = paint(0xFFE8336A.toInt()); val ye = paint(0xFFD4EC00.toInt())
        c.drawOval(RectF(x + 3.4f * u, y + 6.4f * u, x + 8.6f * u, y + 13.6f * u), r)
        c.drawCircle(x + 6f * u, y + 15.5f * u, 1.5f * u, r)
        c.drawOval(RectF(x + 11.4f * u, y + 2.4f * u, x + 16.6f * u, y + 9.6f * u), ye)
        c.drawCircle(x + 14f * u, y + 11.5f * u, 1.5f * u, ye)
    }

    private fun avatar(c: Canvas, store: Store, x: Float, y: Float, r: Float, s: Float) {
        c.drawCircle(x, y, r + 2.5f * s, paint(Color.WHITE))
        val a = AvatarCache.get(store)
        if (a != null) {
            val sh = BitmapShader(a, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val m = Matrix(); val k = 2 * r / a.width
            m.setScale(k, k); m.postTranslate(x - r, y - r); sh.setLocalMatrix(m)
            c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = sh })
        } else {
            c.drawCircle(x, y, r, paint(BLUE_TINT))
            val t = paint(BLUE_DARK, r, true).apply { textAlign = Paint.Align.CENTER }
            c.drawText(store.profileName.take(1).ifBlank { "A" }.uppercase(), x, y + r * 0.35f, t)
        }
    }

    private fun miniMap(c: Canvas, store: Store, walks: List<Walk>, progress: Progress, l: Float, t: Float, r: Float, b: Float, s: Float) {
        val box = RectF(l, t, r, b)
        val rad = 22f * s
        c.save()
        val clip = Path().apply { addRoundRect(box, rad, rad, Path.Direction.CW) }
        c.clipPath(clip)
        c.drawRect(box, paint(0xFFCDD3DB.toInt()))
        val route = walks.firstOrNull { it.hasRoute }?.let { store.route(it.id) } ?: emptyList()
        if (route.size > 1) {
            val minLat = route.minOf { it.first }; val maxLat = route.maxOf { it.first }
            val minLon = route.minOf { it.second }; val maxLon = route.maxOf { it.second }
            val inner = RectF(box.left + 30f * s, box.top + 24f * s, box.right - 30f * s, box.bottom - 64f * s)
            val sx = inner.width() / maxOf(maxLon - minLon, 1e-6).toFloat()
            val sy = inner.height() / maxOf(maxLat - minLat, 1e-6).toFloat()
            val k = minOf(sx, sy * 1.5f)
            val ox = inner.centerX() - ((minLon + maxLon) / 2).toFloat() * k
            val oy = inner.centerY() + ((minLat + maxLat) / 2).toFloat() * k / 1.5f
            fun px(p: Pair<Double, Double>) = (ox + p.second.toFloat() * k) to (oy - p.first.toFloat() * k / 1.5f)
            val path = Path()
            route.forEachIndexed { i, p -> val (x, y) = px(p); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            val wide = paint(0xFFF8FAFC.toInt()).apply { style = Paint.Style.STROKE; strokeWidth = 34f * s; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
            c.drawPath(path, wide)
            val line = paint(BLUE).apply { style = Paint.Style.STROKE; strokeWidth = 4.5f * s; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
            c.drawPath(path, line)
            val (ex, ey) = px(route.last())
            avatar(c, store, ex, ey, 12f * s, s)
        } else {
            c.drawText("Noch keine Route", box.left + 16f * s, box.top + 30f * s, paint(0xFF5F6368.toInt(), 13f * s, true))
        }
        // Chips unten
        val chipT = box.bottom - 52f * s
        val v = progress.villages.maxByOrNull { it.second }
        var cx = box.left + 10f * s
        if (v != null) {
            val pct = "${(v.second * 100).toInt()} %"
            val p1 = paint(BLUE_DARK, 16f * s, true); val p2 = paint(0xFF3C4043.toInt(), 11f * s)
            val cw = maxOf(p1.measureText(pct), p2.measureText(v.first.name)) + 22f * s
            c.drawRoundRect(RectF(cx, chipT, cx + cw, chipT + 42f * s), 14f * s, 14f * s, paint(Color.WHITE))
            c.drawText(pct, cx + 11f * s, chipT + 19f * s, p1)
            c.drawText(v.first.name, cx + 11f * s, chipT + 34f * s, p2)
            cx += cw + 8f * s
        }
        val home = homePoint(store, walks) ?: (48.385 to 9.19)
        val next = Places.pois.filter { it.name !in progress.stamps && (it.kind != "secret" || progress.secretRevealed) }
            .minByOrNull { haversine(home, it.lat to it.lon) }
        if (next != null) {
            val p1 = paint(0xFF1F1F1F.toInt(), 13f * s, true); val p2 = paint(0xFF3C4043.toInt(), 11f * s)
            c.drawRoundRect(RectF(cx, chipT, box.right - 10f * s, chipT + 42f * s), 14f * s, 14f * s, paint(Color.WHITE))
            var name = next.name
            while (p1.measureText(name) > box.right - cx - 34f * s && name.length > 4) name = name.dropLast(2) + "…"
            c.drawText(name, cx + 11f * s, chipT + 18f * s, p1)
            c.drawText("nächster Stempel · ca. %.1f km".format(Locale.GERMANY, footKm(home, next)), cx + 11f * s, chipT + 34f * s, p2)
        }
        c.restore()
    }
}


/** Erinnert jeden Sonntag ans Wiegen (ab der eingestellten Uhrzeit, einmal pro Sonntag). */
object WeighReminder {
    private const val CHANNEL = "wiegen"

    fun check(context: Context, store: Store) {
        val now = java.time.LocalDateTime.now()
        if (now.hour * 60 + now.minute < store.reminderHour * 60 + store.reminderMinute) return
        val day = now.toLocalDate().toString()
        if (store.lastReminderDay == day || store.weights.isEmpty()) return
        // An müden oder Infekt-Tagen nicht ans Wiegen erinnern – die Zahl wäre unfair
        Form.today(context)?.let { if (it.ill || it.score < 40) return }
        // Der Coach entscheidet, wann sich Wiegen lohnt (bei Plateau auch mal 2–4 Wochen Pause)
        val plan = WeighCoach.plan(context, store, store.walks())
        if (plan.weighedToday || plan.bestDay.isAfter(now.toLocalDate())) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, "Wiegetag", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 7, Intent(context, MainActivity::class.java).putExtra("weigh", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val last = store.weights.lastOrNull()?.kg
        val n = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_albg)
            .setContentTitle("⚖️ Heute lohnt sich das Wiegen")
            .setContentText(plan.message.ifBlank { if (last != null) "Zuletzt %.1f kg.".format(Locale.GERMANY, last) else "Trag dein Gewicht ein." })
            .setStyle(android.app.Notification.BigTextStyle().bigText(plan.message))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(42, n)
        store.lastReminderDay = day
    }
}
