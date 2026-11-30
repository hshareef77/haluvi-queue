package mv.haluvi.queue

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat
import mv.haluvi.queue.data.Provider
import mv.haluvi.queue.data.Providers
import mv.haluvi.queue.data.PublicPage
import mv.haluvi.queue.data.PublicServiceRepository
import mv.haluvi.queue.data.LiveProviderRepository
import mv.haluvi.queue.data.DutyRoster
import mv.haluvi.queue.data.AdkQueueSnapshot
import mv.haluvi.queue.data.AaahQueueSnapshot
import mv.haluvi.queue.data.AaahTokenProgress
import mv.haluvi.queue.data.TokenProgressStatus
import mv.haluvi.queue.data.normalizeAaahToken
import mv.haluvi.queue.data.track
import mv.haluvi.queue.data.ProviderAdapterRegistry
import mv.haluvi.queue.worker.QueueAlertWorker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.time.LocalDate
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val updater by lazy { mv.haluvi.updates.HaluviUpdater(this) }
    private val repository = PublicServiceRepository()
    private val liveRepository = LiveProviderRepository()
    private val providerAdapters by lazy { ProviderAdapterRegistry(liveRepository) }
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val preferences by lazy { getSharedPreferences("haluvi_queue", MODE_PRIVATE) }
    private lateinit var pageContent: LinearLayout
    private lateinit var topBar: LinearLayout
    private var liveRows: LinearLayout? = null
    private var liveLoadingView: TextView? = null
    private var liveErrorView: TextView? = null
    private var tokenStatusView: TextView? = null
    private var tokenUpdateView: TextView? = null
    private var tokenRefreshButton: Button? = null
    private var lastTokenAnnouncement: String? = null
    @Volatile private var adkRequestActive = false
    @Volatile private var aaahRequestActive = false
    private val liveRefresh = object : Runnable {
        override fun run() {
            when (val screen = currentScreen) {
                is Screen.TokenTrack -> if (screen.token != null) refreshAaahToken(screen.provider, screen.token)
                is Screen.AaahQueues -> refreshAaahBoard(screen.provider)
                is Screen.AdkQueues -> refreshAdkBoards(screen.provider)
                else -> return
            }
            mainHandler.postDelayed(this, LIVE_REFRESH_MS)
        }
    }
    private var currentScreen: Screen = Screen.Home

    private sealed class Screen {
        data object Home : Screen()
        data class Listing(val title: String, val providers: List<Provider>) : Screen()
        data class ProviderInfo(val provider: Provider) : Screen()
        data class SourcePage(val provider: Provider, val url: String, val result: PublicPage? = null, val error: String? = null, val loading: Boolean = false) : Screen()
        data class AdkDuty(val provider: Provider, val date: LocalDate, val roster: DutyRoster? = null, val error: String? = null, val loading: Boolean = false, val query: String = "") : Screen()
        data class AdkQueues(val provider: Provider, val snapshot: AdkQueueSnapshot? = null, val error: String? = null, val loading: Boolean = false) : Screen()
        data class AaahQueues(val provider: Provider, val snapshot: AaahQueueSnapshot? = null, val error: String? = null, val loading: Boolean = false) : Screen()
        data class TokenTrack(val provider: Provider, val token: String? = null, val progress: AaahTokenProgress? = null, val snapshot: AaahQueueSnapshot? = null, val error: String? = null, val loading: Boolean = false) : Screen()
        data object MyTokens : Screen()
        data object Settings : Screen()
        data object Favorites : Screen()
        data object About : Screen()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = intent.getStringExtra(EXTRA_TRACK_TOKEN)?.normalizeAaahToken()
        val aaah = Providers.byId("aaah")
        if (!token.isNullOrBlank() && aaah != null && token in savedAaahTokens()) {
            currentScreen = Screen.TokenTrack(aaah, token = token, loading = true)
            render()
            refreshAaahToken(aaah, token)
            return
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        updater.resume()
        startLiveRefreshIfNeeded()
    }

    override fun onPause() {
        mainHandler.removeCallbacks(liveRefresh)
        super.onPause()
    }

    @Deprecated("Use the system permission flow")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATIONS) return
        val allowed = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        setBackgroundNotifications(allowed)
        show(Screen.Settings)
    }

    @Deprecated("Required by the shared Haluvi updater SDK")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        updater.onActivityResult(requestCode)
    }

    @Deprecated("Use the system back gesture")
    override fun onBackPressed() {
        when (currentScreen) {
            Screen.Home -> android.widget.Toast.makeText(this, "You are at the main menu.", android.widget.Toast.LENGTH_SHORT).show()
            is Screen.Listing, is Screen.MyTokens, Screen.Settings, Screen.Favorites, Screen.About -> show(Screen.Home)
            is Screen.ProviderInfo -> show(Screen.Listing("Organizations", Providers.all))
            is Screen.SourcePage -> {
                val provider = (currentScreen as Screen.SourcePage).provider
                show(Screen.ProviderInfo(provider))
            }
            is Screen.AdkDuty, is Screen.AdkQueues, is Screen.AaahQueues, is Screen.TokenTrack -> show(Screen.ProviderInfo(providerFor(currentScreen)))
        }
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF7F8FA.toInt())
        }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
            setBackgroundColor(0xFF102A43.toInt())
        }
        root.addView(topBar, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(this).apply { isFillViewport = true }
        pageContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(32))
        }
        scroll.addView(pageContent)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        drawScreen()
    }

    private fun show(screen: Screen) {
        currentScreen = screen
        drawScreen()
    }

    private fun drawScreen() {
        topBar.removeAllViews()
        pageContent.removeAllViews()
        val title = screenTitle(currentScreen)
        liveRows = null
        liveLoadingView = null
        liveErrorView = null
        tokenStatusView = null
        tokenUpdateView = null
        tokenRefreshButton = null
        lastTokenAnnouncement = null
        if (currentScreen !is Screen.Home) {
            topBar.addView(button("Back to Main Menu") { show(Screen.Home) })
        }
        val heading = TextView(this).apply {
            text = title
            textSize = 25f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, dp(8), 0, dp(4))
            ViewCompat.setAccessibilityHeading(this, true)
            contentDescription = title
        }
        topBar.addView(heading)
        when (val screen = currentScreen) {
            Screen.Home -> drawHome()
            is Screen.Listing -> drawListing(screen)
            is Screen.ProviderInfo -> drawProviderInfo(screen.provider)
            is Screen.SourcePage -> drawSourcePage(screen)
            is Screen.AdkDuty -> drawAdkDuty(screen)
            is Screen.AdkQueues -> drawAdkQueues(screen)
            is Screen.AaahQueues -> drawAaahQueues(screen)
            is Screen.TokenTrack -> drawTokenTrack(screen)
            Screen.MyTokens -> drawMyTokens()
            Screen.Settings -> drawSettings()
            Screen.Favorites -> drawFavorites()
            Screen.About -> drawAbout()
        }
        pageContent.post { heading.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED) }
        startLiveRefreshIfNeeded()
    }

    private fun drawHome() {
        paragraph("Maldives hospital and public-service information")
        val lastId = preferences.getString("last_provider", null)
        Providers.byId(lastId.orEmpty())?.let { provider ->
            sectionHeading("Recently opened")
            addProviderButton(provider)
        }
        sectionHeading("Main menu")
        menuButton("Doctors on Duty", "Published duty schedules from supported providers") {
            show(Screen.Listing("Doctors on Duty", Providers.all.filter { it.hasDutySchedule }))
        }
        menuButton("Live Queue Boards", "Public queue information from supported providers") {
            show(Screen.Listing("Live Queue Boards", Providers.all.filter { it.hasLiveQueue }))
        }
        menuButton("Get Token", "Open an organization's official token-issue service") {
            show(Screen.Listing("Get Token", Providers.all.filter { it.hasOfficialTokenIssueLink }))
        }
        menuButton("Track Token", "Track an existing Alif Alif Atoll Hospital token") {
            Providers.byId("aaah")?.let { show(Screen.TokenTrack(it)) }
        }
        menuButton("My Appointments and Tokens", "Your locally saved token trackers") { show(Screen.MyTokens) }
        menuButton("Organizations", "Hospitals, clinics, public services and directory") {
            show(Screen.Listing("Organizations", Providers.all))
        }
        menuButton("Favorite Organizations", "Your saved organizations") { show(Screen.Favorites) }
        menuButton("Settings", "Live refresh, haptic feedback and app information") { show(Screen.Settings) }
        paragraph("Live native queue tracking is available for supported providers. Appointments, provider token issuance and check-in are only shown when an authorized service is available.")
    }

    private fun drawListing(screen: Screen.Listing) {
        if (screen.providers.isEmpty()) {
            paragraph("No provider currently publishes this information through a source Haluvi Queue can read.")
            return
        }
        if (screen.title == "Organizations") {
            val search = EditText(this).apply {
                hint = "Search organization name or atoll"
                contentDescription = hint
                textSize = 18f
                setSingleLine(true)
            }
            pageContent.addView(search, matchWrap().apply { bottomMargin = dp(8) })
            val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            pageContent.addView(listContainer, matchWrap())
            fun fill(query: String) {
                listContainer.removeAllViews()
                screen.providers.filter { (it.name + " " + it.cityOrAtoll + " " + it.category).contains(query, ignoreCase = true) }
                    .forEach { provider -> listContainer.addView(providerButton(provider), matchWrap()) }
            }
            fill("")
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = fill(s?.toString().orEmpty())
                override fun afterTextChanged(s: Editable?) = Unit
            })
        } else {
            paragraph(when (screen.title) {
                "Doctors on Duty" -> "These pages publish schedules. A roster does not confirm that a doctor is physically available now; confirm changes with the provider."
                "Get Token" -> "These organizations link to an official token-issue form. You complete the provider's form directly; Haluvi Queue does not send the token request or receive its confirmation."
                else -> "Queue figures are shown as the provider publishes them. Haluvi Queue does not calculate a queue position from token-number subtraction."
            })
            screen.providers.forEach { pageContent.addView(providerButton(it), matchWrap()) }
        }
    }

    private fun drawProviderInfo(provider: Provider) {
        paragraph("${provider.category} · ${provider.cityOrAtoll}")
        sectionHeading("Available information")
        provider.publicServices.forEach { bullet(it) }
        sectionHeading("Integration status")
        paragraph("Haluvi Queue reads the provider's public page over HTTPS. No patient account is needed for this information.")
        paragraph(provider.limitations)
        if (provider.id == "adk") {
            actionButton("Doctors on Duty") { loadAdkDuty(provider, LocalDate.now()) }
            actionButton("Live Token Queues") { loadAdkQueues(provider) }
        } else if (provider.id == "aaah") {
            actionButton("Live Queue Board") { loadAaahQueues(provider) }
            actionButton("Save and Track an Existing Token") { show(Screen.TokenTrack(provider)) }
        } else {
            if (provider.hasDutySchedule) actionButton("Open Doctors on Duty") { show(Screen.SourcePage(provider, provider.dutyUrl!!)) }
            if (provider.hasLiveQueue) actionButton("Open Live Queue Information") { show(Screen.SourcePage(provider, provider.queueUrl!!)) }
        }
        provider.tokenIssueUrl?.let { issueUrl ->
            actionButton("Open Official Token Issue Form") {
                AlertDialog.Builder(this)
                    .setTitle("Open the hospital's token form?")
                    .setMessage("The official form asks for an ID card or passport number and phone number. You will enter those details on Ungoofaaru Regional Hospital's website; Haluvi Queue will not collect them.")
                    .setPositiveButton("Open official form") { _, _ -> openExternal(issueUrl) }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
        if (provider.directoryUrl != null) actionButton("Refresh Organization Information") { show(Screen.SourcePage(provider, provider.directoryUrl)) }
        actionButton(if (isFavorite(provider)) "Remove from Favorites" else "Add to Favorites") {
            toggleFavorite(provider)
            drawProviderInfo(provider)
        }
        actionButton("Open Official Website in Browser") { openExternal(provider.directoryUrl ?: provider.primaryUrl) }
        if (provider.id != "aaah") {
            sectionHeading("Other provider services")
            paragraph("Appointment booking, token issuance and check-in are not enabled for this organization unless its authorized service is available. Haluvi Queue will not claim success for an operation the provider has not confirmed.")
        } else {
            sectionHeading("Token tracking")
            paragraph("Enter a token already issued by the hospital. Haluvi Queue saves the token number on this phone and reads the hospital's public queue feed. It does not issue or check in a token.")
        }
    }

    private fun drawSourcePage(screen: Screen.SourcePage) {
        paragraph("${screen.provider.name} · official public page")
        if (screen.loading) paragraph("Loading the provider's latest public information…")
        if (screen.result != null) {
            val stamp = formatTime(screen.result.fetchedAtMillis)
            sectionHeading("Retrieved $stamp")
            screen.result.lines.forEach { line ->
                val row = TextView(this).apply {
                    text = line
                    textSize = 17f
                    setTextColor(0xFF172B4D.toInt())
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                    ViewCompat.setAccessibilityHeading(this, line.length < 70 && (line == line.uppercase(Locale.ROOT) || line.endsWith(":")))
                }
                pageContent.addView(row, matchWrap())
            }
        }
        if (!screen.error.isNullOrBlank()) {
            sectionHeading("Could not refresh")
            paragraph(screen.error)
            repository.cached(screen.provider, screen.url)?.let { cached ->
                paragraph("Showing the last successful response from ${formatTime(cached.fetchedAtMillis)}. This may be out of date.")
                cached.lines.forEach { paragraph(it) }
            }
        }
        actionButton(if (screen.loading) "Please wait" else "Refresh Now") {
            if (!screen.loading) fetch(screen.provider, screen.url)
        }
        actionButton("Open Official Page in Browser") { openExternal(screen.url) }
        paragraph("Source: ${screen.url}")
        paragraph("Public pages can change. Confirm duty times and urgent changes directly with the hospital.")
    }

    private fun loadAdkDuty(provider: Provider, date: LocalDate, query: String = "") {
        show(Screen.AdkDuty(provider, date, loading = true, query = query))
        executor.execute {
            try {
                val roster = providerAdapters.get("adk")?.fetchDutyRoster(date)
                    ?: error("The ADK duty schedule is not available through this adapter.")
                runOnUiThread {
                    if (currentScreen is Screen.AdkDuty && (currentScreen as Screen.AdkDuty).date == date) {
                        show(Screen.AdkDuty(provider, date, roster = roster, query = query))
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (currentScreen is Screen.AdkDuty && (currentScreen as Screen.AdkDuty).date == date) {
                        show(Screen.AdkDuty(provider, date, error = friendlyNetworkError(error), query = query))
                    }
                }
            }
        }
    }

    private fun drawAdkDuty(screen: Screen.AdkDuty) {
        paragraph("Published duty roster for ${screen.date}. A scheduled shift does not confirm that a doctor is currently present.")
        actionButton("Choose date: ${screen.date}") {
            DatePickerDialog(this, { _, year, month, day ->
                loadAdkDuty(screen.provider, LocalDate.of(year, month + 1, day), screen.query)
            }, screen.date.year, screen.date.monthValue - 1, screen.date.dayOfMonth).show()
        }
        val search = EditText(this).apply {
            hint = "Search doctor, specialty or room"
            contentDescription = hint
            textSize = 18f
            setSingleLine(true)
            setText(screen.query)
        }
        pageContent.addView(search, matchWrap())
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pageContent.addView(rows, matchWrap())
        if (screen.loading) paragraph("Loading the hospital's published roster…")
        if (screen.error != null) {
            sectionHeading("Unable to refresh")
            paragraph(screen.error)
            actionButton("Try Again") { loadAdkDuty(screen.provider, screen.date, screen.query) }
        }
        if (screen.roster != null) {
            paragraph("Roster retrieved ${formatTime(screen.roster.fetchedAtMillis)}. Source: ADK Hospital's published schedule feed.")
            sectionHeading("Doctors and departments")
            val fill: (String) -> Unit = { query ->
                rows.removeAllViews()
                val q = query.trim()
                val entries = screen.roster.doctors.filter {
                    q.isEmpty() || listOf(it.name, it.department, it.room.orEmpty()).any { value -> value.contains(q, ignoreCase = true) }
                }
                if (entries.isEmpty()) {
                    val empty = TextView(this).apply { text = "No doctors match this search for the selected date."; textSize = 17f; setPadding(0, dp(10), 0, dp(10)) }
                    rows.addView(empty, matchWrap())
                } else entries.forEach { doctor ->
                    val details = buildString {
                        append(doctor.name)
                        if (doctor.department.isNotBlank()) append("\n").append(doctor.department)
                        append("\nConsultation time: ").append(doctor.startTime.ifBlank { "Not published" })
                            .append(" to ").append(doctor.endTime.ifBlank { "Not published" })
                        doctor.room?.takeIf(String::isNotBlank)?.let { append("\nRoom: ").append(it) }
                        doctor.token?.takeIf(String::isNotBlank)?.let { append("\nPublished token: ").append(it) }
                    }
                    val row = TextView(this).apply {
                        text = details
                        textSize = 17f
                        setTextColor(0xFF172B4D.toInt())
                        setPadding(dp(4), dp(10), dp(4), dp(10))
                    }
                    rows.addView(row, matchWrap())
                }
            }
            fill(screen.query)
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = fill(s?.toString().orEmpty())
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        actionButton("Refresh roster") { loadAdkDuty(screen.provider, screen.date, search.text.toString()) }
        actionButton("Open ADK duty schedule in browser") { openExternal("https://www.adkhospital.mv/duty-schedule") }
    }

    private fun loadAdkQueues(provider: Provider) {
        show(Screen.AdkQueues(provider, loading = true))
        refreshAdkBoards(provider)
    }

    private fun drawAdkQueues(screen: Screen.AdkQueues) {
        paragraph("Live queue data from ADK Hospital's official public feeds. Token numbers are shown only as the hospital publishes them; this feed does not provide a personal queue position.")
        val checked = TextView(this).apply { text = ""; textSize = 15f; setPadding(0, dp(4), 0, dp(8)) }
        pageContent.addView(checked, matchWrap())
        if (screen.loading && screen.snapshot == null) liveLoadingView = statusMessage("Loading current token queues…")
        if (screen.error != null) liveErrorView = statusMessage(if (screen.snapshot == null) "Unable to refresh: ${screen.error}" else "Refresh failed. The information below is the last successful response, checked at ${formatTime(screen.snapshot.fetchedAtMillis)}. ${screen.error}")
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        liveRows = list
        pageContent.addView(list, matchWrap())
        screen.snapshot?.let { renderAdkQueueRows(list, it, checked) }
        actionButton("Refresh live queues") { refreshAdkBoards(screen.provider, showErrors = true) }
        actionButton("Open ADK token status page") { openExternal("https://www.adkhospital.mv/token-status") }
    }

    private fun renderAdkQueueRows(container: LinearLayout, snapshot: AdkQueueSnapshot, checked: TextView) {
        checked.text = "Last checked ${formatTime(snapshot.fetchedAtMillis)}. This is live-feed data from the provider."
        val desired = linkedMapOf<String, String>()
        snapshot.consultations.forEachIndexed { index, q ->
            val label = buildString {
                append(q.doctor.ifBlank { "Consultation room" })
                if (q.department.isNotBlank()) append(" · ").append(q.department)
                if (q.room.isNotBlank()) append(" · ").append(q.room)
                append("\nCurrent token: ").append(q.currentToken ?: "Not provided")
                if (q.status.isNotBlank()) append("\nQueue status: ").append(q.status)
            }
            desired["consultation-$index"] = label
        }
        snapshot.services.forEachIndexed { index, q ->
            desired["service-$index"] = "${q.service}\nCurrently serving: ${q.currentToken ?: "Not provided"}"
        }
        val existing = (0 until container.childCount).mapNotNull { i -> container.getChildAt(i).tag as? String }.toSet()
        desired.forEach { (key, text) ->
            val view = (0 until container.childCount).map { container.getChildAt(it) }.firstOrNull { it.tag == key } as? TextView
                ?: TextView(this).apply {
                    tag = key
                    textSize = 17f
                    setTextColor(0xFF172B4D.toInt())
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
                    container.addView(this, matchWrap())
                }
            if (view.text.toString() != text) view.text = text
            view.visibility = View.VISIBLE
        }
        existing.filter { it !in desired }.forEach { key ->
            (0 until container.childCount).map { container.getChildAt(it) }.firstOrNull { it.tag == key }?.visibility = View.GONE
        }
        setEmptyQueueState(container, desired.isEmpty(), "The provider returned no queue rows.")
    }

    private fun loadAaahQueues(provider: Provider) {
        show(Screen.AaahQueues(provider, loading = true))
        refreshAaahBoard(provider)
    }

    private fun drawAaahQueues(screen: Screen.AaahQueues) {
        paragraph("Queue-room, waiting-count and estimated-wait data below comes from the hospital's own live JSON feed. Waiting time is shown only where the feed supplies it.")
        val checked = TextView(this).apply { text = ""; textSize = 15f; setPadding(0, dp(4), 0, dp(8)) }
        pageContent.addView(checked, matchWrap())
        if (screen.loading && screen.snapshot == null) liveLoadingView = statusMessage("Loading the hospital's live queue…")
        if (screen.error != null) liveErrorView = statusMessage(if (screen.snapshot == null) "Unable to refresh: ${screen.error}" else "Refresh failed. The display below is the last successful response, checked at ${formatTime(screen.snapshot.fetchedAtMillis)}. ${screen.error}")
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        liveRows = list
        pageContent.addView(list, matchWrap())
        screen.snapshot?.let { renderAaahQueueRows(list, it, checked) }
        actionButton("Refresh live queue") { refreshAaahBoard(screen.provider, showErrors = true) }
        actionButton("Save and Track an Existing Token") { show(Screen.TokenTrack(screen.provider)) }
        actionButton("Open hospital queue page") { openExternal("https://aaah.gov.mv/queue") }
    }

    private fun renderAaahQueueRows(container: LinearLayout, snapshot: AaahQueueSnapshot, checked: TextView) {
        val sourceStamp = if (snapshot.updatedAtMillis > 0) formatTime(snapshot.updatedAtMillis) else "Not provided"
        checked.text = if (snapshot.isLive) "Hospital feed updated $sourceStamp." else "Hospital feed is stale. Last source update: $sourceStamp."
        val existing = (0 until container.childCount).mapNotNull { i -> container.getChildAt(i).tag as? String }.toSet()
        val desired = snapshot.rooms.associateBy { it.id }
        snapshot.rooms.forEach { room ->
            val label = buildString {
                append(room.roomName.ifBlank { "Room ${room.roomNumber}" })
                if (room.doctor.isNotBlank()) append(" · ").append(room.doctor)
                if (room.service.isNotBlank()) append(" · ").append(room.service)
                append("\nStatus: ").append(room.status.ifBlank { "Not provided" })
                append("\nCurrently serving: ").append(room.currentToken ?: "Not provided")
                room.waitingCount?.let { append("\nPeople waiting: ").append(it) }
                if (room.averageMinutesPerToken > 0) append("\nProvider average per token: ").append(room.averageMinutesPerToken).append(" minutes")
            }
            val view = (0 until container.childCount).map { container.getChildAt(it) }.firstOrNull { it.tag == room.id } as? TextView
                ?: TextView(this).apply {
                    tag = room.id
                    textSize = 17f
                    setTextColor(0xFF172B4D.toInt())
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
                    container.addView(this, matchWrap())
                }
            if (view.text.toString() != label) view.text = label
            view.visibility = View.VISIBLE
        }
        existing.filter { it !in desired }.forEach { key ->
            (0 until container.childCount).map { container.getChildAt(it) }.firstOrNull { it.tag == key }?.visibility = View.GONE
        }
        setEmptyQueueState(container, snapshot.rooms.isEmpty(), "The provider returned no queue rooms.")
    }

    private fun drawTokenTrack(screen: Screen.TokenTrack) {
        sectionHeading("Token already issued by the hospital")
        paragraph("Enter the token number printed or given to you. This saves only that token number on this phone; it does not issue a token or confirm arrival.")
        if (screen.token == null) {
            val tokenInput = EditText(this).apply {
                hint = "Token number, for example A021"
                contentDescription = hint
                textSize = 20f
                isSingleLine = true
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            pageContent.addView(tokenInput, matchWrap())
            actionButton("Save and Track Token") {
                val token = tokenInput.text.toString().normalizeAaahToken()
                if (token.isBlank() || token.length > 8) {
                    tokenInput.error = "Enter a valid token number."
                } else {
                    saveAaahToken(token)
                    show(Screen.TokenTrack(screen.provider, token = token, loading = true))
                    refreshAaahToken(screen.provider, token)
                }
            }
            actionButton("Back to hospital") { show(Screen.ProviderInfo(screen.provider)) }
            return
        }
        val tokenLabel = TextView(this).apply {
            text = "Your saved token: ${screen.token}"
            textSize = 19f
            setPadding(0, dp(6), 0, dp(10))
        }
        pageContent.addView(tokenLabel, matchWrap())
        tokenStatusView = TextView(this).apply {
            textSize = 18f
            setTextColor(0xFF172B4D.toInt())
            setPadding(0, dp(10), 0, dp(8))
            ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
        pageContent.addView(tokenStatusView, matchWrap())
        tokenUpdateView = TextView(this).apply { textSize = 15f; setPadding(0, 0, 0, dp(10)) }
        pageContent.addView(tokenUpdateView, matchWrap())
        updateTokenTrackerScreen(screen)
        tokenRefreshButton = button(if (screen.loading) "Refreshing…" else "Refresh Now") { refreshAaahToken(screen.provider, screen.token) }
        pageContent.addView(tokenRefreshButton, matchWrap().apply { bottomMargin = dp(8) })
        actionButton("Remove saved token from this phone") {
            AlertDialog.Builder(this)
                .setTitle("Remove local token record?")
                .setMessage("This only removes the saved number from Haluvi Queue. It does not cancel the hospital token.")
                .setPositiveButton("Remove") { _, _ -> removeAaahToken(screen.token); show(Screen.MyTokens) }
                .setNegativeButton("Keep", null)
                .show()
        }
        actionButton("Open hospital queue page") { openExternal("https://aaah.gov.mv/queue") }
    }

    private fun updateTokenTrackerScreen(screen: Screen.TokenTrack) {
        val status = tokenStatusView ?: return
        val progress = screen.progress
        val text = when {
            screen.loading && progress == null -> "Checking the hospital's live queue…"
            progress == null && screen.error != null -> "Unable to retrieve your current queue status. ${screen.error}"
            progress == null -> "No queue information has been received yet."
            !screen.snapshot!!.isLive -> "Last known status: ${tokenProgressMessage(progress)} The hospital's feed is stale, so this is not live information."
            screen.error != null -> "The latest refresh failed. Last known status: ${tokenProgressMessage(progress)}"
            else -> tokenProgressMessage(progress)
        }
        if (status.text.toString() != text) {
            val previous = lastTokenAnnouncement
            status.text = text
            lastTokenAnnouncement = text
            if (previous != null && preferences.getBoolean("token_haptics", false)) {
                status.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            }
        }
        tokenUpdateView?.text = when {
            screen.snapshot == null -> "Source: Alif Alif Atoll Hospital public queue feed."
            screen.snapshot.updatedAtMillis > 0 -> "Hospital feed updated ${formatTime(screen.snapshot.updatedAtMillis)}. Checked ${formatTime(screen.snapshot.fetchedAtMillis)}."
            else -> "Checked ${formatTime(screen.snapshot.fetchedAtMillis)}. The hospital did not provide an update time."
        }
    }

    private fun tokenProgressMessage(progress: AaahTokenProgress): String = when (progress.status) {
        TokenProgressStatus.NOW_SERVING -> "Your token is being served${progress.roomName?.let { " in $it" }.orEmpty()}${progress.doctor?.takeIf(String::isNotBlank)?.let { ", by $it" }.orEmpty()}. Please follow the hospital's instructions."
        TokenProgressStatus.NEXT -> "Your token is next${progress.roomName?.let { " in $it" }.orEmpty()}. Please be ready."
        TokenProgressStatus.WAITING -> buildString {
            append(progress.peopleAhead).append(if (progress.peopleAhead == 1) " person is waiting ahead" else " people are waiting ahead")
            progress.roomName?.let { append(" in ").append(it) }
            progress.estimatedWaitMinutes?.let { append(". Estimated wait from the hospital's queue data: about ").append(it).append(" minutes") }
            append('.')
        }
        TokenProgressStatus.NOT_FOUND -> "Your token was not listed in the latest public queue feed. The hospital has not supplied a queue position for it."
    }

    private fun drawMyTokens() {
        sectionHeading("Saved tokens")
        val tokens = savedAaahTokens()
        if (tokens.isEmpty()) paragraph("No token records are saved. Saving a token here never cancels it with the hospital.")
        tokens.forEach { token ->
            val provider = Providers.byId("aaah") ?: return@forEach
            actionButton("Track Alif Alif Atoll Hospital token $token") {
                show(Screen.TokenTrack(provider, token = token, loading = true))
                refreshAaahToken(provider, token)
            }
            actionButton("Remove token $token from this phone") {
                AlertDialog.Builder(this).setTitle("Remove local token record?")
                    .setMessage("This does not cancel the token with the hospital.")
                    .setPositiveButton("Remove") { _, _ -> removeAaahToken(token); show(Screen.MyTokens) }
                    .setNegativeButton("Keep", null).show()
            }
        }
        val aaah = Providers.byId("aaah")
        if (aaah != null) actionButton("Add an Alif Alif Atoll Hospital token") { show(Screen.TokenTrack(aaah)) }
    }

    private fun drawFavorites() {
        val favorites = favoriteIds()
        val list = Providers.all.filter { it.id in favorites }
        if (list.isEmpty()) {
            paragraph("No favorites yet. Open an organization and choose Add to Favorites.")
        } else list.forEach { pageContent.addView(providerButton(it), matchWrap()) }
    }

    private fun drawAbout() {
        sectionHeading("About Haluvi Queue")
        paragraph("Haluvi Queue provides accessible native access to public hospital schedules and queue information in the Maldives.")
        paragraph("The live ADK and Alif Alif Atoll Hospital feeds are read directly from their official websites. Saved token numbers remain on this phone. Haluvi Queue does not send bookings, issue provider tokens, check in patients or upload identity and medical information.")
        paragraph("Information displayed here may be delayed or unavailable. A published duty schedule is not confirmation of current attendance. Always follow urgent instructions from the hospital.")
        actionButton("Check for Updates") { updater.check(true) }
        actionButton("Back to Main Menu") { show(Screen.Home) }
    }

    private fun drawSettings() {
        sectionHeading("Live queue updates")
        val automatic = Switch(this).apply {
            text = "Automatic refresh while a live queue screen is open"
            textSize = 17f
            contentDescription = text
            isChecked = preferences.getBoolean("automatic_refresh", true)
            setOnCheckedChangeListener { _, checked ->
                preferences.edit().putBoolean("automatic_refresh", checked).apply()
                if (checked) startLiveRefreshIfNeeded() else mainHandler.removeCallbacks(liveRefresh)
            }
        }
        pageContent.addView(automatic, matchWrap().apply { bottomMargin = dp(12) })

        val haptics = Switch(this).apply {
            text = "Vibrate briefly when my tracked token status changes"
            textSize = 17f
            contentDescription = text
            isChecked = preferences.getBoolean("token_haptics", false)
            setOnCheckedChangeListener { _, checked -> preferences.edit().putBoolean("token_haptics", checked).apply() }
        }
        pageContent.addView(haptics, matchWrap().apply { bottomMargin = dp(12) })
        val background = Switch(this).apply {
            text = "Background alerts for my Alif Alif Atoll Hospital tokens"
            textSize = 17f
            contentDescription = text
            isChecked = preferences.getBoolean("background_notifications", false)
            setOnCheckedChangeListener { _, checked ->
                if (checked && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
                } else {
                    setBackgroundNotifications(checked)
                }
            }
        }
        pageContent.addView(background, matchWrap().apply { bottomMargin = dp(12) })
        paragraph("Live queue screens refresh every 15 seconds while open. Background alerts check no more often than every 15 minutes, and Android may delay them for battery or network conditions. Alerts only cover saved Alif Alif Atoll Hospital tokens. TalkBack updates remain polite and do not move focus.")
        actionButton("Check for Updates") { updater.check(true) }
        actionButton("About Haluvi Queue") { show(Screen.About) }
        actionButton("Favorite Organizations") { show(Screen.Favorites) }
        actionButton("Back to Main Menu") { show(Screen.Home) }
    }

    private fun fetch(provider: Provider, url: String) {
        show(Screen.SourcePage(provider, url, loading = true))
        executor.execute {
            try {
                val result = repository.fetch(provider, url)
                preferences.edit().putString("last_provider", provider.id).apply()
                runOnUiThread { show(Screen.SourcePage(provider, url, result = result)) }
            } catch (error: Exception) {
                val message = when (error) {
                    is java.net.UnknownHostException, is java.net.SocketTimeoutException -> "Check your internet connection and try again."
                    else -> error.message?.take(220) ?: "The provider page could not be read. Try again later."
                }
                runOnUiThread { show(Screen.SourcePage(provider, url, error = message)) }
            }
        }
    }

    private fun addProviderButton(provider: Provider) = pageContent.addView(providerButton(provider), matchWrap())

    private fun providerButton(provider: Provider): Button = button("${provider.name}\n${provider.cityOrAtoll}") {
        preferences.edit().putString("last_provider", provider.id).apply()
        show(Screen.ProviderInfo(provider))
    }.apply { contentDescription = "${provider.name}, ${provider.category}, ${provider.cityOrAtoll}" }

    private fun menuButton(text: String, description: String, action: () -> Unit) {
        actionButton(text, description, action)
    }

    private fun actionButton(text: String, description: String = text, action: () -> Unit) {
        pageContent.addView(button(text, action).apply { contentDescription = description }, matchWrap().apply { bottomMargin = dp(8) })
    }

    private fun button(text: String, action: () -> Unit): Button = Button(this).apply {
        this.text = text
        textSize = 18f
        isAllCaps = false
        minHeight = dp(56)
        contentDescription = text.replace('\n', ' ')
        setOnClickListener { action() }
    }

    private fun sectionHeading(text: String) {
        val view = TextView(this).apply {
            this.text = text
            textSize = 20f
            setTextColor(0xFF102A43.toInt())
            setPadding(dp(2), dp(16), dp(2), dp(8))
            ViewCompat.setAccessibilityHeading(this, true)
        }
        pageContent.addView(view, matchWrap())
    }

    private fun paragraph(text: String) {
        val view = TextView(this).apply {
            this.text = text
            textSize = 17f
            setTextColor(0xFF172B4D.toInt())
            setPadding(dp(2), dp(6), dp(2), dp(10))
        }
        pageContent.addView(view, matchWrap())
    }

    private fun bullet(text: String) = paragraph("• $text")

    private fun toggleFavorite(provider: Provider) {
        val values = favoriteIds().toMutableSet()
        if (!values.add(provider.id)) values.remove(provider.id)
        preferences.edit().putStringSet("favorites", values).apply()
    }

    private fun favoriteIds(): Set<String> = preferences.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
    private fun isFavorite(provider: Provider) = provider.id in favoriteIds()

    private fun openExternal(url: String) {
        if (!url.startsWith("https://")) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            AlertDialog.Builder(this).setTitle("Unable to open page")
                .setMessage("No browser is available to open the provider's official page.")
                .setPositiveButton("OK", null).show()
        }
    }

    private fun screenTitle(screen: Screen): String = when (screen) {
        Screen.Home -> "Haluvi Queue"
        is Screen.Listing -> screen.title
        is Screen.ProviderInfo -> screen.provider.name
        is Screen.SourcePage -> screen.provider.name
        is Screen.AdkDuty -> "Doctors on Duty · ${screen.provider.name}"
        is Screen.AdkQueues -> "Live Queues · ${screen.provider.name}"
        is Screen.AaahQueues -> "Live Queues · ${screen.provider.name}"
        is Screen.TokenTrack -> "Track Token · ${screen.provider.name}"
        Screen.MyTokens -> "My Appointments and Tokens"
        Screen.Settings -> "Settings"
        Screen.Favorites -> "Favorite Organizations"
        Screen.About -> "Settings and About"
    }

    private fun formatTime(time: Long): String = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(time))

    private fun statusMessage(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 17f
        setTextColor(0xFF172B4D.toInt())
        setPadding(dp(2), dp(6), dp(2), dp(10))
        pageContent.addView(this, matchWrap())
    }

    private fun setEmptyQueueState(container: LinearLayout, show: Boolean, message: String) {
        val empty = (0 until container.childCount).map { container.getChildAt(it) }
            .firstOrNull { it.tag == EMPTY_QUEUE_TAG } as? TextView
            ?: TextView(this).apply {
                tag = EMPTY_QUEUE_TAG
                textSize = 17f
                setTextColor(0xFF172B4D.toInt())
                setPadding(dp(4), dp(10), dp(4), dp(10))
                container.addView(this, matchWrap())
            }
        empty.text = message
        empty.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun providerFor(screen: Screen): Provider = when (screen) {
        is Screen.AdkDuty -> screen.provider
        is Screen.AdkQueues -> screen.provider
        is Screen.AaahQueues -> screen.provider
        is Screen.TokenTrack -> screen.provider
        else -> Providers.byId("adk")!!
    }

    private fun startLiveRefreshIfNeeded() {
        mainHandler.removeCallbacks(liveRefresh)
        if (!preferences.getBoolean("automatic_refresh", true)) return
        if (currentScreen is Screen.AdkQueues || currentScreen is Screen.AaahQueues ||
            (currentScreen is Screen.TokenTrack && (currentScreen as Screen.TokenTrack).token != null)) {
            mainHandler.postDelayed(liveRefresh, LIVE_REFRESH_MS)
        }
    }

    private fun refreshAdkBoards(provider: Provider, showErrors: Boolean = false) {
        if (adkRequestActive) return
        adkRequestActive = true
        executor.execute {
            try {
                val result = providerAdapters.get("adk")?.fetchQueueSnapshot() as? AdkQueueSnapshot
                    ?: error("The ADK queue adapter returned an unsupported response.")
                runOnUiThread {
                    adkRequestActive = false
                    val old = currentScreen
                    if (old is Screen.AdkQueues && old.provider.id == provider.id) {
                        currentScreen = old.copy(snapshot = result, error = null, loading = false)
                        liveLoadingView?.visibility = View.GONE
                        liveErrorView?.visibility = View.GONE
                        val container = liveRows
                        val checked = pageContent.getChildAt(1) as? TextView
                        if (container != null && checked != null) renderAdkQueueRows(container, result, checked)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    adkRequestActive = false
                    val old = currentScreen
                    if (old is Screen.AdkQueues && old.provider.id == provider.id && (showErrors || old.snapshot == null)) {
                        currentScreen = old.copy(error = friendlyNetworkError(error), loading = false)
                        drawScreen()
                    }
                }
            }
        }
    }

    private fun refreshAaahBoard(provider: Provider, showErrors: Boolean = false) {
        if (aaahRequestActive) return
        aaahRequestActive = true
        executor.execute {
            try {
                val adapter = providerAdapters.get("aaah") ?: error("The hospital queue adapter is unavailable.")
                val result = adapter.fetchQueueSnapshot() as? AaahQueueSnapshot
                    ?: error("The hospital queue adapter returned an unsupported response.")
                runOnUiThread {
                    aaahRequestActive = false
                    preferences.edit().putLong("aaah_foreground_check_at", System.currentTimeMillis()).apply()
                    val old = currentScreen
                    when (old) {
                        is Screen.AaahQueues -> if (old.provider.id == provider.id) {
                            currentScreen = old.copy(snapshot = result, error = null, loading = false)
                            liveLoadingView?.visibility = View.GONE
                            liveErrorView?.visibility = View.GONE
                            val container = liveRows
                            val checked = pageContent.getChildAt(1) as? TextView
                            if (container != null && checked != null) renderAaahQueueRows(container, result, checked)
                        }
                        is Screen.TokenTrack -> if (old.provider.id == provider.id && old.token != null) {
                            val progress = adapter.trackExistingToken(result, old.token)
                            currentScreen = if (progress == null) old.copy(
                                snapshot = result, error = "This queue feed cannot track a personal token.", loading = false
                            ) else old.copy(snapshot = result, progress = progress, error = null, loading = false)
                            updateTokenTrackerScreen(currentScreen as Screen.TokenTrack)
                            tokenRefreshButton?.text = "Refresh Now"
                            tokenRefreshButton?.isEnabled = true
                        }
                        else -> Unit
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    aaahRequestActive = false
                    val old = currentScreen
                    when (old) {
                        is Screen.AaahQueues -> if (old.provider.id == provider.id && (showErrors || old.snapshot == null)) {
                            currentScreen = old.copy(error = friendlyNetworkError(error), loading = false)
                            drawScreen()
                        }
                        is Screen.TokenTrack -> if (old.provider.id == provider.id && old.token != null) {
                            currentScreen = old.copy(error = friendlyNetworkError(error), loading = false)
                            updateTokenTrackerScreen(currentScreen as Screen.TokenTrack)
                            tokenRefreshButton?.text = "Refresh Now"
                            tokenRefreshButton?.isEnabled = true
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun refreshAaahToken(provider: Provider, token: String) = refreshAaahBoard(provider)

    private fun saveAaahToken(token: String) {
        val values = savedAaahTokens().toMutableSet()
        values.add(token)
        preferences.edit().putStringSet("aaah_tokens", values).apply()
        updateBackgroundAlertSchedule(values)
    }

    private fun savedAaahTokens(): List<String> = preferences.getStringSet("aaah_tokens", emptySet())
        ?.toList()?.sorted() ?: emptyList()

    private fun removeAaahToken(token: String) {
        val values = savedAaahTokens().toMutableSet()
        values.remove(token)
        preferences.edit().remove("aaah_alert_level_$token").putStringSet("aaah_tokens", values).apply()
        updateBackgroundAlertSchedule(values)
    }

    private fun setBackgroundNotifications(enabled: Boolean) {
        preferences.edit().putBoolean("background_notifications", enabled).apply()
        updateBackgroundAlertSchedule(savedAaahTokens().toSet())
    }

    private fun updateBackgroundAlertSchedule(tokens: Set<String>) {
        QueueAlertWorker.updateSchedule(this, preferences.getBoolean("background_notifications", false), tokens)
    }

    private fun friendlyNetworkError(error: Exception): String = when (error) {
        is java.net.UnknownHostException, is java.net.SocketTimeoutException -> "Check your internet connection and try again."
        else -> error.message?.take(220) ?: "The provider service could not be read. Try again later."
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    companion object {
        private const val LIVE_REFRESH_MS = 15_000L
        private const val EMPTY_QUEUE_TAG = "haluvi-queue-empty-state"
        private const val REQUEST_NOTIFICATIONS = 412
        const val EXTRA_TRACK_TOKEN = "mv.haluvi.queue.EXTRA_TRACK_TOKEN"
    }
}
