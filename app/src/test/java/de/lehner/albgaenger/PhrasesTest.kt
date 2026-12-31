package de.lehner.albgaenger
import org.junit.Assert.*
import org.junit.Test

class PhrasesTest {
    private val groups = mapOf("record" to Phrases.record, "recordNear" to Phrases.recordNear, "badgeNear" to Phrases.badgeNear, "markNear" to Phrases.markNear, "badgeDone" to Phrases.badgeDone, "markDone" to Phrases.markDone,
        "goalDone" to Phrases.goalDone, "goalNear" to Phrases.goalNear, "stampNear" to Phrases.stampNear, "stampClose" to Phrases.stampClose, "stampAgain" to Phrases.stampAgain, "faster" to Phrases.faster,
        "slower" to Phrases.slower, "tired" to Phrases.tired, "topForm" to Phrases.topForm, "calm" to Phrases.calm, "praise" to Phrases.stampPraise)
    private val allowed = mapOf("recordNear" to "d", "badgeNear" to "n", "markNear" to "n", "badgeDone" to "n", "markDone" to "n", "goalNear" to "s", "stampNear" to "pds", "stampClose" to "pds", "stampAgain" to "pds", "faster" to "t")
    @Test fun platzhalter() { groups.forEach { (g, l) -> assertEquals(g, l.size, l.toSet().size); l.forEach { s -> Regex("\\{(.)\\}").findAll(s).forEach { assertTrue("$g: $s", it.groupValues[1] in allowed[g].orEmpty()) } } }; println("SAETZE " + groups.values.sumOf { it.size }) }
    @Test fun keineWiederholung() {
        var used = emptyList<Int>(); val seq = (1..200).map { val (i, u) = Phrases.next(8, used); used = u; i }
        seq.chunked(8).forEach { assertEquals(8, it.toSet().size) }; seq.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
    }
    private val pos = 48.39 to 9.18
    private fun poi(n: String, m: Double, k: String = "view") = Poi(n, 48.39 + m / 111_195.0, 9.18, k)
    private fun find(l: List<Poi>, v: Map<String, Int> = emptyMap(), said: Map<String, Boolean> = emptyMap(), before: Map<String, Double> = emptyMap(), r: Set<String> = emptySet()) = StampHint.find(pos, l, v, r, said, before)
    @Test fun hinweise() {
        val h = find(listOf(poi("A", 1000.0), poi("B", 1500.0)))!!
        assertEquals("A", h.poi.name); assertEquals(1.3, h.walkKm, 0.02); assertEquals(1700, h.steps); assertFalse(h.close)
        assertNull("zu weit", find(listOf(poi("A", 2500.0)))); assertNull("schon da", find(listOf(poi("A", 100.0)))); assertNull("schon geholt", find(listOf(poi("A", 1000.0)), r = setOf("A")))
        assertNull("geheim bleibt geheim", find(listOf(poi("A", 1000.0, "secret")))); assertNull("entfernt sich", find(listOf(poi("A", 1000.0)), before = mapOf("A" to 500.0)))
        assertNull("nicht doppelt", find(listOf(poi("A", 1000.0)), said = mapOf("A" to false))); assertTrue(find(listOf(poi("A", 500.0)), said = mapOf("A" to false))!!.close); assertNull(find(listOf(poi("A", 500.0)), said = mapOf("A" to true)))
        assertEquals("neuer Stempel vor altem", "B", find(listOf(poi("A", 800.0), poi("B", 1500.0)), v = mapOf("A" to 2))!!.poi.name)
    }
}
