package mv.haluvi.queue.data

import java.time.LocalDate

enum class ProviderFeature { DUTY_ROSTER, LIVE_QUEUE, TRACK_EXISTING_TOKEN, BACKGROUND_ALERTS }
enum class ProviderAuthentication { PUBLIC_FEED, PROVIDER_ACCOUNT, EFAAS }

data class ProviderAdapterDescriptor(
    val providerId: String,
    val features: Set<ProviderFeature>,
    val authentication: ProviderAuthentication,
    val foregroundRefreshMillis: Long?,
    val backgroundRefreshMinimumMillis: Long?,
    val supportsAppointmentBooking: Boolean = false,
    val supportsTokenIssuance: Boolean = false,
    val supportsCheckIn: Boolean = false
)

sealed interface ProviderQueueSnapshot { val fetchedAtMillis: Long }

interface ProviderAdapter {
    val descriptor: ProviderAdapterDescriptor
    fun fetchDutyRoster(date: LocalDate): DutyRoster? = null
    fun fetchQueueSnapshot(): ProviderQueueSnapshot?
    fun trackExistingToken(snapshot: ProviderQueueSnapshot, token: String): AaahTokenProgress? = null
}

class AdkProviderAdapter(private val repository: LiveProviderRepository) : ProviderAdapter {
    override val descriptor = ProviderAdapterDescriptor(
        providerId = "adk",
        features = setOf(ProviderFeature.DUTY_ROSTER, ProviderFeature.LIVE_QUEUE),
        authentication = ProviderAuthentication.PUBLIC_FEED,
        foregroundRefreshMillis = 15_000L,
        backgroundRefreshMinimumMillis = null
    )

    override fun fetchDutyRoster(date: LocalDate): DutyRoster = repository.fetchAdkDuty(date)
    override fun fetchQueueSnapshot(): AdkQueueSnapshot = repository.fetchAdkQueues()
}

class AaahProviderAdapter(private val repository: LiveProviderRepository) : ProviderAdapter {
    override val descriptor = ProviderAdapterDescriptor(
        providerId = "aaah",
        features = setOf(
            ProviderFeature.LIVE_QUEUE,
            ProviderFeature.TRACK_EXISTING_TOKEN,
            ProviderFeature.BACKGROUND_ALERTS
        ),
        authentication = ProviderAuthentication.PUBLIC_FEED,
        foregroundRefreshMillis = 15_000L,
        backgroundRefreshMinimumMillis = 15 * 60_000L
    )

    override fun fetchQueueSnapshot(): AaahQueueSnapshot = repository.fetchAaahQueue()
    override fun trackExistingToken(snapshot: ProviderQueueSnapshot, token: String): AaahTokenProgress? =
        (snapshot as? AaahQueueSnapshot)?.track(token)
}

class ProviderAdapterRegistry(repository: LiveProviderRepository) {
    private val adapters: Map<String, ProviderAdapter> = listOf(
        AdkProviderAdapter(repository),
        AaahProviderAdapter(repository)
    ).associateBy { it.descriptor.providerId }

    fun get(providerId: String): ProviderAdapter? = adapters[providerId]
    fun all(): List<ProviderAdapter> = adapters.values.toList()
}
