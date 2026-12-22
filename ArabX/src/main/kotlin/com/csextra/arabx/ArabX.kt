package com.csextra.arabx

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
import kotlin.math.abs

/**
 * ArabX provider (18+).
 *
 * Uses only the site's public pages. No age-verification, login, or paywall
 * bypass: if the site gates content in the user's region, pages simply
 * return no results there.
 *
 * Verified against the live site (2026-12-22): a KVS catalogue whose
 * "translated" category carries Arabic subtitles burned into the video
 * itself — confirmed on actual extracted frames (Arabic dialogue text at
 * the bottom of the picture, present while someone speaks and absent in
 * pauses), and structurally there is no separate subtitle track: the
 * player flashvars hold a single direct MP4 (video_url, plus
 * video_alt_url* on multi-quality titles) with no <track> element and no
 * .vtt/.srt file anywhere.
 *
 * The flashvars URL is obfuscated as function/0/<get_file URL> and the
 * player unscrambles the first 32 hash characters with the page's
 * license_code before requesting it; the raw URL answers 404. That same
 * public decode is applied here. The decoded get_file URL is bound to
 * the session cookie set by the video page (410 without it), so the
 * cookies from the page request are passed along in the link headers.
 *
 * Listings are `.list-videos .item` cards (24 per page). Pagination is a
 * /<n>/ path suffix on every section, including the category — whose
 * slug must keep its '+' separator (a %20 space answers 403). Search is
 * /search/?q=<query>.
 */
class ArabX : MainAPI() {
    override var mainUrl = "https://www.arabx.tv"
    override var name = "ArabX"
    override val hasMainPage = true
    override var lang = "ar"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        // The site's own translated category first: Arabic subtitles
        // burned into the video. The '+' in the slug is required.
        "$mainUrl/categories/سكس+مترجم/" to "مترجم بالعربي",
        "$mainUrl/latest-updates/" to "الأحدث",
        "$mainUrl/most-popular/" to "الأكثر مشاهدة",
        "$mainUrl/top-rated/" to "الأعلى تقييماً"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Accept-Language" to "ar,en;q=0.8"
    )

    private fun parseItem(element: Element): SearchResponse? {
        val link = element.selectFirst("a[href]") ?: return null
        val href = fixUrl(link.attr("href"))
        // Video pages only; this also drops the screenshots tab items,
        // whose links point at get_file images.
        if (!href.contains("/videos/")) return null
        val title = link.attr("title").trim()
            .ifEmpty { element.selectFirst("strong.title")?.text()?.trim() }
            ?.ifEmpty { null } ?: return null
        // The poster is lazy-loaded: data-original holds the real
        // 320x180 thumb, src may be a placeholder.
        val poster = element.selectFirst("img.thumb")?.let { img ->
            img.attr("data-original").ifEmpty { img.attr("src") }
        }?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    private fun parseList(document: Document): List<SearchResponse> {
        return document.select(".list-videos .item")
            .mapNotNull { parseItem(it) }
            .distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val base = request.data.trimEnd('/')
        val url = if (page > 1) "$base/$page/" else "$base/"
        val document = app.get(url, headers = headers).document
        val items = parseList(document)
        // The highest linked page tells us whether a next page exists.
        // Section pages link /<section>/<n>/ anchors; the category page
        // paginates through AJAX buttons carrying from:<n> instead.
        val linkedPages = document.select(".pagination a").flatMap { anchor ->
            listOfNotNull(
                Regex("""/(\d+)/?$""").find(anchor.attr("href"))
                    ?.groupValues?.get(1)?.toIntOrNull(),
                Regex("""from:(\d+)""").find(anchor.attr("data-parameters"))
                    ?.groupValues?.get(1)?.toIntOrNull()
            )
        }
        val maxPage = linkedPages.maxOrNull() ?: page
        return newHomePageResponse(
            request.name, items,
            hasNext = items.isNotEmpty() && page < maxPage
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val document = app.get("$mainUrl/search/?q=$encoded", headers = headers).document
        return parseList(document)
    }

    override suspend fun load(url: String): LoadResponse? {
        val html = app.get(url, headers = headers).text
        val document = org.jsoup.Jsoup.parse(html, url)

        val title = document.selectFirst("h1")?.text()?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")
                ?.trim()?.ifEmpty { null }
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        val plot = document.selectFirst("meta[property=og:description]")
            ?.attr("content")?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[name=description]")?.attr("content")
                ?.trim()?.ifEmpty { null }

        // Only the video's own details block — a bare /categories/
        // selector would also swallow every category link in the nav.
        val categoryTags = document.select(".block-details a[href*=/categories/]")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)
        // Surface the burned-in Arabic subtitles before playback, but
        // only where the title or its categories actually claim them:
        // not every video on the site is translated.
        val isTranslated = title.contains("مترجم") ||
            categoryTags.any { it.contains("مترجم") } ||
            html.contains("/tags/arabic-translated/") ||
            html.contains("/tags/aflam-motarjama/")
        val tags = if (isTranslated) {
            (listOf("ترجمة عربية") + categoryTags).distinct()
        } else {
            categoryTags
        }

        // JSON-LD carries an ISO-8601 duration, e.g. "PT1H29M13S".
        val durationMinutes = Regex(""""duration"\s*:\s*"PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?"""")
            .find(html)?.let { match ->
                val hours = match.groupValues[1].toIntOrNull() ?: 0
                val minutes = match.groupValues[2].toIntOrNull() ?: 0
                val seconds = match.groupValues[3].toIntOrNull() ?: 0
                (hours * 3600 + minutes * 60 + seconds) / 60
            }?.takeIf { it > 0 }

        val recommendations = parseList(document).filter { it.url != url }.take(20)

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            this.duration = durationMinutes
            this.recommendations = recommendations
        }
    }

    /**
     * The KVS player's public unscramble for function/0/ URLs: the first
     * 32 characters of the get_file hash are permuted by swaps driven by
     * a token derived from the page's license_code. Without it the URL
     * answers 404; with it, 206 video/mp4.
     */
    private fun licenseToken(licenseCode: String): List<Int>? {
        val code = licenseCode.replace("$", "")
        if (code.isEmpty() || !code.all { it.isDigit() }) return null
        val values = code.map { it.digitToInt() }
        val modLicense = code.replace('0', '1')
        val center = modLicense.length / 2
        val frontHalf = modLicense.substring(0, center + 1).toLongOrNull() ?: return null
        val backHalf = modLicense.substring(center).toLongOrNull() ?: return null
        val derived = (4 * abs(frontHalf - backHalf)).toString().take(center + 1)
        val token = mutableListOf<Int>()
        derived.forEachIndexed { index, char ->
            val current = char.digitToInt()
            for (offset in 0 until 4) {
                val value = values.getOrNull(index + offset) ?: return null
                token.add((value + current) % 10)
            }
        }
        return token.takeIf { it.size >= 32 }
    }

    private fun decodeVideoUrl(videoUrl: String, licenseCode: String?): String {
        val url = videoUrl.removePrefix("function/0/")
        if (url == videoUrl || licenseCode.isNullOrBlank()) return url
        val token = licenseToken(licenseCode) ?: return url
        val hashMatch = Regex("""(/get_file/\d+/)([0-9a-fA-F]{32})""").find(url)
            ?: return url
        val hash = hashMatch.groupValues[2]
        val indices = IntArray(32) { it }
        var accum = 0
        for (src in 31 downTo 0) {
            accum += token[src]
            val dest = (src + accum) % 32
            val tmp = indices[src]
            indices[src] = indices[dest]
            indices[dest] = tmp
        }
        val decoded = indices.map { hash[it] }.joinToString("")
        return url.replaceRange(hashMatch.groups[2]!!.range, decoded)
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val response = app.get(data, headers = headers)
        val html = response.text
        // The decoded get_file URL is bound to the session cookie the
        // video page sets (410 without it), so hand the cookies to the
        // player together with the link. The Arabic subtitles are
        // burned into the MP4 itself, so there is no subtitle file to
        // hand over.
        val linkHeaders = if (response.cookies.isNotEmpty()) {
            headers + ("Cookie" to response.cookies.entries
                .joinToString("; ") { "${it.key}=${it.value}" })
        } else {
            headers
        }

        val licenseCode = Regex("""license_code:\s*'([^']*)'""")
            .find(html)?.groupValues?.get(1)

        var found = false
        val seen = mutableSetOf<String>()

        // video_url is the main file; multi-quality titles add
        // video_alt_url, video_alt_url2, ... each optionally labelled
        // by a matching <key>_text (e.g. "720p").
        for (match in Regex("""(video_(?:url|alt_url\d*)):\s*'([^']+)'""").findAll(html)) {
            val key = match.groupValues[1]
            val rawUrl = match.groupValues[2]
            if (!rawUrl.contains("/get_file/")) continue
            val url = decodeVideoUrl(rawUrl, licenseCode)
            if (!seen.add(url)) continue
            val label = Regex("""${key}_text:\s*'([^']*)'""")
                .find(html)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            val quality = label?.let {
                Regex("""(\d{3,4})p""").find(it)?.groupValues?.get(1)?.toIntOrNull()
            }
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = if (label != null) "${this.name} $label" else "${this.name} MP4",
                    url = url,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = data
                    // Only the site's own quality label is trusted; the
                    // single-file titles state no height in the page.
                    this.quality = quality ?: Qualities.Unknown.value
                    this.headers = linkHeaders
                }
            )
            found = true
        }
        return found
    }
}
