package mv.haluvi.queue.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.time.LocalDate
import java.util.Locale

/** Structured public feeds that the providers' own pages request from their servers. */
class LiveProviderRepository {
    fun fetchAdkDuty(date: LocalDate): DutyRoster {
        val encodedDate = date.toString()
        val json = getJson("https://www.adkhospital.mv/api/duty-roster?date=$encodedDate", ADK_HOSTS)
        val rows = json.optJSONArray("roster") ?: JSONArray()
        val doctors = (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { row ->
                DutyEntry(
                    name = row.optString("name").trim(),
                    department = row.optString("department").trim(),
                    startTime = row.optString("startTime").trim(),
                    endTime = row.optString("endTime").trim(),
                    room = row.optNullableString("room"),
                    token = row.optNullableString("token")
                )
            }
        }.filter { it.name.isNotBlank() }
        return DutyRoster(json.optString("date", encodedDate), doctors, System.currentTimeMillis())
    }

    /**
     * These JSON feeds are the same public GET endpoints the ADK page calls. Its own client
     * refreshes the queue feeds every 15 seconds; callers should use a similar or slower rate.
     */
    fun fetchAdkQueues(): AdkQueueSnapshot {
        val legacyRooms = getJson("https://www.adkhospital.mv/api/token-rooms", ADK_HOSTS)
            .optJSONArray("rooms") ?: JSONArray()
        val callingResponse = getJson("https://www.adkhospital.mv/api/calling-status", ADK_HOSTS)
        val callingRooms = callingResponse.optJSONObject("data")?.optJSONArray("rooms") ?: JSONArray()
        val serviceQueues = getJson("https://www.adkhospital.mv/api/token-queues", ADK_HOSTS)
            .optJSONArray("queues") ?: JSONArray()

        val consultations = LinkedHashMap<String, AdkQueueItem>()
        for (i in 0 until legacyRooms.length()) {
            legacyRooms.optJSONObject(i)?.let { room ->
                val item = AdkQueueItem(
                    room = room.optString("room").trim(),
                    doctor = room.optString("doctorName").trim(),
                    department = room.optString("department").trim(),
                    currentToken = room.optNullableString("token"),
                    status = room.optString("status").trim(),
                    updatedAt = room.optNullableString("lastUpdated"),
                    source = "Consultation queues"
                )
                putNewest(consultations, item)
            }
        }
        for (i in 0 until callingRooms.length()) {
            callingRooms.optJSONObject(i)?.let { room ->
                if (room.optString("roomStatus").equals("closed", ignoreCase = true)) return@let
                val token = room.optJSONObject("currentToken")
                val item = AdkQueueItem(
                    room = room.optString("displayName").ifBlank { room.optString("roomName") }.trim(),
                    doctor = room.optString("doctorName").trim(),
                    department = room.optString("department").trim(),
                    currentToken = token?.optNullableString("token"),
                    status = token?.optString("status")?.takeIf(String::isNotBlank)
                        ?: room.optString("roomStatus").trim(),
                    updatedAt = token?.optNullableString("calledAt") ?: callingResponse
                        .optJSONObject("data")?.optNullableString("timestamp"),
                    source = "Consultation queues"
                )
                putNewest(consultations, item)
            }
        }

        val services = (0 until serviceQueues.length()).mapNotNull { i ->
            serviceQueues.optJSONObject(i)?.let { row ->
                ServiceQueueItem(
                    service = row.optString("servicename").trim(),
                    currentToken = row.optNullableString("currentattend")
                )
            }
        }.filter { it.service.isNotBlank() }

        return AdkQueueSnapshot(
            consultations = consultations.values.toList().sortedWith(compareBy({ it.department }, { it.room }, { it.doctor })),
            services = services,
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    /** Public live feed used by Alif Alif Atoll Hospital's queue page and its own token tracker. */
    fun fetchAaahQueue(): AaahQueueSnapshot {
        val json = getJson("https://aaah.gov.mv/queue.php?json=1", AAAH_HOSTS)
        val rooms = json.optJSONArray("rooms") ?: JSONArray()
        val parsed = (0 until rooms.length()).mapNotNull { index ->
            rooms.optJSONObject(index)?.let { room ->
                val queueJson = room.optJSONArray("queue") ?: JSONArray()
                val waitingTokens = (0 until queueJson.length()).map { queueJson.optString(it).trim() }.filter(String::isNotBlank)
                AaahQueueRoom(
                    id = room.optString("id"),
                    roomNumber = room.optString("no").trim(),
                    roomName = room.optString("name").trim(),
                    doctor = room.optString("doctor").trim(),
                    service = room.optString("type").trim(),
                    status = room.optString("status").trim(),
                    currentToken = room.optNullableString("now"),
                    lastServedToken = room.optNullableString("last"),
                    waitingTokens = waitingTokens,
                    waitingCount = room.optNullableInt("waiting"),
                    averageMinutesPerToken = room.optInt("avg", 0)
                )
            }
        }
        val updatedAt = json.optLong("ts", 0L).let { if (it > 0) it * 1000L else 0L }
        return AaahQueueSnapshot(
            rooms = parsed,
            updatedAtMillis = updatedAt,
            fetchedAtMillis = System.currentTimeMillis(),
            isLive = updatedAt > 0 && System.currentTimeMillis() - updatedAt < LIVE_WINDOW_MS
        )
    }

    private fun getJson(url: String, allowedHosts: Set<String>): JSONObject {
        val start = URI(url)
        require(start.scheme == "https" && start.host in allowedHosts) { "This is not an approved public provider feed." }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            // Do not follow a provider redirect to an unreviewed host.
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "HaluviQueue/1.0 (Maldives public queue reader)")
        }
        try {
            val code = connection.responseCode
            val finalUri = URI(connection.url.toString())
            require(finalUri.scheme == "https" && finalUri.host in allowedHosts) {
                "The provider redirected to an unapproved website."
            }
            if (code !in 200..299) throw IllegalStateException("Provider service returned HTTP $code.")
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_JSON_BYTES) throw IllegalStateException("Provider response was larger than expected.")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            return JSONObject(bytes.toString(Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }

    private fun putNewest(target: MutableMap<String, AdkQueueItem>, candidate: AdkQueueItem) {
        if (candidate.doctor.isBlank()) return
        val key = "${candidate.doctor.lowercase(Locale.ROOT)}|${candidate.department.lowercase(Locale.ROOT)}"
        val old = target[key]
        val oldTime = old?.updatedAt?.toEpochMillis() ?: 0L
        val newTime = candidate.updatedAt?.toEpochMillis() ?: 0L
        if (old == null || newTime >= oldTime) target[key] = candidate
    }

    companion object {
        const val LIVE_WINDOW_MS = 180_000L
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_JSON_BYTES = 1_000_000
        private val ADK_HOSTS = setOf("www.adkhospital.mv", "adkhospital.mv")
        private val AAAH_HOSTS = setOf("aaah.gov.mv", "www.aaah.gov.mv")
    }
}

data class DutyEntry(
    val name: String,
    val department: String,
    val startTime: String,
    val endTime: String,
    val room: String?,
    val token: String?
)

data class DutyRoster(val date: String, val doctors: List<DutyEntry>, val fetchedAtMillis: Long)

data class AdkQueueItem(
    val room: String,
    val doctor: String,
    val department: String,
    val currentToken: String?,
    val status: String,
    val updatedAt: String?,
    val source: String
)

data class ServiceQueueItem(val service: String, val currentToken: String?)

data class AdkQueueSnapshot(
    val consultations: List<AdkQueueItem>,
    val services: List<ServiceQueueItem>,
    override val fetchedAtMillis: Long
) : ProviderQueueSnapshot

data class AaahQueueRoom(
    val id: String,
    val roomNumber: String,
    val roomName: String,
    val doctor: String,
    val service: String,
    val status: String,
    val currentToken: String?,
    val lastServedToken: String?,
    val waitingTokens: List<String>,
    val waitingCount: Int?,
    val averageMinutesPerToken: Int
)

data class AaahQueueSnapshot(
    val rooms: List<AaahQueueRoom>,
    val updatedAtMillis: Long,
    override val fetchedAtMillis: Long,
    val isLive: Boolean
) : ProviderQueueSnapshot

data class AaahTokenProgress(
    val token: String,
    val providerUpdatedAtMillis: Long,
    val roomName: String?,
    val doctor: String?,
    val status: TokenProgressStatus,
    val peopleAhead: Int?,
    val estimatedWaitMinutes: Int?
)

enum class TokenProgressStatus { NOW_SERVING, NEXT, WAITING, NOT_FOUND }

fun AaahQueueSnapshot.track(token: String): AaahTokenProgress {
    val normalized = token.normalizeAaahToken()
    val serving = rooms.firstOrNull { it.currentToken?.normalizeAaahToken() == normalized }
    if (serving != null) return AaahTokenProgress(
        normalized, updatedAtMillis, serving.roomName.ifBlank { serving.roomNumber }, serving.doctor,
        TokenProgressStatus.NOW_SERVING, 0, 0
    )
    val waiting = rooms.firstNotNullOfOrNull { room ->
        val index = room.waitingTokens.indexOfFirst { it.normalizeAaahToken() == normalized }
        if (index < 0) null else room to index
    } ?: return AaahTokenProgress(normalized, updatedAtMillis, null, null, TokenProgressStatus.NOT_FOUND, null, null)
    val (room, ahead) = waiting
    return AaahTokenProgress(
        normalized, updatedAtMillis, room.roomName.ifBlank { room.roomNumber }, room.doctor,
        if (ahead == 0) TokenProgressStatus.NEXT else TokenProgressStatus.WAITING,
        ahead,
        if (ahead > 0 && room.averageMinutesPerToken > 0) ahead * room.averageMinutesPerToken else null
    )
}

fun String.normalizeAaahToken(): String = uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }

private fun JSONObject.optNullableString(name: String): String? = opt(name)?.let { value ->
    value.toString().trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

private fun JSONObject.optNullableInt(name: String): Int? = if (has(name) && !isNull(name)) optInt(name) else null

private fun String.toEpochMillis(): Long = try {
    java.time.Instant.parse(this).toEpochMilli()
} catch (_: Exception) {
    0L
}
