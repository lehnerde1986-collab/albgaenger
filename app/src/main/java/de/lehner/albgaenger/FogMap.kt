package de.lehner.albgaenger

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

fun createMap(context: Context): MapView {
    val cfg = Configuration.getInstance()
    cfg.userAgentValue = context.packageName
    cfg.osmdroidBasePath = context.filesDir
    cfg.osmdroidTileCache = java.io.File(context.cacheDir, "tiles")
    return MapView(context).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        // Karte etwas blasser und heller, damit sie ruhig wirkt
        val cm = ColorMatrix().apply { setSaturation(0.45f) }
        val bright = ColorMatrix(floatArrayOf(
            0.9f, 0f, 0f, 0f, 22f,
            0f, 0.9f, 0f, 0f, 22f,
            0f, 0f, 0.9f, 0f, 24f,
            0f, 0f, 0f, 1f, 0f,
        ))
        cm.postConcat(bright)
        overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(cm))
        setMultiTouchControls(true)
        zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        controller.setZoom(15.0)
        // Sonnenbühl
        controller.setCenter(GeoPoint(48.385, 9.215))
        isTilesScaledToDpi = true
    }
}

/**
 * Legt grauen Nebel über die Karte und schneidet entlang der gelaufenen Routen einen hellen Pfad frei.
 * Alte Routen (vor Spielstart) liegen nur ganz blass im Nebel.
 */
class FogOverlay(
    var gameRoutes: List<List<GeoPoint>> = emptyList(),
    var oldRoutes: List<List<GeoPoint>> = emptyList(),
    var latest: List<GeoPoint> = emptyList(),
    var pois: List<Pair<Poi, Boolean>> = emptyList(),
    var avatar: android.graphics.Bitmap? = null,
    var me: GeoPoint? = null,
    var fogColor: Int = Color.argb(215, 196, 202, 211),
) : Overlay() {
    private val mePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(11, 95, 244) }
    private val meHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(60, 11, 95, 244) }
    private val avatarPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val ringBlue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(11, 95, 244) }

    private val poiFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val poiRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val poiText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(60, 64, 67); textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val poiLabelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 255, 255, 255) }

    private val fog = Paint().apply { color = Color.argb(215, 196, 202, 211) }
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(110, 0, 0, 0)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val ghost = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.argb(150, 255, 255, 255)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(11, 95, 244)
    }
    private val lineBg = Paint(line).apply { color = Color.WHITE }
    private val pt = Point()

    private fun path(map: MapView, pts: List<GeoPoint>): Path {
        val p = Path()
        val proj = map.projection
        pts.forEachIndexed { i, g ->
            proj.toPixels(g, pt)
            if (i == 0) p.moveTo(pt.x.toFloat(), pt.y.toFloat()) else p.lineTo(pt.x.toFloat(), pt.y.toFloat())
        }
        return p
    }

    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val proj = map.projection
        val clearW = proj.metersToPixels(45f).coerceAtLeast(10f)
        val d = map.context.resources.displayMetrics.density

        val layer = c.saveLayer(null, null)
        c.drawColor(fogColor)
        val paths = gameRoutes.map { path(map, it) }
        soft.strokeWidth = clearW * 1.8f
        paths.forEach { c.drawPath(it, soft) }
        clear.strokeWidth = clearW
        paths.forEach { c.drawPath(it, clear) }
        c.restoreToCount(layer)

        ghost.strokeWidth = 3f * d
        oldRoutes.forEach { c.drawPath(path(map, it), ghost) }
        // Alle eigenen Spaziergänge als feine Linie, die neueste kommt unten noch kräftig darüber
        lineBg.strokeWidth = 5f * d
        line.strokeWidth = 2.8f * d
        val la = line.alpha
        line.alpha = 150
        paths.forEach { c.drawPath(it, lineBg); c.drawPath(it, line) }
        line.alpha = la

        poiText.textSize = 11f * d
        poiRing.strokeWidth = 2.5f * d
        pois.forEach { (p, stamped) ->
            proj.toPixels(GeoPoint(p.lat, p.lon), pt)
            val x = pt.x.toFloat(); val y = pt.y.toFloat()
            val col = when (p.kind) { "secret" -> Color.rgb(142, 36, 170); "castle" -> Color.rgb(234, 67, 53); "cave" -> Color.rgb(24, 128, 56); "tower" -> Color.rgb(11, 95, 244); else -> Color.rgb(232, 150, 10) }
            poiRing.color = col
            poiRing.pathEffect = if (stamped) null else android.graphics.DashPathEffect(floatArrayOf(5f * d, 4f * d), 0f)
            poiFill.color = if (stamped) col else Color.WHITE
            c.drawCircle(x, y, 14f * d, poiFill)
            c.drawCircle(x, y, 14f * d, poiRing)
            val label = if (stamped) p.name else p.name + " ?"
            val w = poiText.measureText(label) / 2 + 6f * d
            c.drawRoundRect(x - w, y + 18f * d, x + w, y + 34f * d, 8f * d, 8f * d, poiLabelBg)
            c.drawText(label, x, y + 30f * d, poiText)
        }

        me?.let { g ->
            proj.toPixels(g, pt)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 20f * d, meHalo)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 9f * d, ringPaint)
            c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 6.5f * d, mePaint)
        }

        if (latest.size > 1) {
            val lp = path(map, latest)
            lineBg.strokeWidth = 8f * d
            line.strokeWidth = 4.5f * d
            c.drawPath(lp, lineBg)
            c.drawPath(lp, line)
            // Profilbild am Ende der letzten Route
            proj.toPixels(latest.last(), pt)
            val r = 17f * d
            val cx = pt.x.toFloat(); val cy = pt.y.toFloat()
            c.drawCircle(cx, cy, r + 4f * d, ringBlue)
            c.drawCircle(cx, cy, r + 1.5f * d, ringPaint)
            val a = avatar
            if (a != null) {
                val sh = android.graphics.BitmapShader(a, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
                val m = android.graphics.Matrix()
                val s = 2 * r / a.width
                m.setScale(s, s); m.postTranslate(cx - r, cy - r)
                sh.setLocalMatrix(m)
                avatarPaint.shader = sh
                c.drawCircle(cx, cy, r, avatarPaint)
            } else {
                c.drawCircle(cx, cy, r * 0.55f, ringBlue)
            }
        }
    }
}


/** Route einer einzelnen Aktivität: Linie, Startpunkt grün, Ende mit Profilbild. */
class RouteOverlay(private val pts: List<GeoPoint>, private val color: Int, private val avatar: android.graphics.Bitmap?) : Overlay() {
    private val pt = Point()
    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow || pts.size < 2) return
        val d = map.context.resources.displayMetrics.density
        val proj = map.projection
        val p = Path()
        pts.forEachIndexed { i, g -> proj.toPixels(g, pt); if (i == 0) p.moveTo(pt.x.toFloat(), pt.y.toFloat()) else p.lineTo(pt.x.toFloat(), pt.y.toFloat()) }
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 9f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = Color.WHITE }
        val fg = Paint(bg).apply { strokeWidth = 5f * d; this.color = this@RouteOverlay.color }
        c.drawPath(p, bg); c.drawPath(p, fg)
        proj.toPixels(pts.first(), pt)
        c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 8f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE })
        c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 5.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(52, 168, 83) })
        proj.toPixels(pts.last(), pt)
        val r = 15f * d; val cx = pt.x.toFloat(); val cy = pt.y.toFloat()
        c.drawCircle(cx, cy, r + 3f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE })
        val a = avatar
        if (a != null) {
            val sh = android.graphics.BitmapShader(a, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            val m = android.graphics.Matrix(); val k = 2 * r / a.width
            m.setScale(k, k); m.postTranslate(cx - r, cy - r); sh.setLocalMatrix(m)
            c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = sh })
        } else c.drawCircle(cx, cy, r * 0.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@RouteOverlay.color })
    }
}
