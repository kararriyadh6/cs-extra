package com.csextra.pornhub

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
import org.jsoup.nodes.Element
import java.net.URLEncoder

/**
 * PornHub provider (18+).
 *
 * Uses only the site's public pages. No age-verification, login, or paywall
 * bypass: if the site gates content in the user's region, pages simply
 * return no results there.
 */
class PornHub : MainAPI() {
    override var mainUrl = "https://www.pornhub.com"
    override var name = "PornHub"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        "$mainUrl/video" to "Latest",
        "$mainUrl/video?o=mv" to "Most Viewed",
        "$mainUrl/video?o=tr" to "Top Rated",
        "$mainUrl/video?o=ht" to "Hottest"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    private fun parseItem(element: Element): SearchResponse? {
        // Search results mark the title link with class "thumbnailTitle", but
        // the /video listing pages (main page sections) use a plain link
        // inside div.title instead — accept both, plus any view_video link
        // with text as a last resort.
        val titleLink = element.selectFirst("a.thumbnailTitle")
            ?: element.selectFirst("div.title a[href*=view_video.php]")
            ?: element.select("a[href*=view_video.php]")
                .firstOrNull { it.text().isNotBlank() }
            ?: return null
        val title = titleLink.text().trim().ifEmpty { return null }
        val href = fixUrl(titleLink.attr("href"))
        if (!href.contains("view_video.php")) return null
        val poster = element.selectFirst("img.videoThumb")?.let { img ->
            img.attr("src").ifEmpty { img.attr("data-path") }
        }?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    private fun parseList(html: org.jsoup.nodes.Document): List<SearchResponse> {
        return html.select("li[data-video-vkey]")
            .mapNotNull { parseItem(it) }
            .distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val separator = if (request.data.contains("?")) "&" else "?"
        val url = if (page > 1) "${request.data}${separator}page=$page" else request.data
        val document = app.get(url, headers = headers).document
        return newHomePageResponse(request.name, parseList(document), hasNext = page < 50)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val document = app.get("$mainUrl/video/search?search=$encoded", headers = headers).document
        return parseList(document)
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url, headers = headers).document

        val title = document.selectFirst("h1")?.text()?.trim()
            ?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")
                ?.substringBefore(" - PornHub")?.trim()
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        val tags = document.select("a[href*=/categories/]")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)

        val recommendations = parseList(document).filter { it.url != url }.take(20)

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.tags = tags
            this.recommendations = recommendations
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val html = app.get(data, headers = headers).text

        // The player config embeds a "mediaDefinitions" JSON array with one
        // object per format/quality, each carrying a direct videoUrl.
        // HLS entries contain a nested "segmentFormats" object, so a flat
        // \{[^{}]*\} object regex silently skips every playable HLS entry
        // and only matches the trailing "remote" mp4 entry, whose
        // /video/get_media URL returns JSON, not video — that was the
        // "No Links Found / Source error" bug. Match the
        // format/videoUrl/quality triple directly instead, and never emit
        // the get_media endpoint as a playable link.
        val definitionsStart = html.indexOf("\"mediaDefinitions\"")
        if (definitionsStart < 0) return false
        val segment = html.substring(definitionsStart, minOf(html.length, definitionsStart + 30000))

        var found = false
        val seen = mutableSetOf<String>()

        suspend fun emit(rawUrl: String, format: String?, quality: Int?) {
            val url = rawUrl.replace("\\/", "/").replace("&amp;", "&")
            if (url.isBlank() || url.contains("/video/get_media")) return
            if (!seen.add(url)) return
            val isHls = format.equals("hls", ignoreCase = true) || url.contains(".m3u8")
            if (!isHls && !url.contains(".mp4")) return
            val qualityLabel = quality?.let { "${it}p" } ?: if (isHls) "HLS" else "MP4"
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} $qualityLabel",
                    url = url,
                    type = if (isHls) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = quality ?: Qualities.Unknown.value
                    this.headers = this@PornHub.headers
                }
            )
            found = true
        }

        // Primary: "height":720,...,"format":"hls","videoUrl":"...","quality":"720"
        val entryRegex = Regex(
            "\"height\"\\s*:\\s*(\\d+)[^{}]*?\"format\"\\s*:\\s*\"(\\w+)\"\\s*,\\s*" +
                "\"videoUrl\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"quality\"\\s*:\\s*\"?(\\d+)?"
        )
        for (match in entryRegex.findAll(segment)) {
            val quality = match.groupValues[4].toIntOrNull()
                ?: match.groupValues[1].toIntOrNull()
            emit(match.groupValues[3], match.groupValues[2], quality)
        }

        // Fallback: any direct HLS/MP4 videoUrl in the definitions segment,
        // in case the field order changes.
        if (!found) {
            val urlRegex = Regex("\"videoUrl\"\\s*:\\s*\"([^\"]+\\.(?:m3u8|mp4)[^\"]*)\"")
            for (match in urlRegex.findAll(segment)) {
                val url = match.groupValues[1]
                val quality = Regex("(\\d{3,4})P_").find(url)?.groupValues?.get(1)?.toIntOrNull()
                emit(url, if (url.contains(".m3u8")) "hls" else "mp4", quality)
            }
        }
        return found
    }
}
