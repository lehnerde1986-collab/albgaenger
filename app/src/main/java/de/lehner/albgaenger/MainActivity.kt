package de.lehner.albgaenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.contracts.ExerciseRouteRequestContract
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Farben aus dem Optikkonzept
val Blue = Color(0xFF00A396)
val BlueDark = Color(0xFF00756C)
val BlueTint = Color(0xFFCDEFEA)
val Red = Color(0xFFE8336A)
val RedTint = Color(0xFFFFD9E4)
val Yellow = Color(0xFFE6FF2E)
val YellowTint = Color(0xFFF3FFB8)
val YellowDark = Color(0xFF5E6B00)
val Green = Color(0xFF00C2A8)
val GreenTint = Color(0xFFCDF3EC)
val GreenDark = Color(0xFF00756C)
val Ground = Color(0xFFCED8DC)
val CardBg = Color(0xA6FFFFFF) // Glas: halbdurchsichtiges Weiß über weichem Farbhintergrund
val Neon = Color(0xFFE6FF2E)
val Purple = Color(0xFF8E44FF)
val Ink = Color(0xFF1E2A33)
val Muted = Color(0xFF5D6E75)
val Orange = Color(0xFF8E44FF)
val OrangeTint = Color(0xFFE9DDFF)
val OrangeDark = Color(0xFF5B21B6)

fun paceText(w: Walk): String {
    val p = w.pace
    if (p <= 0) return "–"
    val m = p.toInt(); val sec = ((p - m) * 60).toInt()
    return "%d:%02d".format(m, sec)
}
val Track = Color(0xFFDDE5E8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store(this).also { it.migrateGoal() }
        getSharedPreferences("albgaenger", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("logoAlbNeon", false)) { store.iconVariant = 0; try { AppIcon.set(this, 0) } catch (_: Exception) { }; p.edit().putBoolean("logoAlbNeon", true).putBoolean("logoGipfelweg", true).apply() }
        }
        Tracker.register(this); Tracker.resumeIfRunning(this)
        MapUi.mapOnly = false
        store.gameStart // Spielstart beim ersten Öffnen festhalten
        val health = Health(this, store)
        StepsWorker.schedule(this)
        val openWeigh = intent?.getBooleanExtra("weigh", false) == true
        val openTraining = intent?.getBooleanExtra("training", false) == true
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 5)
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Ground, surface = Color.White)) {
                val fam = Outfit
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.copy(fontFamily = fam),
                ) { App(store, health, openWeigh, openTraining) }
            }
        }
    }
}

@Composable
fun App(store: Store, health: Health, openWeigh: Boolean = false, openTraining: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(if (openTraining) 6 else 5) }
    var walks by remember { mutableStateOf(store.walks()) }
    var connected by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<Release?>(null) }
    var updateMsg by remember { mutableStateOf("") }
    var routeFor by remember { mutableStateOf<String?>(null) }
    var dlProgress by remember { mutableIntStateOf(-1) }
    var homeMsg by remember { mutableStateOf("") }
    var profileTick by remember { mutableIntStateOf(0) }
    var showProfile by remember { mutableStateOf(false) }
    var showWeigh by remember { mutableStateOf(openWeigh && store.hasProfile) }
    var openWalk by remember { mutableStateOf<String?>(null) }
    var openSplits by remember { mutableStateOf(false) }
    var openSleep by remember { mutableStateOf<String?>(null) }
    val locLauncher = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) {
            homeMsg = "Standort wird bestimmt …"
            currentLocation(context) { loc ->
                if (loc != null) {
                    store.setHome(loc.first, loc.second)
                    homeMsg = "Startpunkt gespeichert."
                    walks = store.walks()
                } else homeMsg = "Standort nicht gefunden. Ist der Standort am Handy eingeschaltet?"
            }
        } else homeMsg = "Ohne Standort-Erlaubnis geht das leider nicht."
    }
    var chestTick by remember { mutableIntStateOf(0) }
    var askHistory by remember { mutableStateOf(false) }
    val progress = remember(walks, chestTick, TrainingRun.open) { Progress(store, walks, chestTick) }
    var wins by remember { mutableStateOf(listOf<Win>()) }
    LaunchedEffect(progress) {
        val n = Celebrate.check(store, progress)
        if (n.isNotEmpty()) { wins = wins + n; n.forEach { w -> News.add(context, if (w.stamp) "🏰" else "🏅", w.name, w.sub, if (w.color != 0L) w.color else 0xFF8E44FF) } }
    }
    LaunchedEffect(StartNav.tab) { if (StartNav.tab >= 0) { tab = StartNav.tab; StartNav.tab = -1 } }
    // 100 % geschafft: nächste Runde (Bronze, Silber …) starten
    androidx.compose.runtime.LaunchedEffect(progress) {
        // Runden mit Nebel gibt es nicht mehr – Stufen hängen jetzt an jedem Abzeichen einzeln.
    }

    fun startInstall(r: Release) {
        if (dlProgress >= 0) return
        scope.launch {
            dlProgress = 0
            updateMsg = Updater.install(context, r) { dlProgress = it } ?: ""
            dlProgress = -1
            if (updateMsg.isNotEmpty()) android.widget.Toast.makeText(context, updateMsg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun reload() { walks = store.walks() }

    fun sync() {
        if (!health.available() || syncing) return
        scope.launch {
            syncing = true
            status = "Spaziergänge werden geladen …"
            try {
                val granted = health.granted()
                connected = granted.containsAll(Health.REQUIRED)
                if (connected) {
                    val n = health.sync()
                    store.importDone = true
                    if (!granted.contains(Health.HISTORY_PERMISSION) && !context.getSharedPreferences("collection", 0).getBoolean("askedHistory", false)) {
                        context.getSharedPreferences("collection", 0).edit().putBoolean("askedHistory", true).apply()
                        askHistory = true
                    }
                    reload()
                    WidgetDraw.updateAll(context)
                    status = if (n > 0) "$n neue Einheiten übernommen" else "Alles aktuell"
                } else status = ""
            } catch (e: Exception) {
                status = "Laden hat nicht geklappt: ${e.message ?: "unbekannter Fehler"}"
            }
            syncing = false
        }
    }

    val permLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        sync()
    }
    LaunchedEffect(askHistory) { if (askHistory) { askHistory = false; permLauncher.launch(Health.PERMISSIONS) } }
    val routeLauncher = rememberLauncherForActivityResult(ExerciseRouteRequestContract()) { route ->
        val id = routeFor
        if (id != null && route != null) {
            health.applyRoute(id, route)
            reload()
        }
        routeFor = null
    }
    fun connect() {
        if (!health.available()) {
            status = "Health Connect ist auf diesem Handy nicht verfügbar."
            return
        }
        permLauncher.launch(Health.PERMISSIONS)
    }

    // Schritte möglichst aktuell: Handy-Schrittzähler live, Samsung jede Minute neu abfragen, solange die App offen ist
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val sm = context.getSystemService(android.hardware.SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_STEP_COUNTER)
        var lastTick = 0L
        val listener = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                store.sensorReading(e.values[0])
                val now = System.currentTimeMillis()
                if (now - lastTick > 5000) { lastTick = now; StepsLive.tick++ }
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (sensor != null && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACTIVITY_RECOGNITION) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_NORMAL)
                StepsLive.resumed++
            } else if (ev == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) sm?.unregisterListener(listener)
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); sm?.unregisterListener(listener) }
    }
    LaunchedEffect(StepsLive.resumed) {
        while (true) {
            try { if (health.available() && connected) { health.syncToday(); StepsLive.tick++ } } catch (_: Exception) { }
            kotlinx.coroutines.delay(60_000)
        }
    }
    LaunchedEffect(Unit) { PoiFix.load(context); PoiFix.resolve(context); reload() }
    LaunchedEffect(walks) {
        if (store.importDone) { Weather.fetch(context, store, walks); Orte.refresh(context, store, walks) }
    }
    LaunchedEffect(Unit) {
        sync()
        if (Sleep.refresh(context, store)) chestTick++
        update = Updater.check()
    }

    // Inhalt eines Bereichs (Reiter-Nummern wie bisher)
    val tabContent: @Composable (Int) -> Unit = { t ->
            when (t) {
                0 -> MapTab(store, walks, progress, connected, ::connect, onStroller = { id, v -> store.setStroller(id, v); reload() },
                    tick = profileTick, onWeigh = { showWeigh = true }, onOpen = { openWalk = it }, onBadges = { tab = 2 })
                1 -> WalksTab(store, walks, connected, status, ::connect, ::sync,
                    onStroller = { id, v -> store.setStroller(id, v); reload() },
                    onRoute = { id -> routeFor = id; routeLauncher.launch(id) },
                    onOpen = { openWalk = it }, progress = progress, onSplits = { openWalk = it; openSplits = true })
                4 -> FitnessTab(store, walks, ::connect, onActivities = { tab = 1 }, onNight = { openSleep = it.toString() }, progress = progress, onBadges = { tab = 2 }, onMap = { tab = 0 })
                5 -> TodayTab(store, progress, onWalk = { tab = 0 }, onSleep = { openSleep = "" }, walks = walks, onBio = { StatsNav.seg = 3; tab = 4 }, last = walks.firstOrNull(), onOpen = { openWalk = it },
                    onStroller = { id, v -> store.setStroller(id, v); reload() }, onBadges = { tab = 2 })
                6 -> TrainingTab(store)
                7 -> WeighTab(store, walks, progress)
                2 -> BadgesTab(store, walks, progress, onChest = { key -> store.openChest(key); chestTick++ }, tick = profileTick, onOpen = { openWalk = it })
                else -> MeTab(store, walks, progress, connected, status, update, updateMsg, ::connect, ::sync,
                    onIcon = { v -> store.iconVariant = v; AppIcon.set(context, v) },
                    onCheckUpdate = {
                        scope.launch {
                            updateMsg = "Suche …"
                            update = Updater.check()
                            updateMsg = if (update == null) "Du hast die neueste Version." else ""
                        }
                    },
                    onInstall = { r -> startInstall(r) },
                    tick = profileTick, onProfile = { showProfile = true }, onWeigh = { showWeigh = true },
                    homeMsg = homeMsg, onSetHome = { locLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION)) })
            }
    }
    val pageOf = PAGES.indexOfFirst { it.second == tab }
    var lastPage by remember { mutableIntStateOf(0) }
    if (pageOf >= 0) lastPage = pageOf
    var lastNonMap by remember { mutableIntStateOf(0) }
    if (pageOf >= 0 && PAGES[pageOf].second != 0) lastNonMap = pageOf
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = maxOf(pageOf, 0)) { PAGES.size }
    LaunchedEffect(tab) { if (pageOf >= 0 && pager.currentPage != pageOf) pager.animateScrollToPage(pageOf) }
    // Nur nach dem Einrasten übernehmen – sonst springt ein Knopfdruck (z. B. Karte) unterwegs auf Zwischenseiten
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { p ->
            if (PAGES.any { it.second == tab } && PAGES[p].second != tab && !pager.isScrollInProgress) tab = PAGES[p].second
        }
    }

    Scaffold(
        containerColor = Color(0xFFE7ECEF),
    ) { pad ->
        Box(Modifier.padding(top = pad.calculateTopPadding()).consumeWindowInsets(pad).fillMaxSize()) {
            GlassBackdrop(tab)
            if (pageOf >= 0) {
                // Kopf fest oben, Inhalt beginnt mit Abstand darunter (nichts ragt in die Reiter)
                val onMapPage = PAGES[pager.currentPage].second == 0 && tab == 0
                val startAction = { if (Live.since != 0L) { Live.open = true } else { WalkStart.requested = true } }
                // Start-Logik (Countdown, GPS) immer bereit – unabhängig davon, welcher Reiter offen ist
                TrackButton(showButton = false)
                Column(Modifier.fillMaxSize()) {
                    // Auf der Karte klappt der Kopf ein – die Karte füllt den ganzen Bildschirm
                    androidx.compose.animation.AnimatedVisibility(!onMapPage,
                        enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()) {
                        TopBar(store, pager.currentPage, onPage = { tab = PAGES[it].second }, onMap = { tab = 0 }, onMe = { tab = 3 }, onStart = startAction)
                    }
                    androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f).clipToBounds(), userScrollEnabled = PAGES[pager.currentPage].second != 0,
                        beyondViewportPageCount = 1, key = { PAGES[it].second }) { p ->
                        Box(Modifier.fillMaxSize().padding(top = if (onMapPage) 0.dp else 4.dp).clipToBounds()) { tabContent(PAGES[p].second) }
                    }
                }
                if (onMapPage) {
                    androidx.activity.compose.BackHandler { tab = PAGES[lastNonMap].second }
                    // Nur ein Zurück-Knopf: leicht durchsichtiges Neon, gut sichtbar
                    Text("‹ Zurück", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Neon,
                        modifier = Modifier.padding(start = edge() + 6.dp, top = 10.dp).clip(RoundedCornerShape(99.dp)).background(Neon.copy(alpha = 0.28f))
                            .border(1.5.dp, Neon.copy(alpha = 0.85f), RoundedCornerShape(99.dp))
                            .clickable { tab = PAGES[lastNonMap].second }.padding(horizontal = 18.dp, vertical = 10.dp))
                }
            } else {
                androidx.activity.compose.BackHandler { tab = PAGES[lastPage].second }
                Box(Modifier.fillMaxSize().padding(top = 48.dp)) { tabContent(tab) }
                Text("‹ zurück", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = InkDark,
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp).clip(RoundedCornerShape(99.dp)).background(Neon).clickable { tab = PAGES[lastPage].second }.padding(horizontal = 14.dp, vertical = 6.dp))
            }
            val u = update
            if (u != null && tab != 3 && dlProgress < 0) {
                Row(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp)
                        .clip(RoundedCornerShape(999.dp)).background(Ink)
                        .clickable { startInstall(u) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Neue Version da · Aktualisieren", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
            LiveTicker()
            // Nach dem Ende einer Aufnahme die Liste neu laden, sobald die Strecke abgelegt ist
            LaunchedEffect(Live.since) {
                if (Live.since == 0L) { kotlinx.coroutines.delay(4000); walks = store.walks(); kotlinx.coroutines.delay(8000); walks = store.walks() }
            }
            androidx.compose.animation.AnimatedVisibility(Live.since != 0L && Live.open,
                enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut()) {
                androidx.activity.compose.BackHandler { Live.open = false }
                LiveScreen(store, progress)
            }
            androidx.compose.animation.AnimatedVisibility(TrainingRun.open,
                enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut()) {
                TrainingRunner(store)
            }
            walks.firstOrNull { it.id == openWalk }?.let { w ->
                ActivityDetail(store, w, onClose = { openWalk = null; openSplits = false }, startKm = openSplits,
                    onStroller = { id, v -> store.setStroller(id, v); reload() },
                    onRoute = { id -> routeFor = id; routeLauncher.launch(id) })
            }
            // Nach der Tour: Kinderwagen dabei? (nur Spaziergänge)
            var strollerTick by remember { mutableIntStateOf(0) }
            val later = remember { androidx.compose.runtime.mutableStateListOf<Long>() }
            val ask = remember(walks, strollerTick, Live.since) {
                Tracker.prefs(context).getString("askStroller", null)?.split(",")?.takeIf { it.size >= 3 }
                    ?.let { Triple(it[0].toLong(), it[1].toLong(), it[2].toDouble() / 1000) }
                    ?: store.strollerOpen().firstOrNull { it.start !in later }?.let { Triple(it.start, it.end, it.km) }
            }
            if (ask != null && ask.first !in later && Live.since == 0L && !TrainingRun.open && openWalk == null && wins.isEmpty())
                StrollerAskDialog(ask.first, ask.third,
                    onAnswer = { v -> StrollerAsk.answer(context, ask.first, ask.second, v); reload(); strollerTick++ },
                    onLater = { later.add(ask.first); Tracker.prefs(context).edit().remove("askStroller").apply(); strollerTick++ })
            if (wins.isNotEmpty() && !(Live.since != 0L && Live.open) && !TrainingRun.open && openWalk == null)
                CelebrationOverlay(wins.first(), progress, walks.filter { store.counts(it) }) { wins = wins.drop(1) }
            androidx.compose.animation.AnimatedVisibility(openSleep != null,
                enter = androidx.compose.animation.slideInHorizontally { it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutHorizontally { it } + androidx.compose.animation.fadeOut()) {
                var shown by remember { mutableStateOf("") }
                if (openSleep != null) shown = openSleep!!
                SleepPage(store, shown.takeIf { it.isNotEmpty() }?.let { java.time.LocalDate.parse(it) }, ::connect) { openSleep = null }
            }
            androidx.compose.animation.AnimatedVisibility(MetricNav.open != null,
                enter = androidx.compose.animation.slideInHorizontally { it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutHorizontally { it } + androidx.compose.animation.fadeOut()) {
                var shown by remember { mutableStateOf("steps") }
                MetricNav.open?.let { shown = it }
                androidx.activity.compose.BackHandler { MetricNav.open = null }
                MetricPage(shown, store, walks) { MetricNav.open = null }
            }
            androidx.compose.animation.AnimatedVisibility(MetricNav.level,
                enter = androidx.compose.animation.slideInHorizontally { it } + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutHorizontally { it } + androidx.compose.animation.fadeOut()) {
                androidx.activity.compose.BackHandler { MetricNav.level = false }
                LevelPage(store, progress) { MetricNav.level = false }
            }
            if (YearNav.open) {
                androidx.activity.compose.BackHandler { YearNav.open = false }
                YearReview(store, walks, progress) { YearNav.open = false }
            }
            if (Backfill.open) {
                androidx.activity.compose.BackHandler { Backfill.open = false }
                StrollerBackfill(store, walks) { Backfill.open = false; reload() }
            }
            if (dlProgress >= 0) UpdateProgress(dlProgress)
            var roundTick by remember { mutableIntStateOf(0) }
            if (store.roundUpPending && roundTick >= 0) RoundUpDialog(store) { store.roundUpPending = false; roundTick++ }
            if (showProfile) ProfileDialog(store, onDone = { showProfile = false; profileTick++ }, onDismiss = { showProfile = false; profileTick++ })
            if (showWeigh) { showWeigh = false; WeighNav.open = true }
            if (WeighNav.open) {
                androidx.activity.compose.BackHandler { WeighNav.open = false; WeighNav.edit = null }
                WeighIn(store, walks) { WeighNav.open = false; WeighNav.edit = null; profileTick++; reload() }
            }
        }
    }
}

// ---------------------------------------------------------------- Karte

@Composable
fun MapTab(store: Store, walks: List<Walk>, progress: Progress, connected: Boolean, connect: () -> Unit, onStroller: (String, Int) -> Unit,
           tick: Int, onWeigh: () -> Unit, onOpen: (String) -> Unit = {}, onBadges: () -> Unit = {}) {
    var showStreak by remember { mutableStateOf(false) }
    if (showStreak) ProgressSheet(store, walks, progress, onOpen = { showStreak = false; onOpen(it) }, onDismiss = { showStreak = false })
    val points = progress.points
    val level = Points.level(points)
    val cells = progress.discovered.size
    val streak = store.streak(walks)
    val last = walks.firstOrNull()
    val ctx = LocalContext.current
    fun centerOnMe() {
        currentLocation(ctx) { loc -> if (loc != null) { NeonCam.me = loc; NeonCam.center(loc.first, loc.second); NeonCam.scale = NeonCam.scale.coerceAtLeast(0.5f) } }
    }
    val locPerm = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) centerOnMe()
    }
    LaunchedEffect(Unit) {
        val ok = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!ok) locPerm.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION))
    }

    Box(Modifier.fillMaxSize()) {
        NeonMap(store, walks, progress)
        Box(
            Modifier.align(Alignment.CenterEnd).padding(end = edge() + 4.dp).size(46.dp).clip(CircleShape).background(Color(0xCC0E1230))
                .border(1.5.dp, Neon, CircleShape).clickable { centerOnMe() },
            contentAlignment = Alignment.Center,
        ) { Text("◎", fontSize = 22.sp, color = Neon, fontWeight = FontWeight.Bold) }

        Text(
            "© OpenStreetMap-Mitwirkende", fontSize = 10.sp, color = Color(0xFF8A92C0),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 12.dp, bottom = 4.dp),
        )

        androidx.compose.animation.AnimatedVisibility(!MapUi.mapOnly, Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut()) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 22.dp, start = edge(), end = edge()),
            ) {
                if (!connected && walks.isEmpty()) {
                    Card {
                        Text("Los geht's", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Spacer(Modifier.height(4.dp))
                        Text("Verbinde Albgänger mit Health Connect, dann kommen deine Spaziergänge von Uhr und Handy automatisch rein.", fontSize = 15.sp, color = Muted)
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton("Mit Health Connect verbinden", connect)
                    }
                } else {
                    if (store.weighInDue && store.weights.isNotEmpty()) {
                        Row(
                            Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(999.dp)).background(Green).clickable { onWeigh() }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { Text("Wiegetag! Gewicht eintragen", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                    }
                    LevelMini(store, progress, points, level, cells, tick)
                }
            }
        }
        // Oben im freien Bereich: Aufnahme starten und Karte an/aus – bleibt auch bei „nur Karte“ sichtbar
        Row(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(start = edge(), end = edge(), top = 6.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(118.dp)) // Platz für den Zurück-Knopf
            if (Live.since != 0L) TrackButton()
            Spacer(Modifier.weight(1f))
            ProgressPill(progress) { showStreak = true }
            Spacer(Modifier.width(8.dp))
            Pressable({ onBadges() }, Modifier.size(46.dp).gloss(Color.White, Color(0xFF8E44FF), radius = 23.dp)) {
                Icon(Icons.Filled.Star, "Abzeichen", tint = Color(0xFF8E44FF), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(8.dp))
            MapToggle(compact = true)
        }
    }
}

@Composable
fun LastWalkCard(store: Store, w: Walk, onStroller: (String, Int) -> Unit) {
    Card {
        Text(if (w.running) "Letzter Lauf" else "Letzter Spaziergang", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = if (w.running) Orange else Ink)
        Text(dateLine(w) + if (w.stroller == 1) " · mit Kinderwagen" else "", fontSize = 14.sp, color = Muted)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("%.1f km".format(Locale.GERMANY, w.km), "Strecke", BlueTint, BlueDark, Modifier.weight(1f))
            if (w.running) Tile(paceText(w), "min/km Tempo", OrangeTint, OrangeDark, Modifier.weight(1f))
            else Tile("%,d".format(Locale.GERMANY, w.steps), "Schritte", YellowTint, YellowDark, Modifier.weight(1f))
            if (store.counts(w)) Tile("+${Points.forWalk(w)}", "Punkte", GreenTint, GreenDark, Modifier.weight(1f))
            else Tile("–", "nur Statistik", Track, Muted, Modifier.weight(1f))
        }
        if (w.running && w.avgHr > 0) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(Red))
                Text("  Puls im Schnitt ${w.avgHr} Schläge/min · %,d Schritte".format(Locale.GERMANY, w.steps), fontSize = 14.sp, color = Ink)
            }
        }
        if (w.stroller == 0 && w.strollerSuspected) {
            Spacer(Modifier.height(12.dp))
            StrollerQuestion(w, onStroller)
        }
        AnimatedVisibility(w.stroller == 1, enter = slideInHorizontally(tween(900)) { -it } + fadeIn()) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                StrollerArt(Modifier.size(width = 52.dp, height = 40.dp))
                Spacer(Modifier.width(10.dp))
                Text("Kinderwagen-Modus: es zählen die Handy-Schritte", fontSize = 14.sp, color = Ink)
            }
        }
    }
}

@Composable
fun StrollerQuestion(w: Walk, onStroller: (String, Int) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(YellowTint).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Kinderwagen dabei?", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("Uhr: %,d Schritte · Handy: %,d Schritte".format(Locale.GERMANY, w.watchSteps, w.phoneSteps), fontSize = 14.sp, color = Ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlowButton("Ja, Kinderwagen", Modifier.weight(1f), height = 50.dp) { onStroller(w.id, 1) }
            GlassButton("Nein", Modifier.weight(1f), height = 50.dp) { onStroller(w.id, 2) }
        }
    }
}

/** Kleiner oranger Kinderwagen, dessen Räder beim Reinrollen mitdrehen. */
@Composable
fun StrollerArt(modifier: Modifier) {
    val spin = remember { Animatable(-540f) }
    LaunchedEffect(Unit) { spin.animateTo(0f, tween(900, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val s = size.width / 72f
        val body = Path().apply {
            moveTo(34 * s, 10 * s)
            cubicTo(48 * s, 10 * s, 58 * s, 20 * s, 58 * s, 34 * s)
            lineTo(34 * s, 34 * s); close()
        }
        drawPath(body, Color(0xFFFFA200))
        val frame = Path().apply {
            moveTo(6 * s, 10 * s); lineTo(16 * s, 10 * s); lineTo(22 * s, 34 * s); lineTo(58 * s, 34 * s)
        }
        drawPath(frame, Color(0xFFE8960A), style = Stroke(4 * s, cap = StrokeCap.Round))
        listOf(26f, 52f).forEach { x ->
            val c = Offset(x * s, 46 * s)
            drawCircle(Color.White, 7 * s, c)
            drawCircle(Ink, 7 * s, c, style = Stroke(3 * s))
            rotate(spin.value, c) {
                drawLine(Ink, Offset(c.x, c.y - 6 * s), Offset(c.x, c.y + 6 * s), 2 * s)
                drawLine(Ink, Offset(c.x - 6 * s, c.y), Offset(c.x + 6 * s, c.y), 2 * s)
            }
        }
    }
}

// ---------------------------------------------------------------- Spaziergänge

@Composable
fun WalksTab(
    store: Store, walks: List<Walk>, connected: Boolean, status: String,
    connect: () -> Unit, sync: () -> Unit,
    onStroller: (String, Int) -> Unit, onRoute: (String) -> Unit, onOpen: (String) -> Unit = {},
    progress: Progress? = null, onSplits: (String) -> Unit = {},
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var badgeWalk by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(walks) { badgeWalk = Celebrate.badgeWalks(store, walks) }
    val wins = remember(progress, badgeWalk) {
        val out = HashMap<String, MutableList<TourWin>>()
        progress?.stampWalk?.forEach { (name, id) ->
            val p = Places.pois.firstOrNull { it.name == name } ?: return@forEach
            out.getOrPut(id) { mutableListOf() }.add(TourWin(name, "gestempelt", poiColor(p.kind), p.kind))
        }
        val all = progress?.allBadges().orEmpty()
        badgeWalk.forEach { (name, id) ->
            val b = all.firstOrNull { it.name == name } ?: return@forEach
            out.getOrPut(id) { mutableListOf() }.add(TourWin(name, "Abzeichen", Color(b.color), b.icon))
        }
        out
    }
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = edge(), end = edge(), top = 24.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Aktivitäten", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = TabTheme.all[1].dark)
            if (status.isNotEmpty()) Text(status, fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
        }
        item {
            val zone = ZoneId.systemDefault()
            val now = java.time.LocalDate.now(zone)
            val month = walks.filter {
                val d = Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate()
                d.year == now.year && d.month == now.month
            }
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("%.0f km".format(Locale.GERMANY, walks.sumOf { it.km }), "gesamt", BlueTint, BlueDark, Modifier.weight(1f))
                    Tile("%.0f km".format(Locale.GERMANY, month.sumOf { it.km }), "diesen Monat", YellowTint, YellowDark, Modifier.weight(1f))
                    Tile("${walks.size}", "Einheiten", GreenTint, GreenDark, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                if (connected) GlassButton("Jetzt aktualisieren", onClick = sync)
                else PrimaryButton("Mit Health Connect verbinden", connect)
            }
        }
        val zone = ZoneId.systemDefault()
        var currentMonth = ""
        walks.forEach { w ->
            val m = Instant.ofEpochMilli(w.start).atZone(zone).format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.GERMANY)).uppercase(Locale.GERMANY)
            if (m != currentMonth) {
                currentMonth = m
                item(key = "m-$m") { Text(m, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Muted, letterSpacing = 1.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
            }
            item(key = w.id) {
                TourRow(store, w, wins[w.id].orEmpty(), expanded == w.id, onToggle = { expanded = if (expanded == w.id) null else w.id },
                    onOpen = onOpen, onSplits = onSplits, onStroller = onStroller, onRoute = onRoute)
            }
        }
    }
}

/** Ein Erfolg auf einer Tour: Stempel oder Abzeichen. */
data class TourWin(val name: String, val what: String, val color: Color, val icon: String)

/** Eine Tour in der Liste: zu – Symbol, km, Datum, kleine Stempel; auf – Karte, Werte, Erfolge, Knöpfe. */
@Composable
fun TourRow(store: Store, w: Walk, wins: List<TourWin>, open: Boolean, onToggle: () -> Unit, onOpen: (String) -> Unit, onSplits: (String) -> Unit,
            onStroller: (String, Int) -> Unit, onRoute: (String) -> Unit) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, tween(300), label = "row")
    val zone = ZoneId.systemDefault()
    val st = Instant.ofEpochMilli(w.start).atZone(zone)
    val mins = ((w.end - w.start) / 60000).toInt()
    val accent = if (w.running) OrangeDark else BlueDark
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).clickable { onToggle() }
            .animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(if (w.running) OrangeTint else BlueTint), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(30.dp)) { drawBadgeIcon(if (w.running) "run" else "walker", accent) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("%.2f km · ".format(Locale.GERMANY, w.km) + (if (w.running) "Joggen" else "Spaziergang"),
                    fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(st.format(DateTimeFormatter.ofPattern("EE d.M.", Locale.GERMANY)) + " · " + st.format(DateTimeFormatter.ofPattern("HH:mm")) + " Uhr · " +
                    (if (mins >= 60) "%d:%02d h".format(mins / 60, mins % 60) else "$mins min") + (if (w.stroller == 1) " · Kinderwagen" else ""),
                    fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (wins.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    wins.take(8).forEach { MiniStamp(it, 26.dp) }
                    if (wins.size > 8) Text("+${wins.size - 8}", fontSize = 12.sp, color = Muted, modifier = Modifier.align(Alignment.CenterVertically))
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Track), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(12.dp).rotate(turn)) {
                    val p = Path().apply { moveTo(0f, size.height * 0.3f); lineTo(size.width / 2, size.height * 0.75f); lineTo(size.width, size.height * 0.3f) }
                    drawPath(p, Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        if (open) {
            val route = remember(w.id, w.hasRoute) { store.route(w.id).map { GeoPoint(it.first, it.second) } }
            if (route.size > 1) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(18.dp))) {
                    NeonRouteMap(store, w, Modifier.fillMaxSize())
                    Box(Modifier.matchParentSize().clickable { onOpen(w.id) })
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(paceText(w), "min/km", OrangeTint, OrangeDark, Modifier.weight(1f))
                Tile("%,d".format(Locale.GERMANY, w.steps), "Schritte", GreenTint, GreenDark, Modifier.weight(1f))
                Tile(if (w.avgHr > 0) "${w.avgHr}" else "–", "Puls Ø", RedTint, Red, Modifier.weight(1f))
            }
            if (wins.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                wins.forEach { win ->
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        MiniStamp(win, 24.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(win.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Text("  " + win.what, fontSize = 14.sp, color = Muted)
                    }
                }
            }
            if (w.stroller == 0 && !w.running) { Spacer(Modifier.height(10.dp)); StrollerQuestion(w, onStroller) }
            if (w.routeNeedsConsent) {
                Spacer(Modifier.height(10.dp))
                GlassButton("Route für die Karte freigeben") { onRoute(w.id) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val bc = LocalContext.current
                Box(Modifier.weight(1f).shadow(8.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp))
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFFF8A3D), Color(0xFFFF4FB0)))).clickable { Haptics.tick(bc); onSplits(w.id) }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                    Text("⏱ Kilometer-Zeiten", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
                }
                Box(Modifier.weight(1f).shadow(8.dp, RoundedCornerShape(999.dp)).clip(RoundedCornerShape(999.dp))
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(ChartStart, ChartEnd))).clickable { Haptics.tick(bc); onOpen(w.id) }.padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                    Text("Ganze Tour ›", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Neon, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun MiniStamp(win: TourWin, size: androidx.compose.ui.unit.Dp) {
    Canvas(Modifier.size(size).rotate(-8f)) {
        val r = this.size.minDimension / 2
        drawCircle(win.color.copy(alpha = 0.12f), r)
        drawCircle(win.color, r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        val inset = r * 0.45f
        inset(inset) { drawBadgeIcon(win.icon, win.color) }
    }
}

// ---------------------------------------------------------------- Ich

@Composable
fun MeTab(
    store: Store, walks: List<Walk>, progress: Progress, connected: Boolean, status: String,
    update: Release?, updateMsg: String,
    connect: () -> Unit, sync: () -> Unit, onIcon: (Int) -> Unit,
    onCheckUpdate: () -> Unit, onInstall: (Release) -> Unit,
    tick: Int, onProfile: () -> Unit, onWeigh: () -> Unit,
    homeMsg: String, onSetHome: () -> Unit,
) {
    val points = progress.points
    val level = Points.level(points)
    var icon by remember { mutableIntStateOf(store.iconVariant) }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    if (page != null) androidx.activity.compose.BackHandler { page = null }
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = edge(), vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        val ctx = LocalContext.current
        val shapeI = RoundedCornerShape(26.dp)
        Column(Modifier.fillMaxWidth().shadow(16.dp, shapeI, ambientColor = Neon.copy(alpha = 0.3f), spotColor = Neon.copy(alpha = 0.3f)).clip(shapeI)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF141A3C), Color(0xFF3B1C6E)))).border(1.5.dp, Neon.copy(alpha = 0.45f), shapeI).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(store, 64.dp, ring = Neon, tick = tick)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(store.profileName.ifBlank { "Noch kein Profil" }, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val bits = listOfNotNull(
                        store.profileAge.takeIf { it > 0 }?.let { "$it Jahre" },
                        store.profileHeight.takeIf { it > 0 }?.let { "$it cm" },
                        store.weights.lastOrNull()?.let { "%.1f kg".format(Locale.GERMANY, it.kg) },
                    )
                    if (bits.isNotEmpty()) Text(bits.joinToString(" · "), fontSize = 13.sp, color = Color(0xFFB9B3E6), maxLines = 1)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("⭐ Level $level", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
                            modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable { page = "Statistik" }.padding(horizontal = 10.dp, vertical = 4.dp))
                        Text("👑 " + remember(Collection.tick) { Titles.selected(ctx) }, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Purple).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                Text(if (store.hasProfile) "Bearbeiten ›" else "Anlegen ›", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB9B3E6),
                    modifier = Modifier.clickable { onProfile() }.padding(4.dp))
            }
            // Alle Einstellungen als Mini-Knöpfe mit aktuellem Stand
            val items = listOf(
                Triple("🎯", "Ziel", "%,d".format(Locale.GERMANY, store.goalOn(java.time.LocalDate.now()))) to "Ziele & Erinnerung",
                Triple("⌚", "Trage", when (Wear.mode(ctx)) { "whoop" -> "WHOOP"; "samsung" -> "Samsung"; else -> "Handy" }) to "Was trägst du?",
                Triple("🛰️", "Aufnahme", if (Tracker.autoEnabled(ctx)) "Auto" else "Knopf") to "Strecke aufzeichnen",
                Triple("❤️", "Health", if (connected) "✓ verb." else "aus") to "Health Connect",
                Triple("📍", "Start", if (store.homeSet) "gesetzt" else "–") to "Startpunkt",
                Triple("🎨", "Logo", AppIcon.names[icon].take(8)) to "App-Logo",
                Triple("⬇️", "Update", BuildConfig.VERSION_NAME + if (update != null) " · neu" else "") to "Updates",
                Triple("🏆", "Punkte", "%,d".format(Locale.GERMANY, points)) to "Statistik",
            )
            items.chunked(3).forEach { row ->
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { (t, p) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, if (p == "Updates" && update != null) Neon else Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                            .clickable { Haptics.tick(ctx); page = p }.padding(horizontal = 9.dp, vertical = 8.dp)) {
                            Text("${t.first} ${t.second}", fontSize = 11.sp, color = Color(0xFFB9B3E6), maxLines = 1)
                            Text(t.third, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Neon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(110.dp))
    }
    androidx.compose.animation.AnimatedVisibility(page != null,
        enter = androidx.compose.animation.slideInHorizontally { it } + fadeIn(),
        exit = androidx.compose.animation.slideOutHorizontally { it } + androidx.compose.animation.fadeOut()) {
        var shown by remember { mutableStateOf(page ?: "") }
        if (page != null) shown = page!!
        SubPage(if (shown == "Statistik") "Level & Punkte" else if (shown == "Ziele & Erinnerung") "Ziele & Erinnerungen" else shown, onBack = { page = null }) {
            when (shown) {
                "Statistik" -> {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(GreenDark).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                            Text("Level $level · ${Points.levelName(level)}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
                            Text("${points % 500} / 500", fontSize = 14.sp, color = Color.White)
                        }
                        AvatarBar(store, Points.levelProgress(points), Color.White, Color.White.copy(alpha = 0.3f), tick = tick)
                        Text("Nächstes Level: ${Points.levelName(level + 1)}", fontSize = 14.sp, color = Color.White)
                        Text("Noch ca. ${Points.kmToNext(points)} km gehen (oder ${Points.kmToNext(points, true)} km joggen) bis Level ${level + 1}",
                            fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }

                    Card {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Tile("$points", "Punkte", GreenTint, GreenDark, Modifier.weight(1f))
                            Tile("%.1f km".format(Locale.GERMANY, progress.strollerKm), "mit Kinderwagen", YellowTint, YellowDark, Modifier.weight(1f))
                            Tile("${store.streak(walks)}", "Tage Serie", RedTint, Red, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Punkte: 10 pro km gehen, 15 pro km joggen, ab dem 7. km 5 extra pro km. Jeder Stempel bringt 150 Punkte, jede Wochenquest 50 und die volle Truhe nochmal 150. Spaziergänge von vor dem ersten Start zählen nur für die Statistik.", fontSize = 13.sp, color = Muted)
                    }
                    StrollerStats(walks)
        
                }
                "Gewicht" -> {
                    WeightCard(store, tick, onWeigh)
        }
                "Ziele & Erinnerung" -> { GoalsCard(store) }
                "Strecke aufzeichnen" -> { TrackSettings() }
                "Was trägst du?" -> { WearPicker(sync) }
                "Startpunkt" -> {
                    Card {
                        val home = homePoint(store, walks)
                        val context = LocalContext.current
                        var address by remember(home) { mutableStateOf<String?>(null) }
                        LaunchedEffect(home) {
                            if (home != null) address = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { addressOf(context, home) }
                        }
                        Text(
                            when {
                                store.homeSet -> "Dein Startpunkt:"
                                home != null -> "Erkannt aus deinen Spaziergängen (da, wo du meistens losgehst):"
                                else -> "Noch kein Startpunkt."
                            }, fontSize = 14.sp, color = Muted,
                        )
                        if (home != null) {
                            Text(address ?: "Adresse wird gesucht …", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text("%.5f, %.5f".format(Locale.US, home.first, home.second), fontSize = 12.sp, color = Muted)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Von hier aus werden die Entfernungen zu den Ausflugszielen gerechnet.", fontSize = 13.sp, color = Muted)
                        if (homeMsg.isNotEmpty()) Text(homeMsg, fontSize = 13.sp, color = GreenDark)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton("Aktuellen Standort als Startpunkt", onSetHome)
                    }
        }
                "App-Logo" -> {
                    Card {
                        listOf("Dunkel" to (0..3), "Hell" to (4..7)).forEach { (title, range) ->
                            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Muted, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                range.forEach { i ->
                                    val res = AppIcon.logos[i]
                                    Column(
                                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { icon = i; onIcon(i) }.padding(4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Image(
                                            painterResource(res), AppIcon.names[i],
                                            Modifier.size(58.dp).clip(RoundedCornerShape(15.dp))
                                                .then(if (icon == i) Modifier.border(3.dp, Purple, RoundedCornerShape(15.dp)) else Modifier),
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(AppIcon.names[i], fontSize = 11.sp, color = if (icon == i) Ink else Muted, fontWeight = if (icon == i) FontWeight.Bold else FontWeight.Normal,
                                            textAlign = TextAlign.Center, maxLines = 1)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Nach dem Wechsel schließt sich die App kurz, das neue Logo erscheint nach ein paar Sekunden.", fontSize = 13.sp, color = Muted)
                    }
        }
                "Health Connect" -> {
                    Card {
                        Text(if (connected) "Verbunden. Spaziergänge von Uhr und Handy kommen automatisch rein." else "Noch nicht verbunden.", fontSize = 15.sp, color = Ink)
                        if (status.isNotEmpty()) Text(status, fontSize = 13.sp, color = Muted)
                        if (store.oldestSeen > 0) {
                            val d = Instant.ofEpochMilli(store.oldestSeen).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY))
                            Text("Älteste Einheit in Health Connect: $d", fontSize = 13.sp, color = Muted)
                            Text(if (store.historyGranted) "Zugriff auf ältere Daten: erlaubt" else "Zugriff auf ältere Daten: nicht erlaubt (nur letzte 30 Tage)", fontSize = 13.sp, color = Muted)
                        }
                        Spacer(Modifier.height(10.dp))
                        if (connected) GlassButton("Jetzt aktualisieren", onClick = sync)
                        Spacer(Modifier.height(6.dp))
                        PrimaryButton(if (connected) "Berechtigungen prüfen" else "Mit Health Connect verbinden", connect)
                    }
        }
                "Updates" -> {
                    Card {
                        Text("Installiert: Version ${BuildConfig.VERSION_NAME}", fontSize = 15.sp, color = Ink)
                        if (updateMsg.isNotEmpty()) Text(updateMsg, fontSize = 13.sp, color = Muted)
                        Spacer(Modifier.height(10.dp))
                        if (update != null) PrimaryButton("Version ${update.versionCode} installieren") { onInstall(update) }
                        else GlassButton("Nach Update suchen", onClick = onCheckUpdate)
                    }
        }
            }
        }
    }
    }
}

// ---------------------------------------------------------------- Bausteine

@Composable
fun Card(bg: Color = CardBg, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(bg)
        .border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(32.dp)).padding(horizontal = 20.dp, vertical = 18.dp)) { content() }
}

/** Schwebende Navigationsleiste: der aktive Reiter als farbige Pille, die anderen als bunte Symbole. */
@Composable
fun FloatingNav(tab: Int, modifier: Modifier, onTab: (Int) -> Unit) {
    // Jeder Reiter hat seine eigene Farbe (L1 · Farb-Pille)
    val items = listOf(
        Triple("Heute", Color(0xFF00A396), 5), Triple("Wiegen", Color(0xFFFF4FB0), 7),
        Triple("Training", Color(0xFF8E44FF), 6), Triple("Statistik", Color(0xFFFF8A3D), 4),
        Triple("Ich", Color(0xFF2E9BFF), 3),
    )
    // Karte und Abzeichen erreicht man über „Heute“, Aktivitäten über die Statistik
    val sel = when (tab) { 0, 2 -> 5; 1 -> 4; else -> tab }
    val navCtx = LocalContext.current
    Row(
        modifier.navigationBarsPadding().padding(start = edge(), end = edge(), bottom = 16.dp).fillMaxWidth().height(72.dp)
            .shadow(18.dp, RoundedCornerShape(999.dp), ambientColor = Color(0xFF141A3C), spotColor = Color(0xFF141A3C)).clip(RoundedCornerShape(999.dp))
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xB0262C5C), Color(0xA6421E78))))
            .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Neon.copy(alpha = 0.35f))), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (label, col, i) ->
            val on = sel == i
            val w by androidx.compose.animation.core.animateFloatAsState(if (on) 1.7f else 1f, label = "nav")
            Box(Modifier.weight(w).fillMaxHeight().clip(RoundedCornerShape(999.dp)).clickable { Haptics.tick(navCtx); onTab(i) },
                contentAlignment = Alignment.Center) {
                Row(
                    Modifier.then(if (on) Modifier.shadow(14.dp, RoundedCornerShape(999.dp), ambientColor = Neon, spotColor = Neon) else Modifier)
                        .clip(RoundedCornerShape(999.dp)).background(if (on) Neon else Color.Transparent)
                        .padding(horizontal = if (on) 14.dp else 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (on) Ink else androidx.compose.ui.graphics.lerp(col, Color.White, 0.25f)
                    NavIcon(i, if (on) 22.dp else 26.dp, tint)
                    if (on) {
                        Spacer(Modifier.width(6.dp))
                        Text(label, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavIcon(i: Int, size: androidx.compose.ui.unit.Dp, tint: Color) {
    when (i) {
        5 -> Icon(Icons.Filled.Home, null, tint = tint, modifier = Modifier.size(size))
        7 -> ScaleIcon(size, tint)
        6 -> Dumbbell(size, tint)
        4 -> TrendIcon(size, tint)
        else -> Icon(Icons.Filled.Person, null, tint = tint, modifier = Modifier.size(size))
    }
}

/** Kurven-Symbol für die Statistik. */
@Composable
fun TrendIcon(size: androidx.compose.ui.unit.Dp, color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(3f * u, 18f * u); lineTo(9f * u, 12f * u); lineTo(13f * u, 15f * u); lineTo(20f * u, 7f * u) }
        drawPath(p, color, style = androidx.compose.ui.graphics.drawscope.Stroke(2.6f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawCircle(color, 2.2f * u, androidx.compose.ui.geometry.Offset(20f * u, 7f * u))
    }
}

@Composable
fun Chip(content: @Composable () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(999.dp)).background(CardBg).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/**
 * Kachel im Glanz-Look: weicher Farbverlauf, heller Lichtstreifen oben, feiner weißer Rand und leichter Schatten.
 * Wird überall in der App verwendet, damit alles einheitlich aussieht.
 */
@Composable
fun Tile(value: String, label: String, bg: Color, fg: Color, modifier: Modifier, onClick: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val top = androidx.compose.ui.graphics.lerp(bg, Color.White, 0.45f)
    val bottom = androidx.compose.ui.graphics.lerp(bg, fg, 0.12f)
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.shadow(6.dp, shape, ambientColor = fg.copy(alpha = 0.25f), spotColor = fg.copy(alpha = 0.25f))
            .clip(shape)
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(top, bg, bottom)))
            .border(1.dp, Color.White.copy(alpha = 0.7f), shape)
            .let { if (onClick != null) it.clickable { Haptics.tick(ctx); onClick() } else it },
    ) {
        // Lichtstreifen oben für den Glanz
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.55f), 0.45f to Color.White.copy(alpha = 0f))))
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label + if (onClick != null) " ›" else "", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = androidx.compose.ui.graphics.lerp(fg, Ink, 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit) {
    GlowButton(text, onClick = onClick)
}

/** Level-Fortschritt auf der Karte, in Blau, mit Profilbild. */
@Composable
fun GoogleBar(progress: Float, store: Store, tick: Int) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(28.dp)) {
        val f = progress.coerceIn(0f, 1f)
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)).background(Track)) {
            Box(Modifier.fillMaxWidth(f.coerceAtLeast(0.02f)).height(8.dp).clip(RoundedCornerShape(99.dp)).background(Blue))
        }
        Box(Modifier.offset(x = (maxWidth - 28.dp) * f)) { Avatar(store, 28.dp, tick = tick) }
    }
}

private val dayFmt = DateTimeFormatter.ofPattern("EEE, d. MMM · HH:mm", Locale.GERMANY)

fun dateLine(w: Walk): String =
    Instant.ofEpochMilli(w.start).atZone(ZoneId.systemDefault()).format(dayFmt)


// ---------------------------------------------------------------- Abzeichen & Stempelpass

@Composable
fun VillageRow(v: Village, p: Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(v.color)))
        Spacer(Modifier.width(6.dp))
        Text(v.name, fontSize = 13.sp, color = Color(0xFF3C4043), modifier = Modifier.width(104.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(99.dp)).background(Track)) {
            Box(Modifier.fillMaxWidth(p.coerceIn(0.02f, 1f)).height(6.dp).clip(RoundedCornerShape(99.dp)).background(Color(v.color)))
        }
        Text("${(p * 100).toInt()} %", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink,
            modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
    }
}

@Composable
fun BadgesTab(store: Store, walks: List<Walk>, progress: Progress, onChest: (String) -> Unit, tick: Int, onOpen: (String) -> Unit = {}) {
    val ctx = LocalContext.current
    var badgeWalk by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(walks) { badgeWalk = Celebrate.badgeWalks(store, walks) }
    fun tip(msg: String) = android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
    val points = progress.points
    val level = Points.level(points)
    val badges = progress.allBadges()
    var info by remember { mutableStateOf<BadgeInfo?>(null) }
    info?.let { BadgeInfoSheet(it, onTour = { id -> info = null; onOpen(id) }) { info = null } }
    fun dateOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY))
    fun tourText(id: String?): String? = id?.let { i -> walks.firstOrNull { it.id == i }?.let { w -> "auf deiner Tour am " + dateOf(w.start) + " · %.1f km".format(Locale.GERMANY, w.km) } }
    val here = homePoint(store, walks) ?: (48.385 to 9.19)
    val open = Places.pois.filter { it.name !in progress.stamps && (it.kind != "secret" || progress.secretRevealed) }
        .sortedBy { haversine(here, it.lat to it.lon) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = edge(), vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text("Abzeichen", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = TabTheme.all[2].dark)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Yellow).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Text("Level $level · ${Points.levelName(level)}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                Text("${points % 500} / 500", fontSize = 14.sp, color = Ink)
            }
            AvatarBar(store, Points.levelProgress(points), Ink, Color.White.copy(alpha = 0.5f), tick = tick)
        }

        if (strollerBackfillDue(ctx, walks)) GlowButton("👶 Kinderwagen bei alten Touren nachtragen") { Backfill.open = true }
        CollectionSections(store, walks)

        QuestsCard(store, walks, onChest)
        QuestHistory(store, walks)

        SectionTitle("Gipfelbuch", "${progress.stamps.size} von ${Places.pois.size}")
        open.firstOrNull()?.let { next ->
            Card {
                Text("Nächstes Ziel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BlueDark)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Text(next.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
                    Text("ca. %.1f km".format(Locale.GERMANY, footKm(here, next)), fontSize = 14.sp, color = Muted)
                }
                Text("Stempel holen: +${Places.STAMP_POINTS} Punkte. Einfach hinlaufen, der Stempel kommt automatisch.", fontSize = 14.sp, color = Color(0xFF3C4043))
                Text("Entfernung von deinem Startpunkt, geschätzter Fußweg.", fontSize = 12.sp, color = Muted)
            }
        }
        Card {
            Places.pois.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    row.forEach { p ->
                        val at = progress.stamps[p.name]
                        val hidden = p.kind == "secret" && !progress.secretRevealed
                        if (hidden) {
                            Column(Modifier.weight(1f)) { Spacer(Modifier.height(14.dp)); BadgeCell("Geheimtipp", "zeigt sich, wenn du in die Nähe kommst", false, poiColor(p.kind), "secret", Modifier.fillMaxWidth(), dashed = true) }
                            return@forEach
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        StampStars(if (at != null) ((progress.visits[p.name] ?: 1) - 1).coerceAtLeast(0) else 0, 12.dp)
                        BadgeCell(
                            p.name,
                            at?.let { "Gestempelt " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d.M.", Locale.GERMANY)) }
                                ?: "ca. %.1f km".format(Locale.GERMANY, footKm(here, p)),
                            at != null, poiColor(p.kind), p.kind,
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                                val id = progress.stampWalk[p.name]; val v = progress.visits[p.name] ?: 1
                                info = BadgeInfo(p.name, p.kind, poiColor(p.kind), at != null,
                                    if (at != null) "Gestempelt am ${dateOf(at)}" + (if (v > 1) " · schon $v× dort" else "") else "Noch offen · ca. %.1f km von deinem Startpunkt".format(Locale.GERMANY, footKm(here, p)),
                                    if (at != null) tourText(id) else "Einfach hinlaufen – der Stempel kommt automatisch. +${Places.STAMP_POINTS} Punkte", if (at != null) id else null)
                            },
                            dashed = true,
                        )
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        SectionTitle("Weitere Abzeichen", "${badges.count { it.earned }} von ${badges.size}")
        Card {
            badges.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    row.forEach { b ->
                        BadgeCell(b.name, if (b.earned) "geschafft" else b.hint, b.earned, Color(b.color), b.icon,
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable {
                                val id = badgeWalk[b.name]
                                val w = id?.let { i -> walks.firstOrNull { it.id == i } }
                                info = BadgeInfo(b.name, b.icon, Color(b.color), b.earned,
                                    if (!b.earned) "Noch offen" else if (w != null) "Geschafft am ${dateOf(w.start)}" else "Geschafft",
                                    if (!b.earned) "So klappt's: ${b.hint}" else when {
                                        w != null -> tourText(id)
                                        b.name in Sleep.BADGES -> "Im Schlaf geschafft – ohne Spaziergang. ${b.hint}"
                                        b.name in Celebrate.TRAINING_BADGES -> "Im Krafttraining geschafft. ${b.hint}"
                                        else -> b.hint
                                    }, id)
                            })
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(110.dp))
    }
}

fun poiColor(kind: String) = when (kind) {
    "secret" -> Color(0xFF8E24AA)
    "castle" -> Red
    "cave" -> GreenDark
    "tower" -> Blue
    "plane" -> Purple
    "church" -> BlueDark
    else -> Color(0xFFE8960A)
}

@Composable
fun BadgeCell(name: String, sub: String, earned: Boolean, color: Color, icon: String, modifier: Modifier, dashed: Boolean = false) {
    Column(modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // 3D-Kristall: Farbe ergibt die Edelstein-Stufe, offen = grau
        val (asset, tier) = remember(name, icon) { Badge3D.forName(name, icon, BadgeTier.argb(color)) }
        Badge3D.Spinnable(asset, if (earned) tier else -1, 78.dp)
        Spacer(Modifier.height(6.dp))
        Text(name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (earned) Ink else Color(0xFF3C4043),
            textAlign = TextAlign.Center, maxLines = 2, lineHeight = 15.sp)
        Text(sub, fontSize = 11.sp, color = Muted, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 13.sp)
    }
}

/** Einfache Strich-Symbole für Abzeichen und Stempel. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBadgeIcon(icon: String, c: Color) {
    val u = size.minDimension / 24f
    val o = Offset(center.x - 12 * u, center.y - 12 * u)
    fun P(x: Float, y: Float) = Offset(o.x + x * u, o.y + y * u)
    val st = Stroke(2.2f * u, cap = StrokeCap.Round)
    fun line(vararg pts: Float) {
        val p = Path(); p.moveTo(P(pts[0], pts[1]).x, P(pts[0], pts[1]).y)
        var i = 2
        while (i < pts.size) { p.lineTo(P(pts[i], pts[i + 1]).x, P(pts[i], pts[i + 1]).y); i += 2 }
        drawPath(p, c, style = st)
    }
    when (icon) {
        "castle" -> { line(7f, 19f, 7f, 10f, 9.5f, 10f, 9.5f, 8f, 12f, 6f, 14.5f, 8f, 14.5f, 10f, 17f, 10f, 17f, 19f, 7f, 19f); line(11f, 19f, 11f, 15f, 13f, 15f, 13f, 19f) }
        "cave" -> { line(5f, 18f, 7f, 11f, 12f, 7f, 17f, 11f, 19f, 18f, 5f, 18f); line(10f, 18f, 10.5f, 14f, 13.5f, 14f, 14f, 18f) }
        "tower" -> { line(10f, 19f, 10.8f, 9f, 13.2f, 9f, 14f, 19f); line(9f, 9f, 15f, 9f); line(10.5f, 9f, 10.5f, 5f, 13.5f, 5f, 13.5f, 9f); line(8f, 19f, 16f, 19f) }
        "view" -> { line(5f, 17f, 9f, 11f, 12f, 14f, 15f, 8f, 19f, 17f, 5f, 17f) }
        "scale" -> { line(5f, 7f, 19f, 7f, 19f, 19f, 5f, 19f, 5f, 7f); line(9f, 12f, 12f, 10f, 15f, 12f); line(12f, 13f, 13.5f, 10.5f) }
        "plane" -> { line(4f, 12f, 20f, 12f); line(12f, 9f, 13f, 12f, 12f, 15f); line(17f, 12f, 18f, 9f); line(6f, 13f, 9f, 13f) }
        "church" -> { line(12f, 4f, 12f, 8f); line(10f, 6f, 14f, 6f); line(8f, 19f, 8f, 12f, 12f, 8f, 16f, 12f, 16f, 19f, 8f, 19f); line(11f, 19f, 11f, 15f, 13f, 15f, 13f, 19f) }
        "walk" -> { drawCircle(c, 2.4f * u, P(9f, 9f)); drawCircle(c, 2.4f * u, P(15f, 15f)) }
        "stroller" -> { line(5f, 8f, 8f, 8f, 10f, 15f, 18f, 15f); line(12f, 8f, 18f, 15f); drawCircle(c, 1.8f * u, P(10f, 18f), style = st); drawCircle(c, 1.8f * u, P(17f, 18f), style = st) }
        "sun" -> { drawCircle(c, 3.5f * u, P(12f, 12f), style = st); line(12f, 4f, 12f, 6f); line(12f, 18f, 12f, 20f); line(4f, 12f, 6f, 12f); line(18f, 12f, 20f, 12f) }
        "flame" -> { line(12f, 4f, 15f, 9f, 16f, 14f, 12f, 19f, 8f, 14f, 9f, 10f, 11f, 12f, 12f, 4f) }
        "home" -> { line(5f, 12f, 12f, 6f, 19f, 12f); line(7f, 11f, 7f, 18f, 17f, 18f, 17f, 11f) }
        "route" -> { line(6f, 18f, 9f, 12f, 14f, 13f, 18f, 6f); drawCircle(c, 1.8f * u, P(18f, 6f)) }
        "bed" -> { line(4f, 7f, 4f, 18f); line(4f, 14f, 20f, 14f, 20f, 18f); line(4f, 11f, 9f, 11f); line(11f, 14f, 11f, 10f, 18f, 10f, 20f, 12f, 20f, 14f) }
        "clock" -> { drawCircle(c, 8f * u, P(12f, 12f), style = st); line(12f, 7.5f, 12f, 12f, 15.5f, 14f) }
        "wave" -> { line(3f, 10f, 6f, 8f, 9f, 10f, 12f, 8f, 15f, 10f, 18f, 8f, 21f, 10f); line(3f, 15f, 6f, 13f, 9f, 15f, 12f, 13f, 15f, 15f, 18f, 13f, 21f, 15f) }
        "walker" -> { drawCircle(c, 1.9f * u, P(13f, 4.5f)); line(13f, 8f, 11.5f, 13f, 14f, 16f, 14.5f, 20f); line(11.5f, 13f, 9f, 20f); line(12.5f, 9f, 15.5f, 11.5f, 17f, 11.5f); line(12.5f, 9f, 9.5f, 11f, 8.5f, 14f) }
        "run" -> { drawCircle(c, 1.8f * u, P(14f, 5f)); line(9f, 19f, 11f, 14f, 13f, 9f, 16f, 12f); line(13f, 9f, 9f, 10f); line(11f, 14f, 15f, 17f) }
        "secret" -> { line(9f, 9f, 10f, 6.5f, 12f, 5.5f, 14f, 6.5f, 15f, 9f, 14f, 11f, 12f, 12.5f, 12f, 15f); drawCircle(c, 1.4f * u, P(12f, 18.5f)) }
        "moon" -> { line(14f, 5f, 10f, 7f, 8.5f, 12f, 10f, 17f, 14f, 19f, 17f, 18f, 13f, 15f, 12f, 11f, 14f, 5f) }
        "stamp" -> { line(9f, 5f, 15f, 5f, 15f, 10f, 13.5f, 12f, 18f, 14f, 18f, 17f, 6f, 17f, 6f, 14f, 10.5f, 12f, 9f, 10f, 9f, 5f); line(6f, 20f, 18f, 20f) }
        else -> drawCircle(c, 3f * u, center)
    }
}

/** Runder Ladekreis mit Prozentzahl in der Mitte, solange das Update lädt. */
@Composable
fun UpdateProgress(percent: Int) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RoundedCornerShape(28.dp)).background(CardBg).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(132.dp)) {
                    val sw = 11.dp.toPx(); val r = size.minDimension / 2 - sw / 2
                    drawCircle(Track, r, style = Stroke(sw))
                    rotate(-90f) {
                        drawArc(androidx.compose.ui.graphics.Brush.sweepGradient(listOf(ChartStart, ChartEnd, Neon, ChartStart)), 0f, 360f * percent / 100f, false,
                            Offset(sw / 2, sw / 2), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Round))
                    }
                }
                Text("$percent %", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            Spacer(Modifier.height(16.dp))
            Text("Update wird geladen", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text("Gleich fragt Android, ob installiert werden soll.", fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center)
        }
    }
}


/** Jahreszähler mit allen Schritten und darunter jeder Monat als Balken. */
@Composable
fun StepsCard(monthly: Map<String, Long>) {
    if (monthly.isEmpty()) return
    val byYear = monthly.entries.groupBy { it.key.substring(0, 4) }.toSortedMap(compareByDescending { it })
    byYear.forEach { (year, entries) ->
        val total = entries.sumOf { it.value }
        val max = entries.maxOf { it.value }.coerceAtLeast(1)
        Column(Modifier.padding(bottom = 10.dp)) {
            Card {
                Text("Schritte $year", fontSize = 14.sp, color = Muted)
                Text("%,d".format(Locale.GERMANY, total), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(10.dp))
                val colors = listOf(Color(0xFF00A396), Red, Yellow, Green)
                entries.sortedByDescending { it.key }.forEachIndexed { i, (key, n) ->
                    val month = java.time.Month.of(key.substring(5, 7).toInt())
                        .getDisplayName(java.time.format.TextStyle.FULL, Locale.GERMANY)
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(month, fontSize = 14.sp, color = Color(0xFF3C4043), modifier = Modifier.width(84.dp), maxLines = 1)
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(99.dp)).background(Track)) {
                            Box(Modifier.fillMaxWidth((n.toFloat() / max).coerceIn(0.03f, 1f)).height(10.dp)
                                .clip(RoundedCornerShape(99.dp)).background(colors[i % 4]))
                        }
                        Text("%,d".format(Locale.GERMANY, n), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink,
                            modifier = Modifier.width(86.dp), textAlign = TextAlign.End, maxLines = 1)
                    }
                }
            }
        }
    }
}


// ---------------------------------------------------------------- Farben je Reiter, Startpunkt, Statistik

data class TabTheme(val strong: Color, val dark: Color, val soft: Color, val bg: Color) {
    companion object {
        val all = listOf(
            TabTheme(Blue, BlueDark, BlueTint, Ground),                       // Karte
            TabTheme(Purple, OrangeDark, OrangeTint, Ground),                 // Aktivitäten
            TabTheme(Purple, OrangeDark, OrangeTint, Ground),                 // Abzeichen
            TabTheme(Blue, BlueDark, BlueTint, Ground),                       // Ich
            TabTheme(Ink, Ink, BlueTint, Ground),                             // Statistik
            TabTheme(Blue, BlueDark, BlueTint, Ground),                       // Heute
            TabTheme(Purple, OrangeDark, OrangeTint, Ground),                 // Training
            TabTheme(Purple, OrangeDark, OrangeTint, Ground),                 // Wiegen
        )
    }
}

/** Startpunkt: selbst gesetzt, sonst der Ort, an dem die meisten Spaziergänge beginnen. */
fun homePoint(store: Store, walks: List<Walk>): Pair<Double, Double>? {
    store.home?.let { return it }
    val starts = walks.filter { it.hasRoute }.mapNotNull { store.route(it.id).firstOrNull() }
    if (starts.isEmpty()) return null
    val best = starts.groupBy { Places.cellOf(it.first, it.second) }.maxByOrNull { it.value.size }!!.value
    return best.map { it.first }.average() to best.map { it.second }.average()
}

/** Grobe Schätzung für den Fußweg: Luftlinie mal 1,35. */
fun footKm(from: Pair<Double, Double>, p: Poi) = haversine(from, p.lat to p.lon) * 1.35 / 1000

@android.annotation.SuppressLint("MissingPermission")
fun currentLocation(context: android.content.Context, done: (Pair<Double, Double>?) -> Unit) {
    val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
    val providers = listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
        .filter { try { lm.isProviderEnabled(it) } catch (_: Exception) { false } }
    if (providers.isEmpty()) { done(null); return }
    try {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            var answered = false
            val provider = if (android.location.LocationManager.NETWORK_PROVIDER in providers) android.location.LocationManager.NETWORK_PROVIDER else providers[0]
            lm.getCurrentLocation(provider, null, context.mainExecutor) { loc ->
                if (!answered) {
                    answered = true
                    val l = loc ?: providers.firstNotNullOfOrNull { lm.getLastKnownLocation(it) }
                    done(l?.let { it.latitude to it.longitude })
                }
            }
        } else {
            val l = providers.firstNotNullOfOrNull { lm.getLastKnownLocation(it) }
            done(l?.let { it.latitude to it.longitude })
        }
    } catch (_: Exception) {
        done(null)
    }
}

/** Kinderwagen-Kilometer: gesamt, Anteil und pro Monat. */
@Composable
fun StrollerStats(walks: List<Walk>) {
    val sw = walks.filter { it.stroller == 1 }
    val totalKm = sw.sumOf { it.km }
    val allKm = walks.sumOf { it.km }
    val zone = ZoneId.systemDefault()
    val byMonth = walks.groupBy {
        val d = Instant.ofEpochMilli(it.start).atZone(zone)
        "%d-%02d".format(d.year, d.monthValue)
    }.toSortedMap(compareByDescending { it })
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StrollerArt(Modifier.size(width = 58.dp, height = 44.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Mit Kinderwagen", fontSize = 14.sp, color = Muted)
                Text("%.1f km".format(Locale.GERMANY, totalKm), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
        }
        Text(
            "${sw.size} Touren · " + (if (allKm > 0) "${(totalKm / allKm * 100).toInt()} % deiner Strecke" else "noch keine Strecke"),
            fontSize = 14.sp, color = Color(0xFF3C4043),
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF8E44FF)))
            Text(" mit Kinderwagen   ", fontSize = 12.sp, color = Muted)
            Box(Modifier.size(10.dp).clip(CircleShape).background(BlueTint))
            Text(" gesamt", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.height(6.dp))
        val max = byMonth.values.maxOfOrNull { l -> l.sumOf { it.km } }?.coerceAtLeast(0.1) ?: 1.0
        byMonth.forEach { (key, list) ->
            val all = list.sumOf { it.km }
            val st = list.filter { it.stroller == 1 }.sumOf { it.km }
            val month = java.time.Month.of(key.substring(5, 7).toInt()).getDisplayName(java.time.format.TextStyle.FULL, Locale.GERMANY)
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(month, fontSize = 14.sp, color = Color(0xFF3C4043), modifier = Modifier.width(84.dp), maxLines = 1)
                Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(99.dp)).background(Track)) {
                    Box(Modifier.fillMaxWidth((all / max).toFloat().coerceIn(0.03f, 1f)).height(12.dp).clip(RoundedCornerShape(99.dp)).background(BlueTint)) {
                        if (st > 0) Box(Modifier.fillMaxWidth((st / all).toFloat().coerceIn(0.05f, 1f)).height(12.dp).clip(RoundedCornerShape(99.dp)).background(Color(0xFF8E44FF)))
                    }
                }
                Text("%.0f / %.0f km".format(Locale.GERMANY, st, all), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink,
                    modifier = Modifier.width(96.dp), textAlign = TextAlign.End, maxLines = 1)
            }
        }
    }
}


// ---------------------------------------------------------------- Wochenquests

@Composable
fun QuestsCard(store: Store, walks: List<Walk>, onChest: (String) -> Unit) {
    val zone = ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    val monday = Quests.weekStart(today)
    val key = Quests.weekKey(monday)
    val states = remember(walks) { Quests.evaluate(store, walks, monday) }
    val daysLeft = 7 - (today.dayOfWeek.value - 1)
    val allDone = states.all { it.done }
    var opened by remember(key) { mutableStateOf(key in store.openedChests) }

    Text("Wochenquests", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${states.count { it.done }} von 3 geschafft", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
            Text(if (daysLeft == 1) "noch heute" else "noch $daysLeft Tage", fontSize = 13.sp, color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        val qColors = listOf(Color(0xFF00A396), Red, Green)
        states.forEachIndexed { i, q ->
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(if (q.done) qColors[i] else Track),
                    contentAlignment = Alignment.Center,
                ) {
                    if (q.done) Canvas(Modifier.size(14.dp)) {
                        val p = Path().apply { moveTo(size.width * 0.1f, size.height * 0.55f); lineTo(size.width * 0.4f, size.height * 0.85f); lineTo(size.width * 0.92f, size.height * 0.2f) }
                        drawPath(p, Color.White, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                    } else Text("${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Muted)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(q.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(99.dp)).background(Track)) {
                        Box(Modifier.fillMaxWidth(q.fraction.coerceAtLeast(0.02f)).height(6.dp).clip(RoundedCornerShape(99.dp)).background(qColors[i]))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(q.label + if (q.done) " · +${Quests.QUEST_POINTS} Punkte" else "", fontSize = 12.sp, color = Muted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(if (allDone && !opened) Color(0xFFFEF0C7) else Color(0xFFF4F5F7))
                .clickable(enabled = allDone && !opened) { opened = true; onChest(key) }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChestArt(Modifier.size(width = 64.dp, height = 54.dp), open = opened, ready = allDone)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when { opened -> "Truhe geöffnet!"; allDone -> "Truhe öffnen"; else -> "Wochentruhe" },
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink,
                )
                Text(
                    when {
                        opened -> "+${Quests.CHEST_POINTS} Bonuspunkte geholt. Montag gibt's neue Quests."
                        allDone -> "Alle drei geschafft, tipp zum Öffnen."
                        else -> "Schaff alle drei Quests, dann gibt's ${Quests.CHEST_POINTS} Bonuspunkte."
                    }, fontSize = 13.sp, color = Color(0xFF3C4043),
                )
            }
        }
    }
}

/** Gezeichnete Truhe: grau, solange zu, golden wenn bereit, Deckel klappt beim Öffnen auf. */
@Composable
fun ChestArt(modifier: Modifier, open: Boolean, ready: Boolean) {
    val lid = remember { Animatable(if (open) -110f else 0f) }
    LaunchedEffect(open) { if (open) lid.animateTo(-110f, tween(700, easing = FastOutSlowInEasing)) }
    val wood = if (ready || open) Color(0xFFB8732E) else Color(0xFFB0B5BC)
    val woodDark = if (ready || open) Color(0xFF8A5220) else Color(0xFF8E949C)
    val gold = if (ready || open) Color(0xFFD4EC00) else Color(0xFFD3D7DC)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val boxTop = h * 0.42f
        if (open) {
            drawCircle(Color(0x55FBBC05), w * 0.42f, Offset(w / 2, boxTop))
            drawCircle(gold, w * 0.07f, Offset(w * 0.38f, boxTop - h * 0.02f))
            drawCircle(gold, w * 0.06f, Offset(w * 0.55f, boxTop - h * 0.05f))
            drawCircle(gold, w * 0.05f, Offset(w * 0.66f, boxTop))
        }
        drawRoundRect(wood, Offset(w * 0.08f, boxTop), androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.55f),
            androidx.compose.ui.geometry.CornerRadius(w * 0.06f))
        drawRect(woodDark, Offset(w * 0.08f, boxTop + h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.06f))
        drawRoundRect(gold, Offset(w * 0.44f, boxTop + h * 0.12f), androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.2f),
            androidx.compose.ui.geometry.CornerRadius(w * 0.03f))
        rotate(lid.value, Offset(w * 0.08f, boxTop)) {
            drawRoundRect(woodDark, Offset(w * 0.06f, boxTop - h * 0.26f), androidx.compose.ui.geometry.Size(w * 0.88f, h * 0.28f),
                androidx.compose.ui.geometry.CornerRadius(w * 0.1f))
            drawRect(gold, Offset(w * 0.44f, boxTop - h * 0.26f), androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.28f))
        }
    }
}


/** Zwei kleine Fußabdrücke als Zeichen für die Serie (Tage am Stück). */
@Composable
fun Footprints(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        fun foot(cx: Float, cy: Float, c: Color) {
            drawOval(c, Offset(cx - w * 0.13f, cy - h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.26f, h * 0.36f))
            drawCircle(c, w * 0.07f, Offset(cx, cy + h * 0.26f))
        }
        foot(w * 0.3f, h * 0.55f, Red)
        foot(w * 0.7f, h * 0.35f, Color(0xFF8E44FF))
    }
}

/** Die vergangenen Wochen mit ihren Quests und ob die Truhe geöffnet wurde. */
@Composable
fun QuestHistory(store: Store, walks: List<Walk>) {
    val zone = ZoneId.systemDefault()
    val current = Quests.weekStart(java.time.LocalDate.now(zone))
    val first = Quests.weekStart(Instant.ofEpochMilli(store.gameStart).atZone(zone).toLocalDate())
    val weeks = remember(walks) {
        generateSequence(current.minusWeeks(1)) { it.minusWeeks(1) }.takeWhile { !it.isBefore(first) }.take(12).toList()
            .map { it to Quests.evaluate(store, walks, it) }
    }
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { open = !open }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Vergangene Wochen", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
        // Aufklapp-Pfeil im grauen Kästchen
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Track), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(12.dp).rotate(if (open) 180f else 0f)) {
                val p = Path().apply { moveTo(0f, size.height * 0.3f); lineTo(size.width / 2, size.height * 0.75f); lineTo(size.width, size.height * 0.3f) }
                drawPath(p, Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
    if (!open) return
    if (weeks.isEmpty()) {
        Text("Hier erscheinen deine Wochen, sobald die erste vorbei ist.", fontSize = 13.sp, color = Muted)
        return
    }
    val fmt = DateTimeFormatter.ofPattern("d. MMM", Locale.GERMANY)
    weeks.forEach { (monday, states) ->
        val key = Quests.weekKey(monday)
        val chest = key in store.openedChests
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${monday.format(fmt)} – ${monday.plusDays(6).format(fmt)}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
                Text("${states.count { it.done }}/3" + if (chest) " · Truhe" else "", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (states.all { it.done }) GreenDark else Muted)
            }
            Spacer(Modifier.height(6.dp))
            states.forEach { q ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (q.done) Green else Color(0xFFDADCE0)))
                    Spacer(Modifier.width(8.dp))
                    Text(q.title, fontSize = 13.sp, color = if (q.done) Ink else Muted, modifier = Modifier.weight(1f))
                    Text(q.label, fontSize = 12.sp, color = Muted)
                }
            }
        }
    }
}


/** Tagesziel, Schrittlänge und Wiege-Erinnerung – mit Glanz-Feldern und eigenen Tastenfeldern. Speichert sofort. */
@Composable
fun GoalsCard(store: Store) {
    val context = LocalContext.current
    val accent = Color(0xFF8E44FF)
    var goal by remember { mutableStateOf(store.dailyGoal) }
    var perKm by remember { mutableStateOf(store.stepsPerKm) }
    var hour by remember { mutableStateOf(store.reminderHour) }
    var minute by remember { mutableStateOf(store.reminderMinute) }
    var pad by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    fun save() {
        store.dailyGoal = goal; store.stepsPerKm = perKm; store.reminderHour = hour; store.reminderMinute = minute
        WidgetDraw.updateAll(context)
    }
    Card {
        Text("Heute: %,d Schritte · %.1f km".format(Locale.GERMANY, store.todaySteps, store.todaySteps.toDouble() / perKm.coerceAtLeast(1)),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(12.dp))
        StepperField("Tagesziel", goal, "Schritte, in 500er-Schritten", 500, 1000..100000, listOf(10000, 11000, 12000, 15000), Blue,
            onPad = { err = ""; pad = "goal" }) { goal = it; save() }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassField("Schritte pro km", "%,d".format(Locale.GERMANY, perKm), "", accent, Modifier.weight(1f)) { err = ""; pad = "km" }
            GlassField("Wiege-Erinnerung um", "%02d:%02d".format(hour, minute), "Uhr", accent, Modifier.weight(1f)) { pad = "time" }
        }
        Spacer(Modifier.height(10.dp))
        Text("Änderungen werden sofort gespeichert. Für das Widget: Startbildschirm lange drücken, „Widgets“, dann Albgänger.", fontSize = 12.sp, color = Muted)
    }
    when (pad) {
        "goal" -> NumberPadDialog("Tagesziel", goal.toString(), "Schritte", Blue, error = err, onDismiss = { pad = "" }) { v ->
            val n = v.toIntOrNull()
            if (n == null || n !in 1000..100000) err = "Bitte zwischen 1.000 und 100.000 Schritte." else { goal = n; save(); pad = "" }
        }
        "km" -> NumberPadDialog("Schritte pro km", perKm.toString(), "Schritte", accent, maxLen = 4, error = err,
            hint = { r -> r.toIntOrNull()?.takeIf { it > 0 }?.let { "Schrittlänge etwa %d cm".format(100000 / it) } }, onDismiss = { pad = "" }) { v ->
            val n = v.toIntOrNull()
            if (n == null || n !in 500..3000) err = "Bitte zwischen 500 und 3.000." else { perKm = n; save(); pad = "" }
        }
        "time" -> TimePadDialog("Wiege-Erinnerung sonntags um", hour, minute, accent, onDismiss = { pad = "" }) { h, m ->
            hour = h; minute = m; save(); pad = ""
        }
    }
}


/**
 * Aufklappbarer Bereich: Kopfzeile mit Farbpunkt, Titel, kurzer Info und dem Aufklapp-Pfeil im grauen Kästchen.
 * Klappt weich auf und zu, der Pfeil dreht sich mit.
 */
@Composable
fun Section(title: String, color: Color, info: String, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf(startOpen) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, tween(300), label = "pfeil")
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = if (open) 0.55f else 0.85f))) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Text(info, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Track), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(12.dp).rotate(turn)) {
                    val p = Path().apply { moveTo(0f, size.height * 0.3f); lineTo(size.width / 2, size.height * 0.75f); lineTo(size.width, size.height * 0.3f) }
                    drawPath(p, Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        AnimatedVisibility(
            open,
            enter = androidx.compose.animation.expandVertically(tween(350)) + fadeIn(tween(350)),
            exit = androidx.compose.animation.shrinkVertically(tween(300)) + androidx.compose.animation.fadeOut(tween(200)),
        ) {
            Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

/** Startpunkt als lesbare Adresse (Straße, Ort). */
@Suppress("DEPRECATION")
fun addressOf(context: android.content.Context, p: Pair<Double, Double>): String? = try {
    val a = android.location.Geocoder(context, Locale.GERMANY).getFromLocation(p.first, p.second, 1)?.firstOrNull()
    if (a == null) null else listOfNotNull(
        listOfNotNull(a.thoroughfare, a.subThoroughfare).joinToString(" ").ifBlank { null },
        listOfNotNull(a.postalCode, a.subLocality ?: a.locality).joinToString(" ").ifBlank { null },
    ).joinToString(", ").ifBlank { null }
} catch (_: Exception) { null }


// ---------------------------------------------------------------- Aktivität im Detail

@Composable
fun ActivityDetail(store: Store, w: Walk, onClose: () -> Unit, startKm: Boolean = false, onStroller: (String, Int) -> Unit, onRoute: (String) -> Unit) {
    androidx.activity.compose.BackHandler { onClose() }
    val route = remember(w.id, w.hasRoute) { store.route(w.id).map { GeoPoint(it.first, it.second) } }
    val zone = ZoneId.systemDefault()
    val st = Instant.ofEpochMilli(w.start).atZone(zone)
    val en = Instant.ofEpochMilli(w.end).atZone(zone)
    val mins = ((w.end - w.start) / 60000).toInt()
    val accent = if (w.running) Orange else Color(0xFF00A396)
    val ctx = LocalContext.current
    var stats by remember(w.id) { mutableStateOf<TourStats?>(null) }
    var page by remember(w.id) { mutableStateOf("") }
    var prev by remember(w.id) { mutableStateOf<Pair<Walk, TourStats?>?>(null) }
    LaunchedEffect(w.id) {
        stats = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { TourStats.load(ctx, store, w) }
        prev = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            TourStats.previousSame(store, w)?.let { p -> p to TourStats.load(ctx, store, p).takeIf { it.splits.isNotEmpty() } }
        }
        if (startKm) { if (stats?.splits.isNullOrEmpty()) android.widget.Toast.makeText(ctx, "Kilometerzeiten gibt es nur bei Touren, die die App selbst aufgezeichnet hat.", android.widget.Toast.LENGTH_LONG).show() else page = "km" }
    }
    fun openKm() {
        val s = stats
        when {
            s == null -> android.widget.Toast.makeText(ctx, "Einen Moment, wird berechnet …", android.widget.Toast.LENGTH_SHORT).show()
            s.splits.isEmpty() -> android.widget.Toast.makeText(ctx, "Kilometerzeiten gibt es nur bei Touren, die die App selbst aufgezeichnet hat.", android.widget.Toast.LENGTH_LONG).show()
            else -> page = "km"
        }
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Ground).verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(380.dp)) {
            if (route.size > 1) {
                NeonRouteMap(store, w, Modifier.fillMaxSize(), tilt = 34f)
            } else {
                Box(Modifier.fillMaxSize().background(Color(0xFFCDD3DB)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Text("Keine Route vorhanden", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Text(if (w.routeNeedsConsent) "Samsung Health möchte, dass du die Route einmal freigibst." else "Für diese Aktivität hat Samsung Health keine GPS-Route geschickt.",
                            fontSize = 14.sp, color = Color(0xFF3C4043), textAlign = TextAlign.Center)
                        if (w.routeNeedsConsent) {
                            Spacer(Modifier.height(10.dp))
                            PrimaryButton("Route freigeben") { onRoute(w.id) }
                        }
                    }
                }
            }
            Box(
                Modifier.statusBarsPadding().padding(12.dp).size(44.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(CardBg).clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(14.dp)) {
                    val p = Path().apply { moveTo(size.width * 0.7f, 0f); lineTo(size.width * 0.25f, size.height / 2); lineTo(size.width * 0.7f, size.height) }
                    drawPath(p, Ink, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        Column(Modifier.padding(horizontal = edge(), vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (w.running) "Joggen" else "Spaziergang", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = if (w.running) OrangeDark else BlueDark)
            Text(st.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMANY)) + " · " +
                st.format(DateTimeFormatter.ofPattern("HH:mm")) + "–" + en.format(DateTimeFormatter.ofPattern("HH:mm")) + " Uhr",
                fontSize = 15.sp, color = Color(0xFF3C4043))
            Card {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("%.2f km".format(Locale.GERMANY, w.km), "Strecke ›", BlueTint, BlueDark, Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).clickable { openKm() })
                    Tile(if (mins >= 60) "%d:%02d h".format(mins / 60, mins % 60) else "$mins min", "Dauer", YellowTint, YellowDark, Modifier.weight(1f))
                    Tile(paceText(w), "min/km ›", OrangeTint, OrangeDark, Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).clickable { openKm() })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("%,d".format(Locale.GERMANY, w.steps), "Schritte", GreenTint, GreenDark, Modifier.weight(1f))
                    Tile(if (w.avgHr > 0) "${w.avgHr}" else "–", "Puls Ø ›", RedTint, Red, Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).clickable { if (stats != null) page = "hr" })
                    val kcal = Calories.forWalk(store, w)
                    Tile(if (kcal > 0) "$kcal" else "–", "kcal ca.", Track, Ink, Modifier.weight(1f))
                }
            }
            stats?.let { MoreAboutTour(w, it) }
            Card {
                Text("Schritte im Detail", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(6.dp))
                Text("Uhr: %,d · Handy: %,d · abgeglichen: %,d".format(Locale.GERMANY, w.watchSteps, w.phoneSteps, w.mergedSteps), fontSize = 14.sp, color = Color(0xFF3C4043))
                if (w.stroller == 1) Text("mit Kinderwagen, es zählen die Handy-Schritte", fontSize = 14.sp, color = YellowDark, fontWeight = FontWeight.SemiBold)
                if (w.stroller == 0 && w.strollerSuspected) { Spacer(Modifier.height(10.dp)); StrollerQuestion(w, onStroller) }
                if (w.stroller != 0) {
                    Spacer(Modifier.height(8.dp))
                    GlassButton(if (w.stroller == 1) "War doch ohne Kinderwagen" else "War doch mit Kinderwagen") { onStroller(w.id, if (w.stroller == 1) 2 else 1) }
                }
            }
            Card(if (store.counts(w)) GreenTint else Color.White) {
                if (store.counts(w)) {
                    Text("+${Points.forWalk(w)} Punkte", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = GreenDark)
                    Text("%.1f km × %d Punkte".format(Locale.GERMANY, w.km, if (w.running) 15 else 10) + if (w.km > 7) " + Langstrecken-Bonus" else "", fontSize = 13.sp, color = GreenDark)
                } else {
                    Text("Nur für die Statistik", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("Diese Aktivität war vor deinem Spielstart. Sie zählt für Kilometer und Schritte, aber nicht für Punkte.", fontSize = 13.sp, color = Muted)
                }
            }
            Spacer(Modifier.height(110.dp))
        }
    }
    val st = stats
    androidx.compose.animation.AnimatedVisibility(page != "" && st != null,
        enter = androidx.compose.animation.slideInHorizontally { it } + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutHorizontally { it } + androidx.compose.animation.fadeOut()) {
        var shown by remember { mutableStateOf(page) }
        if (page != "") shown = page
        if (st != null) {
            if (shown == "km") SplitsPage(w, st, prev) { if (startKm) onClose() else page = "" } else HeartPage(store, w, st) { page = "" }
        }
    }
    }
}


/** Karte ohne Kästen? Beim Start der App immer aus. */
object MapUi { var mapOnly by androidx.compose.runtime.mutableStateOf(false) }

/** Fitness-Symbol: Ring in den vier Google-Farben mit Herzschlag-Linie. */
@Composable
fun PulseRing(size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val sw = 2.6f * u
        val r = 10f * u
        val tl = androidx.compose.ui.geometry.Offset(12f * u - r, 12f * u - r)
        val sz = androidx.compose.ui.geometry.Size(2 * r, 2 * r)
        listOf(0xFF00A396, 0xFFE8336A, 0xFFD4EC00, 0xFF00C2A8).forEachIndexed { i, c ->
            drawArc(Color(c), -90f + 8f + i * 90f, 74f, false, tl, sz,
                style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        val pts = listOf(5f to 12.5f, 8.5f to 12.5f, 10f to 9f, 12f to 15.5f, 14f to 10.5f, 15.3f to 12.5f, 19f to 12.5f)
        val p = androidx.compose.ui.graphics.Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x * u, y * u) else p.lineTo(x * u, y * u) }
        drawPath(p, Ink, style = androidx.compose.ui.graphics.drawscope.Stroke(1.8f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** Hantel-Symbol für den Reiter Training. */
@Composable
fun Dumbbell(size: androidx.compose.ui.unit.Dp, color: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        val r = androidx.compose.ui.geometry.CornerRadius(1.2f * u)
        drawRoundRect(color, androidx.compose.ui.geometry.Offset(2f * u, 8f * u), androidx.compose.ui.geometry.Size(3.2f * u, 8f * u), r)
        drawRoundRect(color, androidx.compose.ui.geometry.Offset(5.6f * u, 5.5f * u), androidx.compose.ui.geometry.Size(3.4f * u, 13f * u), r)
        drawRoundRect(color, androidx.compose.ui.geometry.Offset(9f * u, 10.6f * u), androidx.compose.ui.geometry.Size(6f * u, 2.8f * u), r)
        drawRoundRect(color, androidx.compose.ui.geometry.Offset(15f * u, 5.5f * u), androidx.compose.ui.geometry.Size(3.4f * u, 13f * u), r)
        drawRoundRect(color, androidx.compose.ui.geometry.Offset(18.8f * u, 8f * u), androidx.compose.ui.geometry.Size(3.2f * u, 8f * u), r)
    }
}

@Composable
fun Chevron() {
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Track), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(12.dp)) {
            val p = Path().apply { moveTo(size.width * 0.3f, 0f); lineTo(size.width * 0.75f, size.height / 2); lineTo(size.width * 0.3f, size.height) }
            drawPath(p, Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Eine Zeile in einer Liste wie bei den Handy-Einstellungen. */
@Composable
fun MenuRow(icon: String, bg: Color, title: String, info: String, last: Boolean = false, onClick: () -> Unit) {
    val mc = LocalContext.current
    Column {
        Row(Modifier.fillMaxWidth().clickable { Haptics.tick(mc); onClick() }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) { Text(icon, fontSize = 18.sp) }
            Spacer(Modifier.width(12.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (info.isNotEmpty()) Text(info, fontSize = 13.sp, color = Muted, maxLines = 1, modifier = Modifier.padding(horizontal = 8.dp))
            Chevron()
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFF1F3F4)))
    }
}

/** Unterseite mit Zurück-Pfeil, gleitet von rechts herein. */
@Composable
fun SubPage(title: String, onBack: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Ground).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}
            .verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = edge(), vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Pressable(onBack, Modifier.size(44.dp).gloss(Color.White, Ink, radius = 22.dp)) { Text("‹", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink) }
            Spacer(Modifier.width(12.dp))
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        content()
        Spacer(Modifier.height(110.dp))
    }
}

/** Kleine Level-Karte unten auf der Karte; antippen klappt Orte und Nebel auf. */
@Composable
fun LevelMini(store: Store, progress: Progress, points: Int, level: Int, cells: Int, tick: Int) {
    var open by remember { mutableStateOf(false) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, tween(300), label = "lvl")
    Column(
        Modifier.fillMaxWidth().shadow(10.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)).background(CardBg)
            .clickable { open = !open }.animateContentSize().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(store, 44.dp, ring = Blue, tick = tick)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Level $level · $points Punkte", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(7.dp).clip(RoundedCornerShape(7.dp)).background(Track)) {
                    Box(Modifier.fillMaxWidth(Points.levelProgress(points).coerceIn(0.02f, 1f)).height(7.dp).clip(RoundedCornerShape(7.dp)).background(Blue))
                }
                Text("Noch ca. ${Points.kmToNext(points)} km bis Level ${level + 1}", fontSize = 12.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Track), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(12.dp).rotate(turn)) {
                    val p = Path().apply { moveTo(0f, size.height * 0.7f); lineTo(size.width / 2, size.height * 0.25f); lineTo(size.width, size.height * 0.7f) }
                    drawPath(p, Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Text(Points.levelName(level) + " · nächstes Level: " + Points.levelName(level + 1), fontSize = 13.sp, color = BlueDark, fontWeight = FontWeight.SemiBold)
            progress.villages.forEach { (v, p) -> Spacer(Modifier.height(6.dp)); VillageRow(v, p) }
        }
    }
}

/** Frage gleich nach der Tour: War der Kinderwagen dabei? */
@Composable
fun StrollerAskDialog(start: Long, km: Double, onAnswer: (Int) -> Unit, onLater: () -> Unit) {
    val st = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault())
    PadSheet(onLater) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            StrollerArt(Modifier.size(96.dp, 72.dp))
            Spacer(Modifier.height(10.dp))
            Text("War der Kinderwagen dabei?", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text("Spaziergang · " + st.format(DateTimeFormatter.ofPattern("EEEE d.M. · HH:mm", Locale.GERMANY)) + " Uhr · " + "%.1f km".format(Locale.GERMANY, km),
                fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            GlowButton("Ja, mit Kinderwagen") { onAnswer(1) }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)).background(Track).clickable { onAnswer(2) }.padding(vertical = 15.dp), contentAlignment = Alignment.Center) {
                Text("Nein, ohne", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
            Text("Später", fontSize = 14.sp, color = Muted, modifier = Modifier.clickable { onLater() }.padding(12.dp))
        }
    }
}

/** Zähler, damit Anzeigen mit den Live-Schritten neu zeichnen. */
object StepsLive {
    var tick by mutableIntStateOf(0)
    var resumed by mutableIntStateOf(0)
}


/** Weicher Farbhintergrund für den Glas-Look: drei verschwommene Farbflecken, passend zum Reiter. */
@Composable
fun GlassBackdrop(tab: Int) {
    val accent = when (tab) { 7 -> Color(0xFFFF4FB0); 6 -> Color(0xFF8E44FF); 4 -> Color(0xFFFF8A3D); 3 -> Color(0xFF2E9BFF); else -> Color(0xFF00A396) }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFFE7ECEF))
        fun blob(c: Color, x: Float, y: Float, r: Float) = drawCircle(
            androidx.compose.ui.graphics.Brush.radialGradient(listOf(c, Color.Transparent), androidx.compose.ui.geometry.Offset(x, y), r), r, androidx.compose.ui.geometry.Offset(x, y))
        val w = size.width; val h = size.height
        blob(accent.copy(alpha = 0.10f), w * 0.1f, h * 0.06f, w * 0.75f)
        blob(Color(0xFFB9A6FF).copy(alpha = 0.12f), w * 0.98f, h * 0.38f, w * 0.7f)
        blob(Color(0xFFFFB3D9).copy(alpha = 0.10f), w * 0.15f, h * 0.85f, w * 0.7f)
    }
}


/** Auswahl, was gerade getragen wird. */
@Composable
fun WearPicker(sync: () -> Unit) {
    val c = LocalContext.current
    var m by remember { mutableStateOf(Wear.mode(c)) }
    Wear.modes.forEach { (key, name, text) ->
        val on = m == key
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (on) Ink else CardBg)
            .border(if (on) 2.dp else 1.dp, if (on) Neon else Color.White.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
            .clickable { Haptics.tick(c); Wear.set(c, key); m = key; sync() }.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = if (on) Neon else Ink, modifier = Modifier.weight(1f))
                if (on) Text("✓", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Neon)
            }
            Text(text, fontSize = 14.sp, color = if (on) Color.White else Muted, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
    if (m == "whoop") Card {
        Text("Symbol in der Leiste ausblenden", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("Der Puls-Rekorder braucht von Android aus eine Mitteilung. Du kannst sie ausblenden – die Aufzeichnung läuft trotzdem weiter.\nTippe unten auf den Knopf und schalte dort „Puls-Rekorder“ aus.",
            fontSize = 14.sp, color = Muted, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
        Text("🔕 Mitteilung ausblenden", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Ink,
            modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(99.dp)).background(Neon).clickable { HrService.openNoteSettings(c) }.padding(horizontal = 16.dp, vertical = 10.dp))
    }
    if (m == "whoop") Card {
        Text("So klappt's mit dem WHOOP", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("1. In der WHOOP-App unter Integrationen „Health Connect“ einschalten.\n2. Für den Live-Puls: unter „Strecke aufzeichnen“ das Band koppeln.",
            fontSize = 14.sp, color = Muted, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
    }
}


/** Was im Info-Fenster eines Abzeichens oder Stempels steht. */
data class BadgeInfo(val name: String, val icon: String, val color: Color, val earned: Boolean, val status: String, val detail: String?, val walkId: String?)

/** Antippen eines Abzeichens: groß in 3D (dreht sich einmal), wann und wo geschafft. */
@Composable
fun BadgeInfoSheet(i: BadgeInfo, onTour: (String) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF141A3C), Color(0xFF3B1C6E))))
            .border(1.5.dp, Neon.copy(alpha = 0.5f), RoundedCornerShape(28.dp)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val (asset, tier) = remember(i) { Badge3D.forName(i.name, i.icon, BadgeTier.argb(i.color)) }
            Badge3D.Spinnable(asset, if (i.earned) tier else -1, 190.dp, spinOnShow = i.earned)
            Text("zum Drehen wischen", fontSize = 11.sp, color = Color(0xFFB9B3E6))
            Spacer(Modifier.height(8.dp))
            Text(i.name, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center)
            Text(i.status, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (i.earned) Neon else Color(0xFFB9B3E6), textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp))
            i.detail?.let { Text(it, fontSize = 14.sp, color = Color(0xFFD9D4FF), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                i.walkId?.let { id ->
                    Text("Tour ansehen", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = InkDark,
                        modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Neon).clickable { onTour(id) }.padding(horizontal = 18.dp, vertical = 11.dp))
                }
                Text("Schließen", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(Color.White.copy(alpha = 0.12f)).clickable { onDismiss() }.padding(horizontal = 18.dp, vertical = 11.dp))
            }
        }
    }
}
