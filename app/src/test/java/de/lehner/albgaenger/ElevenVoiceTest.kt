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
}
