package de.lehner.albgaenger

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class Health(private val context: Context, private val store: Store) {

    companion object {
        const val SAMSUNG = "com.sec.android.app.shealth"
        /** Gesundheits-Apps, die Uhr und Handy selbst zusammenführen (Samsung Health, Google Health/Fitbit, Google Fit). */
        val KNOWN_SOURCES = setOf(SAMSUNG, "com.fitbit.FitbitMobile", "com.google.android.apps.fitness", "com.google.android.apps.healthdata", "com.whoop.android")
        const val ROUTES_PERMISSION = "android.permission.health.READ_EXERCISE_ROUTES"
        const val HISTORY_PERMISSION = "android.permission.health.READ_HEALTH_DATA_HISTORY"
        const val BACKGROUND_PERMISSION = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"

        val PERMISSIONS = setOf(
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(androidx.health.connect.client.records.SleepSessionRecord::class),
            HealthPermission.getReadPermission(androidx.health.connect.client.records.OxygenSaturationRecord::class),
            HealthPermission.getReadPermission(androidx.health.connect.client.records.RestingHeartRateRecord::class),
            HealthPermission.getReadPermission(androidx.health.connect.client.records.Vo2MaxRecord::class),
            HealthPermission.getReadPermission(androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord::class),
            HealthPermission.getReadPermission(androidx.health.connect.client.records.SkinTemperatureRecord::class),
            ROUTES_PERMISSION,
            HISTORY_PERMISSION,
            BACKGROUND_PERMISSION,
        )
        val REQUIRED = setOf(
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(StepsRecord::class),
        )

        private val WALK_TYPES = setOf(
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING,
        )
        private val RUN_TYPES = setOf(
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        )
    }

    fun available(): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun granted(): Set<String> = client.permissionController.getGrantedPermissions()

    /** Holt alle Spaziergänge und Läufe seit dem 1. Oktober 2026 und speichert sie. Gibt die Anzahl neuer zurück. */
    private fun overlaps(a: Walk, b: Walk): Boolean {
        val o = minOf(a.end, b.end) - maxOf(a.start, b.start)
        return o > 0 && o >= 0.6 * minOf(a.end - a.start, b.end - b.start)
    }

    suspend fun sync(): Int {
        val zone = ZoneId.systemDefault()
        val from = LocalDate.of(2025, 1, 1).atStartOfDay(zone).toInstant()
        val to = Instant.now()
        val known = store.walks().associateBy { it.id }
        val reread = store.dataVersion < 7
        var oldest = Long.MAX_VALUE
        var added = 0
        var token: String? = null
        do {
            val resp = client.readRecords(
                ReadRecordsRequest(
                    recordType = ExerciseSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(from, to),
                    pageToken = token,
                )
            )
            for (s in resp.records) {
                val running = s.exerciseType in RUN_TYPES
                if (!running && s.exerciseType !in WALK_TYPES) continue
                val id = s.metadata.id
                if (store.isSkipped(id)) continue
                val old = known[id]
                oldest = minOf(oldest, s.startTime.toEpochMilli())
                if (!reread && old != null && (old.hasRoute || !old.routeNeedsConsent)) continue
                val w = readSession(s, running, old)
                // Dieselbe Tour schon von einer anderen Uhr/App da? Dann nur die bessere behalten (mit Route, sonst die längere).
                val twin = store.walks().firstOrNull { o -> o.id != w.id && !o.id.startsWith("albg-") && overlaps(o, w) }
                if (twin != null) {
                    val better = when { w.hasRoute && !twin.hasRoute -> w; twin.hasRoute && !w.hasRoute -> twin; w.km > twin.km -> w; else -> twin }
                    if (better === twin) { store.skip(w.id); continue }
                    store.remove(twin.id); store.skip(twin.id)
                }
                store.upsert(w)
                if (old == null) added++
            }
            token = resp.pageToken
        } while (!token.isNullOrEmpty())
        store.dataVersion = 7
        try { syncMonthlySteps() } catch (_: Exception) { }
        try { syncToday() } catch (_: Exception) { }
        try { attachTracks() } catch (_: Exception) { }
        if (oldest != Long.MAX_VALUE) store.oldestSeen = oldest
        try { store.historyGranted = granted().contains(HISTORY_PERMISSION) } catch (_: Exception) { }
        return added
    }

    /**
     * Legt Schritte Minute für Minute übereinander. Jede Quelle (App + Gerät) bekommt eine eigene Spur,
     * pro Minute zählt nur die Spur mit den meisten Schritten. So fehlt nichts, wenn das Handy im Auto liegt,
     * und es wird nichts doppelt gezählt – auch nicht, wenn mehrere Apps dieselben Schritte nach Health Connect schreiben.
     */
    private fun mergeByMinute(records: List<StepsRecord>, into: HashMap<Long, HashMap<String, Long>>) {
        records.forEach {
            val key = sourceKey(it)
            val s = it.startTime.epochSecond / 60
            val e = maxOf(s + 1, (it.endTime.epochSecond + 59) / 60)
            val mins = e - s
            var rest = it.count
            for (m in s until e) {
                val part = if (m == e - 1) rest else it.count / mins
                rest -= part
                val slot = into.getOrPut(m) { HashMap() }
                slot[key] = (slot[key] ?: 0L) + part
            }
        }
    }

    private fun sourceKey(r: StepsRecord): String {
        val dev = when (r.metadata.device?.type) { Device.TYPE_WATCH -> "Uhr"; Device.TYPE_PHONE -> "Handy"; else -> "unbekannt" }
        return r.metadata.dataOrigin.packageName + "|" + dev + "|" + (r.metadata.device?.model ?: "")
    }

    private fun total(minutes: HashMap<Long, HashMap<String, Long>>) = minutes.values.sumOf { it.values.max() }

    /** Prüfung eines Tages: unsere Zählung, die Zählung von Health Connect und jede Quelle einzeln. */
    data class StepCheck(val merged: Long, val healthConnect: Long?, val sources: List<Pair<String, Long>>)

    suspend fun checkDay(day: LocalDate): StepCheck {
        val zone = ZoneId.systemDefault()
        val start = day.atStartOfDay(zone).toInstant()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant()
        val minutes = HashMap<Long, HashMap<String, Long>>()
        val perSource = HashMap<String, Long>()
        val lastEnd = HashMap<String, Instant>()
        var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(start, end), pageToken = token, pageSize = 5000))
            mergeByMinute(r.records, minutes)
            r.records.forEach { val k = sourceKey(it); perSource[k] = (perSource[k] ?: 0L) + it.count; lastEnd[k] = maxOf(lastEnd[k] ?: Instant.EPOCH, it.endTime) }
            token = r.pageToken
        } while (!token.isNullOrEmpty())
        val hc = hcSteps(start, end)
        val all = hcStepsAll(start, end)
        val pm = context.packageManager
        val named = perSource.entries.sortedByDescending { it.value }.map { (k, n) ->
            val (pkg, dev, model) = k.split("|").let { Triple(it[0], it.getOrElse(1) { "" }, it.getOrElse(2) { "" }) }
            val app = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
            val until = lastEnd[k]?.atZone(zone)?.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) ?: "?"
            "$app · $dev" + (if (model.isNotEmpty()) " ($model)" else "") + " · Daten bis $until" to n
        }
        return StepCheck(hc ?: total(minutes), all, named)
    }

    /**
     * Alle Schritte pro Monat seit Anfang letzten Jahres.
     * Pro Tag werden Uhr und Handy verglichen und nur der höhere Wert gezählt, damit nichts doppelt kommt.
     */
    private suspend fun syncMonthlySteps() {
        if (syncDailyByHealthConnect()) return
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val start = LocalDate.of(LocalDate.now(zone).year - 1, 1, 1).atStartOfDay(zone).toInstant()
        val perMinute = HashMap<Long, HashMap<String, Long>>()
        var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(start, now), pageToken = token, pageSize = 5000))
            mergeByMinute(r.records, perMinute)
            token = r.pageToken
        } while (!token.isNullOrEmpty())
        val map = java.util.TreeMap<String, Long>()
        val days = java.util.TreeMap<String, Long>()
        perMinute.forEach { (minute, arr) ->
            val n = arr.values.max()
            if (n > 0) {
                val day = Instant.ofEpochSecond(minute * 60).atZone(zone).toLocalDate()
                val k = "%d-%02d".format(day.year, day.monthValue)
                map[k] = (map[k] ?: 0L) + n
                days[day.toString()] = (days[day.toString()] ?: 0L) + n
            }
        }
        store.monthlySteps = map
        store.dailySteps = days
    }

    /**
     * Schritte in einem Zeitraum, ohne doppelt zu zählen.
     * Samsung Health führt Uhr und Handy schon selbst zusammen – gibt es von dort Daten, zählen nur diese.
     * Sonst wird die Quelle (App) mit den meisten Schritten genommen, nie mehrere zusammengezählt.
     */
    private suspend fun hcSteps(start: Instant, end: Instant): Long? = try {
        // Jede Quelle für sich (Samsung Health, Google Health/Fitbit, Handy …) – Health Connect rechnet innerhalb
        // einer Quelle selbst sauber. Dann zählt die stärkste Quelle, nie die Summe.
        stepOrigins(start, end).maxOfOrNull { o ->
            client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end),
                dataOriginFilter = setOf(androidx.health.connect.client.records.metadata.DataOrigin(o))))[StepsRecord.COUNT_TOTAL] ?: 0L
        } ?: 0L
    } catch (_: Exception) { null }

    /** Welche Apps im Zeitraum Schritte geschrieben haben (plus die bekannten Gesundheits-Apps). */
    private suspend fun stepOrigins(start: Instant, end: Instant): Set<String> {
        val out = HashSet<String>(KNOWN_SOURCES)
        try {
            var token: String? = null; var pages = 0
            do {
                val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(start, end), pageToken = token, pageSize = 2000))
                r.records.forEach { out += it.metadata.dataOrigin.packageName }
                token = r.pageToken; pages++
            } while (!token.isNullOrEmpty() && pages < 5)
        } catch (_: Exception) { }
        return out
    }

    /**
     * Schritte während einer Aktivität. Tages-Sammeleinträge (z. B. Samsung Health 0:00–23:59) werden übersprungen,
     * weil man daraus nicht ablesen kann, wann die Schritte gemacht wurden. Pro Quelle summiert, die stärkste zählt.
     */
    private suspend fun sessionSteps(start: Instant, end: Instant): Long? = try {
        val perOrigin = HashMap<String, Long>()
        var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(start, end), pageToken = token, pageSize = 5000))
            r.records.forEach {
                if (java.time.Duration.between(it.startTime, it.endTime).toMinutes() > 180) return@forEach
                val k = it.metadata.dataOrigin.packageName
                perOrigin[k] = (perOrigin[k] ?: 0L) + it.count
            }
            token = r.pageToken
        } while (!token.isNullOrEmpty())
        perOrigin.values.maxOrNull()?.takeIf { it > 0 }
    } catch (_: Exception) { null }

    /** Alle Quellen einfach zusammengezählt – nur zum Vergleich in der Prüfansicht. */
    private suspend fun hcStepsAll(start: Instant, end: Instant): Long? = try {
        client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), TimeRangeFilter.between(start, end)))[StepsRecord.COUNT_TOTAL]
    } catch (_: Exception) { null }

    /**
     * Tages- und Monatsschritte direkt von Health Connect, Tag für Tag.
     * Das entspricht der Zählung in Samsung Health (Uhr und Handy werden dort schon zusammengeführt).
     */
    private suspend fun syncDailyByHealthConnect(): Boolean = try {
        val zone = ZoneId.systemDefault()
        val startDay = LocalDate.of(LocalDate.now(zone).year - 1, 1, 1)
        val endDay = LocalDate.now(zone).plusDays(1)
        val origins = stepOrigins(LocalDate.now(zone).minusDays(30).atStartOfDay(zone).toInstant(), Instant.now()) + store.stepSources
        store.stepSources = origins
        val days = java.util.TreeMap<String, Long>()
        origins.forEach { o ->
            try {
                client.aggregateGroupByPeriod(
                    androidx.health.connect.client.request.AggregateGroupByPeriodRequest(
                        setOf(StepsRecord.COUNT_TOTAL),
                        TimeRangeFilter.between(startDay.atStartOfDay(), endDay.atStartOfDay()),
                        java.time.Period.ofDays(1),
                        dataOriginFilter = setOf(androidx.health.connect.client.records.metadata.DataOrigin(o)),
                    ),
                ).forEach { r ->
                    val n = r.result[StepsRecord.COUNT_TOTAL] ?: 0L
                    val d = r.startTime.toLocalDate().toString()
                    if (n > (days[d] ?: 0L)) days[d] = n
                }
            } catch (_: Exception) { }
        }
        // Tage mit WHOOP: stundenweise zusammensetzen (nur ab dem Tag, an dem das Band gewählt wurde)
        if (Wear.mode(context) == "whoop") {
            var d = maxOf(Wear.since(context), LocalDate.now(zone).minusDays(60))
            while (!d.isAfter(LocalDate.now(zone))) { days[d.toString()] = wearDay(d, days[d.toString()] ?: 0L); d = d.plusDays(1) }
        }
        val map = java.util.TreeMap<String, Long>()
        days.forEach { (d, n) -> val k = d.substring(0, 7); map[k] = (map[k] ?: 0L) + n }
        if (days.isEmpty()) false else { store.monthlySteps = map; store.dailySteps = days; true }
    } catch (_: Exception) { false }

    /**
     * Stunde für Stunde: jede Spur (App + Gerät) für sich, pro Stunde zählt die höchste Spur.
     * Lange Sammeleinträge (über 3 h) werden übersprungen, weil man nicht weiß, wann die Schritte waren.
     * So füllt das Band die Zeit, in der das Handy rumlag, ohne etwas doppelt zu zählen.
     */
    private suspend fun hourlyMerged(start: Instant, end: Instant): Long = try {
        val hours = HashMap<Long, HashMap<String, Long>>()
        var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(start, end), pageToken = token, pageSize = 5000))
            r.records.forEach {
                if (java.time.Duration.between(it.startTime, it.endTime).toMinutes() > 180) return@forEach
                val k = sourceKey(it)
                val s0 = it.startTime.epochSecond; val e0 = maxOf(s0 + 1, it.endTime.epochSecond)
                var h = s0 / 3600
                while (h * 3600 < e0) {
                    val a = maxOf(s0, h * 3600); val b = minOf(e0, (h + 1) * 3600)
                    val part = (it.count * (b - a).toDouble() / (e0 - s0)).toLong()
                    val slot = hours.getOrPut(h) { HashMap() }
                    slot[k] = (slot[k] ?: 0L) + part
                    h++
                }
            }
            token = r.pageToken
        } while (!token.isNullOrEmpty())
        hours.values.sumOf { it.values.max() }
    } catch (_: Exception) { 0L }

    /** Tag mit Band: das Höhere aus „stärkste Quelle“ und „stündlich zusammengesetzt“. */
    private suspend fun wearDay(day: LocalDate, base: Long): Long {
        if (Wear.mode(context) != "whoop" || day.isBefore(Wear.since(context))) return base
        val zone = ZoneId.systemDefault()
        return maxOf(base, hourlyMerged(day.atStartOfDay(zone).toInstant(), minOf(Instant.now(), day.plusDays(1).atStartOfDay(zone).toInstant())))
    }

    /** Schritte von heute (wie Samsung Health). Läuft auch im Hintergrund fürs Widget. */
    suspend fun syncToday() {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        hcSteps(start, LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant())?.let { store.todaySteps = wearDay(LocalDate.now(zone), it); return }
        val minutes = HashMap<Long, HashMap<String, Long>>()
        var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(start, Instant.now()), pageToken = token))
            mergeByMinute(r.records, minutes)
            token = r.pageToken
        } while (!token.isNullOrEmpty())
        store.todaySteps = total(minutes)
    }

    private suspend fun readSession(s: ExerciseSessionRecord, running: Boolean, old: Walk?): Walk {
        val range = TimeRangeFilter.between(s.startTime, s.endTime)

        // Schritte getrennt nach Uhr und Handy
        var watch = 0L
        var phone = 0L
        var other = 0L
        val minutes = HashMap<Long, HashMap<String, Long>>()
        try {
            var token: String? = null
            do {
                val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, range, pageToken = token))
                mergeByMinute(r.records, minutes)
                r.records.forEach {
                    when (it.metadata.device?.type) {
                        Device.TYPE_WATCH -> watch += it.count
                        Device.TYPE_PHONE -> phone += it.count
                        else -> other += it.count
                    }
                }
                token = r.pageToken
            } while (!token.isNullOrEmpty())
        } catch (_: Exception) { }
        if (phone == 0L) phone = other
        val merged = sessionSteps(s.startTime, s.endTime) ?: total(minutes)

        // Route
        var route: List<Pair<Double, Double>> = emptyList()
        var needsConsent = false
        when (val rr = s.exerciseRouteResult) {
            is ExerciseRouteResult.Data -> route = rr.exerciseRoute.route.map { it.latitude to it.longitude }
            is ExerciseRouteResult.ConsentRequired -> needsConsent = true
            else -> {}
        }
        if (route.isNotEmpty()) store.saveRoute(s.metadata.id, route)

        // Strecke: am genauesten ist die GPS-Route, sonst die längste Messung eines Geräts
        var dist = 0.0
        if (route.size > 1) dist = routeLength(route)
        if (dist <= 0.0) {
            try {
                val byDevice = HashMap<Int, Double>()
                var token: String? = null
                do {
                    val r = client.readRecords(ReadRecordsRequest(DistanceRecord::class, range, pageToken = token))
                    r.records.forEach {
                        val k = it.metadata.device?.type ?: -1
                        byDevice[k] = (byDevice[k] ?: 0.0) + it.distance.inMeters
                    }
                    token = r.pageToken
                } while (!token.isNullOrEmpty())
                dist = byDevice.values.maxOrNull() ?: 0.0
            } catch (_: Exception) { }
        }
        if (dist <= 0.0) {
            try {
                val agg = client.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), range))
                dist = agg[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0
            } catch (_: Exception) { }
        }

        // Puls (Durchschnitt), falls die Uhr ihn liefert und erlaubt ist
        var hr = 0L
        try {
            val agg = client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG), range))
            hr = agg[HeartRateRecord.BPM_AVG] ?: 0L
        } catch (_: Exception) { }

        return Walk(
            avgHr = hr,
            id = s.metadata.id,
            start = s.startTime.toEpochMilli(),
            end = s.endTime.toEpochMilli(),
            running = running,
            distanceM = dist,
            watchSteps = watch,
            phoneSteps = phone,
            mergedSteps = merged,
            stroller = old?.stroller ?: 0,
            hasRoute = route.isNotEmpty() || store.route(s.metadata.id).size > 1,
            routeNeedsConsent = needsConsent && route.isEmpty(),
        )
    }

    /** Wird aufgerufen, wenn der Nutzer die Route eines einzelnen Spaziergangs freigegeben hat. */

    /** Einmalig nachgetragene Strecken (aus Samsung-Health-Screenshots nachgezeichnet), Startzeit ± 5 Min. */
    private val manualRoutes = listOf(
        // Testrunde Erpfingen am Osterei-Museum, 19.12.2026 18:02
        java.time.ZonedDateTime.of(2026, 12, 19, 18, 2, 0, 0, ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli() to listOf(48.349896 to 9.198073, 48.349743 to 9.19826, 48.349601 to 9.198421, 48.349494 to 9.198716, 48.349469 to 9.19928, 48.349447 to 9.200084, 48.349412 to 9.200406, 48.349376 to 9.201211, 48.34969 to 9.201184, 48.350064 to 9.20113, 48.350189 to 9.200969, 48.350303 to 9.200835, 48.35026 to 9.200621, 48.350117 to 9.200084, 48.350064 to 9.19987, 48.350028 to 9.19928, 48.350011 to 9.198743, 48.349975 to 9.198368, 48.349904 to 9.198073, 48.349861 to 9.197617, 48.349832 to 9.197187, 48.349825 to 9.196866, 48.349886 to 9.196544, 48.349964 to 9.196222, 48.350035 to 9.195954, 48.3501 to 9.19575, 48.349975 to 9.195954, 48.349797 to 9.196222, 48.349601 to 9.19649, 48.349369 to 9.196758, 48.349084 to 9.197026, 48.348834 to 9.197241, 48.348727 to 9.197322, 48.34877 to 9.19767, 48.348823 to 9.198046, 48.348806 to 9.198287, 48.348941 to 9.198368, 48.349048 to 9.198437, 48.349226 to 9.198539, 48.349369 to 9.198625, 48.349476 to 9.1987, 48.349601 to 9.198421, 48.349743 to 9.19826, 48.349896 to 9.198073),
    )

    private fun applyManualRoutes() {
        store.walks().forEach { w ->
            if (w.hasRoute) return@forEach
            manualRoutes.firstOrNull { kotlin.math.abs(it.first - w.start) < 5 * 60_000L }?.let { (_, pts) ->
                store.saveRoute(w.id, pts)
                store.upsert(w.copy(hasRoute = true, routeNeedsConsent = false))
            }
        }
    }

    /**
     * Eigene GPS-Aufnahmen an die Spaziergänge aus Samsung Health hängen.
     * Passt keine Aktivität (auch nach 2 Stunden nicht), wird die Aufnahme ein eigener Spaziergang.
     */
    suspend fun attachTracks() {
        applyManualRoutes()
        val pad = 2 * 60_000L
        Tracker.tracks(context).forEach { t ->
            val walks = store.walks().filter { !it.id.startsWith("albg-") }
            val match = walks.filter { it.start - pad < t.end && it.end + pad > t.start }
                .maxByOrNull { minOf(it.end, t.end) - maxOf(it.start, t.start) }
            if (match != null) {
                if (!match.hasRoute) giveRoute(match, t.pts.filter { it.third in (match.start - pad)..(match.end + pad) }.map { it.first to it.second })
            } else {
                // Sofort als eigener Spaziergang anzeigen – kommt die Aktivität später von Samsung, wird zusammengeführt
                val pts = fillJumps(t.pts.map { it.first to it.second })
                val dist = routeLength(pts)
                val secs = ((t.end - t.start) / 1000).coerceAtLeast(1)
                // Schneller als 12 km/h im Schnitt: das war Auto oder Rad, kein Spaziergang
                if (dist / secs * 3.6 > 12.0) { t.file.renameTo(java.io.File(t.file.parentFile, t.file.nameWithoutExtension + ".done")); return@forEach }
                val id = "albg-${t.start}"
                store.saveRoute(id, pts)
                val steps = try { sessionSteps(Instant.ofEpochMilli(t.start), Instant.ofEpochMilli(t.end)) ?: 0L } catch (_: Exception) { 0L }
                store.upsert(Walk(id, t.start, t.end, running = dist / secs > 2.2, distanceM = dist, watchSteps = 0, phoneSteps = 0,
                    stroller = 0, hasRoute = true, routeNeedsConsent = false, mergedSteps = steps))
            }
            t.file.renameTo(java.io.File(t.file.parentFile, t.file.nameWithoutExtension + ".done"))
        }
        mergeOwnWalks()
        joinCutWalks()
        fixOwnWalks()
    }

    /** Abgebrochene Tour + die nächste Tour (bis 3 h später) zu einer Tour verbinden. */
    private suspend fun joinCutWalks() {
        val tp = Tracker.prefs(context)
        val cut = tp.getStringSet("cut", emptySet()).orEmpty()
        if (cut.isEmpty()) return
        val left = cut.toMutableSet()
        cut.sortedBy { it.toLongOrNull() ?: 0L }.forEach { s ->
            val a = store.walks().firstOrNull { it.id == "albg-$s" } ?: run { if (store.walks().none { it.start.toString() == s }) left -= s; return@forEach }
            if (System.currentTimeMillis() - a.end > 26 * 3_600_000L) { left -= s; return@forEach }
            val b = store.walks().filter { it.id.startsWith("albg-") && it.start > a.start && it.start - a.end in 0..3 * 3_600_000L }.minByOrNull { it.start }
                ?: return@forEach   // nächste Tour noch nicht da – später nochmal
            joinWalks(a, b)
            // war die zweite Tour selbst abgebrochen, beim nächsten Abgleich weiter anhängen
            if (b.start.toString() in cut) left -= b.start.toString() else left -= s
        }
        tp.edit().putStringSet("cut", left).apply()
    }

    /** Zwei eigene Touren zu einer verbinden; die Lücke dazwischen folgt den Fußwegen. */
    suspend fun joinWalks(a: Walk, b: Walk): Walk {
        val ra = store.route(a.id); val rb = store.route(b.id)
        val gap = if (ra.isNotEmpty() && rb.isNotEmpty()) footPath(ra.last(), rb.first()) else emptyList()
        val pts = ra + gap + rb
        val steps = try { sessionSteps(Instant.ofEpochMilli(a.start), Instant.ofEpochMilli(b.end)) ?: 0L } catch (_: Exception) { 0L }
        val dist = routeLength(pts)
        val secs = ((b.end - a.start) / 1000).coerceAtLeast(1)
        val w = a.copy(end = b.end, distanceM = dist, mergedSteps = maxOf(steps, a.steps + b.steps), avgHr = 0, running = a.running && b.running,
            stroller = if (a.stroller != 0) a.stroller else b.stroller, hasRoute = pts.size > 1)
        store.saveRoute(a.id, pts); store.upsert(w); store.remove(b.id)
        return w
    }

    /** Sprünge in einer Aufnahme (Aufzeichnung kurz ausgefallen) entlang der Fußwege auffüllen. */
    private suspend fun fillJumps(pts: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        if (pts.size < 2) return pts
        val out = ArrayList<Pair<Double, Double>>(pts.size)
        out += pts[0]
        for (i in 1 until pts.size) {
            if (haversine(pts[i - 1], pts[i]) > 150) out += footPath(pts[i - 1], pts[i]).drop(1).dropLast(1)
            out += pts[i]
        }
        return out
    }

    /** Fußweg zwischen zwei Punkten (OpenStreetMap-Routing); ohne Netz: gerade Linie. */
    private suspend fun footPath(p: Pair<Double, Double>, q: Pair<Double, Double>): List<Pair<Double, Double>> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (haversine(p, q) < 40) return@withContext emptyList()
        val url = java.net.URL("https://routing.openstreetmap.de/routed-foot/route/v1/foot/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson".format(java.util.Locale.US, p.second, p.first, q.second, q.first))
        val txt = Net.get(url) ?: return@withContext listOf(p, q)
        runCatching {
            val c = org.json.JSONObject(txt).getJSONArray("routes").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
            (0 until c.length()).map { c.getJSONArray(it).let { x -> x.getDouble(1) to x.getDouble(0) } }
        }.getOrNull()?.takeIf { it.size >= 2 } ?: listOf(p, q)
    }

    /** Eigene Aufnahmen nachbessern: Schritte kommen bei Samsung oft erst später an; Autofahrten entfernen.
     *  Außerdem: Puls der Uhr kommt oft erst Minuten bis Stunden später – drei Tage lang nachfragen. */
    private suspend fun fixOwnWalks() {
        val since = System.currentTimeMillis() - 3 * 86_400_000L
        store.walks().filter { it.avgHr == 0L && it.end >= since }.forEach { w ->
            val hr = try {
                client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG), TimeRangeFilter.between(Instant.ofEpochMilli(w.start), Instant.ofEpochMilli(w.end))))[HeartRateRecord.BPM_AVG] ?: 0L
            } catch (_: Exception) { 0L }
            if (hr > 0) store.upsert(w.copy(avgHr = hr))
        }
        store.walks().filter { it.id.startsWith("albg-") }.forEach { w ->
            val kmh = w.km / ((w.end - w.start) / 3_600_000.0).coerceAtLeast(0.001)
            if (kmh > 14.0) { store.remove(w.id); return@forEach }
            if (w.mergedSteps == 0L && w.end >= since) {
                val steps = try { sessionSteps(Instant.ofEpochMilli(w.start), Instant.ofEpochMilli(w.end)) ?: 0L } catch (_: Exception) { 0L }
                if (steps > 0) store.upsert(w.copy(mergedSteps = steps))
            }
        }
    }

    private fun giveRoute(w: Walk, pts: List<Pair<Double, Double>>) {
        if (pts.size < 2) return
        store.saveRoute(w.id, pts)
        store.upsert(w.copy(hasRoute = true, routeNeedsConsent = false, distanceM = if (w.distanceM > 0) w.distanceM else routeLength(pts)))
    }

    /** Eigene Aufnahme und Samsung-Aktivität zur selben Zeit: Strecke an Samsung geben, eigenen Eintrag entfernen. */
    private fun mergeOwnWalks() {
        val pad = 2 * 60_000L
        val all = store.walks()
        all.filter { it.id.startsWith("albg-") }.forEach { own ->
            val other = all.filter { !it.id.startsWith("albg-") && it.start - pad < own.end && it.end + pad > own.start }
                .maxByOrNull { minOf(it.end, own.end) - maxOf(it.start, own.start) } ?: return@forEach
            if (!other.hasRoute) giveRoute(other, store.route(own.id))
            store.remove(own.id)
        }
    }

    // ---------------------------------------------------------------- Fitness-Reiter
    /** Niedrigster Puls pro Tag (als Näherung für den Ruhepuls), letzte [days] Tage. */
    suspend fun dailyMinHeartRate(days: Int): Map<LocalDate, Long> = try {
        val today = LocalDate.now()
        client.aggregateGroupByPeriod(
            androidx.health.connect.client.request.AggregateGroupByPeriodRequest(
                setOf(HeartRateRecord.BPM_MIN),
                TimeRangeFilter.between(today.minusDays(days.toLong()).atStartOfDay(), today.plusDays(1).atStartOfDay()),
                java.time.Period.ofDays(1),
            ),
        ).mapNotNull { r -> r.result[HeartRateRecord.BPM_MIN]?.let { r.startTime.toLocalDate() to it } }.toMap()
    } catch (_: Exception) { emptyMap() }

    /** Liest IMMER alle Seiten (WHOOP schreibt sehr viele Einzelwerte) – nie nur die erste. */
    private suspend fun <T : androidx.health.connect.client.records.Record> readAll(type: kotlin.reflect.KClass<T>, range: TimeRangeFilter): List<T> {
        val out = ArrayList<T>(); var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(type, range, pageSize = 5000, pageToken = token))
            out += r.records; token = r.pageToken
        } while (!token.isNullOrEmpty())
        return out
    }

    /** Echter Ruhepuls pro Tag, falls Samsung ihn liefert (sonst leer). */
    suspend fun restingHeartRate(days: Int): Map<LocalDate, Long> = try {
        val zone = ZoneId.systemDefault()
        readAll(androidx.health.connect.client.records.RestingHeartRateRecord::class, TimeRangeFilter.between(Instant.now().minusSeconds(days * 86400L), Instant.now()))
            .groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { e ->
                val pref = Wear.pkg(context)?.let { p -> e.value.filter { it.metadata.dataOrigin.packageName == p } }.orEmpty()
                (pref.ifEmpty { e.value }).map { it.beatsPerMinute }.average().toLong()
            }
            .filterValues { it in 35..110 }
    } catch (_: Exception) { emptyMap() }

    /** VO2max-Werte (Zeit, ml/kg/min), falls Samsung sie liefert. */
    suspend fun vo2max(days: Int): List<Pair<Long, Double>> = try {
        readAll(androidx.health.connect.client.records.Vo2MaxRecord::class, TimeRangeFilter.between(Instant.now().minusSeconds(days * 86400L), Instant.now()))
            .map { it.time.toEpochMilli() to it.vo2MillilitersPerMinuteKilogram }.filter { it.second in 10.0..90.0 }.sortedBy { it.first }
    } catch (_: Exception) { emptyList() }

    /** Herzfrequenzvariabilität (RMSSD, ms) im Zeitraum, falls geliefert. */
    suspend fun hrv(from: Long, to: Long): Double? = try {
        readAll(androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord::class, TimeRangeFilter.between(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to)))
            .map { it.heartRateVariabilityMillis }.takeIf { it.isNotEmpty() }?.average()
    } catch (_: Exception) { null }

    /** HRV pro Nacht (Datum des Aufwachens → Mittel in ms), getragenes Gerät bevorzugt. */
    suspend fun hrvDaily(days: Int): Map<LocalDate, Double> = try {
        val zone = ZoneId.systemDefault(); val p = Wear.pkg(context)
        readAll(androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord::class, TimeRangeFilter.between(Instant.now().minusSeconds(days * 86400L), Instant.now()))
            .groupBy { it.time.atZone(zone).plusHours(12).toLocalDate() }   // Nacht zählt zum Morgen
            .mapValues { e -> (e.value.filter { it.metadata.dataOrigin.packageName == p }.ifEmpty { e.value }).map { it.heartRateVariabilityMillis }.average() }
            .filterValues { it in 5.0..250.0 }
    } catch (_: Exception) { emptyMap() }

    /** Abweichung der Hauttemperatur in °C pro Nacht (vom Band selbst gegenüber seinem Normalwert). */
    suspend fun skinDaily(days: Int): Map<LocalDate, Double> = try {
        val zone = ZoneId.systemDefault()
        readAll(androidx.health.connect.client.records.SkinTemperatureRecord::class, TimeRangeFilter.between(Instant.now().minusSeconds(days * 86400L), Instant.now()))
            .groupBy { it.endTime.atZone(zone).toLocalDate() }
            .mapValues { e -> e.value.flatMap { r -> r.deltas.map { it.delta.inCelsius } }.let { if (it.isEmpty()) Double.NaN else it.average() } }
            .filterValues { !it.isNaN() && it in -3.0..3.0 }
    } catch (_: Throwable) { emptyMap() }

    /** Pulswerte heute, getragenes Gerät bevorzugt, auf Minuten gebündelt. */
    suspend fun hrToday(): List<Pair<Long, Int>> = hrSince(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant())

    /** Pulswerte ab einem Zeitpunkt – alle Seiten gelesen (WHOOP schreibt sehr viele Einträge). */
    suspend fun hrSince(from: Instant): List<Pair<Long, Int>> = try {
        val p = Wear.pkg(context)
        val recs = mutableListOf<HeartRateRecord>()
        var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(from, Instant.now()), pageSize = 5000, pageToken = token))
            recs += r.records; token = r.pageToken
        } while (!token.isNullOrEmpty())
        val use = recs.filter { it.metadata.dataOrigin.packageName == p }.ifEmpty { recs }
        use.flatMap { it.samples }.groupBy { it.time.toEpochMilli() / 60_000 }
            .map { (m, l) -> m * 60_000 to l.map { it.beatsPerMinute }.average().toInt() }.filter { it.second in 30..230 }.sortedBy { it.first }
    } catch (_: Exception) { emptyList() }

    /** Einzelne Pulswerte (Zeit, Schläge) in einem Zeitraum. */
    suspend fun hrSamples(start: Long, end: Long): List<Pair<Long, Int>> = try {
        val recs = mutableListOf<HeartRateRecord>(); var token: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end)), pageSize = 5000, pageToken = token))
            recs += r.records; token = r.pageToken
        } while (!token.isNullOrEmpty())
        val p = Wear.pkg(context)
        val hc = (recs.filter { it.metadata.dataOrigin.packageName == p }.ifEmpty { recs })
            .flatMap { it.samples }.map { it.time.toEpochMilli() to it.beatsPerMinute.toInt() }
        // Eigene Live-Werte vom Band (Puls-Rekorder) dort ergänzen, wo Health Connect nichts hat
        val have = hc.map { it.first / 60_000 }.toHashSet()
        val z = ZoneId.systemDefault()
        var d = Instant.ofEpochMilli(start).atZone(z).toLocalDate(); val last = Instant.ofEpochMilli(end).atZone(z).toLocalDate()
        val own = mutableListOf<Pair<Long, Int>>()
        while (!d.isAfter(last)) { HrLog.day(context, d).forEach { (t, b, _) -> if (t in start..end && t / 60_000 !in have) own += t to b }; d = d.plusDays(1) }
        (hc + own).sortedBy { it.first }
    } catch (_: Exception) { emptyList() }

    /** Schritte pro Minute (Minutenbeginn, Schritte); lange Tagessummen werden übersprungen. */
    suspend fun stepsPerMinute(start: Long, end: Long): List<Pair<Long, Double>> = try {
        val recs = readAll(androidx.health.connect.client.records.StepsRecord::class, TimeRangeFilter.between(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end)))
            .filter { java.time.Duration.between(it.startTime, it.endTime).toMinutes() <= 30 }
        // je Quelle getrennt, dann die Quelle mit den meisten Schritten nehmen
        val best = recs.groupBy { it.metadata.dataOrigin.packageName }.maxByOrNull { g -> g.value.sumOf { it.count } }?.value.orEmpty()
        val bins = java.util.TreeMap<Long, Double>()
        best.forEach { r ->
            val a = r.startTime.toEpochMilli(); val b = maxOf(r.endTime.toEpochMilli(), a + 1)
            var m = a - a % 60000
            while (m < b) {
                val ov = minOf(b, m + 60000) - maxOf(a, m)
                if (ov > 0) bins[m] = (bins[m] ?: 0.0) + r.count * ov.toDouble() / (b - a)
                m += 60000
            }
        }
        bins.entries.filter { it.key in start..end }.map { it.key to it.value }
    } catch (_: Exception) { emptyList() }

    /** Sekunden in den vier Pulszonen während der Spaziergänge (Zonen aus 220 − Alter). */
    suspend fun heartZones(walks: List<Walk>, maxHr: Int): LongArray {
        val out = LongArray(4)
        walks.forEach { w ->
            try {
                val samples = hrSamples(w.start, w.end)
                for (i in samples.indices) {
                    val dt = if (i + 1 < samples.size) ((samples[i + 1].first - samples[i].first) / 1000).coerceIn(0, 120) else 5
                    val f = samples[i].second.toDouble() / maxHr
                    out[when { f < 0.55 -> 0; f < 0.65 -> 1; f < 0.80 -> 2; else -> 3 }] += dt
                }
            } catch (_: Exception) { }
        }
        return out
    }

    /** Schlafdauer in Minuten pro Nacht (Datum = Aufwachtag), null wenn keine Erlaubnis. */
    suspend fun sleepNights(days: Int): Map<LocalDate, Long>? = try {
        val zone = ZoneId.systemDefault()
        val r = readAll(androidx.health.connect.client.records.SleepSessionRecord::class, TimeRangeFilter.between(Instant.now().minusSeconds(days * 86400L), Instant.now()))
        val m = HashMap<LocalDate, Long>()
        r.forEach { val d = it.endTime.atZone(zone).toLocalDate(); m[d] = (m[d] ?: 0L) + java.time.Duration.between(it.startTime, it.endTime).toMinutes() }
        m
    } catch (_: SecurityException) { null } catch (_: Exception) { emptyMap() }

    /** Schlafsitzungen mit Phasen: (Beginn, Ende, Phasen als (von, bis, Art)). Null = keine Erlaubnis. */
    suspend fun sleepSessions(from: Long, to: Long): List<Triple<Long, Long, List<Triple<Long, Long, Int>>>>? = try {
        readAll(androidx.health.connect.client.records.SleepSessionRecord::class, TimeRangeFilter.between(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to))).let { all ->
            // Pro Nacht die Daten des getragenen Geräts bevorzugen (sonst alles wie bisher)
            val p = Wear.pkg(context); val zone = ZoneId.systemDefault()
            if (p == null) all else all.groupBy { it.endTime.atZone(zone).toLocalDate() }.values.flatMap { n -> n.filter { it.metadata.dataOrigin.packageName == p }.ifEmpty { n } }
        }.map { r ->
            Triple(r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), r.stages.map { Triple(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.stage) })
        }
    } catch (_: SecurityException) { null } catch (_: Exception) { emptyList() }

    /** Sauerstoff im Blut (Durchschnitt in %) in einem Zeitraum, null wenn nichts da oder keine Erlaubnis. */
    suspend fun oxygen(from: Long, to: Long): Double? = try {
        readAll(androidx.health.connect.client.records.OxygenSaturationRecord::class, TimeRangeFilter.between(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to))).map { it.percentage.value }
            .takeIf { it.isNotEmpty() }?.average()
    } catch (_: Exception) { null }

    suspend fun hasOxygenPermission(): Boolean = try {
        client.permissionController.getGrantedPermissions().contains(HealthPermission.getReadPermission(androidx.health.connect.client.records.OxygenSaturationRecord::class))
    } catch (_: Exception) { false }

    /** Letzter Pulswert der Uhr aus den letzten 15 Minuten (kommt mit etwas Verzögerung über Samsung Health). */
    suspend fun latestHeartRate(): Pair<Long, Instant>? = try {
        val now = Instant.now()
        val r = readAll(HeartRateRecord::class, TimeRangeFilter.between(now.minusSeconds(900), now))
        r.flatMap { it.samples }.maxByOrNull { it.time }?.let { it.beatsPerMinute to it.time }
    } catch (_: Exception) { null }

    fun applyRoute(id: String, route: ExerciseRoute) {
        val pts = route.route.map { it.latitude to it.longitude }
        if (pts.isEmpty()) return
        store.saveRoute(id, pts)
        store.walks().firstOrNull { it.id == id }?.let {
            store.upsert(it.copy(hasRoute = true, routeNeedsConsent = false,
                distanceM = if (it.distanceM > 0) it.distanceM else routeLength(pts)))
        }
    }
}

fun routeLength(pts: List<Pair<Double, Double>>): Double {
    var sum = 0.0
    for (i in 1 until pts.size) sum += haversine(pts[i - 1], pts[i])
    return sum
}

fun haversine(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val r = 6371000.0
    val dLat = Math.toRadians(b.first - a.first)
    val dLon = Math.toRadians(b.second - a.second)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.first)) * cos(Math.toRadians(b.first)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}
