package com.csextra.sexmazag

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
 * SexMazag provider (18+).
 *
 * Uses only the site's public pages. No age-verification, login, or paywall
 * bypass: if the site gates content in the user's region, pages simply
 * return no results there.
 *
 * Verified against the live site (2026-12-22): a WordPress catalogue
 * (~257 films, 24 per page) whose whole library carries Arabic subtitles
 * burned into the video itself — the site states the translation is
 * written on the film, and the player confirms it structurally: each film
 * page embeds a single direct MP4 source with no <track> element and no
 * .vtt/.srt file anywhere, so there is no separate subtitle track to
 * extract. Listings are `article.loop-video` cards; sorting is the
 * site's own ?filter= parameter (latest / most-viewed / popular /
 * longest) and pagination is /page/<n>/, combinable as
 * /page/<n>/?filter=<filter>. Search is the standard WordPress ?s= form.
 */
class SexMazag : MainAPI() {
    override var mainUrl = "https://sexmazag.com"
    override var name = "SexMazag"
    override val hasMainPage = true
    override var lang = "ar"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        // The whole catalogue is Arabic-subtitled (burned in), so the
        // first section is simply the newest films.
        "$mainUrl/?filter=latest" to "مترجم بالعربي",
        "$mainUrl/?filter=most-viewed" to "الأكثر مشاهدة",
        "$mainUrl/?filter=popular" to "الأعلى تقييماً",
        "$mainUrl/?filter=longest" to "الأطول"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Accept-Language" to "ar,en;q=0.8"
    )

    private fun parseItem(element: Element): SearchResponse? {
        val link = element.selectFirst("a[href][title]") ?: return null
        val title = link.attr("title").trim()
            .ifEmpty { element.selectFirst(".entry-header span")?.text()?.trim() }
            ?.ifEmpty { null } ?: return null
        val href = fixUrl(link.attr("href"))
        // Film pages live at the site root; taxonomy pages do not.
        if (!href.startsWith("$mainUrl/")) return null
        val path = href.removePrefix("$mainUrl/").trim('/')
        if (path.isEmpty() || path.contains('/')) return null
        // data-main-thumb is the 640x360 poster; the <img> itself is
        // lazy-loaded (data-src) on most cards.
        val poster = element.attr("data-main-thumb").takeIf { it.isNotBlank() }
            ?.let { fixUrl(it) }
            ?: element.selectFirst("img.video-main-thumb")?.let { img ->
                img.attr("data-src").ifEmpty { img.attr("src") }
            }?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    private fun parseList(document: Document): List<SearchResponse> {
        return document.select("article.loop-video")
            .mapNotNull { parseItem(it) }
            .distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val filter = Regex("""[?&]filter=([a-z-]+)""").find(request.data)
            ?.groupValues?.get(1) ?: "latest"
        val url = if (page > 1) {
            "$mainUrl/page/$page/?filter=$filter"
        } else {
            "$mainUrl/?filter=$filter"
        }
        val document = app.get(url, headers = headers).document
        val items = parseList(document)
        // Pagination links are plain /page/<n>/ anchors; the highest
        // linked page tells us whether a next page exists.
        val maxPage = document.select("a[href*=/page/]")
            .mapNotNull {
                Regex("""/page/(\d+)/""").find(it.attr("href"))
                    ?.groupValues?.get(1)?.toIntOrNull()
            }
            .maxOrNull() ?: page
        return newHomePageResponse(
            request.name, items,
            hasNext = items.isNotEmpty() && page < maxPage
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val document = app.get("$mainUrl/?s=$encoded", headers = headers).document
        return parseList(document)
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url, headers = headers).document

        val title = document.selectFirst("h1")?.text()?.trim()?.ifEmpty { null }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")
                ?.substringBefore(" |")?.trim()?.ifEmpty { null }
            ?: return null

        val poster = document.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.isNotBlank() }?.let { fixUrl(it) }

        val plot = document.selectFirst(".video-description")?.text()?.trim()
            ?.ifEmpty { null }
            ?: document.selectFirst("meta[name=description]")?.attr("content")
                ?.trim()?.ifEmpty { null }

        // Only the film's own category block — a bare /category/ selector
        // would also swallow every category link in the site nav.
        val categoryTags = document.select(".zz-cats a")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)
        val actorTags = document.select("a[href*=/actor/]")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(6)
        // Surface the burned-in Arabic subtitles before playback.
        val tags = (listOf("ترجمة عربية") + categoryTags + actorTags).distinct()

        val recommendations = parseList(document).filter { it.url != url }.take(20)

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = plot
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
        // The player is an iframe whose srcdoc attribute carries the whole
        // player document, HTML-escaped. Unescape the entities so the
        // <source> URL is readable; the Arabic subtitles are burned into
        // that single MP4, so there is no subtitle file to hand over.
        val unescaped = html
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

        var found = false
        val seen = mutableSetOf<String>()

        suspend fun emit(rawUrl: String, isHls: Boolean) {
            val url = rawUrl.replace("\\/", "/").trim()
            if (url.isBlank() || !seen.add(url)) return
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = if (isHls) "${this.name} HLS" else "${this.name} MP4",
                    url = url,
                    type = if (isHls) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/"
                    // One file per film; its height is not stated in the
                    // page (the site's quality badge is computed in the
                    // browser from the loaded video), so do not invent one.
                    this.quality = Qualities.Unknown.value
                    this.headers = this@SexMazag.headers
                }
            )
            found = true
        }

        // Primary: the film file itself,
        // https://media.sexmazag.com/films/<id>.mp4 — the related-films
        // previews are films/<id>_preview.mp4 and never match this.
        for (match in Regex("""https://media\.sexmazag\.com/films/\d+\.mp4""")
            .findAll(unescaped)) {
            emit(match.value, isHls = false)
        }

        // Fallback: any player <source>, in case the media host or file
        // naming changes. Preview files are still excluded.
        if (!found) {
            for (match in Regex("""<source[^>]+src="([^"]+\.(?:mp4|m3u8)[^"]*)"""")
                .findAll(unescaped)) {
                val url = match.groupValues[1]
                if (url.contains("_preview")) continue
                emit(url, isHls = url.contains(".m3u8"))
            }
        }
        return found
    }
}
