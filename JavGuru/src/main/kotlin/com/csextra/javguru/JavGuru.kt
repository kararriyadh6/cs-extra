package com.csextra.javguru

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
 * JavGuru provider (18+).
 *
 * Uses only the site's public pages and the same public player flow its
 * own web player uses. No Cloudflare, age-verification, login, or
 * paywall bypass: if the site gates content in the user's region,
 * pages simply return no results there.
 *
 * Domain verified 2026-12-23: jav.guru is the canonical domain named
 * by independent site-status/review listings; https://jav.guru/
 * answers 200 with canonical link https://jav.guru/ and www redirects
 * to the bare domain. (javguru.com / javguru.biz are different sites
 * and are not used.)
 *
 * Verified against live public pages (2026-12-23):
 * - Listing/search pages carry 24 `div.inside-article` cards (poster
 *   in `.imgg img`, title link in `.grid1 h2 a`, post URL
 *   /<numeric-id>/<slug>/). Pagination is a `/page/<n>/` path suffix
 *   (home, categories, and search `/?s=...` all paginate this way;
 *   page 2 shares no items with page 1).
 * - Sections: Latest = home page; Best =
 *   /category/jav/?orderby=views&order=DESC (the site's own most
 *   viewed ordering; /page/<n>/ keeps the query); English Subs =
 *   /category/english-subbed/ (real category, cards badged "Sub").
 *   The nav's likes-today ordering was not used: its page 2 overlapped
 *   page 1 by 10 of 24 items, so it does not paginate cleanly.
 * - There is deliberately NO 4K section. The site's /category/4k/
 *   badges every card "4K", but sampled items from it resolved to at
 *   most 1920x1080 (one sampled item: 720p on the working server,
 *   another: 1080p); no 2160p rendition was found on any sampled
 *   server, so a 4K section would be mislabelled. Highest verified
 *   quality overall is 1080p.
 * - Search is the WordPress `/?s=<query>` endpoint and works by
 *   product code as well as by words (a code search returned the
 *   matching items).
 * - Detail page: title in `h1`, poster in `.large-screenimg img`,
 *   fields in `.infometa .infoleft` (Code, Release Date, Category,
 *   Tags, Studio, ...), recommendations in `.woo-sc-related-posts li`
 *   (18 items). The page states no duration, so none is reported.
 * - Playback: each `STREAM <XX>` button carries a `data-localize`
 *   token naming an inline variable whose `iframe_url` is base64 for
 *   a same-site /searcho/ gateway page; that page's own script builds
 *   /searcho/?<type>r=<reversed token>, which 302-redirects to the
 *   external embed host. Embed pages that expose a (packed-JS) HLS
 *   master playlist are used: SB, LU, and JK all resolved end to end
 *   (master playlist 200, application/vnd.apple.mpegurl; sampled
 *   English-subbed item: SB up to 1920x1080, LU and JK 1280x720).
 *   Buttons whose embeds expose no playlist (VO redirects to an ad
 *   interstitial, DD's host refused/failed the request, VI's player
 *   is crypto-obfuscated) are skipped automatically. Link quality is
 *   read from the master playlist's own RESOLUTION entries, so the
 *   label always matches the real maximum rendition.
 * - Subtitles: no selectable subtitle tracks exist (sampled master
 *   playlists carry no SUBTITLES renditions; the LU player only loads
 *   an empty .srt placeholder). English-subbed items carry their
 *   English subtitles in the video itself, not as a track, and there
 *   are no Arabic subtitles.
 */
class JavGuru : MainAPI() {
    override var mainUrl = "https://jav.guru"
    override var name = "JavGuru"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.NSFW)

    override val mainPage = mainPageOf(
        "$mainUrl" to "Latest",
        "$mainUrl/category/jav/?orderby=views&order=DESC" to "Best",
        "$mainUrl/category/english-subbed" to "English Subs"
    )

    private val headers = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    private fun parseItem(element: Element): SearchResponse? {
        val titleLink = element.selectFirst(".grid1 h2 a[href]")
            ?: element.selectFirst("h2 a[href]")
            ?: return null
        val title = titleLink.text().trim()
            .ifEmpty { titleLink.attr("title").trim() }
            .ifEmpty { return null }
        val href = fixUrl(titleLink.attr("href"))
        if (!Regex("""/\d+/""").containsMatchIn(href)) return null
        val poster = element.selectFirst(".imgg img, img")?.let { img ->
            img.attr("data-src").ifEmpty { img.attr("src") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?.let { fixUrl(it) }

        return newMovieSearchResponse(title, href, TvType.NSFW) {
            this.posterUrl = poster
        }
    }

    private fun parseList(document: Document): List<SearchResponse> {
        return document.select("div.inside-article")
            .mapNotNull { parseItem(it) }
            .distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        // Pagination is a /page/<n>/ suffix on the path; a query string
        // (Best's orderby) stays after it.
        val base = request.data.substringBefore('?').trimEnd('/')
        val query = request.data.substringAfter('?', "")
        val path = if (page > 1) "$base/page/$page/" else "$base/"
        val url = if (query.isEmpty()) path else "$path?$query"
        val document = app.get(url, headers = headers).document
        val items = parseList(document)
        return newHomePageResponse(
            request.name, items,
            hasNext = items.isNotEmpty() && page < 100
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        // WordPress search; works by product code and by words.
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val document = app.get("$mainUrl/?s=$encoded", headers = headers).document
        return parseList(document)
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url, headers = headers).document

        val title = document.selectFirst("h1")?.text()?.trim()?.ifEmpty { null }
            ?: return null

        val poster = document.selectFirst(".large-screenimg img")?.let { img ->
            img.attr("data-src").ifEmpty { img.attr("src") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
            ?.let { fixUrl(it) }

        val plot = document.selectFirst("meta[name=description]")?.attr("content")
            ?.trim()?.ifEmpty { null }

        // .infometa .infoleft list items are "Label: value/links".
        val infoItems = document.select(".infometa .infoleft ul li")
        fun infoLinks(label: String): List<String> =
            infoItems.firstOrNull {
                it.selectFirst("strong")?.text()?.trim()
                    ?.removeSuffix(":")?.equals(label, ignoreCase = true) == true
            }?.select("a")?.map { it.text().trim() }
                ?.filter { it.isNotEmpty() } ?: emptyList()

        fun infoText(label: String): String? =
            infoItems.firstOrNull {
                it.selectFirst("strong")?.text()?.trim()
                    ?.removeSuffix(":")?.equals(label, ignoreCase = true) == true
            }?.ownText()?.trim()?.ifEmpty { null }

        val tags = (infoLinks("Category") + infoLinks("Tags"))
            .distinct()
            .take(14)

        val year = infoText("Release Date")
            ?.let { Regex("""(\d{4})""").find(it)?.groupValues?.get(1)?.toIntOrNull() }

        // Recommendations: .woo-sc-related-posts li with a.thumbnail
        // poster and a.related-title title link.
        val recommendations = document.select(".woo-sc-related-posts li")
            .mapNotNull { li ->
                val link = li.selectFirst("a.related-title[href]")
                    ?: li.selectFirst("a.thumbnail[href]")
                    ?: return@mapNotNull null
                val recTitle = li.selectFirst("a.related-title .tits")?.text()?.trim()
                    ?.ifEmpty { null }
                    ?: link.attr("title").trim().ifEmpty { null }
                    ?: return@mapNotNull null
                val href = fixUrl(link.attr("href"))
                if (href == url) return@mapNotNull null
                val recPoster = li.selectFirst("a.thumbnail img, img")?.let { img ->
                    img.attr("data-src").ifEmpty { img.attr("src") }
                }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
                    ?.let { fixUrl(it) }
                newMovieSearchResponse(recTitle, href, TvType.NSFW) {
                    this.posterUrl = recPoster
                }
            }
            .distinctBy { it.url }
            .take(20)

        return newMovieLoadResponse(title, url, TvType.NSFW, url) {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            this.year = year
            this.recommendations = recommendations
        }
    }

    /** Plain base64 decode (no android.util / java.util dependency). */
    private fun base64Decode(value: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val clean = value.filter { it in alphabet || it == '=' }
        if (clean.isEmpty()) return null
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (c in clean) {
            if (c == '=') break
            val v = alphabet.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.append(((buffer shr bits) and 0xFF).toChar())
            }
        }
        return out.toString().ifEmpty { null }
    }

    /**
     * Dean Edwards p,a,c,k,e,d packed-JS unpacker, as used by the
     * embed hosts' player pages to hide the HLS master URL.
     */
    private fun unpackPacked(html: String): String {
        val packedRegex = Regex(
            """eval\(function\(p,a,c,k,e,[dr]\)\{.*?\}\('((?:[^'\\]|\\.)*)',(\d+),(\d+),'((?:[^'\\]|\\.)*)'\.split\('\|'\)""",
            RegexOption.DOT_MATCHES_ALL
        )
        val out = StringBuilder(html)
        for (match in packedRegex.findAll(html)) {
            val payload = match.groupValues[1].replace("\\'", "'").replace("\\\\", "\\")
            val radix = match.groupValues[2].toIntOrNull() ?: continue
            val count = match.groupValues[3].toIntOrNull() ?: continue
            val words = match.groupValues[4].split('|')
            if (radix !in 2..62) continue

            fun encode(num: Int): String {
                val chars = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
                if (num == 0) return "0"
                var n = num
                val sb = StringBuilder()
                while (n > 0) {
                    sb.append(chars[n % radix])
                    n /= radix
                }
                return sb.reverse().toString()
            }

            val dict = HashMap<String, String>()
            for (i in 0 until count) {
                val key = encode(i)
                dict[key] = words.getOrNull(i)?.ifEmpty { key } ?: key
            }
            out.append('\n').append(
                Regex("""\b(\w+)\b""").replace(payload) { m ->
                    dict[m.groupValues[1]] ?: m.groupValues[1]
                }
            )
        }
        return out.toString()
    }

    /**
     * Resolve one STREAM button to its embed page HTML, following the
     * site's own public flow: inline base64 iframe_url -> /searcho/
     * gateway -> /searcho/?<type>r=<reversed token> -> 302 to the
     * external embed host (app.get follows the redirect).
     */
    private suspend fun embedHtml(detailHtml: String, detailUrl: String, token: String): String? {
        val iframeUrl = Regex(
            """(?:var\s+)?${Regex.escape(token)}\s*=\s*\{.*?"iframe_url"\s*:\s*"([^"]+)"""",
            RegexOption.DOT_MATCHES_ALL
        ).find(detailHtml)?.groupValues?.get(1)
            ?.let { base64Decode(it) }
            ?: return null
        if (!iframeUrl.startsWith(mainUrl)) return null

        val gateway = app.get(
            iframeUrl,
            headers = headers + mapOf("Referer" to detailUrl)
        ).text

        val cfg = Regex("""base:\s*'([^']+)',\s*rtype:\s*'([^']+)'""")
            .find(gateway) ?: return null
        val keys = Regex("""keys:\s*\[([^\]]+)\]""").find(gateway)
            ?.groupValues?.get(1)
            ?.let { Regex("""'([^']+)'""").findAll(it).map { k -> k.groupValues[1] }.toList() }
            ?: return null
        val tokenParts = keys.map { key ->
            Regex("""${Regex.escape(key)}="([^"]+)"""")
                .find(gateway)?.groupValues?.get(1)
        }
        if (tokenParts.any { it == null }) return null
        val fullToken = tokenParts.joinToString("") { it ?: "" }
        if (fullToken.isEmpty()) return null

        val realUrl = "${cfg.groupValues[1]}?${cfg.groupValues[2]}r=${fullToken.reversed()}"
        return app.get(
            realUrl,
            headers = headers + mapOf("Referer" to iframeUrl)
        ).text
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val html = app.get(data, headers = headers).text

        // STREAM buttons, best-verified servers first (SB carried the
        // highest rendition in sampling, then LU, then JK). Buttons
        // whose embeds expose no HLS playlist are skipped below.
        val priority = listOf("SB", "LU", "JK")
        val buttons = Regex("""data-localize="([a-z]+)"[^>]*>(STREAM [A-Z]+)<""")
            .findAll(html)
            .map { it.groupValues[1] to it.groupValues[2].removePrefix("STREAM ").trim() }
            .distinctBy { it.second }
            .sortedBy { (_, server) ->
                priority.indexOf(server).let { if (it < 0) priority.size else it }
            }
            .toList()

        var found = false
        val seen = mutableSetOf<String>()

        for ((token, server) in buttons) {
            val embed = runCatching { embedHtml(html, data, token) }.getOrNull()
                ?: continue
            val unpacked = unpackPacked(embed)
            val m3u8 = Regex("""https?://[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*""")
                .find(unpacked)?.value
                ?: continue
            if (!seen.add(m3u8)) continue

            // Real maximum quality from the master playlist itself.
            val maxHeight = runCatching {
                val master = app.get(m3u8, headers = headers).text
                Regex("""RESOLUTION=\d+x(\d+)""").findAll(master)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .maxOrNull()
            }.getOrNull()

            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = if (maxHeight != null) {
                        "${this.name} $server ${maxHeight}p"
                    } else {
                        "${this.name} $server HLS"
                    },
                    url = m3u8,
                    type = ExtractorLinkType.M3U8
                ) {
                    this.referer = "$mainUrl/"
                    this.quality = maxHeight ?: Qualities.Unknown.value
                    this.headers = this@JavGuru.headers
                }
            )
            found = true
        }
        return found
    }
}
