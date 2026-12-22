package com.csextra.xnxx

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
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URLEncoder

/**
 * XNXX provider (18+).
 *
 * Uses only the site's public pages. No age-verification, login, or paywall
 * bypass: if the site gates content in the user's region, pages simply
 * return no results there.
 *
 * Verified against live public pages (2026-12-22): listing/search pages
 * carry `div.thumb-block` cards linking to `/video-<id>/<slug>`. The video
 * page player config is plain JS calls — `html5player.setVideoHLS(...)`,
 * `setVideoUrlLow/High(...)` (direct MP4) and
 * `html5player.setSubtitles('<default-lang>', [ {"l","n","t","c","f"}, ... ])`
 * with signed WebVTT files (`subtitle_<lang>.vtt`).
 *
 * Subtitle languages: subtitled videos carry a fixed set of 23 tracks
 * (da, de, el, en, es, et, fi, fr, ga, hu, it, ja, lt, lv, mt, nl, no, pt,
 * ro, sv, tr, vi-VN, zh) plus the original language when it is not already
 * in that set. Arabic is therefore present only on Arabic-original videos
 * (confirmed live: default lang "ar", 24 tracks including
 * `subtitle_ar.vtt`, served as text/vtt) — foreign-language videos are
 * NOT translated into Arabic. The Arabic section below only shows videos
 * confirmed to carry an Arabic track.
 */
class XNXX : MainAPI() {
    override var mainUrl = "https://www.xnxx.com"
    override var name = "XNXX"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        // The site has no subtitle filter and listing data carries no
        // subtitle/language flag, so this section takes candidates from
        // the site's own "arabic" search and keeps only videos whose own
        // page confirms an Arabic subtitle track. Yield is low (Arabic
        // tracks exist only on Arabic-original videos), so a page may
        // show only a few items — scrolling loads more candidates.
        "$mainUrl/search/arabic#arabic-subs" to "مترجم بالعربي",
        "$mainUrl/hits" to "Hits",
        "$mainUrl/best" to "Best"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    // "/best" redirects to the latest complete month ("/best/2026-11")
    // and only that month path paginates ("/best/2026-11/1", ...), so the
    // resolved month base is cached from the first Best page fetched.
    private var bestBase: String? = null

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

    private fun parseItem(element: Element): SearchResponse? {
        // Hits/Best cards mark the title link `a.title`; search cards use
        // a plain link with a title attribute inside a <p>. Accept both,
        // then any /video- link carrying text.
        val links = element.select("a[href*=/video-]")
        val titleLink = element.selectFirst("a.title[href*=/video-]")
            ?: links.firstOrNull { it.attr("title").isNotBlank() }
            ?: links.firstOrNull { it.text().isNotBlank() }
            ?: return null
        val title = titleLink.attr("title").trim()
            .ifEmpty { titleLink.text().trim() }
            .ifEmpty { return null }
        val href = fixUrl(titleLink.attr("href"))
        if (!href.contains("/video-")) return null
        val poster = element.selectFirst("img")?.let { img ->
            img.attr("data-src").ifEmpty { img.attr("src") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?.let { fixUrl(it) }
            ?: element.selectFirst("source[data-srcset]")?.attr("data-srcset")
                ?.trim()?.substringBefore(" ")?.substringBefore(",")
                ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    private fun parseList(document: Document): List<SearchResponse> {
        return document.select("div.thumb-block")
            .mapNotNull { parseItem(it) }
            .distinctBy { it.url }
    }

    // The setSubtitles(...) call only — the page also contains an
    // interface-language list mentioning Arabic, which must not count.
    private fun subtitlesSegment(html: String): String {
        val start = html.indexOf("html5player.setSubtitles('")
        if (start < 0) return ""
        val end = html.indexOf("]);", start)
        return if (end < 0) html.substring(start) else html.substring(start, end + 1)
    }

    private fun hasArabicSubtitles(html: String): Boolean =
        Regex(""""l"\s*:\s*"ar"\s*,""").containsMatchIn(subtitlesSegment(html))

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val arabicOnly = request.data.endsWith("#arabic-subs")
        val base = request.data.removeSuffix("#arabic-subs").trimEnd('/')

        // Site pagination is 0-based: the base path is the first page,
        // then /1, /2, ... (e.g. /hits, /hits/1, /search/arabic/1).
        val document: Document
        if (base.endsWith("/best")) {
            if (page <= 1 || bestBase == null) {
                document = app.get(base, headers = headers).document
                val month = Regex("""href="(/best/\d{4}-\d{2})/\d+"""")
                    .find(document.html())?.groupValues?.get(1)
                if (month != null) bestBase = "$mainUrl$month"
                if (page > 1) {
                    val resolved = bestBase
                    return if (resolved != null) {
                        val paged = app.get("$resolved/${page - 1}", headers = headers).document
                        newHomePageResponse(request.name, parseList(paged), hasNext = page < 50)
                    } else {
                        newHomePageResponse(request.name, emptyList(), hasNext = false)
                    }
                }
            } else {
                document = app.get("$bestBase/${page - 1}", headers = headers).document
            }
        } else {
            val url = if (page > 1) "$base/${page - 1}" else base
            document = app.get(url, headers = headers).document
        }

        val listed = parseList(document)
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
        val document = app.get("$mainUrl/search/$encoded", headers = headers).document
        return parseList(document)
    }

    override suspend fun load(url: String): LoadResponse? {
        val html = app.get(url, headers = headers).text
        val document = org.jsoup.Jsoup.parse(html, url)

        val title = document.selectFirst("meta[property=og:title]")?.attr("content")
            ?.substringBefore(" - XNXX")?.trim()?.ifEmpty { null }
            ?: document.selectFirst("title")?.text()
                ?.substringBefore(" - XNXX")?.trim()?.ifEmpty { null }
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }
            ?: Regex("""html5player\.setThumbUrl\('([^']+)'\)""").find(html)
                ?.groupValues?.get(1)?.let { fixUrl(it) }

        val keywordTags = document.select("a.is-keyword")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)
        // Surface Arabic-subtitle availability before playback, not only
        // inside the player.
        val tags = if (hasArabicSubtitles(html)) {
            listOf("ترجمة عربية") + keywordTags
        } else {
            keywordTags
        }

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
        var found = false
        val seen = mutableSetOf<String>()

        // Subtitle tracks from the player config:
        // html5player.setSubtitles('en', [{"l":"da","n":"Danish",
        // "t":"Danske","c":"DK","f":"https://.../subtitle_da.vtt?..."},
        // ...]) — Arabic first, then English, then the default/original
        // language, then the rest.
        val segment = subtitlesSegment(html)
        val defaultLang = Regex("""html5player\.setSubtitles\('([^']*)'""")
            .find(segment)?.groupValues?.get(1)?.trim()?.lowercase()
        val trackRegex = Regex(
            """"l"\s*:\s*"([^"]+)"\s*,\s*"n"\s*:\s*"([^"]*)"\s*,\s*"t"\s*:\s*"[^"]*"\s*,\s*"c"\s*:\s*"[^"]*"\s*,\s*"f"\s*:\s*"([^"]+)""""
        )
        var tracks = trackRegex.findAll(segment).map { match ->
            Triple(
                match.groupValues[1].trim().lowercase(),
                unescapeJson(match.groupValues[2]).trim(),
                unescapeJson(match.groupValues[3])
            )
        }.filter { it.third.isNotBlank() }.toList()
        if (tracks.isEmpty()) {
            // Fallback if the field order changes: language + file only.
            tracks = Regex(""""l"\s*:\s*"([^"]+)"[^{}]*?"f"\s*:\s*"([^"]+)"""")
                .findAll(segment).map { match ->
                    Triple(
                        match.groupValues[1].trim().lowercase(),
                        "",
                        unescapeJson(match.groupValues[2])
                    )
                }.filter { it.third.isNotBlank() }.toList()
        }
        val sortedTracks = tracks.distinctBy { it.first }.sortedWith(
            compareBy(
                { track ->
                    when {
                        track.first == "ar" -> 0
                        track.first == "en" -> 1
                        track.first == defaultLang -> 2
                        else -> 3
                    }
                },
                { it.second.ifEmpty { it.first } }
            )
        )
        for ((lang, label, vttUrl) in sortedTracks) {
            subtitleCallback.invoke(
                newSubtitleFile(label.ifEmpty { lang }, vttUrl) {
                    this.headers = this@XNXX.headers
                }
            )
        }

        // Adaptive multi-quality HLS playlist from the player config.
        val hlsUrl = Regex("""html5player\.setVideoHLS\('([^']+)'\)""")
            .find(html)?.groupValues?.get(1)?.replace("&amp;", "&")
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
                    this.headers = this@XNXX.headers
                }
            )
            found = true
        }

        // Direct MP4s (Low/High are often the same mp4_sd.mp4 file, so
        // duplicates are dropped; the file name carries sd/hd or a
        // numeric quality when present).
        for (function in listOf("setVideoUrlHigh", "setVideoUrlLow")) {
            val mp4Url = Regex("""html5player\.$function\('([^']+)'\)""")
                .find(html)?.groupValues?.get(1)?.replace("&amp;", "&")
            if (mp4Url.isNullOrBlank() || !seen.add(mp4Url)) continue
            val quality = Regex("""(\d{3,4})p""").find(mp4Url)
                ?.groupValues?.get(1)?.toIntOrNull()
            val qualityLabel = quality?.let { "${it}p" }
                ?: when {
                    mp4Url.contains("_hd", ignoreCase = true) -> "HD"
                    mp4Url.contains("_sd", ignoreCase = true) -> "SD"
                    else -> "MP4"
                }
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = "${this.name} $qualityLabel",
                    url = mp4Url,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = quality ?: Qualities.Unknown.value
                    this.headers = this@XNXX.headers
                }
            )
            found = true
        }
        return found
    }
}
