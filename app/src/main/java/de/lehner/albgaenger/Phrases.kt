package de.lehner.albgaenger

import android.content.Context

/**
 * Alle Motivationssätze der Ansage. Jeder Satz einer Gruppe kommt erst wieder dran, wenn die anderen gesagt wurden,
 * auch über mehrere Touren hinweg. Platzhalter: {n} Kilometer-Marke, {d} Strecke, {s} Schritte, {p} Ziel, {t} Sekunden.
 */
object Phrases {
    val record = listOf(
        "Neuer Rekord! So weit warst du noch nie unterwegs.", "Wahnsinn, das ist ab jetzt deine längste Tour überhaupt!", "Hey, du hast gerade deinen eigenen Rekord geknackt!",
        "Ab hier ist alles neu. So weit bist du noch nie gelaufen!", "Stark! Deine alte Bestmarke liegt hinter dir.", "Rekord! Da darfst du ruhig mal kurz grinsen.",
        "Weiter als je zuvor. Richtig, richtig gut!", "Deine längste Tour bisher, und du bist noch mittendrin!")
    val recordNear = listOf(
        "Oh, schau mal, nur noch {d}, dann ist das deine längste Tour überhaupt.", "Dein Rekord ist ganz nah. Noch {d}, dann gehört er der Vergangenheit an.",
        "Weißt du was? Noch {d} und du warst noch nie so weit unterwegs.", "Hast du noch ein bisschen Luft? Es fehlen nur {d} bis zu deinem neuen Rekord.",
        "Nur {d} trennen dich von deiner Bestmarke. Das wäre doch was, oder?", "Kleiner Tipp von mir: Noch {d}, dann steht ein neuer Rekord.",
        "Jetzt umdrehen wäre schade. Dein Rekord ist nur noch {d} entfernt.")
    val badgeNear = listOf(
        "Oh, schau mal, du bist kurz vor der {n}-Kilometer-Marke. Wenn du die erreichst, hast du das nächste Abzeichen!", "Noch ein Kilometer bis zur {n}. Und dann wartet ein neues Abzeichen auf dich.",
        "Hey, gleich hast du {n} Kilometer voll. Damit holst du dir das nächste Abzeichen!", "Ein Kilometer noch, dann sind es {n}. Das reicht für ein neues Abzeichen.",
        "Rate mal, was bei {n} Kilometern passiert. Genau, da gibt es das nächste Abzeichen!", "Du bist so nah dran. Bei {n} Kilometern gehört dir das nächste Abzeichen.",
        "Nur noch ein Kilometer, dann kannst du dir ein neues Abzeichen anschauen.", "Wenn du jetzt noch bis {n} Kilometer gehst, hat sich das doppelt gelohnt. Da wartet ein Abzeichen!",
        "Die {n} ist schon fast in Sicht. Hol dir das Abzeichen!", "Komm, den einen Kilometer nimmst du noch mit. Bei {n} gibt es ein neues Abzeichen.")
    val markNear = listOf(
        "Noch ein Kilometer, dann hast du die {n} voll.", "Oh, gleich sind es {n} Kilometer. Das nimmst du doch noch mit, oder?", "Die {n}-Kilometer-Marke ist nur noch einen Kilometer weg.",
        "Schau mal, fast {n} Kilometer. Und wieder eine Tour mehr für dein Abzeichen.", "Einer noch, dann steht da eine {n}. Klingt gut, oder?", "Bis zur {n} ist es nur noch ein Katzensprung.",
        "Du bist kurz vor den {n} Kilometern. Das bringt dich beim Abzeichen wieder ein Stück weiter.", "Noch ein Kilometer bis zur runden Sache. {n}, das wär doch was!")
    val badgeDone = listOf(
        "{n} Kilometer! Und damit hast du dir ein neues Abzeichen verdient.", "Geschafft, {n} Kilometer! Das neue Abzeichen gehört dir.", "Schau nachher mal rein, da wartet ein neues Abzeichen für {n} Kilometer auf dich!",
        "Ja! {n} Kilometer voll, neues Abzeichen!", "Sauber! Mit {n} Kilometern hast du die nächste Stufe geholt.", "Das war's, {n} Kilometer. Neues Abzeichen, richtig stark!")
    val markDone = listOf(
        "{n} Kilometer geschafft! Richtig gut.", "Die {n} ist voll. Stark durchgezogen!", "Und da sind sie, {n} Kilometer!", "{n} Kilometer in den Beinen. Das kann sich sehen lassen.",
        "Sauber, die {n} steht. Zählt natürlich für dein Abzeichen.", "{n} Kilometer! Wieder eine Tour mehr auf deinem Konto.", "Schon {n} Kilometer. Merkst du, wie gut das läuft?")
    val goalDone = listOf(
        "Und damit ist dein Tagesziel geschafft. Super gemacht!", "Tagesziel erreicht! Ab jetzt ist alles Zugabe.", "Hey, dein Schrittziel für heute ist voll!", "Haken dran, das Tagesziel steht!",
        "Geschafft, dein Tagesziel ist drin. Darauf kannst du stolz sein.", "Das war's mit dem Tagesziel. Der Rest ist nur noch Genuss.", "Bingo, Tagesziel! So macht das Spaß.")
    val goalNear = listOf(
        "Dein Tagesziel ist gleich voll. Nur noch rund {s} Schritte!", "Schau mal, es fehlen nur noch etwa {s} Schritte für heute.", "Eine kleine Runde noch, dann hast du dein Tagesziel.",
        "Du bist ganz nah dran. Noch ungefähr {s} Schritte, dann ist der Tag rund.", "Den Rest schaffst du locker. Das Tagesziel ist gleich da.", "Fast geschafft! Heute Abend kannst du mit vollem Schrittziel aufs Sofa.",
        "Noch {s} Schritte. Das ist nicht mal ein ganzer Podcast.")
    val stampNear = listOf(
        "Oh, guck mal, dein nächstes Stempelziel ist gar nicht weit. {p}, ungefähr {d} von hier.", "Hey, wie wär's mit einem Abstecher? {p} liegt nur etwa {d} entfernt, und der Stempel fehlt dir noch.",
        "Nur so eine Idee: {p} ist rund {s} Schritte entfernt. Den Stempel hast du noch nicht!", "Weißt du, was hier in der Nähe ist? {p}! Ungefähr {d}, dann gehört der Stempel dir.",
        "Hast du noch Lust auf ein bisschen mehr? {p} wartet auf dich, etwa {d} von hier.", "Dein Gipfelbuch hat noch eine leere Stelle. {p}, und das ist nur ungefähr {d} weg.",
        "Jetzt bist du schon so nah dran. Bis {p} sind es etwa {s} Schritte.", "Kleiner Umweg gefällig? {p}, ungefähr {d}. Und dazu gibt es einen neuen Stempel!",
        "Ich sag's ja nur: {p} ist gleich um die Ecke, etwa {d}. Mach doch einen Abstecher dahin.", "Wenn du Zeit hast, schau doch bei {p} vorbei. Das sind rund {s} Schritte, und den Stempel gibt's obendrauf.",
        "Rate mal, was nur etwa {d} entfernt ist. {p}! Der Stempel wäre heute drin.", "So nah kommst du nicht jeden Tag vorbei. {p}, ungefähr {d} von hier.")
    val stampClose = listOf(
        "Du bist fast da! {p} ist nur noch etwa {d} entfernt.", "Gleich hast du es geschafft. Bis {p} sind es noch rund {s} Schritte.", "Nicht umdrehen! {p} ist nur noch ungefähr {d} weg, dann hast du den Stempel.",
        "Ganz kurz noch, dann gibt es den Stempel. {p}, noch etwa {d}.", "Siehst du es schon? {p} ist nur noch rund {d} entfernt.", "Den Stempel holst du dir jetzt, oder? {p}, noch etwa {s} Schritte.")
    val stampAgain = listOf(
        "Ach schau, {p} ist wieder in der Nähe, ungefähr {d}. Ein Besuch bringt dir einen Stern mehr auf dem Stempel.", "Lust auf ein Wiedersehen? {p} liegt nur etwa {d} entfernt.",
        "{p} kennst du ja schon. Etwa {d} von hier, und für jeden Besuch gibt es einen Stern dazu.", "Wenn du magst, nimm {p} noch mit. Das sind rund {s} Schritte.")
    val faster = listOf(
        "{t} Sekunden schneller als der Kilometer davor. Stark!", "Oh, du ziehst an! {t} Sekunden schneller als eben.", "Merkst du das? Der war {t} Sekunden flotter.", "Da ist aber jemand in Schwung. {t} Sekunden schneller!",
        "Der Kilometer war richtig flott, {t} Sekunden schneller als der davor.", "Hui, {t} Sekunden rausgeholt! Läuft bei dir.", "{t} Sekunden schneller. Hast du es eilig?")
    val slower = listOf(
        "Alles gut, nimm dir die Zeit, die du brauchst.", "Der war etwas gemütlicher. Ist doch völlig in Ordnung.", "Kein Stress, jeder Schritt bringt dich weiter.", "Ging's bergauf? Dann hast du dir das Durchschnaufen verdient.",
        "Ruhig weiter. Es muss nicht jeder Kilometer schnell sein.", "Genieß ruhig mal die Aussicht. Du bist trotzdem gut dabei.", "Ein bisschen langsamer, aber immer noch unterwegs. Das zählt.")
    val tired = listOf(
        "Ganz entspannt, du machst das genau richtig.", "Heute muss nichts schnell gehen. Schön, dass du draußen bist.", "Hör auf deinen Körper, das Tempo passt.", "Schön ruhig weiter. Genau so tut dir das gut.",
        "Heute zählt nur, dass du unterwegs bist.", "Atme mal tief durch. Du hast alle Zeit der Welt.", "Wenn du müde wirst, dreh ruhig um. Auch kurze Runden zählen.", "Locker bleiben, das wird eine gute Runde.")
    val topForm = listOf(
        "Du bist heute richtig gut drauf, das merkt man.", "Starker Tag! Da geht bestimmt noch was.", "Dein Körper ist heute bereit. Nutz das ruhig aus!", "Heute läuft es bei dir. Vielleicht noch ein kleiner Schlenker?",
        "Deine Werte sind heute top. Ein perfekter Tag für eine Extrarunde.", "Du bist voll in Form. Hast du Lust auf ein bisschen mehr Tempo?", "So einen guten Tag muss man ausnutzen, oder?", "Heute steckt richtig Kraft in dir. Weiter so!")
    val calm = listOf(
        "Läuft gut. Weiter so!", "Schönes Tempo, das passt genau.", "Du bist gut unterwegs.", "Stark, bleib dran!", "Na, wie fühlst du dich? Sieht jedenfalls gut aus.", "Einfach weiter so, Kilometer für Kilometer.",
        "Schön gleichmäßig. Das gefällt mir.", "Frische Luft, gute Beine, was will man mehr?", "Und wieder einer geschafft. Das geht ja wie von selbst.", "Du machst das richtig gut.",
        "Vergiss nicht, dich auch mal umzuschauen. Es ist schön hier draußen.", "Das ist deine Zeit. Genieß sie!", "Merkst du, wie der Kopf frei wird?", "Schritt für Schritt, und schon wieder ein Kilometer.",
        "Dein Körper dankt es dir. Ganz sicher.", "Ich bin dabei. Lauf einfach weiter.", "Gutes Gefühl, oder? Weiter geht's!", "Das hätte vom Sofa aus keiner geschafft.")
    val stampPraise = listOf(
        "Stark gemacht, weiter so!", "Klasse, das hast du dir verdient!", "Super Leistung. Genieß den Moment!", "Wahnsinn, du bist richtig gut unterwegs!", "Schau dich ruhig kurz um, du hast es dir verdient.",
        "Mach doch ein Foto, das ist ein schöner Moment!", "Der Umweg hat sich gelohnt, oder?", "Wieder eine Stelle im Gipfelbuch gefüllt. Richtig gut!")

    /** Nächsten Satz der Gruppe wählen: erst alle durch, dann von vorn, und nie zweimal direkt hintereinander derselbe. */
    fun next(size: Int, used: List<Int>, rnd: kotlin.random.Random = kotlin.random.Random): Pair<Int, List<Int>> {
        val u = used.filter { it in 0 until size }
        val free = (0 until size).filter { it !in u }
        val (pool, keep) = if (free.isNotEmpty()) free to u else (0 until size).filter { size == 1 || it != u.last() } to emptyList()
        val i = pool.random(rnd)
        return i to keep + i
    }

    fun fill(s: String, vars: Map<String, String>) = vars.entries.fold(s) { a, (k, v) -> a.replace("{$k}", v) }

    @Synchronized fun pick(c: Context, group: String, list: List<String>, vararg vars: Pair<String, String>): String {
        val p = c.getSharedPreferences("phrases", 0)
        val (i, used) = next(list.size, p.getString(group, "")!!.split(",").mapNotNull { it.toIntOrNull() })
        p.edit().putString(group, used.joinToString(",")).apply()
        return fill(list[i], vars.toMap())
    }
}

/** Welches Ausflugsziel lohnt sich gerade für einen Abstecher? */
object StampHint {
    data class Hint(val poi: Poi, val walkKm: Double, val steps: Long, val again: Boolean, val close: Boolean)
    const val STEPS_PER_KM = 1275
    private const val WAY = 1.3          // Wege sind länger als die Luftlinie
    private const val MAX_KM = 2.5; private const val CLOSE_KM = 0.8; private const val AGAIN_KM = 1.2

    /** [said]: Ziel -> true, wenn schon „fast da“ gesagt wurde. [before]: Abstand zu den Zielen beim letzten Kilometer, damit nichts empfohlen wird, von dem man sich entfernt. */
    fun find(pos: Pair<Double, Double>, pois: List<Poi>, visits: Map<String, Int>, reached: Set<String>, said: Map<String, Boolean>, before: Map<String, Double>): Hint? =
        pois.filter { it.name !in reached && !(it.kind == "secret" && (visits[it.name] ?: 0) == 0) }.mapNotNull { p ->
            val air = haversine(p.lat to p.lon, pos)
            if (air <= p.radiusM) return@mapNotNull null
            val km = air * WAY / 1000
            val again = (visits[p.name] ?: 0) > 0
            val close = km <= CLOSE_KM
            if (km > if (again) AGAIN_KM else MAX_KM) return@mapNotNull null
            if (!close && before[p.name]?.let { air > it + 200 } == true) return@mapNotNull null
            if (said[p.name] == true || (said[p.name] == false && !close)) return@mapNotNull null
            Hint(p, km, Math.round(km * STEPS_PER_KM / 100) * 100, again, close)
        }.minWithOrNull(compareBy({ it.again }, { it.walkKm }))
}
