package mv.haluvi.queue.data

import org.jsoup.Connection
import org.jsoup.Jsoup
import java.net.URI
import java.util.Locale

class PublicServiceRepository {
    private val cache = mutableMapOf<String, PublicPage>()

    @Synchronized
    fun cached(provider: Provider, url: String): PublicPage? = cache["${provider.id}|$url"]

    fun fetch(provider: Provider, url: String): PublicPage {
        val uri = URI(url)
        require(uri.scheme == "https") { "Only secure HTTPS sources are allowed." }
        require(isAllowedHost(uri.host.orEmpty())) { "This source is not in the official provider allow-list." }

        val response = Jsoup.connect(url)
            .userAgent("HaluviQueue/1.0 (Android; public-page reader)")
            .timeout(20_000)
            .maxBodySize(1_500_000)
            .followRedirects(true)
            .ignoreHttpErrors(false)
            .method(Connection.Method.GET)
            .execute()

        val finalUri = URI(response.url().toString())
        require(finalUri.scheme == "https" && isAllowedHost(finalUri.host.orEmpty())) {
            "The provider redirected to a different website, so the page was not read."
        }
        val parsed = PublicHtmlParser.parse(response.parse().outerHtml())
        val lines = parsed.lines
        if (lines.isEmpty()) throw IllegalStateException("The provider page did not expose readable public information.")

        val page = PublicPage(provider, url, parsed.title.ifBlank { provider.name }, lines, System.currentTimeMillis())
        synchronized(this) { cache["${provider.id}|$url"] = page }
        return page
    }

    internal fun isAllowedHost(host: String): Boolean {
        val normalized = host.lowercase(Locale.ROOT).removePrefix("www.")
        return ALLOWED_HOSTS.any { normalized == it || normalized.endsWith(".$it") }
    }

    companion object {
        private val ALLOWED_HOSTS = setOf(
            "adkhospital.mv", "hmh.gov.mv", "aaah.gov.mv", "krh.gov.mv", "caretrust.mv",
            "urh.gov.mv", "nah.gov.mv", "asmh.gov.mv", "immigration.gov.mv", "igmh.gov.mv",
            "health.gov.mv", "hems.health.gov.mv", "mira.gov.mv", "bankofmaldives.com.mv",
            "treetophospital.com"
        )
    }
}

data class ParsedPublicHtml(val title: String, val lines: List<String>)

object PublicHtmlParser {
    fun parse(html: String): ParsedPublicHtml {
        val document = Jsoup.parse(html)
        document.select("script, style, noscript, svg, nav, footer, header, form, [aria-hidden=true]").remove()
        val root = document.selectFirst("main, [role=main], article") ?: document.body()
        val preferred = root.select("h1, h2, h3, h4, p, li, tr, dt, dd, [role=heading]")
            .map { normalize(it.text()) }
            .filter { it.length >= 2 }
        val source = if (preferred.size >= 4) preferred else root.text()
            .split(Regex("(?<=[.!?])\\s{2,}|\\s{3,}"))
            .map(::normalize)
            .filter { it.length >= 3 }
        val seen = linkedSetOf<String>()
        val lines = source.asSequence()
            .filter { it.lowercase(Locale.ROOT) !in seen }
            .onEach { seen += it.lowercase(Locale.ROOT) }
            .take(220)
            .toList()
        return ParsedPublicHtml(document.title(), lines)
    }

    private fun normalize(text: String): String = text.replace(Regex("\\s+"), " ").trim()
}
