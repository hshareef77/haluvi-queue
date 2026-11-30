package mv.haluvi.queue

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import mv.haluvi.queue.data.Provider
import mv.haluvi.queue.data.Providers
import mv.haluvi.queue.data.PublicPage
import mv.haluvi.queue.data.PublicServiceRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val updater by lazy { mv.haluvi.updates.HaluviUpdater(this) }
    private val repository = PublicServiceRepository()
    private val executor = Executors.newSingleThreadExecutor()
    private val preferences by lazy { getSharedPreferences("haluvi_queue", MODE_PRIVATE) }
    private lateinit var pageContent: LinearLayout
    private lateinit var topBar: LinearLayout
    private var currentScreen: Screen = Screen.Home

    private sealed class Screen {
        data object Home : Screen()
        data class Listing(val title: String, val providers: List<Provider>) : Screen()
        data class ProviderInfo(val provider: Provider) : Screen()
        data class SourcePage(val provider: Provider, val url: String, val result: PublicPage? = null, val error: String? = null, val loading: Boolean = false) : Screen()
        data object Favorites : Screen()
        data object About : Screen()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    override fun onResume() {
        super.onResume()
        updater.resume()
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
            is Screen.Listing, Screen.Favorites, Screen.About -> show(Screen.Home)
            is Screen.ProviderInfo -> show(Screen.Listing("Organizations", Providers.all))
            is Screen.SourcePage -> {
                val provider = (currentScreen as Screen.SourcePage).provider
                show(Screen.ProviderInfo(provider))
            }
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
            Screen.Favorites -> drawFavorites()
            Screen.About -> drawAbout()
        }
        pageContent.post { heading.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED) }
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
        menuButton("Organizations", "Hospitals, clinics, public services and directory") {
            show(Screen.Listing("Organizations", Providers.all))
        }
        menuButton("Favorite Organizations", "Your saved organizations") { show(Screen.Favorites) }
        menuButton("Settings and About", "Update and app information") { show(Screen.About) }
        paragraph("This release reads public information. It does not create appointments or tokens, check patients in, or access medical records.")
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
            paragraph(if (screen.title == "Doctors on Duty") "These pages publish schedules. A roster does not confirm that a doctor is physically available now; confirm changes with the provider." else "Queue figures are shown as the provider publishes them. Haluvi Queue does not calculate a queue position from token-number subtraction.")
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
        if (provider.hasDutySchedule) actionButton("Open Doctors on Duty") { show(Screen.SourcePage(provider, provider.dutyUrl!!)) }
        if (provider.hasLiveQueue) actionButton("Open Live Queue Information") { show(Screen.SourcePage(provider, provider.queueUrl!!)) }
        if (provider.directoryUrl != null) actionButton("Refresh Organization Information") { show(Screen.SourcePage(provider, provider.directoryUrl)) }
        actionButton(if (isFavorite(provider)) "Remove from Favorites" else "Add to Favorites") {
            toggleFavorite(provider)
            drawProviderInfo(provider)
        }
        actionButton("Open Official Website in Browser") { openExternal(provider.directoryUrl ?: provider.primaryUrl) }
        sectionHeading("Not available in Haluvi Queue")
        paragraph("Appointments, cancellation, rescheduling, token issue, patient check-in and personal token lookup are not enabled here. Use the provider's own authorized service for those actions.")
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
        paragraph("Provider pages are read only. Data is fetched only when you request a refresh; the app does not send bookings, tokens, identity numbers or medical information.")
        paragraph("Information displayed here may be delayed or unavailable. A published duty schedule is not confirmation of current attendance. Always follow urgent instructions from the hospital.")
        actionButton("Check for Updates") { updater.check(true) }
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
        Screen.Favorites -> "Favorite Organizations"
        Screen.About -> "Settings and About"
    }

    private fun formatTime(time: Long): String = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(time))
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}
