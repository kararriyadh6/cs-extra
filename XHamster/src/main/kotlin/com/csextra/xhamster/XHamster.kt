package com.csextra.xhamster

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.amap
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.fixUrl
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import java.net.URLEncoder

/**
 * xHamster provider (18+).
 *
 * Uses only the site's public pages. No age-verification, login, or paywall
 * bypass: if the site gates content in the user's region, pages simply
 * return no results there.
 *
 * Listing/search pages embed a `window.initials` JSON blob whose thumb
 * objects carry title/pageURL/thumbURL. On the video page the player
 * config's source URLs are encrypted tokens, but the page itself carries
 * a plain HLS preload link (multi-quality .m3u8) and a <noscript> direct
 * MP4 — both public, no decryption or bypass involved.
 */
class XHamster : MainAPI() {
    override var mainUrl = "https://xhamster.com"
    override var name = "xHamster"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        // The site has no subtitle filter (its filters are quality and
        // duration only, and listing data carries no subtitle flag), so
        // this section is built by checking each listed video's page for
        // an Arabic subtitle track and keeping only confirmed ones.
        "$mainUrl/best#arabic-subs" to "ترجمة عربية",
        "$mainUrl/" to "Latest",
        "$mainUrl/best" to "Best",
        "$mainUrl/best/monthly" to "Best Monthly"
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

    private val itemRegex = Regex(
        """"title"\s*:\s*"((?:[^"\\]|\\.)*)"\s*,\s*"thumbId"[^}]*?"pageURL"\s*:\s*"([^"]+)"\s*,\s*"thumbURL"\s*:\s*"([^"]*)""""
    )

    private fun parseList(html: String): List<SearchResponse> {
        return itemRegex.findAll(html).mapNotNull { match ->
            val title = unescapeJson(match.groupValues[1]).trim().ifEmpty { return@mapNotNull null }
            val href = fixUrl(unescapeJson(match.groupValues[2]))
            if (!href.contains("/videos/")) return@mapNotNull null
            val poster = unescapeJson(match.groupValues[3])
                .takeIf { it.isNotBlank() }?.let { fixUrl(it) }
            newMovieSearchResponse(title, href, TvType.NSFW) {
                this.posterUrl = poster
            }
        }.distinctBy { it.url }.toList()
    }

    // Arabic AI subtitle track as embedded in a video page:
    // "label":"Arabic (auto-generated)","urls":{"vtt":".../sw_ar_1.vtt..."},"lang":"ar"
    private val arabicTrackRegex = Regex(
        """"urls"\s*:\s*\{\s*"vtt"\s*:\s*"[^"]*sw_ar_[^"]*"\s*\}\s*,\s*"lang"\s*:\s*"ar""""
    )

    private fun hasArabicSubtitles(html: String): Boolean =
        arabicTrackRegex.containsMatchIn(html)

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val arabicOnly = request.data.endsWith("#arabic-subs")
        // Listing pagination is a /<page> path suffix (e.g. /best/2, /2).
        val base = request.data.removeSuffix("#arabic-subs").trimEnd('/')
        val url = if (page > 1) "$base/$page" else base
        val html = app.get(url, headers = headers).text
        val listed = parseList(html)
        val items = if (!arabicOnly) {
            listed
        } else {
            // No site filter exists, so confirm each candidate on its own
            // video page. Checked in parallel chunks of 8 to stay fast
            // without flooding the site; failures simply drop the item.
            listed.take(32).chunked(8).flatMap { chunk ->
                chunk.amap { item ->
                    val confirmed = try {
                        hasArabicSubtitles(app.get(item.url, headers = headers).text)
                    } catch (e: Exception) {
                        false
                    }
                    if (confirmed) item else null
                }
            }.filterNotNull()
        }
        return newHomePageResponse(
            request.name, items,
            hasNext = listed.isNotEmpty() && page < 50
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val html = app.get("$mainUrl/search/$encoded", headers = headers).text
        return parseList(html)
    }

    override suspend fun load(url: String): LoadResponse? {
        val html = app.get(url, headers = headers).text
        val document = org.jsoup.Jsoup.parse(html, url)

        val title = document.selectFirst("h1")?.text()?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")
                ?.substringBefore(" - xHamster")?.trim()?.ifEmpty { null }
            ?: Regex(""""videoInfo"\s*:\s*\{[^}]*?"title"\s*:\s*"((?:[^"\\]|\\.)*)"""")
                .find(html)?.groupValues?.get(1)?.let { unescapeJson(it).trim() }
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }
            ?: Regex(""""thumbUrl"\s*:\s*"([^"]+)"""").find(html)
                ?.groupValues?.get(1)?.let { fixUrl(unescapeJson(it)) }

        val categoryTags = document.select("a[href*=/categories/]")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)
        // Surface Arabic-subtitle availability before playback, not only
        // inside the player.
        val tags = if (hasArabicSubtitles(html)) {
            listOf("ترجمة عربية") + categoryTags
        } else {
            categoryTags
        }

        val recommendations = parseList(html).filter { it.url != url }.take(20)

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
        var found = false
        val seen = mutableSetOf<String>()

        // AI subtitle tracks embedded in the page:
        // "subtitles":{"tracks":[{"label":"Arabic (auto-generated)",
        // "urls":{"vtt":"https://.../sw_ar_1.vtt..."},"lang":"ar",
        // "isOriginal":false}, ...]} — Arabic first, then English,
        // then the original track, then the rest.
        val trackRegex = Regex(
            """"label"\s*:\s*"([^"]*)"\s*,\s*"urls"\s*:\s*\{\s*"vtt"\s*:\s*"([^"]+)"\s*\}\s*,\s*"lang"\s*:\s*"([^"]*)"\s*,\s*"isOriginal"\s*:\s*(true|false)"""
        )
        val tracks = trackRegex.findAll(html).map { match ->
            Triple(
                unescapeJson(match.groupValues[1]).trim(),
                unescapeJson(match.groupValues[2]),
                match.groupValues[3].trim().lowercase() to (match.groupValues[4] == "true")
            )
        }.filter { it.second.isNotBlank() }
            .distinctBy { it.third.first }
            .sortedWith(
                compareBy(
                    { track ->
                        when {
                            track.third.first == "ar" -> 0
                            track.third.first == "en" -> 1
                            track.third.second -> 2
                            else -> 3
                        }
                    },
                    { it.first }
                )
            )
        for ((label, vttUrl, langInfo) in tracks) {
            val lang = langInfo.first
            val name = when {
                label.isNotEmpty() -> label
                lang.isNotEmpty() -> lang
                else -> "Subtitles"
            }
            subtitleCallback.invoke(
                newSubtitleFile(name, vttUrl) {
                    this.headers = this@XHamster.headers
                }
            )
        }

        // Multi-quality HLS playlist carried as a preload link in the page.
        val hlsUrl = Regex("href=\"([^\"]+\\.m3u8[^\"]*)\"")
            .find(html)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.let { unescapeJson(it) }
        if (!hlsUrl.isNullOrBlank() && seen.add(hlsUrl)) {
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} HLS",
                    url = hlsUrl,
                    type = ExtractorLinkType.M3U8
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = Qualities.Unknown.value
                    this.headers = this@XHamster.headers
                }
            )
            found = true
        }

        // Direct MP4 from the <noscript> player (single signed quality,
        // named in the file name, e.g. 480p.h264.mp4).
        val mp4Url = Regex("<noscript>\\s*<video[^>]*src=\"([^\"]+)\"")
            .find(html)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.let { unescapeJson(it) }
        if (!mp4Url.isNullOrBlank() && seen.add(mp4Url)) {
            val quality = Regex("""(\d+)p\.""").find(mp4Url)
                ?.groupValues?.get(1)?.toIntOrNull()
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} ${quality?.let { "${it}p" } ?: "MP4"}",
                    url = mp4Url,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = quality ?: Qualities.Unknown.value
                    this.headers = this@XHamster.headers
                }
            )
            found = true
        }
        return found
    }
}
