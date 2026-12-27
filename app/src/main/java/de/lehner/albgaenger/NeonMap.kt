package de.lehner.albgaenger

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.URL
import kotlin.math.cos
import kotlin.math.floor

/**
 * Eigene Karte im Albgänger-Stil („Nacht-Neon“): Straßen, Wege, Wald, Wasser und Häuser aus OpenStreetMap,
 * selbst gezeichnet, leicht schräg von oben. Fertige Touren liegen als dünne Neonfäden darauf.
 */
object NeonMapData {
    const val TILE_LAT = 0.04
    const val TILE_LON = 0.06
    // Arten: 0 Hauptstraße, 1 Nebenstraße, 2 Feld-/Fußweg, 3 Haus, 4 Wald, 5 Wohngebiet, 6 Wasserfläche, 7 Bach, 8 Wiese/Feld
    class Tile(val paths: Array<Path>, val labels: List<Triple<String, Float, Float>>)

    var lat0 = 48.39; var lon0 = 9.18
    private val kx get() = 111_320.0 * cos(Math.toRadians(lat0))
    fun x(lon: Double) = ((lon - lon0) * kx).toFloat()
    fun y(lat: Double) = (-(lat - lat0) * 110_540.0).toFloat()
    fun lon(x: Float) = lon0 + x / kx
    fun lat(y: Float) = lat0 - y / 110_540.0

    val tiles = HashMap<Long, Tile>()
    private val failed = HashSet<Long>()
    var loading by mutableIntStateOf(0)
    var version by mutableIntStateOf(0)

    fun key(i: Int, j: Int) = i.toLong() * 100_000L + j
    fun tileOf(lat: Double, lon: Double) = floor(lat / TILE_LAT).toInt() to floor(lon / TILE_LON).toInt()

    private val servers = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter",
        "https://overpass.private.coffee/api/interpreter")

    private fun dir(c: Context) = File(c.filesDir, "neonmap").also { it.mkdirs() }

    /** Lädt eine Kachel: erst aus dem Speicher, sonst aus dem Netz (und speichert sie kompakt). */
    suspend fun ensure(c: Context, i: Int, j: Int) = withContext(Dispatchers.IO) {
        val k = key(i, j)
        if (tiles.containsKey(k) || k in failed) return@withContext
        val f = File(dir(c), "t_${i}_$j.bin")
        loading++
        try {
            if (!f.exists()) {
                val s = i * TILE_LAT; val w = j * TILE_LON
                val q = """[out:json][timeout:150][bbox:$s,$w,${s + TILE_LAT},${w + TILE_LON}];
                    (way["highway"];way["building"];way["landuse"~"^(forest|residential|meadow|farmland|grass|orchard|farmyard)$"];
                     way["natural"~"^(wood|water|scrub)$"];way["waterway"~"^(river|stream|ditch)$"];);out geom qt;
                    node["place"~"^(town|village|suburb|hamlet)$"];out qt;"""
                var txt: String? = null
                for (sv in servers) { txt = Net.get(URL(sv), q); if (txt != null && txt.trimStart().startsWith("{")) break else txt = null }
                if (txt == null) { failed += k; return@withContext }
                writeBinary(JSONObject(txt), f)
            }
            tiles[k] = readBinary(f)
            version++
        } catch (_: Exception) { failed += k } finally { loading-- }
    }

    private fun kindOf(t: JSONObject?): Int {
        if (t == null) return -1
        val hw = t.optString("highway")
        if (hw.isNotEmpty()) return when (hw) {
            "motorway", "trunk", "primary", "secondary", "tertiary", "motorway_link", "trunk_link", "primary_link", "secondary_link" -> 0
            "residential", "unclassified", "living_street", "service", "pedestrian", "road" -> 1
            "track", "path", "footway", "cycleway", "bridleway", "steps" -> 2
            else -> -1
        }
        if (t.has("building")) return 3
        when (t.optString("landuse")) { "forest" -> return 4; "residential", "farmyard" -> return 5; "meadow", "farmland", "grass", "orchard" -> return 8 }
        when (t.optString("natural")) { "wood", "scrub" -> return 4; "water" -> return 6 }
        if (t.has("waterway")) return 7
        return -1
    }

    private fun writeBinary(js: JSONObject, f: File) {
        val els = js.getJSONArray("elements")
        val tmp = File(f.path + ".tmp")
        DataOutputStream(tmp.outputStream().buffered()).use { o ->
            for (i in 0 until els.length()) {
                val e = els.getJSONObject(i)
                if (e.getString("type") == "node") {
                    val name = e.optJSONObject("tags")?.optString("name").orEmpty()
                    if (name.isEmpty()) continue
                    o.writeByte(100); o.writeUTF(name); o.writeDouble(e.getDouble("lat")); o.writeDouble(e.getDouble("lon"))
                    continue
                }
                val kind = kindOf(e.optJSONObject("tags")); if (kind < 0) continue
                val g = e.optJSONArray("geometry") ?: continue
                o.writeByte(kind); o.writeInt(g.length())
                for (p in 0 until g.length()) { val pt = g.getJSONObject(p); o.writeDouble(pt.getDouble("lat")); o.writeDouble(pt.getDouble("lon")) }
            }
            o.writeByte(255)
        }
        tmp.renameTo(f)
    }

    private fun readBinary(f: File): Tile {
        val paths = Array(9) { Path() }
        val labels = mutableListOf<Triple<String, Float, Float>>()
        DataInputStream(f.inputStream().buffered()).use { i ->
            while (true) {
                val kind = i.readUnsignedByte()
                if (kind == 255) break
                if (kind == 100) { val n = i.readUTF(); val la = i.readDouble(); val lo = i.readDouble(); labels += Triple(n, x(lo), y(la)); continue }
                val n = i.readInt()
                val p = paths[kind]
                for (k in 0 until n) {
                    val la = i.readDouble(); val lo = i.readDouble()
                    if (k == 0) p.moveTo(x(lo), y(la)) else p.lineTo(x(lo), y(la))
                }
                if (kind in setOf(3, 4, 5, 6, 8)) p.close()
            }
        }
        return Tile(paths, labels)
    }
}

/** Kamera der Neon-Karte (Mitte in Metern, Maßstab in Pixel pro Meter) – bleibt beim Tab-Wechsel erhalten. */
object NeonCam {
    var cx by mutableFloatStateOf(0f)
    var cy by mutableFloatStateOf(0f)
    var scale by mutableFloatStateOf(0.35f)
    var placed by mutableStateOf(false)
    var me by mutableStateOf<Pair<Double, Double>?>(null)
    fun center(lat: Double, lon: Double) { cx = NeonMapData.x(lon); cy = NeonMapData.y(lat) }
}

private val WALK = android.graphics.Color.rgb(0, 245, 200)
private val STROLLER = android.graphics.Color.rgb(255, 79, 176)
private val RUN = android.graphics.Color.rgb(230, 255, 46)

@Composable
fun NeonMap(store: Store, walks: List<Walk>, progress: Progress, modifier: Modifier = Modifier) {
    val c = LocalContext.current
    val home = remember(walks) { store.home ?: homePoint(store, walks) ?: (48.39 to 9.18) }
    // Ursprung einmal festlegen (alle Kacheln und Routen rechnen relativ dazu)
    remember(home) { if (!NeonCam.placed) { NeonMapData.lat0 = home.first; NeonMapData.lon0 = home.second } ; 0 }
    LaunchedEffect(Unit) {
        if (!NeonCam.placed) {
            NeonCam.placed = true
            val last = walks.firstOrNull { it.hasRoute }?.let { store.route(it.id).lastOrNull() }
            val p = last ?: home
            NeonCam.center(p.first, p.second)
        }
        currentLocation(c) { loc -> if (loc != null) NeonCam.me = loc }
        // Kacheln rund um den Startpunkt (3 × 3) vorladen
        val (hi, hj) = NeonMapData.tileOf(home.first, home.second)
        listOf(0 to 0, 0 to -1, 0 to 1, -1 to 0, 1 to 0, -1 to -1, -1 to 1, 1 to -1, 1 to 1).forEach { (a, b) -> NeonMapData.ensure(c, hi + a, hj + b) }
    }
    // Routen als Pfade in Metern, nach Art eingefärbt (Spaziergang Petrol-Mint, Kinderwagen Pink, Joggen Gelb)
    val threads = remember(walks, NeonMapData.lat0) {
        walks.filter { it.hasRoute }.mapNotNull { w ->
            val r = store.route(w.id); if (r.size < 2) return@mapNotNull null
            val p = Path(); r.forEachIndexed { i, (la, lo) -> if (i == 0) p.moveTo(NeonMapData.x(lo), NeonMapData.y(la)) else p.lineTo(NeonMapData.x(lo), NeonMapData.y(la)) }
            p to when { w.running -> RUN; w.stroller == 1 -> STROLLER; else -> WALK }
        }
    }
    val livePath = remember(Live.pts.size) {
        if (Live.pts.size < 2) null else Path().also { p -> Live.pts.forEachIndexed { i, (la, lo) -> if (i == 0) p.moveTo(NeonMapData.x(lo), NeonMapData.y(la)) else p.lineTo(NeonMapData.x(lo), NeonMapData.y(la)) } }
    }
    val v = NeonMapData.version
    val tilt = 38f
    val paints = remember {
        fun fill(col: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = col }
        fun line(col: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = col; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        object {
            val meadow = fill(0xFF121842.toInt()); val forest = fill(0xFF17204E.toInt()); val resid = fill(0xFF1E2458.toInt())
            val water = fill(0xFF1C3C8C.toInt()); val brook = line(0xFF2E6BD6.toInt())
            val path = line(0xFF39418A.toInt()).apply { pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f) }
            val minor = line(0xFF4A5296.toInt()); val majorGlow = line(0x558E6BFF.toInt()); val major = line(0xFF8C93D6.toInt())
            val wall = fill(0xFF3B2A7A.toInt()); val wall2 = fill(0xFF55409E.toInt()); val roof = fill(0xFF8E6BFF.toInt())
            val glow = line(0)
            val thread = line(0)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD9D4FF.toInt(); textAlign = Paint.Align.CENTER; isFakeBoldText = true; letterSpacing = 0.12f }
            val textBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC0E1230.toInt(); style = Paint.Style.STROKE; strokeWidth = 8f; textAlign = Paint.Align.CENTER; isFakeBoldText = true; letterSpacing = 0.12f }
            val dot = fill(0xFFE6FF2E.toInt()); val ring = line(0xFF1E2A33.toInt())
        }
    }
    Box(modifier.fillMaxSize().clipToBounds().background(Color(0xFF0E1230))) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val s = NeonCam.scale
                        NeonCam.cx -= pan.x / s
                        NeonCam.cy -= pan.y / s / cos(Math.toRadians(tilt.toDouble())).toFloat()
                        NeonCam.scale = (s * zoom).coerceIn(0.02f, 6f)
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { NeonCam.scale = (NeonCam.scale * 2f).coerceAtMost(6f) }) }
                .graphicsLayer { rotationX = tilt; cameraDistance = 14f * density; scaleX = 1.35f; scaleY = 1.25f; translationY = -size.height * 0.04f },
        ) {
            if (v < 0) return@Canvas
            val cv = drawContext.canvas.nativeCanvas
            val s = NeonCam.scale
            val w = size.width; val h = size.height
            // sichtbare Kacheln nachladen (nur wenn weit genug hineingezoomt)
            val halfW = w / s / 2; val halfH = h / s / 2
            val nLat = NeonMapData.lat(NeonCam.cy - halfH); val sLat = NeonMapData.lat(NeonCam.cy + halfH)
            val wLon = NeonMapData.lon(NeonCam.cx - halfW); val eLon = NeonMapData.lon(NeonCam.cx + halfW)
            val (i0, j0) = NeonMapData.tileOf(sLat, wLon); val (i1, j1) = NeonMapData.tileOf(nLat, eLon)
            val visible = mutableListOf<NeonMapData.Tile>()
            val want = mutableListOf<Pair<Int, Int>>()
            for (i in i0..i1) for (j in j0..j1) {
                val t = NeonMapData.tiles[NeonMapData.key(i, j)]
                if (t != null) visible += t else if ((i1 - i0 + 1) * (j1 - j0 + 1) <= 9) want += i to j
            }
            if (want.isNotEmpty() && want != NeonPending.want) NeonPending.want = want
            cv.save()
            cv.translate(w / 2, h / 2); cv.scale(s, s); cv.translate(-NeonCam.cx, -NeonCam.cy)
            val px = 1f / s
            visible.forEach { t -> cv.drawPath(t.paths[8], paints.meadow) }
            visible.forEach { t -> cv.drawPath(t.paths[4], paints.forest); cv.drawPath(t.paths[5], paints.resid) }
            visible.forEach { t -> cv.drawPath(t.paths[6], paints.water) }
            paints.brook.strokeWidth = 1.5f * px
            visible.forEach { t -> cv.drawPath(t.paths[7], paints.brook) }
            paints.path.strokeWidth = 1.2f * px; paints.path.pathEffect = DashPathEffect(floatArrayOf(5 * px, 5 * px), 0f)
            if (s > 0.12f) visible.forEach { t -> cv.drawPath(t.paths[2], paints.path) }
            paints.minor.strokeWidth = (2.2f * px).coerceAtLeast(5f)
            visible.forEach { t -> cv.drawPath(t.paths[1], paints.minor) }
            paints.majorGlow.strokeWidth = 8f * px; paints.major.strokeWidth = 3f * px
            visible.forEach { t -> cv.drawPath(t.paths[0], paints.majorGlow); cv.drawPath(t.paths[0], paints.major) }
            // Häuser als kleine leuchtende Klötze (Wand nach unten versetzt, Dach oben)
            if (s > 0.18f) visible.forEach { t ->
                val b = t.paths[3]
                cv.save(); cv.translate(0f, 3f * px); cv.drawPath(b, paints.wall); cv.restore()
                cv.save(); cv.translate(0f, 1.5f * px); cv.drawPath(b, paints.wall2); cv.restore()
                cv.drawPath(b, paints.roof)
            }
            // Fertige Touren als Neonfäden
            paints.glow.strokeWidth = 5f * px; paints.thread.strokeWidth = 1.6f * px
            threads.forEach { (p, col) -> paints.glow.color = (col and 0x00FFFFFF) or 0x40000000; cv.drawPath(p, paints.glow) }
            threads.forEach { (p, col) -> paints.thread.color = col; cv.drawPath(p, paints.thread) }
            livePath?.let { p ->
                paints.thread.color = RUN; paints.thread.strokeWidth = 4f * px; cv.drawPath(p, paints.thread)
            }
            // Gipfelbuch-Ziele
            Places.pois.filter { it.kind != "secret" || progress.secretRevealed }.forEach { poi ->
                val x = NeonMapData.x(poi.lon); val y = NeonMapData.y(poi.lat)
                val done = poi.name in progress.stamps
                paints.dot.color = if (done) 0xFFE6FF2E.toInt() else 0xFF8E44FF.toInt()
                cv.drawCircle(x, y, 7f * px, paints.dot); paints.ring.strokeWidth = 2f * px; cv.drawCircle(x, y, 7f * px, paints.ring)
                paints.text.textSize = 11f * px; paints.textBg.textSize = 11f * px; paints.textBg.strokeWidth = 6f * px
                cv.drawText(poi.name, x, y - 12f * px, paints.textBg); cv.drawText(poi.name, x, y - 12f * px, paints.text)
            }
            // Ortsnamen, bei Ortsteilen mit der Straßen-Abdeckung
            paints.text.textSize = 13f * px; paints.textBg.textSize = 13f * px; paints.textBg.strokeWidth = 7f * px
            val res = Orte.result.values.associateBy { it.ort.name }
            visible.flatMap { it.labels }.distinctBy { it.first }.forEach { (n, x, y) ->
                val pct = res[n]?.takeIf { it.near }?.pct
                val label = n.uppercase() + (pct?.let { " · $it %" } ?: "")
                cv.drawText(label, x, y, paints.textBg); cv.drawText(label, x, y, paints.text)
            }
            // Ich (live oder letzter bekannter Standort)
            val me = Live.pts.lastOrNull() ?: NeonCam.me
            me?.let { (la, lo) ->
                val x = NeonMapData.x(lo); val y = NeonMapData.y(la)
                paints.glow.color = 0x88E6FF2E.toInt(); paints.glow.strokeWidth = 10f * px; cv.drawCircle(x, y, 10f * px, paints.glow)
                paints.dot.color = 0xFFE6FF2E.toInt(); cv.drawCircle(x, y, 8f * px, paints.dot); paints.ring.strokeWidth = 2.5f * px; cv.drawCircle(x, y, 8f * px, paints.ring)
            }
            cv.restore()
        }
        LaunchedEffect(NeonPending.want) { NeonPending.want.forEach { (i, j) -> NeonMapData.ensure(c, i, j) } }
        if (NeonMapData.loading > 0) EText("Karte wird geladen …", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Neon,
            modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(99.dp)).background(Color(0xCC0E1230)).padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

object NeonPending { var want by mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }

/** Kleine Neon-Karte für eine einzelne Tour (Liste und Tourdetails): passt sich der Route an, leicht schräg. */
@Composable
fun NeonRouteMap(store: Store, w: Walk, modifier: Modifier = Modifier, tilt: Float = 30f) {
    val c = LocalContext.current
    val route = remember(w.id) { store.route(w.id) }
    if (route.size < 2) return
    if (!NeonCam.placed && NeonMapData.tiles.isEmpty()) { val h = store.home ?: route.first(); NeonMapData.lat0 = h.first; NeonMapData.lon0 = h.second }
    val minLa = route.minOf { it.first }; val maxLa = route.maxOf { it.first }
    val minLo = route.minOf { it.second }; val maxLo = route.maxOf { it.second }
    LaunchedEffect(w.id) {
        val (i0, j0) = NeonMapData.tileOf(minLa, minLo); val (i1, j1) = NeonMapData.tileOf(maxLa, maxLo)
        for (i in i0..i1) for (j in j0..j1) NeonMapData.ensure(c, i, j)
    }
    val col = when { w.running -> RUN; w.stroller == 1 -> STROLLER; else -> WALK }
    val path = remember(w.id, NeonMapData.lat0) {
        Path().also { p -> route.forEachIndexed { i, (la, lo) -> if (i == 0) p.moveTo(NeonMapData.x(lo), NeonMapData.y(la)) else p.lineTo(NeonMapData.x(lo), NeonMapData.y(la)) } }
    }
    val v = NeonMapData.version
    val paints = remember {
        fun fill(cl: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = cl }
        fun line(cl: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = cl; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        listOf(fill(0xFF121842.toInt()), fill(0xFF17204E.toInt()), fill(0xFF1E2458.toInt()), fill(0xFF1C3C8C.toInt()),
            line(0xFF39418A.toInt()), line(0xFF4A5296.toInt()), line(0xFF8C93D6.toInt()), fill(0xFF3B2A7A.toInt()), fill(0xFF8E6BFF.toInt()),
            line(col), line((col and 0x00FFFFFF) or 0x55000000), fill(0xFFE6FF2E.toInt()), line(0xFF1E2A33.toInt()), fill(0xFFFF4FB0.toInt()))
    }
    Box(modifier.clipToBounds().background(Color(0xFF0E1230))) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationX = tilt; cameraDistance = 14f * density; scaleX = 1.25f; scaleY = 1.15f; translationY = size.height * 0.04f }) {
            if (v < 0) return@Canvas
            val cv = drawContext.canvas.nativeCanvas
            val x0 = NeonMapData.x(minLo); val x1 = NeonMapData.x(maxLo); val y0 = NeonMapData.y(maxLa); val y1 = NeonMapData.y(minLa)
            // Route mit großzügigem Rand einpassen (wegen der Schräge oben etwas mehr Platz)
            val s = minOf(size.width / ((x1 - x0) * 1.7f).coerceAtLeast(50f), size.height / ((y1 - y0) * 1.9f).coerceAtLeast(50f))
            val px = 1f / s
            cv.save(); cv.translate(size.width / 2, size.height / 2); cv.scale(s, s); cv.translate(-(x0 + x1) / 2, -(y0 + y1) / 2)
            val (i0, j0) = NeonMapData.tileOf(minLa - 0.02, minLo - 0.03); val (i1, j1) = NeonMapData.tileOf(maxLa + 0.02, maxLo + 0.03)
            val ts = (i0..i1).flatMap { i -> (j0..j1).mapNotNull { j -> NeonMapData.tiles[NeonMapData.key(i, j)] } }
            ts.forEach { cv.drawPath(it.paths[8], paints[0]) }
            ts.forEach { cv.drawPath(it.paths[4], paints[1]); cv.drawPath(it.paths[5], paints[2]); cv.drawPath(it.paths[6], paints[3]) }
            paints[4].strokeWidth = 1.2f * px; paints[4].pathEffect = DashPathEffect(floatArrayOf(5 * px, 5 * px), 0f)
            ts.forEach { cv.drawPath(it.paths[2], paints[4]) }
            paints[5].strokeWidth = 2.2f * px; ts.forEach { cv.drawPath(it.paths[1], paints[5]) }
            paints[6].strokeWidth = 3f * px; ts.forEach { cv.drawPath(it.paths[0], paints[6]) }
            ts.forEach { t -> cv.save(); cv.translate(0f, 2.5f * px); cv.drawPath(t.paths[3], paints[7]); cv.restore(); cv.drawPath(t.paths[3], paints[8]) }
            paints[10].strokeWidth = 10f * px; cv.drawPath(path, paints[10])
            paints[9].strokeWidth = 3.5f * px; cv.drawPath(path, paints[9])
            val (sla, slo) = route.first(); val (ela, elo) = route.last()
            cv.drawCircle(NeonMapData.x(slo), NeonMapData.y(sla), 6f * px, paints[11]); paints[12].strokeWidth = 2f * px; cv.drawCircle(NeonMapData.x(slo), NeonMapData.y(sla), 6f * px, paints[12])
            cv.drawCircle(NeonMapData.x(elo), NeonMapData.y(ela), 6f * px, paints[13]); cv.drawCircle(NeonMapData.x(elo), NeonMapData.y(ela), 6f * px, paints[12])
            cv.restore()
        }
    }
}

/** Neon-Karte für die Aufnahme: leicht schräg von oben, folgt dir, zeigt die bisherige Strecke. */
@Composable
fun NeonLiveMap(store: Store, pts: List<Pair<Double, Double>>, here: Pair<Double, Double>?, modifier: Modifier = Modifier, tilt: Float = 28f) {
    val c = LocalContext.current
    val me = here ?: pts.lastOrNull() ?: store.home
    Box(modifier.clipToBounds().background(Color(0xFF0E1230))) {
        if (me == null) return@Box
        if (!NeonCam.placed && NeonMapData.tiles.isEmpty()) { val h = store.home ?: me; NeonMapData.lat0 = h.first; NeonMapData.lon0 = h.second }
        val tile = NeonMapData.tileOf(me.first, me.second)
        LaunchedEffect(tile) { for (i in tile.first - 1..tile.first + 1) for (j in tile.second - 1..tile.second + 1) NeonMapData.ensure(c, i, j) }
        val path = remember(pts.size, NeonMapData.lat0) {
            Path().also { p -> pts.forEachIndexed { i, (la, lo) -> if (i == 0) p.moveTo(NeonMapData.x(lo), NeonMapData.y(la)) else p.lineTo(NeonMapData.x(lo), NeonMapData.y(la)) } }
        }
        val v = NeonMapData.version
        val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "me").animateFloat(0.6f, 1.4f,
            androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1100), androidx.compose.animation.core.RepeatMode.Reverse), label = "p")
        val paints = remember {
            fun fill(cl: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = cl }
            fun line(cl: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = cl; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
            listOf(fill(0xFF121842.toInt()), fill(0xFF17204E.toInt()), fill(0xFF1E2458.toInt()), fill(0xFF1C3C8C.toInt()),
                line(0xFF39418A.toInt()), line(0xFF4A5296.toInt()), line(0xFF8C93D6.toInt()), fill(0xFF3B2A7A.toInt()), fill(0xFF8E6BFF.toInt()),
                line(0xFFE6FF2E.toInt()), line(0x55E6FF2E), fill(0xFFE6FF2E.toInt()), line(0xFF0E1230.toInt()), fill(0x33E6FF2E))
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationX = tilt; cameraDistance = 14f * density; scaleX = 1.3f; scaleY = 1.2f }) {
            if (v < 0) return@Canvas
            val cv = drawContext.canvas.nativeCanvas
            val mx = NeonMapData.x(me.second); val my = NeonMapData.y(me.first)
            // etwa 450 m Breite sichtbar
            val span = kotlin.math.abs(NeonMapData.x(me.second + 0.006) - mx).coerceAtLeast(1f)
            val s = size.width / span; val px = 1f / s
            cv.save(); cv.translate(size.width / 2, size.height * 0.55f); cv.scale(s, s); cv.translate(-mx, -my)
            val ts = (tile.first - 1..tile.first + 1).flatMap { i -> (tile.second - 1..tile.second + 1).mapNotNull { j -> NeonMapData.tiles[NeonMapData.key(i, j)] } }
            ts.forEach { cv.drawPath(it.paths[8], paints[0]) }
            ts.forEach { cv.drawPath(it.paths[4], paints[1]); cv.drawPath(it.paths[5], paints[2]); cv.drawPath(it.paths[6], paints[3]) }
            paints[4].strokeWidth = 1.2f * px; paints[4].pathEffect = DashPathEffect(floatArrayOf(5 * px, 5 * px), 0f)
            ts.forEach { cv.drawPath(it.paths[2], paints[4]) }
            paints[5].strokeWidth = 2.4f * px; ts.forEach { cv.drawPath(it.paths[1], paints[5]) }
            paints[6].strokeWidth = 3.2f * px; ts.forEach { cv.drawPath(it.paths[0], paints[6]) }
            ts.forEach { t -> cv.save(); cv.translate(0f, 2.5f * px); cv.drawPath(t.paths[3], paints[7]); cv.restore(); cv.drawPath(t.paths[3], paints[8]) }
            if (pts.size > 1) { paints[10].strokeWidth = 14f * px; cv.drawPath(path, paints[10]); paints[9].strokeWidth = 5f * px; cv.drawPath(path, paints[9]) }
            cv.drawCircle(mx, my, 22f * px * pulse, paints[13])
            cv.drawCircle(mx, my, 9f * px, paints[11]); paints[12].strokeWidth = 3f * px; cv.drawCircle(mx, my, 9f * px, paints[12])
            cv.restore()
        }
    }
}
