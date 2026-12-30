package de.lehner.albgaenger

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Offizielle WHOOP-Schnittstelle (developer.whoop.com): Recovery, Strain, Schlafphasen,
 * Atemfrequenz, Hauttemperatur, SpO2, Kalorien. Client-ID/Secret trägt der Nutzer selbst ein
 * (stehen nicht im Code, weil das Repo öffentlich ist).
 */
object WhoopApi {
    const val REDIRECT = "albgaenger://whoop"
    private const val AUTH = "https://api.prod.whoop.com/oauth/oauth2/auth"
    private const val TOKEN = "https://api.prod.whoop.com/oauth/oauth2/token"
    private const val API = "https://api.prod.whoop.com/developer"
    private const val SCOPES = "offline read:recovery read:cycles read:sleep read:workout read:body_measurement"

    var tick by mutableIntStateOf(0)
    var status by mutableStateOf("")

    private fun p(c: Context) = c.getSharedPreferences("whoopapi", 0)
    fun clientId(c: Context) = p(c).getString("id", "") ?: ""
    fun secret(c: Context) = p(c).getString("secret", "") ?: ""
    fun connected(c: Context) = p(c).getString("refresh", null) != null
    fun lastSync(c: Context) = p(c).getLong("synced", 0)

    fun setClient(c: Context, id: String, secret: String) =
        p(c).edit().putString("id", id.trim()).putString("secret", secret.trim()).apply()

    fun disconnect(c: Context) { p(c).edit().remove("access").remove("refresh").remove("exp").apply(); status = ""; tick++ }

    /** Browser mit der WHOOP-Anmeldung öffnen. */
    fun login(c: Context) {
        val state = (1..8).map { "abcdefghijkmnpqrstuvwxyz23456789".random() }.joinToString("")
        p(c).edit().putString("state", state).apply()
        val url = "$AUTH?response_type=code&client_id=${enc(clientId(c))}&redirect_uri=${enc(REDIRECT)}&scope=${enc(SCOPES)}&state=$state"
        c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Rücksprung albgaenger://whoop?code=…&state=… verarbeiten. */
    suspend fun handleRedirect(c: Context, uri: Uri?): Boolean {
        if (uri == null || uri.scheme != "albgaenger" || uri.host != "whoop") return false
        val err = uri.getQueryParameter("error")
        if (err != null) { status = "Anmeldung abgebrochen ($err)"; tick++; return true }
        val code = uri.getQueryParameter("code") ?: return true
        if (uri.getQueryParameter("state") != p(c).getString("state", null)) { status = "Anmeldung ungültig – bitte nochmal"; tick++; return true }
        status = "Verbinde …"
        val ok = withContext(Dispatchers.IO) {
            tokenCall(c, "grant_type=authorization_code&code=${enc(code)}&redirect_uri=${enc(REDIRECT)}&client_id=${enc(clientId(c))}&client_secret=${enc(secret(c))}")
        }
        status = if (ok) "Verbunden ✓" else "Verbindung fehlgeschlagen – Client-ID/Secret und Weiterleitungs-Adresse prüfen"
        tick++
        if (ok) sync(c)
        return true
    }

    private fun tokenCall(c: Context, body: String): Boolean = try {
        val con = URL(TOKEN).openConnection() as HttpURLConnection
        con.connectTimeout = 15_000; con.readTimeout = 30_000
        con.requestMethod = "POST"; con.doOutput = true
        con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        con.outputStream.use { it.write(body.toByteArray()) }
        if (con.responseCode !in 200..299) false else {
            val o = JSONObject(con.inputStream.bufferedReader().readText())
            p(c).edit().putString("access", o.getString("access_token"))
                .putString("refresh", o.optString("refresh_token").ifBlank { p(c).getString("refresh", null) })
                .putLong("exp", System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000).apply()
            true
        }
    } catch (_: Exception) { false }

    private fun access(c: Context): String? {
        val pr = p(c)
        val a = pr.getString("access", null)
        if (a != null && System.currentTimeMillis() < pr.getLong("exp", 0) - 60_000) return a
        val r = pr.getString("refresh", null) ?: return null
        val ok = tokenCall(c, "grant_type=refresh_token&refresh_token=${enc(r)}&client_id=${enc(clientId(c))}&client_secret=${enc(secret(c))}&scope=offline")
        return if (ok) pr.getString("access", null) else null
    }

    private fun get(c: Context, path: String): JSONObject? = try {
        val tok = access(c) ?: throw IllegalStateException("no token")
        val con = URL("$API$path").openConnection() as HttpURLConnection
        con.connectTimeout = 15_000; con.readTimeout = 30_000
        con.setRequestProperty("Authorization", "Bearer $tok")
        if (con.responseCode in 200..299) JSONObject(con.inputStream.bufferedReader().readText()) else null
    } catch (_: Exception) { null }

    /** Liste über mehrere Seiten holen (max. 25 pro Seite). */
    private fun list(c: Context, path: String, sinceIso: String, pages: Int = 4): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        var next: String? = null
        repeat(pages) {
            val q = "$path?limit=25&start=${enc(sinceIso)}" + (next?.let { "&nextToken=${enc(it)}" } ?: "")
            val o = get(c, q) ?: return out
            val a = o.optJSONArray("records") ?: JSONArray()
            for (i in 0 until a.length()) out += a.getJSONObject(i)
            next = o.optString("next_token").takeIf { it.isNotBlank() && it != "null" } ?: return out
        }
        return out
    }

    // ------------------------------------------------------------ gespeicherte Tageswerte

    data class Day(
        val date: LocalDate,
        val recovery: Int? = null, val rhr: Double? = null, val hrv: Double? = null,
        val spo2: Double? = null, val skinTemp: Double? = null,
        val strain: Double? = null, val kcal: Int? = null, val avgHr: Int? = null, val maxHr: Int? = null,
        val sleepMin: Int? = null, val deepMin: Int? = null, val remMin: Int? = null, val lightMin: Int? = null, val awakeMin: Int? = null,
        val sleepPerf: Int? = null, val sleepNeedMin: Int? = null, val resp: Double? = null, val sleepEff: Double? = null,
    )

    private fun day(t: String): LocalDate? = runCatching { Instant.parse(t).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
    private fun JSONObject.d(k: String) = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    /** Holt die letzten 30 Tage und speichert sie je Tag. */
    suspend fun sync(c: Context) = withContext(Dispatchers.IO) {
        if (!connected(c)) return@withContext
        val since = Instant.now().minusSeconds(30L * 86_400).toString()
        val days = HashMap<LocalDate, JSONObject>()
        fun slot(d: LocalDate) = days.getOrPut(d) { JSONObject() }
        // Zyklen: Strain, Kalorien, Puls – dem Tag zugeordnet, an dem der Zyklus beginnt (nach dem Aufwachen)
        val cycles = list(c, "/v2/cycle", since)
        if (cycles.isEmpty() && access(c) == null) { status = "Anmeldung abgelaufen – bitte neu verbinden"; tick++; return@withContext }
        cycles.forEach { cy ->
            val d = day(cy.optString("start")) ?: return@forEach
            val s = cy.optJSONObject("score") ?: return@forEach
            slot(d).put("strain", s.d("strain")).put("kj", s.d("kilojoule")).put("avgHr", s.d("average_heart_rate")).put("maxHr", s.d("max_heart_rate"))
        }
        // Recovery: gehört zum Morgen (Ende des Schlafs)
        list(c, "/v2/recovery", since).forEach { r ->
            val s = r.optJSONObject("score") ?: return@forEach
            val d = day(r.optString("created_at")) ?: return@forEach
            slot(d).put("rec", s.d("recovery_score")).put("rhr", s.d("resting_heart_rate")).put("hrv", s.d("hrv_rmssd_milli"))
                .put("spo2", s.d("spo2_percentage")).put("skin", s.d("skin_temp_celsius"))
        }
        // Schlaf (ohne Nickerchen): Morgen-Datum
        list(c, "/v2/activity/sleep", since).filter { !it.optBoolean("nap") }.forEach { sl ->
            val s = sl.optJSONObject("score") ?: return@forEach
            val d = day(sl.optString("end")) ?: return@forEach
            val st = s.optJSONObject("stage_summary") ?: JSONObject()
            val need = s.optJSONObject("sleep_needed")
            val inBed = st.d("total_in_bed_time_milli") ?: 0.0; val awake = st.d("total_awake_time_milli") ?: 0.0
            slot(d).put("sleep", (inBed - awake) / 60000).put("deep", (st.d("total_slow_wave_sleep_time_milli") ?: 0.0) / 60000)
                .put("rem", (st.d("total_rem_sleep_time_milli") ?: 0.0) / 60000).put("light", (st.d("total_light_sleep_time_milli") ?: 0.0) / 60000)
                .put("awake", awake / 60000).put("perf", s.d("sleep_performance_percentage")).put("resp", s.d("respiratory_rate"))
                .put("eff", s.d("sleep_efficiency_percentage"))
                .put("need", need?.let { n -> listOf("baseline_milli", "need_from_sleep_debt_milli", "need_from_recent_strain_milli", "need_from_recent_nap_milli").sumOf { n.d(it) ?: 0.0 } / 60000 })
        }
        val all = JSONObject(p(c).getString("days", "{}") ?: "{}")
        days.forEach { (d, o) -> val old = all.optJSONObject(d.toString()) ?: JSONObject(); o.keys().forEach { old.put(it, o.get(it)) }; all.put(d.toString(), old) }
        p(c).edit().putString("days", all.toString()).putLong("synced", System.currentTimeMillis()).apply()
        try { Energy.learnWhoop(c, Store(c)) } catch (_: Exception) { }
        try { Form.refresh(c, Store(c)) } catch (_: Exception) { }
        status = "Verbunden ✓ · ${days.size} Tage geladen"
        tick++
    }

    fun get(c: Context, d: LocalDate): Day? {
        val o = runCatching { JSONObject(p(c).getString("days", "{}") ?: "{}").optJSONObject(d.toString()) }.getOrNull() ?: return null
        fun i(k: String) = o.d(k)?.let { Math.round(it).toInt() }
        return Day(d, i("rec"), o.d("rhr"), o.d("hrv"), o.d("spo2"), o.d("skin"), o.d("strain"), o.d("kj")?.let { (it / 4.184).toInt() },
            i("avgHr"), i("maxHr"), i("sleep"), i("deep"), i("rem"), i("light"), i("awake"), i("perf"), i("need"), o.d("resp"), o.d("eff"))
    }

    fun recent(c: Context, n: Int = 30): List<Day> = (0 until n).mapNotNull { get(c, LocalDate.now().minusDays(it.toLong())) }

    /** Abweichung von deinem Normalwert (Median der letzten 30 Tage ohne heute). */
    fun baseline(c: Context, pick: (Day) -> Double?): Double? {
        val v = recent(c).drop(1).mapNotNull(pick).sorted()
        return if (v.size < 5) null else v[v.size / 2]
    }
}

/** Fängt albgaenger://whoop?code=… nach der Anmeldung ab und springt zurück in die App. */
class WhoopRedirectActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        val app = applicationContext
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { try { WhoopApi.handleRedirect(app, uri) } catch (_: Exception) { } }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("whoop", true))
        finish()
    }
}


/** Körper-Signale aus WHOOP: Atmung, Hauttemperatur, Sauerstoff gegen deinen Normalwert. */
object WhoopSignals {
    data class Sig(val name: String, val value: String, val note: String, val alarm: Boolean)

    /** Letzte Nacht (heute oder gestern). */
    fun last(c: Context) = WhoopApi.get(c, LocalDate.now())?.takeIf { it.resp != null || it.skinTemp != null }
        ?: WhoopApi.get(c, LocalDate.now().minusDays(1))

    fun signals(c: Context): List<Sig> {
        val d = last(c) ?: return emptyList()
        val de = java.util.Locale.GERMANY
        val out = mutableListOf<Sig>()
        d.resp?.let { r ->
            val b = WhoopApi.baseline(c) { it.resp }
            val diff = b?.let { r - it }
            out += Sig("Atmung", "%.1f /min".format(de, r),
                if (diff == null) "Normalwert wird noch gelernt" else if (diff >= 1.0) "+%.1f über normal (%.1f)".format(de, diff, b) else "normal (%.1f)".format(de, b),
                diff != null && diff >= 1.0)
        }
        d.skinTemp?.let { t ->
            val b = WhoopApi.baseline(c) { it.skinTemp }
            val diff = b?.let { t - it }
            out += Sig("Hauttemperatur", "%.1f °C".format(de, t),
                if (diff == null) "Normalwert wird noch gelernt" else (if (diff >= 0) "+" else "−") + "%.1f zu normal".format(de, kotlin.math.abs(diff)),
                diff != null && diff >= 0.6)
        }
        d.spo2?.let { o ->
            out += Sig("Sauerstoff", "%.0f %%".format(de, o), if (o < 92) "niedrig" else "normal", o < 92)
        }
        return out
    }

    /** Warnsatz, wenn Atmung oder Hauttemperatur deutlich erhöht sind (sonst null). */
    fun warning(c: Context): String? {
        val s = signals(c).filter { it.alarm && it.name != "Sauerstoff" }
        if (s.isEmpty()) return null
        val what = s.joinToString(" und ") { it.name }
        return "$what heute Nacht deutlich über deinem Normalwert – dein Körper kämpft vielleicht gegen einen Infekt. Heute lieber locker machen und viel trinken."
    }
}


/** Mittelwert aus eigener Messung und WHOOP – wo beides da ist. */
object Mix {
    fun avg(own: Double?, w: Double?): Double? = when { own != null && w != null -> (own + w) / 2; else -> own ?: w }
    fun rest(c: Context, m: Map<LocalDate, Long>): Map<LocalDate, Long> {
        val out = m.toMutableMap()
        WhoopApi.recent(c, 40).forEach { d -> d.rhr?.let { w -> out[d.date] = Math.round(avg(out[d.date]?.toDouble(), w)!!) } }
        return out
    }
    fun hrv(c: Context, m: Map<LocalDate, Double>): Map<LocalDate, Double> {
        val out = m.toMutableMap()
        WhoopApi.recent(c, 40).forEach { d -> d.hrv?.let { w -> out[d.date] = avg(out[d.date], w)!! } }
        return out.toSortedMap()
    }
}
