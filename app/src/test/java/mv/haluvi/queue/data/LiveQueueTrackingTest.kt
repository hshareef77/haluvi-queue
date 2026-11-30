package mv.haluvi.queue.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class LiveQueueTrackingTest {
    private val room = AaahQueueRoom(
        id = "room-1",
        roomNumber = "203",
        roomName = "Consultation room 203",
        doctor = "Dr Test",
        service = "General",
        status = "active",
        currentToken = "A039",
        lastServedToken = "A038",
        waitingTokens = listOf("A040", "A044", "B001"),
        waitingCount = 3,
        averageMinutesPerToken = 5
    )

    @Test fun exactCurrentTokenIsReportedAsServing() {
        val progress = snapshot().track("A-039")
        assertEquals(TokenProgressStatus.NOW_SERVING, progress.status)
        assertEquals(0, progress.peopleAhead)
    }

    @Test fun actualQueueListDeterminesPositionRatherThanTokenArithmetic() {
        val progress = snapshot().track("A044")
        assertEquals(TokenProgressStatus.WAITING, progress.status)
        assertEquals(1, progress.peopleAhead)
        assertEquals(5, progress.estimatedWaitMinutes)
    }

    @Test fun tokenMissingFromProviderFeedHasNoInventedPosition() {
        val progress = snapshot().track("A041")
        assertEquals(TokenProgressStatus.NOT_FOUND, progress.status)
        assertNull(progress.peopleAhead)
        assertNull(progress.estimatedWaitMinutes)
    }

    @Test fun tokenNormalizationUsesAsciiLettersAndDigitsOnly() {
        assertEquals("A044", "a-044".normalizeAaahToken())
        assertEquals("", " ١٢٣".normalizeAaahToken())
    }

    @Test fun providerAdaptersDeclareOnlyVerifiedOperations() {
        val adapters = ProviderAdapterRegistry(LiveProviderRepository())
        val adk = adapters.get("adk")!!.descriptor
        val aaah = adapters.get("aaah")!!.descriptor
        assertTrue(ProviderFeature.DUTY_ROSTER in adk.features)
        assertFalse(adk.supportsAppointmentBooking)
        assertFalse(adk.supportsTokenIssuance)
        assertFalse(adk.supportsCheckIn)
        assertTrue(ProviderFeature.TRACK_EXISTING_TOKEN in aaah.features)
        assertEquals(15 * 60_000L, aaah.backgroundRefreshMinimumMillis)
        assertFalse(aaah.supportsTokenIssuance)
    }

    private fun snapshot() = AaahQueueSnapshot(
        rooms = listOf(room),
        updatedAtMillis = 1_800_000_000_000,
        fetchedAtMillis = 1_800_000_000_000,
        isLive = true
    )
}
