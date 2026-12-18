package de.lehner.albgaenger

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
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
        const val ROUTES_PERMISSION = "android.permission.health.READ_EXERCISE_ROUTES"
        const val HISTORY_PERMISSION = "android.permission.health.READ_HEALTH_DATA_HISTORY"

        val PERMISSIONS = setOf(
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(DistanceRecord::class),
            ROUTES_PERMISSION,
            HISTORY_PERMISSION,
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
    suspend fun sync(): Int {
        val zone = ZoneId.systemDefault()
        val from = LocalDate.of(2026, 10, 1).atStartOfDay(zone).toInstant()
        val to = Instant.now()
        val known = store.walks().associateBy { it.id }
        val reread = store.dataVersion < 2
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
                val old = known[id]
                oldest = minOf(oldest, s.startTime.toEpochMilli())
                if (!reread && old != null && (old.hasRoute || !old.routeNeedsConsent)) continue
                val w = readSession(s, running, old)
                store.upsert(w)
                if (old == null) added++
            }
            token = resp.pageToken
        } while (!token.isNullOrEmpty())
        store.dataVersion = 2
        try { syncMonthlySteps() } catch (_: Exception) { }
        if (oldest != Long.MAX_VALUE) store.oldestSeen = oldest
        try { store.historyGranted = granted().contains(HISTORY_PERMISSION) } catch (_: Exception) { }
        return added
    }

    /** Alle Schritte pro Monat (Uhr und Handy zusammen, ohne Doppelzählung), seit Anfang letzten Jahres. */
    private suspend fun syncMonthlySteps() {
        val now = java.time.LocalDateTime.now()
        val start = java.time.LocalDate.of(now.year - 1, 1, 1).atStartOfDay()
        val res = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, now),
                timeRangeSlicer = java.time.Period.ofMonths(1),
            )
        )
        val map = LinkedHashMap<String, Long>()
        res.forEach {
            val n = it.result[StepsRecord.COUNT_TOTAL] ?: 0L
            if (n > 0) map["%d-%02d".format(it.startTime.year, it.startTime.monthValue)] = n
        }
        store.monthlySteps = map
    }

    private suspend fun readSession(s: ExerciseSessionRecord, running: Boolean, old: Walk?): Walk {
        val range = TimeRangeFilter.between(s.startTime, s.endTime)

        // Schritte getrennt nach Uhr und Handy
        var watch = 0L
        var phone = 0L
        var other = 0L
        try {
            var token: String? = null
            do {
                val r = client.readRecords(ReadRecordsRequest(StepsRecord::class, range, pageToken = token))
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

        return Walk(
            id = s.metadata.id,
            start = s.startTime.toEpochMilli(),
            end = s.endTime.toEpochMilli(),
            running = running,
            distanceM = dist,
            watchSteps = watch,
            phoneSteps = phone,
            stroller = old?.stroller ?: 0,
            hasRoute = route.isNotEmpty(),
            routeNeedsConsent = needsConsent && route.isEmpty(),
        )
    }

    /** Wird aufgerufen, wenn der Nutzer die Route eines einzelnen Spaziergangs freigegeben hat. */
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
