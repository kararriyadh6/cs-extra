package com.csextra.naralsex

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.fixUrl
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URLEncoder

/**
 * NaralSex provider (18+).
 *
 * Uses only the site's public pages. No age-verification, login, or paywall
 * bypass: if the site gates content in the user's region, pages simply
 * return no results there.
 *
 * Verified against the live site (2026-12-22): a KVS catalogue whose
 * categories are all Arabic-subtitled (plus a small dubbed one). The
 * Arabic subtitles are burned into the video itself — confirmed by
 * extracting frames from two videos in the "سكس مترجم" category and
 * OCR-reading changing Arabic dialogue lines at the bottom of the frame
 * (e.g. at 0:30, 1:40, 2:10 and 4:00 of the first sample). Structurally
 * there is nothing else to extract: the player config carries a single
 * direct MP4 `video_url` (a public get_file/...mp4 link, sometimes with
 * a v-acctoken query), the file itself contains only video+audio
 * streams, and no <track> element or .vtt/.srt file exists anywhere.
 *
 * Listings are `div.item` cards, 24 per page. Pagination is a /<page>/
 * path suffix (also accepted as ?from=<page>); the category page itself
 * defaults to random order, so the subtitled section pins the site's own
 * ?sort_by=post_date for a stable listing. Search is /search/?q=<query>
 * (further pages via &from_videos=<page>).
 */
class NaralSex : MainAPI() {
    override var mainUrl = "https://www.naralsex.com"
    override var name = "NaralSex"
    override val hasMainPage = true
    override var lang = "ar"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        // The site's own Arabic-subtitled category (slug "سكس-مترجم",
        // percent-encoded), newest first instead of its random default.
        "$mainUrl/categories/%D8%B3%D9%83%D8%B3-%D9%85%D8%AA%D8%B1%D8%AC%D9%85/?sort_by=post_date"
            to "مترجم بالعربي",
        "$mainUrl/latest-updates/" to "الأحدث",
        "$mainUrl/most-popular/" to "الأكثر مشاهدة",
        "$mainUrl/top-rated/" to "الأعلى تقييماً"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Accept-Language" to "ar,en;q=0.8"
    )

    /**
     * Video/category slugs are Arabic; percent-encode any non-ASCII
     * characters so the URL is valid as-is for the HTTP client. Already
     * encoded URLs pass through unchanged (% is kept).
     */
    private fun encodeUrl(url: String): String {
        val out = StringBuilder(url.length)
        for (c in url) {
            if (c.code < 128) {
                out.append(c)
            } else {
                for (byte in c.toString().toByteArray(Charsets.UTF_8)) {
                    out.append('%')
                    out.append(String.format("%02X", byte.toInt() and 0xFF))
                }
            }
        }
        return out.toString()
    }

    private fun parseItem(element: Element): SearchResponse? {
        val link = element.selectFirst("a[href][title]") ?: return null
        val title = link.attr("title").trim()
            .ifEmpty { element.selectFirst(".title")?.text()?.trim() }
            ?.ifEmpty { null } ?: return null
        val href = fixUrl(link.attr("href"))
        // Film pages live under /video/<arabic-slug>/; taxonomy and
        // navigation links do not.
        if (!href.contains("/video/")) return null
        // The <img> is lazy-loaded: src is a 1x1 placeholder, the real
        // poster is data-webp (336x189) / data-original (320x180).
        val poster = element.selectFirst("img.thumb")?.let { img ->
            img.attr("data-webp").ifEmpty { img.attr("data-original") }
                .ifEmpty { img.attr("src") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?.let { fixUrl(it) }

        return newMovieSearchResponse(title, encodeUrl(href), TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    private fun parseList(document: Document, scope: String? = null): List<SearchResponse> {
        val root = scope?.let { document.selectFirst(it) } ?: document
        return root.select("div.item")
            .mapNotNull { parseItem(it) }
            .distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        // Pagination is a /<page>/ suffix on the path, before any query:
        // /categories/<slug>/2/?sort_by=post_date, /latest-updates/2/, ...
        val base = request.data.substringBefore('?').trimEnd('/')
        val query = request.data.substringAfter('?', "")
        val url = if (page > 1) {
            "$base/$page/" + if (query.isNotEmpty()) "?$query" else ""
        } else {
            request.data
        }
        val document = app.get(url, headers = headers).document
        val items = parseList(document)
        // Pagination is AJAX in the page markup; its data-parameters
        // carry from:<page> for every linked page, the highest of which
        // is the last page.
        val maxPage = Regex("""from:(\d+)""").findAll(document.html())
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull()
            ?: if (items.size >= 24) page + 1 else page
        return newHomePageResponse(
            request.name, items,
            hasNext = items.isNotEmpty() && page < maxPage
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val document = app.get("$mainUrl/search/?q=$encoded", headers = headers).document
        // Scope to the search-results block so any "similar films"
        // rail elsewhere on the page is not mixed into the results.
        return parseList(document, "#list_videos_videos_list_search_result")
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(encodeUrl(url), headers = headers).document

        val title = document.selectFirst("h1")?.text()?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")
                ?.trim()?.ifEmpty { null }
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        val plot = document.selectFirst("meta[name=description]")?.attr("content")
            ?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:description]")?.attr("content")
                ?.trim()?.ifEmpty { null }

        // Only the film's own details block — a bare /categories/
        // selector would also swallow the categories link in the nav.
        val categoryTags = document.select(
            ".block-details a[href*=/categories/], " +
                ".block-details a[href*=/tags/], " +
                ".block-details a[href*=/models/]"
        )
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)
        // Surface the burned-in Arabic subtitles (or dubbing) before
        // playback, based on the film's own categories.
        val languageTag = when {
            categoryTags.any { it.contains("مدبلج") } -> "مدبلج بالعربي"
            categoryTags.any { it.contains("مترجم") } -> "ترجمة عربية"
            else -> null
        }
        val tags = (listOfNotNull(languageTag) + categoryTags).distinct()

        // <meta property="video:duration" content="2108"> (seconds).
        val durationMinutes = document
            .selectFirst("meta[property=video:duration]")?.attr("content")
            ?.toIntOrNull()?.div(60)?.takeIf { it > 0 }

        val recommendations = parseList(document, "#list_videos_related_videos")
            .filter { it.url != encodeUrl(url) }
            .take(20)

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            this.duration = durationMinutes
            this.recommendations = recommendations
        }
    }

    /** Public MP4 URLs carried by a video (or embed) page, best first. */
    private fun extractVideoUrls(html: String): List<String> {
        val urls = mutableListOf<String>()

        // Primary: the KVS player config's single source, e.g.
        // video_url: 'https://www.naralsex.com/get_file/5/<hash>/2000/2350/2350.mp4/'
        // sometimes with a ?v-acctoken=... query, kept intact. The link
        // plays as published; no unscrambling or bypass is involved.
        Regex("""video_(?:alt_)?url\d*\s*:\s*'([^']+\.mp4[^']*)'""")
            .findAll(html)
            .forEach { urls.add(it.groupValues[1]) }

        // Fallback: the JSON-LD contentUrl, then any other get_file MP4
        // that is not the timed download link (&download=true).
        if (urls.isEmpty()) {
            Regex(""""contentUrl"\s*:\s*"([^"]+\.mp4[^"]*)"""")
                .find(html)?.let { urls.add(it.groupValues[1]) }
        }
        if (urls.isEmpty()) {
            Regex("""https://www\.naralsex\.com/get_file/[^"'\s]+\.mp4[^"'\s]*""")
                .findAll(html)
                .map { it.value }
                .filter { !it.contains("download=true") }
                .forEach { urls.add(it) }
        }

        return urls
            .map { it.replace("&amp;", "&").replace("\\/", "/").trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        // The Arabic subtitles are burned into the single MP4, so there
        // is no subtitle file to hand over.
        var html = app.get(encodeUrl(data), headers = headers).text
        var urls = extractVideoUrls(html)

        // Fallback: the public embed page (/embed/<id>) carries the
        // same player config if the video page ever stops doing so.
        if (urls.isEmpty()) {
            val embedUrl = Regex("""https://www\.naralsex\.com/embed/\d+""")
                .find(html)?.value
            if (embedUrl != null) {
                html = app.get(embedUrl, headers = headers).text
                urls = extractVideoUrls(html)
            }
        }

        var found = false
        for (url in urls) {
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} MP4",
                    url = url,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    // One file per film; its height is not stated in
                    // the page, so do not invent one.
                    this.quality = Qualities.Unknown.value
                    this.headers = this@NaralSex.headers
                }
            )
            found = true
        }
        return found
    }
}
