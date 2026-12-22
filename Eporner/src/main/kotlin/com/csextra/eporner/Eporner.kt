package com.csextra.eporner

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
 * Eporner provider (18+).
 *
 * Uses only the site's public pages and the same public player endpoint
 * its own web player calls. No age-verification, login, or paywall
 * bypass: the site's download links redirect to a login page, so they
 * are deliberately not used; playback links come from the public
 * player config instead. If the site gates content in the user's
 * region, pages simply return no results there.
 *
 * Verified against live public pages (2026-12-22):
 * - Listing/search pages carry `div.mb` cards (title link in `p.mbtit`,
 *   poster `img`, quality badge in `.mvhdico span`, e.g. "4K (2160p)",
 *   "2K (1440p)", "1080p"). Pagination is a `/<page>/` path suffix
 *   (e.g. /cat/4k-porn/2/, /best-videos/2/, /top-rated/2/); the
 *   Most Viewed list is a single page with no pagination.
 * - The site's 4K category (/cat/4k-porn/) mixes true 2160p with
 *   1440p items, so the 4K section keeps only cards whose own badge
 *   says 2160p. A sampled 2160p-badged video was confirmed end to end:
 *   the player endpoint listed a 2160p MP4 (HEAD 200, video/mp4) and
 *   its HLS master playlist carried a 3840x2160 rendition, while a
 *   sampled 1080p-badged video topped out at 1080p in both.
 * - /cat/all/ is the site's "Weekly Top", not newest, so Latest uses
 *   the site's public API v2 search with order=latest.
 * - The video page embeds `EP.video.player.vid` and
 *   `EP.video.player.hash`; the web player then GETs
 *   /xhr/video/<vid>?hash=<transformed>&domain=... which returns JSON
 *   with `sources.mp4` keyed by real quality label (labelShort
 *   "2160p".."240p", direct MP4 src) and `sources.hls.auto.src`
 *   (multi-quality master playlist). The hash transform (each 8 hex
 *   chars parsed base-16, re-encoded base-36, concatenated) is the
 *   one in the site's own public player script.
 */
class Eporner : MainAPI() {
    override var mainUrl = "https://www.eporner.com"
    override var name = "Eporner"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        // Site 4K category, filtered to cards badged 2160p (the
        // category also contains 1440p items — see class doc).
        "$mainUrl/cat/4k-porn#only-2160" to "4K",
        "$mainUrl#latest-api" to "Latest",
        "$mainUrl/best-videos" to "Best",
        "$mainUrl/top-rated" to "Top Rated",
        "$mainUrl/most-viewed" to "Most Viewed"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    private fun unescapeJson(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    'n' -> { out.append('\n'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    'r' -> { out.append('\r'); i += 2 }
                    'u' -> {
                        val hex = value.substring(i + 2, minOf(i + 6, value.length))
                        val code = hex.toIntOrNull(16)
                        if (code != null && hex.length == 4) {
                            out.append(code.toChar()); i += 6
                        } else {
                            out.append(next); i += 2
                        }
                    }
                    else -> { out.append(next); i += 2 }
                }
            } else {
                out.append(c); i += 1
            }
        }
        return out.toString()
    }

    /** Quality badge text of a card, e.g. "4K (2160p)" / "1080p". */
    private fun badgeOf(element: Element): String =
        element.selectFirst(".mvhdico span")?.text()?.trim().orEmpty()

    private fun parseItem(element: Element): SearchResponse? {
        val titleLink = element.selectFirst("p.mbtit a[href*=/video-]")
            ?: element.selectFirst("a[href*=/video-]")
            ?: return null
        val title = titleLink.text().trim()
            .ifEmpty { titleLink.attr("title").trim() }
            .ifEmpty { return null }
        val href = fixUrl(titleLink.attr("href"))
        if (!href.contains("/video-")) return null
        val poster = element.selectFirst("img")?.let { img ->
            img.attr("data-src").ifEmpty { img.attr("src") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?.let { fixUrl(it) }

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    private fun parseList(document: Document, only2160: Boolean = false): List<SearchResponse> {
        return document.select("div.mb")
            .filter { !only2160 || badgeOf(it).contains("2160") }
            .mapNotNull { parseItem(it) }
            .distinctBy { it.url }
    }

    /**
     * Latest via the site's public API v2 (order=latest), because the
     * HTML category index is a weekly-top list, not newest-first.
     * Response videos carry title/url/default_thumb.src.
     */
    private suspend fun latestFromApi(page: Int): List<SearchResponse> {
        val url = "$mainUrl/api/v2/video/search/?query=all&per_page=30&page=$page" +
            "&thumbsize=big&order=latest&gay=0&lq=0&format=json"
        val json = app.get(url, headers = headers).text
        val itemRegex = Regex(
            """"title"\s*:\s*"((?:[^"\\]|\\.)*)".*?"url"\s*:\s*"([^"]+)".*?"default_thumb"\s*:\s*\{[^}]*"src"\s*:\s*"([^"]+)"""",
            RegexOption.DOT_MATCHES_ALL
        )
        return itemRegex.findAll(json).mapNotNull { match ->
            val title = unescapeJson(match.groupValues[1]).trim()
                .ifEmpty { return@mapNotNull null }
            val href = fixUrl(unescapeJson(match.groupValues[2]))
            if (!href.contains("/video-")) return@mapNotNull null
            val poster = unescapeJson(match.groupValues[3])
                .takeIf { it.isNotBlank() }?.let { fixUrl(it) }
            newMovieSearchResponse(title, href, TvType.NSFW) {
                this.posterUrl = poster
            }
        }.distinctBy { it.url }.toList()
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        if (request.data.endsWith("#latest-api")) {
            val items = latestFromApi(page)
            return newHomePageResponse(
                request.name, items,
                hasNext = items.isNotEmpty() && page < 50
            )
        }

        val only2160 = request.data.endsWith("#only-2160")
        val base = request.data.removeSuffix("#only-2160").trimEnd('/')
        // Most Viewed is a single top list; it does not paginate
        // (/most-viewed/2/ redirects back to /most-viewed/).
        val singlePage = base.endsWith("/most-viewed")
        if (singlePage && page > 1) {
            return newHomePageResponse(request.name, emptyList(), hasNext = false)
        }
        val url = if (page > 1) "$base/$page/" else "$base/"
        val document = app.get(url, headers = headers).document
        val listed = parseList(document)
        val items = if (only2160) parseList(document, only2160 = true) else listed
        return newHomePageResponse(
            request.name, items,
            hasNext = !singlePage && listed.isNotEmpty() && page < 50
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        // /search/<slug>/ (the site redirects it to its tag/search
        // listing); multi-word queries use a hyphenated slug.
        val slug = URLEncoder.encode(query.trim().replace(Regex("\\s+"), "-"), "UTF-8")
            .replace("+", "%20")
        val document = app.get("$mainUrl/search/$slug/", headers = headers).document
        return parseList(document)
    }

    override suspend fun load(url: String): LoadResponse? {
        val html = app.get(url, headers = headers).text
        val document = org.jsoup.Jsoup.parse(html, url)

        val title = document.selectFirst("meta[property=og:title]")?.attr("content")
            ?.substringBefore(" - EPORNER")?.substringBefore(" | EPORNER")
            ?.trim()?.ifEmpty { null }
            ?: document.selectFirst("h1")?.ownText()?.trim()?.ifEmpty { null }
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        val plot = document.selectFirst("meta[property=og:description]")?.attr("content")
            ?.trim()?.ifEmpty { null }

        val tags = document.select("a.vit-category, a.vit-tag")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)

        // h1 carries a length span like "34min".
        val duration = document.selectFirst("h1 .vid-length")?.text()
            ?.let { Regex("""(\d+)\s*min""").find(it)?.groupValues?.get(1)?.toIntOrNull() }

        val recommendations = parseList(document).filter { it.url != url }.take(20)

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            this.duration = duration
            this.recommendations = recommendations
        }
    }

    /** Player hash transform from the site's own public player script. */
    private fun transformHash(hash: String): String? {
        if (hash.length != 32) return null
        val out = StringBuilder()
        for (i in 0 until 32 step 8) {
            val chunk = hash.substring(i, i + 8).toLongOrNull(16) ?: return null
            out.append(chunk.toString(36))
        }
        return out.toString()
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val html = app.get(data, headers = headers).text
        val vid = Regex("""EP\.video\.player\.vid\s*=\s*'([^']+)'""")
            .find(html)?.groupValues?.get(1) ?: return false
        val hash = Regex("""EP\.video\.player\.hash\s*=\s*'([^']+)'""")
            .find(html)?.groupValues?.get(1)?.let { transformHash(it) } ?: return false

        // Same public endpoint the site's web player calls; it returns
        // the real per-quality MP4 sources plus an HLS master playlist.
        // (The page's /dload/ download links require login and are not
        // used.)
        val xhrUrl = "$mainUrl/xhr/video/$vid?hash=$hash&domain=www.eporner.com" +
            "&pixelRatio=1&playerWidth=1280&playerHeight=720&fallback=false" +
            "&embed=false&supportedFormats=hls,mp4&_=${System.currentTimeMillis()}"
        val json = app.get(
            xhrUrl,
            headers = headers + mapOf(
                "Referer" to data,
                "X-Requested-With" to "XMLHttpRequest"
            )
        ).text

        var found = false
        val seen = mutableSetOf<String>()

        // Adaptive multi-quality HLS master playlist (renditions up to
        // the video's real maximum, e.g. 3840x2160 on 2160p videos).
        val hlsUrl = Regex(
            """"hls"\s*:\s*\{\s*"auto"\s*:\s*\{\s*"src"\s*:\s*"([^"]+)""""
        ).find(json)?.groupValues?.get(1)?.let { unescapeJson(it) }
        if (!hlsUrl.isNullOrBlank() && seen.add(hlsUrl)) {
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} HLS Auto",
                    url = hlsUrl,
                    type = ExtractorLinkType.M3U8
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = Qualities.Unknown.value
                    this.headers = this@Eporner.headers
                }
            )
            found = true
        }

        // Direct MP4 per real quality, highest first. Each entry is
        // labelled by the site itself ("labelShort":"2160p" etc.), so
        // the quality name always matches the actual file.
        val mp4Regex = Regex(
            """"labelShort"\s*:\s*"(\d+)p"\s*,\s*"src"\s*:\s*"([^"]+)""""
        )
        val mp4s = mp4Regex.findAll(json).mapNotNull { match ->
            val quality = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val src = unescapeJson(match.groupValues[2])
            if (src.isBlank()) null else quality to src
        }.distinctBy { it.second }
            .sortedByDescending { it.first }

        for ((quality, src) in mp4s) {
            if (!seen.add(src)) continue
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} ${quality}p",
                    url = src,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = quality
                    this.headers = this@Eporner.headers
                }
            )
            found = true
        }
        return found
    }
}
