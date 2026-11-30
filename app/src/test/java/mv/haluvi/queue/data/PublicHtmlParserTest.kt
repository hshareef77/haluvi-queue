package mv.haluvi.queue.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicHtmlParserTest {
    @Test
    fun extractsNativeReadableContentAndRemovesNavigationAndForms() {
        val result = PublicHtmlParser.parse("""
            <html><head><title>Queue status</title></head><body>
              <nav>Home Menu</nav><main><h1>Queue status</h1><h2>Room 2</h2>
                <p>Now serving 14</p><p>2 people waiting</p>
                <form><label>National ID</label><input value="private"></form>
              </main><footer>Copyright</footer><script>secret()</script></body></html>
        """.trimIndent())

        assertEquals("Queue status", result.title)
        assertTrue(result.lines.any { it.contains("Now serving 14") })
        assertTrue(result.lines.any { it.contains("2 people waiting") })
        assertFalse(result.lines.any { it.contains("Home Menu") })
        assertFalse(result.lines.any { it.contains("National ID") })
        assertFalse(result.lines.any { it.contains("private") })
        assertFalse(result.lines.any { it.contains("secret()") })
    }

    @Test
    fun directoryContainsOnlySourcesWithDeclaredPublicCapabilities() {
        assertTrue(Providers.byId("adk")!!.hasDutySchedule)
        assertTrue(Providers.byId("hmh")!!.hasLiveQueue)
        assertFalse(Providers.byId("igmh")!!.hasLiveQueue)
        assertFalse(Providers.byId("nah")!!.hasDutySchedule)
        assertTrue(Providers.byId("nah")!!.limitations.contains("demonstration/testing"))
        assertFalse(Providers.byId("mira")!!.hasLiveQueue)
        assertTrue(Providers.byId("bml")!!.limitations.contains("no longer issues QueueBee tokens"))
    }

    @Test
    fun sourceAllowListRejectsLookalikeDomains() {
        val repository = PublicServiceRepository()
        assertTrue(repository.isAllowedHost("www.adkhospital.mv"))
        assertTrue(repository.isAllowedHost("portal.krh.gov.mv"))
        assertTrue(repository.isAllowedHost("www.mira.gov.mv"))
        assertTrue(repository.isAllowedHost("www.bankofmaldives.com.mv"))
        assertTrue(repository.isAllowedHost("www.treetophospital.com"))
        assertFalse(repository.isAllowedHost("adkhospital.mv.attacker.example"))
        assertFalse(repository.isAllowedHost("example.org"))
    }
}
