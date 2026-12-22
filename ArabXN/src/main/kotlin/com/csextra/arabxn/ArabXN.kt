package com.csextra.arabxn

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
 * ArabXN provider (18+).
 *
 * Uses only the site's public pages. No age-verification, login, or paywall
 * bypass: if the site gates content in the user's region, pages simply
 * return no results there.
 *
 * Verified against the live site (2026-12-22): a KVS catalogue whose
 * "مترجم" (translated) category carries Arabic subtitles burned into the
 * video itself — confirmed on frames extracted from two sampled films of
 * that category, which show an Arabic dialogue line at the bottom of the
 * picture, and structurally there is no <track> element and no .vtt/.srt
 * file anywhere, so there is no separate subtitle track to extract.
 * Listings are `.list-videos .item` cards, 24 per page, paginated with
 * ?from=<page> (search uses /search/?q=<query>, paginated server-side
 * with from_videos). A film page embeds KVS flashvars: video_url /
 * video_alt_url point at get_file/...mp4 files but obfuscated with the
 * player's public "function/0/" scheme, which [decodeUrl] reverses using
 * the page's own license_code (the same decoding the site's player does
 * in the browser). The file endpoint also expects the session cookie the
 * film page sets, so loadLinks forwards the cookies from its own page
 * request to the player; without them the endpoint answers 410.
 */
class ArabXN : MainAPI() {
    override var mainUrl = "https://arabxn.sex"
    override var name = "ArabXN"
    override val hasMainPage = true
    override var lang = "ar"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        // The site's own translated category first: its films carry
        // Arabic subtitles burned into the video.
        // https://arabxn.sex/categories/سكس-مترجم/
        "$mainUrl/categories/%D8%B3%D9%83%D8%B3-%D9%85%D8%AA%D8%B1%D8%AC%D9%85/" to "مترجم بالعربي",
        "$mainUrl/latest-updates/" to "أحدث الأفلام",
        "$mainUrl/most-popular/" to "الأعلى مشاهدة",
        "$mainUrl/top-rated/" to "الأفضل تقييماً"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Accept-Language" to "ar,en;q=0.8"
    )

    private fun parseItem(element: Element): SearchResponse? {
        val link = element.selectFirst("a[href*=/video/]") ?: return null
        val title = link.attr("title").trim()
            .ifEmpty { element.selectFirst("strong.title")?.text()?.trim() }
            ?.ifEmpty { null } ?: return null
        val href = fixUrl(link.attr("href"))
        // The <img> itself is lazy-loaded; the real poster is in
        // data-original (320x180), with a webp variant in data-webp.
        val poster = element.selectFirst("img")?.let { img ->
            img.attr("data-original")
                .ifEmpty { img.attr("data-webp") }
                .ifEmpty { img.attr("src") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }?.let { fixUrl(it) }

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
        // Listing pagination is ?from=<page>; the pages carry no
        // pagination links, and an out-of-range page just repeats the
        // last one, so a full page (24 cards) is the has-next signal.
        val url = if (page > 1) "${request.data}?from=$page" else request.data
        val document = app.get(url, headers = headers).document
        val items = parseList(document)
        return newHomePageResponse(
            request.name, items,
            hasNext = items.size >= 24 && page < 100
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val document = app.get("$mainUrl/search/?q=$encoded", headers = headers).document
        return parseList(document)
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url, headers = headers).document

        // The first <h1> on the page is the site logo; the film title
        // is the one inside .headline.
        val title = document.selectFirst(".headline h1")?.text()?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")
                ?.trim()?.ifEmpty { null }
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        // Only the film's own details block — bare /categories/ or
        // /tags/ selectors would also swallow the site nav and the
        // tag cloud.
        val details = document.selectFirst(".block-details")
        val categoryTags = details?.select("a[href*=/categories/]")
            ?.map { it.text().trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?: emptyList()
        val filmTags = details?.select("a[href*=/tags/]")
            ?.map { it.text().trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?: emptyList()
        val modelTags = details?.select("a[href*=/models/]")
            ?.map { it.text().trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?: emptyList()
        // Surface the burned-in Arabic subtitles before playback, but
        // only for films the site itself files as translated.
        val translated = (categoryTags + filmTags).any { it.contains("مترجم") }
        val tags = (
            (if (translated) listOf("ترجمة عربية") else emptyList()) +
                categoryTags + modelTags
            ).distinct().take(12)

        // "المدة: 31:51" is the first <em> of the details block.
        val duration = details?.selectFirst(".item em")?.text()?.trim()
            ?.split(":")?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?.let { parts ->
                when (parts.size) {
                    3 -> parts[0] * 60 + parts[1]
                    2 -> parts[0]
                    else -> null
                }
            }

        val recommendations = parseList(document).filter { it.url != url }.take(20)

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.tags = tags
            this.duration = duration
            this.recommendations = recommendations
        }
    }

    /**
     * Reverses the KVS player's public "function/0/" link obfuscation:
     * the first 32 characters of the get_file hash are permuted, and the
     * permutation is derived from the page's license_code. This is the
     * same decoding the site's own player performs in the browser
     * before requesting the file.
     */
    private fun decodeUrl(rawUrl: String, licenseCode: String?): String {
        if (!rawUrl.startsWith("function/0/")) return rawUrl
        val url = rawUrl.removePrefix("function/0/")
        if (licenseCode.isNullOrBlank()) return url
        return try {
            val token = licenseToken(licenseCode)
            val match = Regex("""^(https?://[^/]+/get_file/\d+/)([^/]+)(/.*)$""")
                .find(url) ?: return url
            val hashPart = match.groupValues[2]
            if (hashPart.length < 32 || token.size < 32) return url
            val hash = hashPart.substring(0, 32)
            val indices = (0 until 32).toMutableList()
            var accum = 0
            for (src in 31 downTo 0) {
                accum += token[src]
                val dest = (src + accum) % 32
                val tmp = indices[src]
                indices[src] = indices[dest]
                indices[dest] = tmp
            }
            val decoded = indices.joinToString("") { hash[it].toString() } +
                hashPart.substring(32)
            match.groupValues[1] + decoded + match.groupValues[3]
        } catch (e: Exception) {
            url
        }
    }

    private fun licenseToken(licenseCode: String): List<Int> {
        val code = licenseCode.replace("$", "")
        val values = code.map { it - '0' }
        val modLicense = code.replace('0', '1')
        val center = modLicense.length / 2
        val frontHalf = modLicense.substring(0, center + 1).toLong()
        val backHalf = modLicense.substring(center).toLong()
        val derived = (4 * abs(frontHalf - backHalf)).toString().take(center + 1)
        return derived.flatMapIndexed { index, digit ->
            (0..3).map { offset -> (values[index + offset] + (digit - '0')) % 10 }
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val response = app.get(data, headers = headers)
        val html = response.text
        val licenseCode = Regex("""license_code:\s*'([^']+)'""")
            .find(html)?.groupValues?.get(1)

        // The get_file endpoint expects the session cookie the film
        // page sets (410 without it), so hand the cookies from this
        // very request to the player alongside the link.
        val linkHeaders = if (response.cookies.isNotEmpty()) {
            headers + ("Cookie" to response.cookies.entries
                .joinToString("; ") { "${it.key}=${it.value}" })
        } else {
            headers
        }

        // KVS flashvars: video_url / video_alt_url / video_alt_url2...
        // each with a matching <key>_text quality label ("480p",
        // "720p"). Entries without /get_file/ (e.g. a redirect back to
        // the film page) are not files and are skipped. The Arabic
        // subtitles are burned into these MP4s, so there is no
        // subtitle file to hand over.
        val sources = Regex("""(video_(?:alt_)?url\d*):\s*'([^']+)'""")
            .findAll(html)
            .mapNotNull { match ->
                val key = match.groupValues[1]
                val rawUrl = match.groupValues[2]
                if (!rawUrl.contains("/get_file/")) return@mapNotNull null
                val label = Regex("""${Regex.escape(key)}_text:\s*'([^']+)'""")
                    .find(html)?.groupValues?.get(1)?.trim()
                val quality = label?.let {
                    Regex("""(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull()
                } ?: Regex("""_(\d+)p\.mp4""").find(rawUrl)
                    ?.groupValues?.get(1)?.toIntOrNull()
                Triple(decodeUrl(rawUrl, licenseCode), label, quality)
            }
            .distinctBy { it.first }
            .sortedByDescending { it.third ?: 0 }
            .toList()

        var found = false
        for ((url, label, quality) in sources) {
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} ${label ?: quality?.let { "${it}p" } ?: "MP4"}",
                    url = url,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = data
                    this.quality = quality ?: Qualities.Unknown.value
                    this.headers = linkHeaders
                }
            )
            found = true
        }
        return found
    }
}
