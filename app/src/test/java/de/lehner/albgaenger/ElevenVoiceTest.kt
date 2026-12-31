package de.lehner.albgaenger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ElevenVoiceTest {
    @Test fun lauraZuerst() {
        val l = ElevenVoice.parseVoices("""{"voices":[{"voice_id":"a","name":"Sarah"},{"voice_id":"b","name":"Laura - Sharp and Professional"}],"has_more":false}""")
        assertEquals("b", l[0].id); assertEquals("Laura", l[0].name); assertEquals("Sharp and Professional", l[0].desc); assertEquals("", l[1].desc)
    }
    @Test fun fehler() {
        assertTrue("Starter" in ElevenVoice.errorText(402, """{"detail":{"status":"paid_plan_required"}}"""))
        assertTrue("Recht" in ElevenVoice.errorText(401, """{"detail":{"status":"missing_permissions"}}"""))
        assertEquals("Der Schlüssel stimmt nicht", ElevenVoice.errorText(401, """{"detail":{"status":"invalid_api_key"}}"""))
        assertTrue("aufgebraucht" in ElevenVoice.errorText(401, """{"detail":{"status":"quota_exceeded"}}"""))
    }
    @Test fun pausen() {
        assertEquals("Schönes Tempo, <break time=\"0.4s\" /> weiter so!", ElevenVoice.withPauses("Schönes Tempo, weiter so!"))
        assertEquals("Neuer Rekord! <break time=\"0.6s\" /> So weit warst du noch nie <break time=\"0.4s\" /> Wahnsinn!", ElevenVoice.withPauses("Neuer Rekord! So weit warst du noch nie – Wahnsinn!"))
        assertEquals("Letzter Kilometer 9 Minuten 40.", ElevenVoice.withPauses("Letzter Kilometer 9 Minuten 40."))
        assertEquals("Noch 1,2 Kilometer.", ElevenVoice.withPauses("Noch 1,2 Kilometer."))
        assertTrue(ElevenVoice.lively("Stark, bleib dran.")); assertFalse(ElevenVoice.lively("Gesamtzeit 38 Minuten."))
    }
}
