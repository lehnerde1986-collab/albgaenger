package de.lehner.albgaenger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import java.util.Locale

// Google-Farben für alle Statistiken
private val GBlue = Color(0xFF00A396)
private val GRed = Color(0xFFE8336A)
private val GYellow = Color(0xFF8E44FF)
private val GGreen = Color(0xFF00C2A8)
private val GBlueT = Color(0xFFCDEFEA)
private val GRedT = Color(0xFFFFD9E4)
private val GYellowT = Color(0xFFE9DDFF)
private val GGreenT = Color(0xFFCDF3EC)

private const val ACTIVE_GOAL = 30      // aktive Minuten pro Tag
private const val KCAL_GOAL = 500       // Aktiv-Kalorien pro Tag
private const val WEEK_MINUTES = 150    // WHO-Empfehlung pro Woche

private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
private fun fmt(n: Long) = "%,d".format(Locale.GERMANY, n)

/** Alles, was der Fitness-Reiter aus den gespeicherten Daten ausrechnet. */
private class FitCalc(val store: Store, val walks: List<Walk>) {
    val today: LocalDate = LocalDate.now()
    val all = walks
    val kg = store.weights.lastOrNull()?.kg ?: 80.0
    fun steps(d: LocalDate) = store.stepsOn(d)
    fun activeMin(d: LocalDate): Int {
        // Zeiträume zusammenführen, damit sich überlappende Einträge nicht doppelt zählen
        var total = 0L; var curA = -1L; var curB = -1L
        all.filter { day(it.start) == d }.sortedBy { it.start }.forEach { w ->
            if (w.start > curB) { if (curB > curA) total += curB - curA; curA = w.start; curB = w.end } else curB = maxOf(curB, w.end)
        }
        if (curB > curA) total += curB - curA
        return (total / 60000).toInt()
    }
    fun intenseMin(d: LocalDate) = all.filter { day(it.start) == d && (it.running || (it.km > 0.3 && (it.end - it.start) / 60000.0 / it.km <= 11.5)) }
        .sumOf { (it.end - it.start) / 60000 }.toInt()
    fun kcal(d: LocalDate) = (steps(d) * kg * 0.0005).toInt()
    fun km(d: LocalDate) = steps(d).toDouble() / store.stepsPerKm.coerceAtLeast(1)
    fun daysBack(n: Int) = (0 until n).map { today.minusDays(it.toLong()) }.reversed()
    fun avg(list: List<Double>) = list.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
}

@Composable
fun FitnessTab(store: Store, walks: List<Walk>, connect: () -> Unit, onActivities: () -> Unit = {}, onNight: (LocalDate) -> Unit = {}, progress: Progress? = null, onBadges: () -> Unit = {}, onMap: () -> Unit = {}) {
    val c = LocalContext.current
    val f = remember(walks) { FitCalc(store, walks) }
    var hrDaily by remember { mutableStateOf<Map<LocalDate, Long>>(emptyMap()) }
    var realRest by remember { mutableStateOf(false) }
    var vo2 by remember { mutableStateOf<List<Pair<Long, Double>>>(emptyList()) }
    var zones by remember { mutableStateOf(LongArray(4)) }
    var sleep by remember { mutableStateOf<Map<LocalDate, Long>?>(emptyMap()) }
    val maxHr = 220 - (store.profileAge.takeIf { it in 10..99 } ?: 40)
    var seg by StatsNav::seg
    LaunchedEffect(walks) {
        val h = Health(c, store)
        // Liefert Samsung einen echten Ruhepuls, wird der genommen – sonst der tiefste Wert des Tages
        val rest = h.restingHeartRate(365)
        realRest = rest.size >= 3
        hrDaily = if (realRest) rest else h.dailyMinHeartRate(365).filterValues { it in 35..120 }
        vo2 = h.vo2max(365)
        zones = h.heartZones(walks.filter { day(it.start) >= f.today.minusDays(30) }, maxHr)
        sleep = h.sleepNights(8)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(start = edge(), end = edge(), top = 16.dp, bottom = 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (seg < 0) {
                StatsHome(f, hrDaily, vo2, sleep, progress, open = { Haptics.tick(c); seg = it }, onActivities = onActivities, onBadges = onBadges, onMap = onMap)
            } else {
                androidx.activity.compose.BackHandler { seg = -1 }
                val titles = listOf("Heute & Woche", "Verlauf & Trends", "Form", "Bio-Alter", "Herz", "Schlaf", "Rekorde", "Körper", "HRV")
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { seg = -1 }) {
                    Text("‹ Statistik", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF8A3D))
                }
                Text(titles.getOrElse(seg) { "" }, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                when (seg) {
                    0 -> { RingsCard(f); MinutesCard(f); TrendsCard(f, hrDaily, limit = 3) { seg = 1 } }
                    1 -> { HistoryCard(f); TrendsCard(f, hrDaily); StepsCard(store.monthlySteps); CaloriesCard(store, walks, 0) }
                    2 -> FormSection(store, walks, hrDaily.values.sorted().let { if (it.isEmpty()) 62 else (it[it.size / 2].toInt() + if (realRest) 0 else 10).coerceIn(45, 80) }, maxHr)
                    3 -> BioAgeSection(store, walks)
                    4 -> HeartCard(hrDaily, zones, maxHr, realRest, vo2)
                    5 -> SleepStats(onNight, connect)
                    6 -> RecordsCard(f)
                    8 -> HrvPage(f.store)
                    else -> BodyCard(f, sleep, connect)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Startseite: große Glas-Kacheln mit Kurzfassung

private fun pct(a: Double, b: Double) = if (b <= 0) null else ((a - b) / b * 100).roundToInt()

@Composable
private fun StatsHome(f: FitCalc, hr: Map<LocalDate, Long>, vo2: List<Pair<Long, Double>>, sleep: Map<LocalDate, Long>?, progress: Progress?,
                      open: (Int) -> Unit, onActivities: () -> Unit, onBadges: () -> Unit, onMap: () -> Unit) {
    val c = LocalContext.current
    LaunchedEffect(Unit) { Hrv.load(c, f.store) }
    val wk = f.daysBack(7); val prev = (7 until 14).map { f.today.minusDays(it.toLong()) }
    val stepAvg = f.avg(wk.map { f.steps(it).toDouble() }); val stepPrev = f.avg(prev.map { f.steps(it).toDouble() })
    val goalDays = wk.count { f.steps(it) >= f.store.goalOn(it) }
    val wWalks = f.all.filter { day(it.start) >= wk.first() }
    val km = wWalks.sumOf { it.km }
    val act = wk.sumOf { f.activeMin(it) }; val actDays = wk.count { f.activeMin(it) >= ACTIVE_GOAL }
    val kcal = wk.sumOf { f.kcal(it) }; val kcalDays = wk.count { f.kcal(it) >= KCAL_GOAL }
    val hrNow = hr.filterKeys { it >= f.today.minusDays(7) }.values.map { it.toDouble() }.let { if (it.isEmpty()) null else it.average() }
    val hrOld = hr.filterKeys { it in f.today.minusDays(60)..f.today.minusDays(30) }.values.map { it.toDouble() }.let { if (it.isEmpty()) null else it.average() }
    val hrSeries = (13 downTo 0).mapNotNull { hr[f.today.minusDays(it.toLong())]?.toDouble() }
    val bio = remember { BioAge.cached(c) }
    val sl = sleep.orEmpty().filterKeys { it >= f.today.minusDays(7) }.values.filter { it > 120 }
    val slAvg = if (sl.isEmpty()) null else sl.average()
    val monthWalks = f.all.count { day(it.start) >= f.today.withDayOfMonth(1) }
    val earned = remember(f.walks) { Collection.earnedCount(f.store, f.walks) }
    val daily = f.store.dailySteps.values
    fun n(v: Number) = "%,d".format(Locale.GERMANY, v.toLong())
    fun h(m: Double) = "${(m / 60).toInt()} h ${(m % 60).toInt().toString().padStart(2, '0')}"
    val stepSeries = wk.map { f.steps(it).toFloat() }

    // S1: Übersicht – groß die stärkste Veränderung der Woche
    val prevKm = f.all.filter { day(it.start) in prev.last()..prev.first() }.sumOf { it.km }
    val slPrev = sleep.orEmpty().filterKeys { it in f.today.minusDays(14)..f.today.minusDays(8) }.values.filter { it > 120 }.let { if (it.isEmpty()) null else it.average() }
    val bNow = bio.lastOrNull()?.second; val bOld = bio.firstOrNull()?.second
    val sp = pct(stepAvg, stepPrev)
    val cells = buildList {
        add(Cell("steps", "👟", "Schritte Ø", n(stepAvg), "", Neon, (sp ?: 0) / 15.0,
            sp?.let { if (it >= 0) "$it % mehr als letzte Woche" else "${-it} % weniger als letzte Woche" } ?: "Ziel an $goalDays von 7 Tagen", (sp ?: 0) >= 0))
        val kp = pct(km, prevKm)
        add(Cell("km", "📍", "Strecke", "%.1f".format(Locale.GERMANY, km), "km", Color(0xFF2E9BFF), (kp ?: 0) / 20.0,
            kp?.let { if (it >= 0) "$it % mehr als letzte Woche" else "${-it} % weniger als letzte Woche" } ?: "${wWalks.size} Touren", (kp ?: 0) >= 0))
        if (hrNow != null) add(Cell("hr", "❤️", "Ruhepuls", "${hrNow.roundToInt()}", "", Color(0xFFFF4FB0), if (hrOld != null) (hrOld - hrNow) / 3.0 else 0.0,
            if (hrOld != null) "%+d seit letztem Monat".format((hrNow - hrOld).roundToInt()) else "bpm", hrOld == null || hrNow <= hrOld))
        if (slAvg != null) add(Cell("sleep", "🌙", "Schlaf", h(slAvg), if (slPrev != null && slAvg < slPrev - 15) "↓" else if (slPrev != null && slAvg > slPrev + 15) "↑" else "",
            Color(0xFFFF8A3D), if (slPrev != null) (slAvg - slPrev) / 30.0 else if (slAvg < 390) -1.0 else 0.0,
            if (slPrev != null) "%+d Min. zur Vorwoche".format((slAvg - slPrev).roundToInt()) else if (slAvg < 390) "unter 6 ½ Stunden" else "pro Nacht", slAvg >= 390))
        if (bNow != null) add(Cell("bio", "🧬", "Bio-Alter", "%.1f".format(Locale.GERMANY, bNow), "", Color(0xFFC9A7FF), if (bOld != null) (bOld - bNow) / 0.5 else 0.0,
            if (bOld != null && kotlin.math.abs(bNow - bOld) >= 0.1) "%.1f %s in 30 Tagen".format(Locale.GERMANY, kotlin.math.abs(bNow - bOld), if (bNow < bOld) "jünger" else "älter") else "stabil", bOld == null || bNow <= bOld))
        Hrv.last()?.let { (_, v) ->
            val p = Hrv.pct()
            add(Cell("hrv", "〰️", "HRV", "${v.roundToInt()}", "ms", Neon, (p ?: 0) / 12.0, p?.let { if (it >= 5) "$it % über normal" else if (it <= -5) "${-it} % unter normal" else "normal" } ?: "letzte Nacht", (p ?: 0) >= -5))
        }
        add(Cell("badges", "🏆", "Erfolge", "$earned", "🏅", Color(0xFF7BD88F), 0.0, "Abzeichen gesammelt", true))
    }
    // Körper: eine Kartenart, Farbe = Bedeutung, ein Satz zu jeder Zahl
    val form = remember(Form.tick) { Form.today(c) }
    val load = remember(f.walks) { Load.state(f.store) }
    val full = remember(Form.tick, f.walks) { Load.hoursToFull(f.store) }
    val icons = mapOf("steps" to "steps", "km" to "pin", "hr" to "heart", "sleep" to "moon", "bio" to "dna", "hrv" to "wave", "badges" to "trophy")
    val tiles = mutableListOf<@Composable androidx.compose.foundation.layout.RowScope.() -> Unit>()
    form?.let { fm ->
        val good = fm.score >= 55 && !fm.ill
        tiles += { MTile("bolt", formColor(fm), "Erholung", "${fm.score} %", "", Badge(if (fm.ill) "ACHTUNG" else if (good) "GUT" else "KNAPP", if (fm.ill) Alert else if (good) Good else Warn, if (fm.ill) Color.White else InkDark),
            if (full > 0) "voll erholt in $full h" else "voll erholt", Modifier.weight(1f), viz = { ProgressLine(fm.score / 100f, formColor(fm)) }) { Haptics.tick(c); open(2) } }
    }
    tiles += { MTile("flame", if (load.known) load.color else Muted, "Belastung", if (load.known) "${load.pct} %" else "–", "",
        if (load.known) Badge(load.label, load.color, if (load.zone == 4) Color.White else InkDark) else null,
        if (load.known) "7 Tage gegen deine Basis" else "kommt nach den ersten Touren", Modifier.weight(1f),
        viz = if (load.days.any { it > 0f }) ({ MiniBars(load.days, load.color) }) else null) { Haptics.tick(c); open(2) } }
    cells.forEach { cell ->
        tiles += { MTile(icons[cell.key] ?: "bolt", cell.col, cell.name, cell.value, cell.unit.takeIf { it.length > 1 || it.firstOrNull()?.isLetter() == true } ?: "", null, cell.sentence, Modifier.weight(1f),
            viz = when (cell.key) { "steps" -> ({ MiniBars(stepSeries, Color(0xFF00A396)) }); "hr" -> if (hrSeries.size >= 2) ({ Spark(hrSeries.map { it.toFloat() }, Alert) }) else null; else -> null }) {
            Haptics.tick(c)
            when (cell.key) { "steps" -> MetricNav.open = "steps"; "km" -> MetricNav.open = "km"; "hr" -> open(4); "sleep" -> open(5); "bio" -> open(3); "hrv" -> open(8); "badges" -> onBadges() }
        } }
    }
    Text("DIESE WOCHE", fontSize = 12.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold, color = Muted, modifier = Modifier.padding(top = 4.dp))
    tiles.chunked(2).forEach { row -> TileRow { row.forEach { it() }; if (row.size == 1) Spacer(Modifier.weight(1f)) } }
    // Alle weiteren Bereiche als kleine Knöpfe
    StatGroup("Alle Bereiche")
    val more = listOf(
        Triple("〰️", "HRV", Hrv.last()?.let { "${it.second.roundToInt()} ms" } ?: "–") to { open(8) },
        Triple("⚡", "Aktiv", "$act Min.") to { MetricNav.open = "active" },
        Triple("🔥", "Kalorien", n(kcal)) to { MetricNav.open = "kcal" },
        Triple("📈", "Verlauf", "& Trends") to { open(1) },
        Triple("💪", "Form", vo2.lastOrNull()?.second?.let { "VO₂ %.0f".format(Locale.GERMANY, it) } ?: "Zonen") to { open(2) },
        Triple("⚖️", "Körper", f.store.weights.lastOrNull()?.let { "%.1f kg".format(Locale.GERMANY, it.kg) } ?: "–") to { open(7) },
        Triple("🏆", "Rekorde", n(daily.maxOrNull() ?: 0L)) to { open(6) },
        Triple("⛰️", "Karte", "${progress?.stamps?.size ?: 0} / ${Places.pois.size}") to onMap,
        Triple("🗂️", "Aktivitäten", "$monthWalks im Monat") to onActivities,
        Triple("☀️", "Heute", "& Woche") to { open(0) },
    )
    more.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (t, go) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.62f)).border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(18.dp))
                    .clickable { Haptics.tick(c); go() }.padding(horizontal = 10.dp, vertical = 9.dp)) {
                    Text("${t.first} ${t.second}", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFF8A3D), maxLines = 1)
                    Text(t.third, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StatGroup(t: String) = Text(t, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))

/** Große Glas-Kachel: Thema, Wert, ein Satz Kurzfassung, kleiner Verlauf. */
@Composable
private fun StatTile(icon: String, col: Color, title: String, value: String, unit: String, sentence: String,
                     bars: List<Float>? = null, line: List<Float>? = null, wide: Boolean = false, warn: Boolean = false,
                     modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val glow = if (wide) Neon else col
    Box(modifier.shadow(if (wide) 14.dp else 8.dp, shape, ambientColor = glow.copy(alpha = if (wide) 0.7f else 0.18f), spotColor = glow.copy(alpha = if (wide) 0.7f else 0.18f)).clip(shape)
        .background(Color.White.copy(alpha = 0.62f)).border(if (wide) 1.5.dp else 1.dp, if (wide) Neon else Color.White.copy(alpha = 0.9f), shape).clickable(onClick = onClick)) {
        Canvas(Modifier.matchParentSize()) { drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.22f), Color.Transparent), Offset(size.width - 30f, 30f), size.minDimension * 0.75f), size.minDimension * 0.75f, Offset(size.width - 30f, 30f)) }
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$icon $title", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = col, modifier = Modifier.weight(1f), maxLines = 1)
                Text("›", fontSize = 18.sp, color = Muted)
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                Text(value, fontSize = if (wide) 30.sp else 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1)
                if (unit.isNotEmpty()) Text(" $unit", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Muted, modifier = Modifier.padding(bottom = 4.dp), maxLines = 1)
            }
            Text(sentence, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (warn) Color(0xFFC21E52) else Muted, lineHeight = 16.sp, minLines = if (wide) 1 else 2)
            val vals = bars ?: line
            if (vals != null && vals.size >= 2 && vals.any { it > 0 }) {
                Spacer(Modifier.height(8.dp))
                Canvas(Modifier.fillMaxWidth().height(if (wide) 34.dp else 26.dp)) {
                    if (bars != null) {
                        val mx = bars.maxOrNull()!!.coerceAtLeast(1f); val bw = size.width / bars.size
                        bars.forEachIndexed { i, v ->
                            val hh = (v / mx * size.height).coerceAtLeast(3f)
                            drawRoundRect(col.copy(alpha = if (i == bars.lastIndex) 1f else 0.45f), Offset(i * bw + bw * 0.12f, size.height - hh), Size(bw * 0.76f, hh), androidx.compose.ui.geometry.CornerRadius(6f))
                        }
                    } else if (line != null) {
                        val mx = line.max(); val mn = line.min(); val r = (mx - mn).coerceAtLeast(0.01f)
                        val pts = line.mapIndexed { i, v -> Offset(i * size.width / (line.size - 1), size.height - 4f - (v - mn) / r * (size.height - 8f)) }
                        val p = Path().apply { pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                        drawPath(Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, col.copy(alpha = 0.15f))
                        drawPath(p, col, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                        drawCircle(col, 3.5.dp.toPx(), pts.last())
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 1 · Ringe
@Composable
private fun RingsCard(f: FitCalc) {
    val goal = f.store.goalOn(java.time.LocalDate.now())
    val s = f.steps(f.today); val a = f.activeMin(f.today); val k = f.kcal(f.today)
    Card {
        Box(Modifier.clickable { MetricNav.open = "steps" }) { MountainProgress(f.store, s, goal.toLong()) }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("$a / $ACTIVE_GOAL", "aktive Minuten", Color(0xFFE9DDFF), Color(0xFF5B21B6), Modifier.weight(1f)) { MetricNav.open = "active" }
            Tile("$k / $KCAL_GOAL", "kcal", Color(0xFFF3FFB8), Color(0xFF5E6B00), Modifier.weight(1f)) { MetricNav.open = "kcal" }
        }
        Spacer(Modifier.height(14.dp))
        Text("Diese Woche", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp))
        val monday = f.today.with(DayOfWeek.MONDAY)
        var pop by remember { mutableStateOf<java.time.LocalDate?>(null) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (0 until 7).forEach { i ->
                val d = monday.plusDays(i.toLong())
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { Haptics.tick(f.store.context); pop = d }) {
                    if (pop == d) InfoPopup({ pop = null }, androidx.compose.ui.unit.IntOffset(0, -260)) { DayInfo(f.store, f.walks, d) }
                    MiniMountain(d, f.steps(d).toFloat() / f.store.goalOn(d), d.isAfter(f.today), Modifier.size(38.dp, 30.dp))
                    Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2), fontSize = 12.sp, color = if (d == f.today) Ink else Muted,
                        fontWeight = if (d == f.today) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun RingLine(label: String, value: String, color: Color) {
    Column {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = color)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}

/** Konzentrische Ringe, außen zuerst. Über 100 % läuft der Ring weiter und bekommt einen dunkleren Anfang. */
@Composable
private fun Rings(rings: List<Pair<Float, Color>>, size: Dp, stroke: Dp) {
    Canvas(Modifier.size(size)) {
        val sw = stroke.toPx(); val gap = sw * 0.25f
        rings.forEachIndexed { i, (f, col) ->
            val inset = sw / 2 + i * (sw + gap)
            val box = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            if (box.width <= 0f) return@forEachIndexed
            drawArc(col.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), box, style = Stroke(sw))
            if (f > 0f) drawArc(col, -90f, 360f * f.coerceAtMost(1f).coerceAtLeast(0.02f), false, Offset(inset, inset), box, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}

// ---------------------------------------------------------------- 2 · Bewegungsminuten
@Composable
private fun MinutesCard(f: FitCalc) {
    val monday = f.today.with(DayOfWeek.MONDAY)
    val days = (0 until 7).map { monday.plusDays(it.toLong()) }
    val week = days.filter { !it.isAfter(f.today) }.sumOf { f.activeMin(it) }
    Box(Modifier.clickable { MetricNav.open = "active" }) { Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("BEWEGUNGSMINUTEN DIESE WOCHE", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$week", fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, color = GBlue)
                    Text("  von $WEEK_MINUTES Min." + if (week >= WEEK_MINUTES) " ✓" else "", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            Box(contentAlignment = Alignment.Center) {
                Rings(listOf(week.toFloat() / WEEK_MINUTES to GBlue), 84.dp, 11.dp)
                Text("${week * 100 / WEEK_MINUTES} %", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = GBlue)
            }
        }
        Text("Die Weltgesundheitsorganisation empfiehlt mindestens 150 Minuten Bewegung pro Woche. Rot = zügig (unter 11:30 min/km oder Laufen).",
            fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(12.dp))
        val vals = days.map { if (it.isAfter(f.today)) 0f to 0f else f.activeMin(it).toFloat() to f.intenseMin(it).toFloat() }
        val mx = (vals.maxOfOrNull { it.first } ?: 0f).coerceAtLeast(30f)
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val bw = size.width / 7f
            vals.forEachIndexed { i, (all, hard) ->
                val x = i * bw + bw * 0.2f; val w = bw * 0.6f
                val h = size.height * all / mx; val hh = size.height * hard / mx
                drawRoundRect(GBlueT, Offset(x, 0f), Size(w, size.height), CornerRadius(w / 3))
                if (h > 0) drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(ChartEnd, ChartStart), startY = size.height - h, endY = size.height), Offset(x, size.height - h), Size(w, h), CornerRadius(w / 3))
                if (hh > 0) drawRoundRect(Color(0xFFFF4FB0), Offset(x, size.height - hh), Size(w, hh), CornerRadius(w / 3))
            }
        }
        DayLabels(days)
    }
    }
}

@Composable
private fun DayLabels(days: List<LocalDate>) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        days.forEach { Text(it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2), Modifier.weight(1f), fontSize = 12.sp, color = Muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
    }
}

// ---------------------------------------------------------------- 3 · Verlauf
@Composable
private fun HistoryCard(f: FitCalc) {
    var mode by remember { mutableIntStateOf(0) }   // 0 Woche, 1 Monat, 2 Jahr
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Woche", "Monat", "Jahr").forEachIndexed { i, t ->
            Pressable({ mode = i }, Modifier.gloss(if (mode == i) Ink else Color.White, Ink, radius = 999.dp, elevation = if (mode == i) 3.dp else 1.dp)) {
                Text(t, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (mode == i) Color.White else Ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
    }
    // Werte und Vorperiode
    val bars: List<Pair<String, Long>>; val avgNow: Double; val avgPrev: Double; val label: String
    when (mode) {
        0, 1 -> {
            val n = if (mode == 0) 7 else 30
            val ds = f.daysBack(n)
            bars = ds.map { (if (mode == 0) it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.GERMANY).take(2) else if (it.dayOfMonth % 5 == 0) "${it.dayOfMonth}." else "") to f.steps(it) }
            avgNow = f.avg(ds.filter { it != f.today }.map { f.steps(it).toDouble() })
            avgPrev = f.avg(ds.map { it.minusDays(n.toLong()) }.map { f.steps(it).toDouble() })
            label = if (mode == 0) "zur Vorwoche" else "zum Vormonat"
        }
        else -> {
            val ms = (11 downTo 0).map { YearMonth.from(f.today).minusMonths(it.toLong()) }
            val m = f.store.monthlySteps
            bars = ms.map { it.month.getDisplayName(TextStyle.NARROW, Locale.GERMANY) to (m["%d-%02d".format(it.year, it.monthValue)] ?: 0L) / it.lengthOfMonth() }
            avgNow = f.avg(bars.map { it.second.toDouble() })
            avgPrev = f.avg(ms.map { it.minusYears(1) }.map { ((m["%d-%02d".format(it.year, it.monthValue)] ?: 0L) / it.lengthOfMonth()).toDouble() })
            label = "zum Vorjahr"
        }
    }
    Card {
        Text("SCHRITTE · Ø PRO TAG", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(fmt(avgNow.toLong()), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
            if (avgPrev > 0) {
                val d = ((avgNow - avgPrev) / avgPrev * 100).toInt()
                Text("  ${if (d >= 0) "▲" else "▼"} ${kotlin.math.abs(d)} % $label", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = if (d >= 0) GGreen else GRed, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        val goal = f.store.goalOn(java.time.LocalDate.now()).toFloat()
        val mx = (bars.maxOfOrNull { it.second } ?: 0L).toFloat().coerceAtLeast(goal * 1.1f)
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val bw = size.width / bars.size
            bars.forEachIndexed { i, (_, v) ->
                val w = bw * if (bars.size > 12) 0.7f else 0.6f
                val x = i * bw + (bw - w) / 2
                val h = size.height * v / mx
                if (h > 0) drawRoundRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(ChartEnd, ChartStart), startY = size.height - h, endY = size.height), Offset(x, size.height - h), Size(w, h), CornerRadius(w / 3), alpha = if (v >= goal) 1f else 0.4f)
            }
            val gy = size.height * (1 - goal / mx)
            drawLine(GRed, Offset(0f, gy), Offset(size.width, gy), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f)))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            bars.forEach { Text(it.first, Modifier.weight(1f), fontSize = 11.sp, color = Muted, maxLines = 1, softWrap = false,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        Text("Rote Linie: Tagesziel ${fmt(goal.toLong())} Schritte", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
    val sum = bars.sumOf { it.second } * (if (mode == 2) 30 else 1)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("%.1f km".format(Locale.GERMANY, sum.toDouble() / f.store.stepsPerKm), "Strecke", GBlueT, BlueDark, Modifier.weight(1f)) { MetricNav.open = "km" }
        Tile(fmt((sum * f.kg * 0.0005).toLong()), "kcal", GYellowT, YellowDark, Modifier.weight(1f)) { MetricNav.open = "kcal" }
    }
}

// ---------------------------------------------------------------- 4 · Trends
@Composable
private fun TrendsCard(f: FitCalc, hr: Map<LocalDate, Long>, limit: Int = 99, onAll: (() -> Unit)? = null) {
    fun avgDays(n: Int, v: (LocalDate) -> Double) = f.avg(f.daysBack(n).filter { it != f.today }.map(v))
    data class T(val name: String, val now: Double, val year: Double, val text: String, val higherIsBetter: Boolean)
    // Gehtempo in Minuten pro km: Gesamtzeit durch Gesamtstrecke, nur Spaziergänge mit plausiblem Tempo (5–30 min/km)
    val paceOf = { from: LocalDate ->
        val ok = f.all.filter { !it.running && it.km > 0.5 && day(it.start) >= from }
            .filter { val p = (it.end - it.start) / 60000.0 / it.km; p in 5.0..30.0 }
        val km = ok.sumOf { it.km }
        if (km <= 0) 0.0 else ok.sumOf { (it.end - it.start) / 60000.0 } / km
    }
    // Aktive Minuten pro Woche: alle Tage zählen mit (auch Tage ohne Spaziergang), erst ab dem ersten Spaziergang
    val firstDay = f.all.minOfOrNull { day(it.start) }
    val weekMin = { n: Int ->
        val days = f.daysBack(n).filter { it != f.today && (firstDay == null || !it.isBefore(firstDay)) }
        if (days.isEmpty()) 0.0 else days.sumOf { f.activeMin(it).toDouble() } / days.size * 7
    }
    val list = listOf(
        T("Schritte pro Tag", avgDays(90) { f.steps(it).toDouble() }, avgDays(365) { f.steps(it).toDouble() }, fmt(avgDays(90) { f.steps(it).toDouble() }.toLong()), true),
        T("Strecke pro Tag", avgDays(90) { f.km(it) }, avgDays(365) { f.km(it) }, "%.1f km".format(Locale.GERMANY, avgDays(90) { f.km(it) }), true),
        T("Gehtempo", paceOf(f.today.minusDays(90)), paceOf(f.today.minusDays(365)), paceOf(f.today.minusDays(90)).let { if (it <= 0) "–" else "%d:%02d min/km".format(it.toInt(), ((it - it.toInt()) * 60).toInt()) }, false),
        T("Aktive Minuten pro Woche", weekMin(90), weekMin(365), "${weekMin(90).toInt()} Min.", true),
        T("Ruhepuls (tiefster)", f.avg(hr.filterKeys { it >= f.today.minusDays(90) }.values.map { it.toDouble() }), f.avg(hr.values.map { it.toDouble() }),
            f.avg(hr.filterKeys { it >= f.today.minusDays(90) }.values.map { it.toDouble() }).let { if (it <= 0) "–" else "${it.toInt()}" }, false),
        T("Gewicht", f.store.weights.lastOrNull()?.kg ?: 0.0, f.store.weights.firstOrNull { it.time >= System.currentTimeMillis() - 365L * 86400000 }?.kg ?: 0.0,
            f.store.weights.lastOrNull()?.let { "%.1f kg".format(Locale.GERMANY, it.kg) } ?: "–", false),
    )
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Trends", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.weight(1f))
        if (onAll != null) Text("Alle Trends ›", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00A396), modifier = Modifier.clickable { onAll() }.padding(6.dp))
    }
    Text("Letzte 90 Tage im Vergleich zum ganzen Jahr", fontSize = 13.sp, color = Muted)
    list.take(limit).forEach { t ->
        val diff = if (t.now <= 0 || t.year <= 0) 0.0 else (t.now - t.year) / t.year
        val up = diff > 0.02; val down = diff < -0.02
        val good = (up && t.higherIsBetter) || (down && !t.higherIsBetter)
        val col = when { !up && !down -> Muted; good -> GGreen; else -> GRed }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(when { !up && !down -> Track; good -> GGreenT; else -> GRedT }), contentAlignment = Alignment.Center) {
                    Text(if (up) "▲" else if (down) "▼" else "●", color = col, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("Ø ${t.text}", fontSize = 13.sp, color = Muted)
                }
                Text(if (!up && !down) "gleich" else if (good) "besser" else "schlechter", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = col)
            }
        }
    }
}

// ---------------------------------------------------------------- 5 · Herz
@Composable
private fun HeartCard(hr: Map<LocalDate, Long>, zones: LongArray, maxHr: Int, realRest: Boolean = false, vo2: List<Pair<Long, Double>> = emptyList()) {
    Text("Herz", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    if (vo2.isNotEmpty()) Card {
        val now = vo2.last().second; val first = vo2.first().second
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("AUSDAUER · VO2MAX (VON DER UHR)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                Text("%.1f".format(Locale.GERMANY, now), fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = GBlue)
                Text("ml/kg/min · höher ist besser", fontSize = 13.sp, color = Muted)
            }
            if (vo2.size > 1) Text("%+.1f seit %s".format(Locale.GERMANY, now - first,
                java.time.Instant.ofEpochMilli(vo2.first().first).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY))),
                fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (now >= first) GGreen else GRed, modifier = Modifier.padding(bottom = 10.dp))
        }
    }
    Card {
        val last = hr.toSortedMap().entries.toList().takeLast(60)
        val now = last.takeLast(7).map { it.value }.average().takeIf { !it.isNaN() }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(if (realRest) "RUHEPULS (Ø 7 TAGE)" else "RUHEPULS · TIEFSTER WERT (Ø 7 TAGE)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(now?.toInt()?.toString() ?: "–", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = GRed)
                    Text("  Schläge/min", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            val first = last.take(7).map { it.value }.average()
            if (now != null && !first.isNaN() && last.size > 14) {
                val d = (now - first).toInt()
                Text(if (d <= 0) "▼ ${-d} seit ${last.first().key.format(DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY))}" else "▲ $d",
                    fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (d <= 0) GGreen else GRed, modifier = Modifier.padding(bottom = 10.dp))
            }
        }
        if (last.size > 1) {
            SmoothChart(listOf(ChartLine(last.mapIndexed { i, e -> i / (last.size - 1f) to e.value.toDouble() }, fmt = { "${it.toInt()}" })),
                xLabel = { f -> last[(f * (last.size - 1)).toInt().coerceIn(0, last.size - 1)].key.format(DateTimeFormatter.ofPattern("EE d.M.", Locale.GERMANY)) }, height = 160.dp)
        } else Text("Noch keine Pulsdaten. Sie kommen von der Uhr über Samsung Health.", fontSize = 13.sp, color = Muted)
        Text("Niedrigster Puls pro Tag. Sinkt er über Wochen, wirst du fitter.", fontSize = 12.sp, color = Muted)
    }
    Card {
        Text("Pulszonen bei Spaziergängen · 30 Tage", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp))
        val total = zones.sum().coerceAtLeast(1)
        val names = listOf(
            Triple("Locker", "unter ${(maxHr * 0.55).toInt()}", GBlue), Triple("Fettverbrennung", "${(maxHr * 0.55).toInt()}–${(maxHr * 0.65).toInt()}", GGreen),
            Triple("Ausdauer", "${(maxHr * 0.65).toInt()}–${(maxHr * 0.8).toInt()}", GYellow), Triple("Intensiv", "über ${(maxHr * 0.8).toInt()}", GRed),
        )
        names.forEachIndexed { i, (n, r, col) ->
            val p = zones[i].toFloat() / total
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(n, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("  $r", fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f))
                Text("${(p * 100).toInt()} % · ${zones[i] / 60} Min.", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(10.dp)).background(Track)) {
                if (p > 0) Box(Modifier.fillMaxWidth(p.coerceAtLeast(0.02f)).height(10.dp).clip(RoundedCornerShape(10.dp)).background(col))
            }
        }
        Text("Zonen aus 220 minus Alter (max. Puls $maxHr).", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
    }
}

// ---------------------------------------------------------------- 6 · Rekorde
@Composable
private fun RecordsCard(f: FitCalc) {
    val dfmt = DateTimeFormatter.ofPattern("d. MMM yyyy", Locale.GERMANY)
    val daily = f.store.dailySteps.mapNotNull { (k, v) -> try { LocalDate.parse(k) to v } catch (_: Exception) { null } }
    val bestDay = daily.maxByOrNull { it.second }
    val longest = f.all.maxByOrNull { it.km }
    val fastest = f.all.filter { it.km >= 1.0 && (it.end - it.start) / 1000.0 / it.km >= 180 }.minByOrNull { (it.end - it.start) / it.km }
    val weeks = daily.groupBy { it.first.get(IsoFields.WEEK_BASED_YEAR) * 100 + it.first.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) }.mapValues { e -> e.value.sumOf { it.second } }
    val bestWeek = weeks.maxByOrNull { it.value }
    val kmDay = f.all.groupBy { day(it.start) }.mapValues { e -> e.value.sumOf { it.km } }.maxByOrNull { it.value }
    // längste Serie (Tagesziel erreicht)
    val ok = daily.filter { it.second >= f.store.goalOn(it.first) }.map { it.first }.sorted()
    var best = 0; var run = 0; var prev: LocalDate? = null; var bestEnd: LocalDate? = null
    ok.forEach { d -> run = if (prev?.plusDays(1) == d) run + 1 else 1; if (run > best) { best = run; bestEnd = d }; prev = d }

    Text("Bestleistungen", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    val rows = listOfNotNull(
        bestDay?.let { Rec("🏆", "Meiste Schritte an einem Tag", fmt(it.second), it.first.format(dfmt), GYellowT, YellowDark) },
        longest?.let { Rec("🛤️", "Längster Spaziergang", "%.1f km".format(Locale.GERMANY, it.km), day(it.start).format(dfmt), GBlueT, BlueDark) },
        kmDay?.let { Rec("📏", "Meiste Kilometer an einem Tag", "%.1f km".format(Locale.GERMANY, it.value), it.key.format(dfmt), GBlueT, BlueDark) },
        fastest?.let { val p = (fastest.end - fastest.start) / 1000.0 / fastest.km; Rec("⚡", "Schnellstes Tempo (ab 1 km)", "%d:%02d min/km".format((p / 60).toInt(), (p % 60).toInt()), day(it.start).format(dfmt), GRedT, Color(0xFFC21E52)) },
        if (best > 0) Rec("🔥", "Längste Serie (Tagesziel)", "$best Tage", bestEnd?.let { "bis " + it.format(dfmt) } ?: "", GRedT, Color(0xFFC21E52)) else null,
        bestWeek?.let { Rec("📅", "Beste Woche", fmt(it.value) + " Schritte", "KW ${it.key % 100}", GGreenT, GreenDark) },
    )
    rows.forEach { r ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(r.bg), contentAlignment = Alignment.Center) { Text(r.icon, fontSize = 22.sp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.name, fontSize = 13.sp, color = Muted)
                    Text(r.value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = r.fg)
                }
                Text(r.date, fontSize = 12.sp, color = Muted)
            }
        }
    }
}

private data class Rec(val icon: String, val name: String, val value: String, val date: String, val bg: Color, val fg: Color)

// ---------------------------------------------------------------- 7 · Körper & Schlaf
@Composable
private fun BodyCard(f: FitCalc, sleep: Map<LocalDate, Long>?, connect: () -> Unit) {
    Text("Körper", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 8.dp))
    val w = f.store.weights
    if (w.isNotEmpty()) Card {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("GEWICHT", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
                Text("%.1f kg".format(Locale.GERMANY, w.last().kg), fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = GGreen)
            }
            val d = w.last().kg - w.first().kg
            Text("%+.1f kg seit Start".format(Locale.GERMANY, d), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (d <= 0) GGreen else GRed,
                modifier = Modifier.padding(bottom = 8.dp))
        }
        if (w.size > 1) {
            val t0 = w.first().time; val t1 = w.last().time.coerceAtLeast(t0 + 1)
            SmoothChart(listOf(ChartLine(w.map { ((it.time - t0).toFloat() / (t1 - t0)) to it.kg }, fmt = { "%.1f kg".format(Locale.GERMANY, it) })),
                xLabel = { f -> java.time.Instant.ofEpochMilli(t0 + (f * (t1 - t0)).toLong()).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY)) }, height = 160.dp)
        }
    }
    val lastNight = sleep?.get(f.today) ?: sleep?.get(f.today.minusDays(1))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(fmt(f.kcal(f.today).toLong()), "kcal heute (aktiv, ca.)", GYellowT, YellowDark, Modifier.weight(1f)) { MetricNav.open = "kcal" }
        Tile(lastNight?.let { "${it / 60} h %02d".format(it % 60) } ?: "–", "Schlaf letzte Nacht", Color(0xFFE5DEFA), Color(0xFF4A2C82), Modifier.weight(1f)) { MetricNav.open = "sleep" }
    }
}

/** Die Ringe für die Startseite „Heute“. */
@Composable
fun TodayRings(store: Store) { val t = StepsLive.tick; RingsCard(remember(t) { FitCalc(store, store.walks()) }) }

/** Welcher Bereich in der Statistik offen ist (damit „Heute“ direkt dorthin springen kann). */
object StatsNav { var seg by androidx.compose.runtime.mutableIntStateOf(-1) }


/** HRV-Seite: Zeitraum, letzte Nacht, Verlauf mit Normalbereich, Kennzahlen, was dahinter steckt. */
@Composable
fun HrvPage(store: Store) {
    val c = LocalContext.current
    LaunchedEffect(Unit) { Hrv.load(c, store, force = true) }
    var range by remember { mutableIntStateOf(30) }
    val all = Hrv.data
    val night = Color(0xFF141A3C); val night2 = Color(0xFF3B1C6E); val lila = Color(0xFFB9B3E6)
    Text("HRV (Herzfrequenzvariabilität) zeigt, wie unterschiedlich die Abstände zwischen deinen Herzschlägen sind. Höher als dein Normalwert = gut erholt, deutlich niedriger = Körper gestresst (wenig Schlaf, harte Belastung, Infekt). Zählt nur im Vergleich mit dir selbst.",
        fontSize = 13.sp, color = Muted, lineHeight = 18.sp)
    if (all.isEmpty()) { Card { Text("Noch keine HRV-Werte. Sie kommen nach der ersten Nacht mit dem Band.", fontSize = 15.sp, color = Ink) }; return }
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(night, night2))).border(1.5.dp, Neon.copy(alpha = 0.45f), shape).padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(7 to "7 T", 30 to "30 T", 90 to "90 T", 365 to "Jahr").forEach { (d, l) ->
                Text(l, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = if (range == d) Ink else Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(if (range == d) Neon else Color.White.copy(alpha = 0.1f)).clickable { range = d }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        val (ld, lv) = Hrv.last()!!
        val base = Hrv.baseline(ld)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 12.dp)) {
            Text("${lv.roundToInt()}", fontSize = 46.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
            Text(" ms " + if (ld == LocalDate.now()) "letzte Nacht" else "am ${ld.dayOfMonth}.${ld.monthValue}.", fontSize = 15.sp, color = lila, modifier = Modifier.padding(bottom = 9.dp))
        }
        Hrv.pct()?.let { p ->
            Text(when { p >= 5 -> "▲ $p % über deinem Normalwert (Ø ${base!!.roundToInt()} ms)"; p <= -5 -> "▼ ${-p} % unter deinem Normalwert (Ø ${base!!.roundToInt()} ms)"; else -> "im Normalbereich (Ø ${base!!.roundToInt()} ms)" },
                fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (p >= 5) Color(0xFF7BD88F) else if (p <= -5) Color(0xFFFF4FB0) else lila)
        }
        val pts = all.filterKeys { it > LocalDate.now().minusDays(range.toLong()) }.toList()
        if (pts.size >= 2) {
            val vals = pts.map { it.second }
            val sorted = all.values.sorted()
            val lo = sorted[sorted.size / 4]; val hi = sorted[sorted.size * 3 / 4]
            val mn = minOf(vals.min(), lo) - 3; val mx = maxOf(vals.max(), hi) + 3
            val roll = vals.indices.map { i -> vals.subList(maxOf(0, i - 6), i + 1).average() }
            Canvas(Modifier.fillMaxWidth().height(130.dp).padding(top = 10.dp)) {
                fun x(i: Int) = i * size.width / (vals.size - 1)
                fun y(v: Double) = (size.height - (v - mn) / (mx - mn) * size.height).toFloat()
                drawRoundRect(Color(0xFF00A396).copy(alpha = 0.18f), Offset(0f, y(hi)), Size(size.width, y(lo) - y(hi)), androidx.compose.ui.geometry.CornerRadius(12f))
                vals.forEachIndexed { i, v -> drawCircle(if (i == vals.lastIndex) Neon else Color.White.copy(alpha = 0.55f), if (range > 90) 2.dp.toPx() else 3.dp.toPx(), Offset(x(i), y(v))) }
                val p = Path(); roll.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
                drawPath(p, Neon.copy(alpha = 0.3f), style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawPath(p, Neon, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            Row(Modifier.fillMaxWidth()) {
                Text("${pts.first().first.dayOfMonth}.${pts.first().first.monthValue}.", fontSize = 11.sp, color = lila)
                Text("Band = dein Normalbereich", fontSize = 11.sp, color = lila, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text("heute", fontSize = 11.sp, color = lila)
            }
            val a7 = all.filterKeys { it > LocalDate.now().minusDays(7) }.values.takeIf { it.isNotEmpty() }?.average()
            val a30 = all.filterKeys { it > LocalDate.now().minusDays(30) }.values.takeIf { it.isNotEmpty() }?.average()
            val prev = all.filterKeys { it in LocalDate.now().minusDays(37)..LocalDate.now().minusDays(30) }.values.takeIf { it.isNotEmpty() }?.average()
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                listOf("Ø 7 Tage" to (a7?.roundToInt()?.toString() ?: "–"), "Ø 30 Tage" to (a30?.roundToInt()?.toString() ?: "–"), "Bestwert" to "${vals.max().roundToInt()}",
                    "Trend" to (if (a7 != null && prev != null) (a7 - prev).roundToInt().let { if (it >= 0) "▲ +$it" else "▼ $it" } else "–")).forEach { (l, v) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(l, fontSize = 11.sp, color = lila); Text(v, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    }
                }
            }
        }
    }
    val ins = remember(all) { Hrv.insights(c, store) }
    if (ins.isNotEmpty()) {
        Text("Was dahinter steckt", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Ink, modifier = Modifier.padding(top = 4.dp))
        Card {
            ins.forEach { i ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text("${i.icon} ${i.text}", fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                    Text(i.value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (i.good) GreenDark else Color(0xFFFF8A3D))
                }
            }
        }
    } else Text("Sobald genug Nächte da sind, zeigt die App hier, was deine HRV hebt oder senkt.", fontSize = 13.sp, color = Muted)
}
