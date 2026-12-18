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
) : Overlay() {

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
        c.drawColor(fog.color)
        val paths = gameRoutes.map { path(map, it) }
        soft.strokeWidth = clearW * 1.8f
        paths.forEach { c.drawPath(it, soft) }
        clear.strokeWidth = clearW
        paths.forEach { c.drawPath(it, clear) }
        c.restoreToCount(layer)

        ghost.strokeWidth = 3f * d
        oldRoutes.forEach { c.drawPath(path(map, it), ghost) }

        if (latest.size > 1) {
            val lp = path(map, latest)
            lineBg.strokeWidth = 8f * d
            line.strokeWidth = 4.5f * d
            c.drawPath(lp, lineBg)
            c.drawPath(lp, line)
        }
    }
}
