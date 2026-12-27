package de.lehner.albgaenger

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class ShotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun shot(name: String) {
        repeat(240) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle() }
        val v = rule.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File("/tmp/shots").mkdirs()
        File("/tmp/shots/$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun seed(): Store {
        val c = rule.activity
        val s = Store(c)
        s.profileName = "Dennis Lehner"; s.profileBirth = "1986-08-31"; s.profileHeight = 186; s.dailyGoal = 8000
        val t = LocalDate.now()
        s.dailySteps = (0..30).associate { t.minusDays(it.toLong()).toString() to (if (it == 0) 5420L else 6000L + (it * 937 % 5000)) }
        val now = System.currentTimeMillis()
        listOf(121.0, 120.4, 119.8, 119.1, 118.6, 118.0, 117.6).forEachIndexed { i, kg -> s.addWeight(kg, now - (6 - i) * 4 * 86_400_000L) }
        c.getSharedPreferences("form", 0).edit().putString("day",
            """{"d":"$t","s":78,"p":[{"i":"heart","n":"Ruhepuls","t":"58, normal","b":false}],"r":"","ill":false,"l":40}""").commit()
        return s
    }

    private fun page(tab: Int, name: String) {
        rule.mainClock.autoAdvance = false
        val s = seed()
        StartNav.tab = tab; HrSensor.battery = 90
        rule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = androidx.compose.material3.lightColorScheme(primary = Blue, background = Ground, surface = Color.White)) {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides androidx.compose.ui.text.TextStyle(fontFamily = Outfit)) {
                    App(s, Health(rule.activity, s))
                }
            }
        }
        shot(name)
    }

    @Test fun heute() = page(5, "heute")
    @Test fun koerper() = page(4, "koerper")
    @Test fun training() = page(6, "training")
    @Test fun gewicht() = page(7, "gewicht")
    @Test fun ich() = page(3, "ich")
    @Test fun karte() = page(0, "karte")
    @Test fun abzeichen() {
        rule.mainClock.autoAdvance = false
        val names = listOf("Bärenhöhle", "Roßbergturm", "Gänsewag", "Schloss Lichtenstein", "10 km Kinderwagen", "Papa-Nacht überstanden", "Frühaufsteher", "1 Minute Plank", "Tiefseetaucher")
        rule.setContent {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.background(Color(0xFFE7ECEF))) {
                names.chunked(3).forEachIndexed { r, row -> androidx.compose.foundation.layout.Row { row.forEach { n -> BadgeCell(n, "geschafft", r != 2 || n != "Tiefseetaucher", Color(0xFF00A396), "pin", androidx.compose.ui.Modifier.weight(1f)) } } }
                androidx.compose.foundation.layout.Row { (-1..4).forEach { t -> NeonCrest("10 km", t, 0, 66.dp, kind = "pin") } }
                BadgeInfoSheet(BadgeInfo("Bärenhöhle", "cave", Color(0xFFE8960A), true, "Gestempelt am 26. Dezember 2026", "auf deiner Tour am 26. Dezember 2026 · 6,4 km", "x"), {}) {}
            }
        }
        shot("abzeichen")
    }
    @Test fun aufnahme() {
        val now = System.currentTimeMillis()
        Live.since = now - 1_520_000; Live.now = now; Live.meters = 2340f; Live.steps = 3120; Live.acc = 6f
        Live.pts = (0..40).map { 48.40 + it * 0.0002 to 9.30 + it * 0.0003 }; Live.fix = Live.pts.last(); Live.open = true
        rule.mainClock.autoAdvance = false
        val s = seed()
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides androidx.compose.ui.text.TextStyle(fontFamily = Outfit)) {
                LiveScreen(s, Progress(s, emptyList()))
            }
        }
        shot("aufnahme")
    }
}
