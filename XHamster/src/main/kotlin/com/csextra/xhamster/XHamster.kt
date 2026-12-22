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
        // Longest Arabic-subtitled works: the site's own duration filter
        // (min-duration=30, i.e. 30+ minutes), sorted longest first and
        // confirmed Arabic-subtitled the same way as the section above.
        "$mainUrl/best?min-duration=30#longest-arabic" to "الأطول مترجم",
        // Every main site category (389 sections, requested/popular
        // first), each filtered to Arabic-subtitled works the same way.
        "$mainUrl/categories/milf/best#arabic-subs" to "MILF مترجم",
        "$mainUrl/categories/mom/best#arabic-subs" to "Mom مترجم",
        "$mainUrl/categories/asian/best#arabic-subs" to "آسيوي مترجم",
        "$mainUrl/tags/family/best#arabic-subs" to "Family مترجم",
        "$mainUrl/categories/teen/best#arabic-subs" to "مراهقين مترجم",
        "$mainUrl/categories/amateur/best#arabic-subs" to "Amateur مترجم",
        "$mainUrl/categories/mature/best#arabic-subs" to "Mature مترجم",
        "$mainUrl/categories/homemade/best#arabic-subs" to "Homemade مترجم",
        "$mainUrl/categories/anal/best#arabic-subs" to "Anal مترجم",
        "$mainUrl/categories/bbw/best#arabic-subs" to "BBW مترجم",
        "$mainUrl/categories/granny/best#arabic-subs" to "Granny مترجم",
        "$mainUrl/categories/american/best#arabic-subs" to "American مترجم",
        "$mainUrl/categories/lesbian/best#arabic-subs" to "Lesbian مترجم",
        "$mainUrl/categories/creampie/best#arabic-subs" to "Creampie مترجم",
        "$mainUrl/categories/threesome/best#arabic-subs" to "Threesome مترجم",
        "$mainUrl/categories/hardcore/best#arabic-subs" to "Hardcore مترجم",
        "$mainUrl/categories/big-tits/best#arabic-subs" to "Big Tits مترجم",
        "$mainUrl/categories/blonde/best#arabic-subs" to "Blonde مترجم",
        "$mainUrl/categories/old-young/best#arabic-subs" to "Old & Young مترجم",
        "$mainUrl/categories/3d/best#arabic-subs" to "3D مترجم",
        "$mainUrl/categories/behind-the-scenes/best#arabic-subs" to "Behind the Scenes مترجم",
        "$mainUrl/categories/caption/best#arabic-subs" to "Caption مترجم",
        "$mainUrl/categories/cartoon/best#arabic-subs" to "Cartoon مترجم",
        "$mainUrl/categories/close-up/best#arabic-subs" to "Close-up مترجم",
        "$mainUrl/categories/compilation/best#arabic-subs" to "Compilation مترجم",
        "$mainUrl/categories/erotica/best#arabic-subs" to "Erotica مترجم",
        "$mainUrl/categories/funny/best#arabic-subs" to "Funny مترجم",
        "$mainUrl/categories/gonzo/best#arabic-subs" to "Gonzo مترجم",
        "$mainUrl/categories/hentai/best#arabic-subs" to "Hentai مترجم",
        "$mainUrl/categories/interactive/best#arabic-subs" to "Interactive مترجم",
        "$mainUrl/categories/jav/best#arabic-subs" to "JAV مترجم",
        "$mainUrl/categories/pmv/best#arabic-subs" to "PMV مترجم",
        "$mainUrl/categories/pov/best#arabic-subs" to "POV مترجم",
        "$mainUrl/categories/passthrough/best#arabic-subs" to "Passthrough مترجم",
        "$mainUrl/categories/pornstar/best#arabic-subs" to "Pornstar مترجم",
        "$mainUrl/categories/retro/best#arabic-subs" to "Retro مترجم",
        "$mainUrl/categories/show/best#arabic-subs" to "Show مترجم",
        "$mainUrl/categories/softcore/best#arabic-subs" to "Softcore مترجم",
        "$mainUrl/categories/story/best#arabic-subs" to "Story مترجم",
        "$mainUrl/categories/uncensored/best#arabic-subs" to "Uncensored مترجم",
        "$mainUrl/categories/vintage/best#arabic-subs" to "Vintage مترجم",
        "$mainUrl/categories/webcam/best#arabic-subs" to "Webcam مترجم",
        "$mainUrl/categories/69/best#arabic-subs" to "69 مترجم",
        "$mainUrl/categories/anal-masturbation/best#arabic-subs" to "Anal Masturbation مترجم",
        "$mainUrl/categories/ass-licking/best#arabic-subs" to "Ass Licking مترجم",
        "$mainUrl/categories/ass-to-mouth/best#arabic-subs" to "Ass to Mouth مترجم",
        "$mainUrl/categories/blowbang/best#arabic-subs" to "Blowbang مترجم",
        "$mainUrl/categories/blowjob/best#arabic-subs" to "Blowjob مترجم",
        "$mainUrl/categories/brutal-sex/best#arabic-subs" to "Brutal Sex مترجم",
        "$mainUrl/categories/bukkake/best#arabic-subs" to "Bukkake مترجم",
        "$mainUrl/categories/cowgirl/best#arabic-subs" to "Cowgirl مترجم",
        "$mainUrl/categories/cum-swallowing/best#arabic-subs" to "Cum Swallowing مترجم",
        "$mainUrl/categories/cum-in-mouth/best#arabic-subs" to "Cum in Mouth مترجم",
        "$mainUrl/categories/cum-on-feet/best#arabic-subs" to "Cum on Feet مترجم",
        "$mainUrl/categories/cum-on-tits/best#arabic-subs" to "Cum on Tits مترجم",
        "$mainUrl/categories/cumshot/best#arabic-subs" to "Cumshot مترجم",
        "$mainUrl/categories/cumswap/best#arabic-subs" to "Cumswap مترجم",
        "$mainUrl/categories/cunnilingus/best#arabic-subs" to "Cunnilingus مترجم",
        "$mainUrl/categories/deep-throat/best#arabic-subs" to "Deep Throat مترجم",
        "$mainUrl/categories/dirty-talk/best#arabic-subs" to "Dirty Talk مترجم",
        "$mainUrl/categories/doggy-style/best#arabic-subs" to "Doggy Style مترجم",
        "$mainUrl/categories/double-penetration/best#arabic-subs" to "Double Penetration مترجم",
        "$mainUrl/categories/dry-humping/best#arabic-subs" to "Dry Humping مترجم",
        "$mainUrl/categories/eating-pussy/best#arabic-subs" to "Eating Pussy مترجم",
        "$mainUrl/categories/edging/best#arabic-subs" to "Edging مترجم",
        "$mainUrl/categories/extreme-insertion/best#arabic-subs" to "Extreme Insertion مترجم",
        "$mainUrl/categories/face-fuck/best#arabic-subs" to "Face Fuck مترجم",
        "$mainUrl/categories/facesitting/best#arabic-subs" to "Facesitting مترجم",
        "$mainUrl/categories/facial/best#arabic-subs" to "Facial مترجم",
        "$mainUrl/categories/female-masturbation/best#arabic-subs" to "Female Masturbation مترجم",
        "$mainUrl/categories/fingering/best#arabic-subs" to "Fingering مترجم",
        "$mainUrl/categories/fisting/best#arabic-subs" to "Fisting مترجم",
        "$mainUrl/categories/flashing/best#arabic-subs" to "Flashing مترجم",
        "$mainUrl/categories/footjob/best#arabic-subs" to "Footjob مترجم",
        "$mainUrl/categories/foreplay/best#arabic-subs" to "Foreplay مترجم",
        "$mainUrl/categories/gaping/best#arabic-subs" to "Gaping مترجم",
        "$mainUrl/categories/handjob/best#arabic-subs" to "Handjob مترجم",
        "$mainUrl/categories/happy-ending/best#arabic-subs" to "Happy Ending مترجم",
        "$mainUrl/categories/humping/best#arabic-subs" to "Humping مترجم",
        "$mainUrl/categories/kissing/best#arabic-subs" to "Kissing مترجم",
        "$mainUrl/categories/massage/best#arabic-subs" to "Massage مترجم",
        "$mainUrl/categories/missionary/best#arabic-subs" to "Missionary مترجم",
        "$mainUrl/categories/moaning/best#arabic-subs" to "Moaning مترجم",
        "$mainUrl/categories/orgasm/best#arabic-subs" to "Orgasm مترجم",
        "$mainUrl/categories/pegging/best#arabic-subs" to "Pegging مترجم",
        "$mainUrl/categories/prostate-massage/best#arabic-subs" to "Prostate Massage مترجم",
        "$mainUrl/categories/riding/best#arabic-subs" to "Riding مترجم",
        "$mainUrl/categories/rimjob/best#arabic-subs" to "Rimjob مترجم",
        "$mainUrl/categories/rough-anal/best#arabic-subs" to "Rough Anal مترجم",
        "$mainUrl/categories/rough-sex/best#arabic-subs" to "Rough Sex مترجم",
        "$mainUrl/categories/scissoring/best#arabic-subs" to "Scissoring مترجم",
        "$mainUrl/categories/screaming/best#arabic-subs" to "Screaming مترجم",
        "$mainUrl/categories/shaving/best#arabic-subs" to "Shaving مترجم",
        "$mainUrl/categories/squirting/best#arabic-subs" to "Squirting مترجم",
        "$mainUrl/categories/striptease/best#arabic-subs" to "Striptease مترجم",
        "$mainUrl/categories/titty-fucking/best#arabic-subs" to "Titty Fucking مترجم",
        "$mainUrl/categories/twerking/best#arabic-subs" to "Twerking مترجم",
        "$mainUrl/categories/yoga/best#arabic-subs" to "Yoga مترجم",
        "$mainUrl/categories/ahegao/best#arabic-subs" to "Ahegao مترجم",
        "$mainUrl/categories/armpit/best#arabic-subs" to "Armpit مترجم",
        "$mainUrl/categories/bdsm/best#arabic-subs" to "BDSM مترجم",
        "$mainUrl/categories/ballbusting/best#arabic-subs" to "Ballbusting مترجم",
        "$mainUrl/categories/balloon/best#arabic-subs" to "Balloon مترجم",
        "$mainUrl/categories/belly-fetish/best#arabic-subs" to "Belly Fetish مترجم",
        "$mainUrl/categories/body-hair-fetish/best#arabic-subs" to "Body Hair Fetish مترجم",
        "$mainUrl/categories/body-paint/best#arabic-subs" to "Body Paint مترجم",
        "$mainUrl/categories/bondage/best#arabic-subs" to "Bondage مترجم",
        "$mainUrl/categories/cbt/best#arabic-subs" to "CBT مترجم",
        "$mainUrl/categories/cei/best#arabic-subs" to "CEI مترجم",
        "$mainUrl/categories/chastity/best#arabic-subs" to "Chastity مترجم",
        "$mainUrl/categories/condom/best#arabic-subs" to "Condom مترجم",
        "$mainUrl/categories/dogging/best#arabic-subs" to "Dogging مترجم",
        "$mainUrl/categories/domination/best#arabic-subs" to "Domination مترجم",
        "$mainUrl/categories/estim/best#arabic-subs" to "Estim مترجم",
        "$mainUrl/categories/face-fetish/best#arabic-subs" to "Face Fetish مترجم",
        "$mainUrl/categories/farting/best#arabic-subs" to "Farting مترجم",
        "$mainUrl/categories/femdom/best#arabic-subs" to "Femdom مترجم",
        "$mainUrl/categories/fetish/best#arabic-subs" to "Fetish مترجم",
        "$mainUrl/categories/food/best#arabic-subs" to "Food مترجم",
        "$mainUrl/categories/foot-fetish/best#arabic-subs" to "Foot Fetish مترجم",
        "$mainUrl/categories/foot-worship/best#arabic-subs" to "Foot Worship مترجم",
        "$mainUrl/categories/futanari/best#arabic-subs" to "Futanari مترجم",
        "$mainUrl/categories/gokkun/best#arabic-subs" to "Gokkun مترجم",
        "$mainUrl/categories/gyno-fetish/best#arabic-subs" to "Gyno Fetish مترجم",
        "$mainUrl/categories/hand-fetish/best#arabic-subs" to "Hand Fetish مترجم",
        "$mainUrl/categories/hogtied/best#arabic-subs" to "Hogtied مترجم",
        "$mainUrl/categories/human-ashtray/best#arabic-subs" to "Human Ashtray مترجم",
        "$mainUrl/categories/human-furniture/best#arabic-subs" to "Human Furniture مترجم",
        "$mainUrl/categories/humiliation/best#arabic-subs" to "Humiliation مترجم",
        "$mainUrl/categories/kinky/best#arabic-subs" to "Kinky مترجم",
        "$mainUrl/categories/lactating/best#arabic-subs" to "Lactating مترجم",
        "$mainUrl/categories/lezdom/best#arabic-subs" to "Lezdom مترجم",
        "$mainUrl/categories/milk/best#arabic-subs" to "Milk مترجم",
        "$mainUrl/categories/mind-control/best#arabic-subs" to "Mind Control مترجم",
        "$mainUrl/categories/mouth-fetish/best#arabic-subs" to "Mouth Fetish مترجم",
        "$mainUrl/categories/oiled/best#arabic-subs" to "Oiled مترجم",
        "$mainUrl/categories/orgasm-control/best#arabic-subs" to "Orgasm Control مترجم",
        "$mainUrl/categories/pedal-pumping/best#arabic-subs" to "Pedal Pumping مترجم",
        "$mainUrl/categories/pet-play/best#arabic-subs" to "Pet Play مترجم",
        "$mainUrl/categories/pissing/best#arabic-subs" to "Pissing مترجم",
        "$mainUrl/categories/predicament-bondage/best#arabic-subs" to "Predicament Bondage مترجم",
        "$mainUrl/categories/punishment/best#arabic-subs" to "Punishment مترجم",
        "$mainUrl/categories/raceplay/best#arabic-subs" to "Raceplay مترجم",
        "$mainUrl/categories/shibari/best#arabic-subs" to "Shibari مترجم",
        "$mainUrl/categories/sissy/best#arabic-subs" to "Sissy مترجم",
        "$mainUrl/categories/small-penis-encouragement/best#arabic-subs" to "Small Penis Encouragement مترجم",
        "$mainUrl/categories/small-penis-humiliation/best#arabic-subs" to "Small Penis Humiliation مترجم",
        "$mainUrl/categories/smoking/best#arabic-subs" to "Smoking مترجم",
        "$mainUrl/categories/smothering/best#arabic-subs" to "Smothering مترجم",
        "$mainUrl/categories/spanking/best#arabic-subs" to "Spanking مترجم",
        "$mainUrl/categories/spitting/best#arabic-subs" to "Spitting مترجم",
        "$mainUrl/categories/submissive/best#arabic-subs" to "Submissive مترجم",
        "$mainUrl/categories/suspension-bondage/best#arabic-subs" to "Suspension Bondage مترجم",
        "$mainUrl/categories/tape-bondage/best#arabic-subs" to "Tape Bondage مترجم",
        "$mainUrl/categories/tickling/best#arabic-subs" to "Tickling مترجم",
        "$mainUrl/categories/tied-up/best#arabic-subs" to "Tied Up مترجم",
        "$mainUrl/categories/trampling/best#arabic-subs" to "Trampling مترجم",
        "$mainUrl/categories/wax-play/best#arabic-subs" to "Wax Play مترجم",
        "$mainUrl/categories/wedgie/best#arabic-subs" to "Wedgie مترجم",
        "$mainUrl/categories/weird/best#arabic-subs" to "Weird مترجم",
        "$mainUrl/categories/wet-messy/best#arabic-subs" to "Wet and Messy مترجم",
        "$mainUrl/categories/whipping/best#arabic-subs" to "Whipping مترجم",
        "$mainUrl/categories/wrestling/best#arabic-subs" to "Wrestling مترجم",
        "$mainUrl/categories/bisexual/best#arabic-subs" to "Bisexual مترجم",
        "$mainUrl/categories/18-year-old/best#arabic-subs" to "18 Year Old مترجم",
        "$mainUrl/categories/babe/best#arabic-subs" to "Babe مترجم",
        "$mainUrl/categories/cougar/best#arabic-subs" to "Cougar مترجم",
        "$mainUrl/categories/gilf/best#arabic-subs" to "GILF مترجم",
        "$mainUrl/categories/old-man/best#arabic-subs" to "Old man مترجم",
        "$mainUrl/categories/amwf/best#arabic-subs" to "AMWF مترجم",
        "$mainUrl/categories/african/best#arabic-subs" to "African مترجم",
        "$mainUrl/categories/arab/best#arabic-subs" to "Arab مترجم",
        "$mainUrl/categories/black/best#arabic-subs" to "Black مترجم",
        "$mainUrl/categories/desi/best#arabic-subs" to "Desi مترجم",
        "$mainUrl/categories/european/best#arabic-subs" to "European مترجم",
        "$mainUrl/categories/interracial/best#arabic-subs" to "Interracial مترجم",
        "$mainUrl/categories/jewish/best#arabic-subs" to "Jewish مترجم",
        "$mainUrl/categories/latina/best#arabic-subs" to "Latina مترجم",
        "$mainUrl/categories/mzansi/best#arabic-subs" to "Mzansi مترجم",
        "$mainUrl/categories/amputee/best#arabic-subs" to "Amputee مترجم",
        "$mainUrl/categories/ass/best#arabic-subs" to "Ass مترجم",
        "$mainUrl/categories/bbc/best#arabic-subs" to "BBC مترجم",
        "$mainUrl/categories/bwc/best#arabic-subs" to "BWC مترجم",
        "$mainUrl/categories/beauty/best#arabic-subs" to "Beauty مترجم",
        "$mainUrl/categories/big-ass/best#arabic-subs" to "Big Ass مترجم",
        "$mainUrl/categories/big-clit/best#arabic-subs" to "Big Clit مترجم",
        "$mainUrl/categories/big-cock/best#arabic-subs" to "Big Cock مترجم",
        "$mainUrl/categories/big-natural-tits/best#arabic-subs" to "Big Natural Tits مترجم",
        "$mainUrl/categories/big-nipples/best#arabic-subs" to "Big Nipples مترجم",
        "$mainUrl/categories/cameltoe/best#arabic-subs" to "Cameltoe مترجم",
        "$mainUrl/categories/chubby/best#arabic-subs" to "Chubby مترجم",
        "$mainUrl/categories/clit/best#arabic-subs" to "Clit مترجم",
        "$mainUrl/categories/cute/best#arabic-subs" to "Cute مترجم",
        "$mainUrl/categories/exotic/best#arabic-subs" to "Exotic مترجم",
        "$mainUrl/categories/fbb/best#arabic-subs" to "FBB مترجم",
        "$mainUrl/categories/fake-tits/best#arabic-subs" to "Fake Tits مترجم",
        "$mainUrl/categories/flexible/best#arabic-subs" to "Flexible مترجم",
        "$mainUrl/categories/giant/best#arabic-subs" to "Giant مترجم",
        "$mainUrl/categories/giantess/best#arabic-subs" to "Giantess مترجم",
        "$mainUrl/categories/hairy/best#arabic-subs" to "Hairy مترجم",
        "$mainUrl/categories/hermaphrodite/best#arabic-subs" to "Hermaphrodite مترجم",
        "$mainUrl/categories/legs/best#arabic-subs" to "Legs مترجم",
        "$mainUrl/categories/midget/best#arabic-subs" to "Midget مترجم",
        "$mainUrl/categories/monster-cock/best#arabic-subs" to "Monster Cock مترجم",
        "$mainUrl/categories/muscular-woman/best#arabic-subs" to "Muscular Woman مترجم",
        "$mainUrl/categories/nipples/best#arabic-subs" to "Nipples مترجم",
        "$mainUrl/categories/nude/best#arabic-subs" to "Nude مترجم",
        "$mainUrl/categories/pawg/best#arabic-subs" to "PAWG مترجم",
        "$mainUrl/categories/perfect-body/best#arabic-subs" to "Perfect Body مترجم",
        "$mainUrl/categories/petite/best#arabic-subs" to "Petite مترجم",
        "$mainUrl/categories/piercing/best#arabic-subs" to "Piercing مترجم",
        "$mainUrl/categories/pregnant/best#arabic-subs" to "Pregnant مترجم",
        "$mainUrl/categories/puffy-nipples/best#arabic-subs" to "Puffy Nipples مترجم",
        "$mainUrl/categories/pussy/best#arabic-subs" to "Pussy مترجم",
        "$mainUrl/categories/ssbbw/best#arabic-subs" to "SSBBW مترجم",
        "$mainUrl/categories/saggy-tits/best#arabic-subs" to "Saggy Tits مترجم",
        "$mainUrl/categories/skinny/best#arabic-subs" to "Skinny مترجم",
        "$mainUrl/categories/small-tits/best#arabic-subs" to "Small Tits مترجم",
        "$mainUrl/categories/tan-girl/best#arabic-subs" to "Tan Girl مترجم",
        "$mainUrl/categories/tattoo/best#arabic-subs" to "Tattoo مترجم",
        "$mainUrl/categories/tight-pussy/best#arabic-subs" to "Tight Pussy مترجم",
        "$mainUrl/categories/tits/best#arabic-subs" to "Tits مترجم",
        "$mainUrl/categories/brunette/best#arabic-subs" to "Brunette مترجم",
        "$mainUrl/categories/colored-hair/best#arabic-subs" to "Colored Hair مترجم",
        "$mainUrl/categories/long-hair/best#arabic-subs" to "Long Hair مترجم",
        "$mainUrl/categories/redhead/best#arabic-subs" to "Redhead مترجم",
        "$mainUrl/categories/short-hair/best#arabic-subs" to "Short Hair مترجم",
        "$mainUrl/categories/couple/best#arabic-subs" to "Couple مترجم",
        "$mainUrl/categories/foursome/best#arabic-subs" to "Foursome مترجم",
        "$mainUrl/categories/gangbang/best#arabic-subs" to "Gangbang مترجم",
        "$mainUrl/categories/group-sex/best#arabic-subs" to "Group Sex مترجم",
        "$mainUrl/categories/orgy/best#arabic-subs" to "Orgy مترجم",
        "$mainUrl/categories/solo/best#arabic-subs" to "Solo مترجم",
        "$mainUrl/categories/anal-beads/best#arabic-subs" to "Anal Beads مترجم",
        "$mainUrl/categories/ball-gagged/best#arabic-subs" to "Ball Gagged مترجم",
        "$mainUrl/categories/blindfolded/best#arabic-subs" to "Blindfolded مترجم",
        "$mainUrl/categories/butt-plug/best#arabic-subs" to "Butt Plug مترجم",
        "$mainUrl/categories/dildo/best#arabic-subs" to "Dildo مترجم",
        "$mainUrl/categories/double-dildo/best#arabic-subs" to "Double Dildo مترجم",
        "$mainUrl/categories/enema/best#arabic-subs" to "Enema مترجم",
        "$mainUrl/categories/fucking-machine/best#arabic-subs" to "Fucking Machine مترجم",
        "$mainUrl/categories/hitachi/best#arabic-subs" to "Hitachi مترجم",
        "$mainUrl/categories/pussy-pump/best#arabic-subs" to "Pussy Pump مترجم",
        "$mainUrl/categories/sex-toy/best#arabic-subs" to "Sex Toy مترجم",
        "$mainUrl/categories/strapon/best#arabic-subs" to "Strapon مترجم",
        "$mainUrl/categories/sybian/best#arabic-subs" to "Sybian مترجم",
        "$mainUrl/categories/vibrator/best#arabic-subs" to "Vibrator مترجم",
        "$mainUrl/categories/bikini/best#arabic-subs" to "Bikini مترجم",
        "$mainUrl/categories/bodystocking/best#arabic-subs" to "Bodystocking مترجم",
        "$mainUrl/categories/bra/best#arabic-subs" to "Bra مترجم",
        "$mainUrl/categories/fishnet/best#arabic-subs" to "Fishnet مترجم",
        "$mainUrl/categories/glasses/best#arabic-subs" to "Glasses مترجم",
        "$mainUrl/categories/gloves/best#arabic-subs" to "Gloves مترجم",
        "$mainUrl/categories/high-heels/best#arabic-subs" to "High Heels مترجم",
        "$mainUrl/categories/jeans/best#arabic-subs" to "Jeans مترجم",
        "$mainUrl/categories/latex/best#arabic-subs" to "Latex مترجم",
        "$mainUrl/categories/leather/best#arabic-subs" to "Leather مترجم",
        "$mainUrl/categories/leggings/best#arabic-subs" to "Leggings مترجم",
        "$mainUrl/categories/lingerie/best#arabic-subs" to "Lingerie مترجم",
        "$mainUrl/categories/masked/best#arabic-subs" to "Masked مترجم",
        "$mainUrl/categories/nylon/best#arabic-subs" to "Nylon مترجم",
        "$mainUrl/categories/panties/best#arabic-subs" to "Panties مترجم",
        "$mainUrl/categories/pantyhose/best#arabic-subs" to "Pantyhose مترجم",
        "$mainUrl/categories/skirt/best#arabic-subs" to "Skirt مترجم",
        "$mainUrl/categories/socks/best#arabic-subs" to "Socks مترجم",
        "$mainUrl/categories/spandex/best#arabic-subs" to "Spandex مترجم",
        "$mainUrl/categories/stockings/best#arabic-subs" to "Stockings مترجم",
        "$mainUrl/categories/thong/best#arabic-subs" to "Thong مترجم",
        "$mainUrl/categories/uniform/best#arabic-subs" to "Uniform مترجم",
        "$mainUrl/categories/asmr/best#arabic-subs" to "ASMR مترجم",
        "$mainUrl/categories/agent/best#arabic-subs" to "Agent مترجم",
        "$mainUrl/categories/alien/best#arabic-subs" to "Alien مترجم",
        "$mainUrl/categories/audition/best#arabic-subs" to "Audition مترجم",
        "$mainUrl/categories/babysitter/best#arabic-subs" to "Babysitter مترجم",
        "$mainUrl/categories/baddie/best#arabic-subs" to "Baddie مترجم",
        "$mainUrl/categories/birthday/best#arabic-subs" to "Birthday مترجم",
        "$mainUrl/categories/body-swap/best#arabic-subs" to "Body Swap مترجم",
        "$mainUrl/categories/boss/best#arabic-subs" to "Boss مترجم",
        "$mainUrl/categories/bunny/best#arabic-subs" to "Bunny مترجم",
        "$mainUrl/categories/cfnm/best#arabic-subs" to "CFNM مترجم",
        "$mainUrl/categories/cmnf/best#arabic-subs" to "CMNF مترجم",
        "$mainUrl/categories/casting/best#arabic-subs" to "Casting مترجم",
        "$mainUrl/categories/catfight/best#arabic-subs" to "Catfight مترجم",
        "$mainUrl/categories/celebrity/best#arabic-subs" to "Celebrity مترجم",
        "$mainUrl/categories/cheating/best#arabic-subs" to "Cheating مترجم",
        "$mainUrl/categories/cheerleader/best#arabic-subs" to "Cheerleader مترجم",
        "$mainUrl/categories/clown/best#arabic-subs" to "Clown مترجم",
        "$mainUrl/categories/coed/best#arabic-subs" to "Coed مترجم",
        "$mainUrl/categories/comic/best#arabic-subs" to "Comic مترجم",
        "$mainUrl/categories/cook/best#arabic-subs" to "Cook مترجم",
        "$mainUrl/categories/cosplay/best#arabic-subs" to "Cosplay مترجم",
        "$mainUrl/categories/cuckold/best#arabic-subs" to "Cuckold مترجم",
        "$mainUrl/categories/daddy/best#arabic-subs" to "Daddy مترجم",
        "$mainUrl/categories/dance/best#arabic-subs" to "Dance مترجم",
        "$mainUrl/categories/doctor/best#arabic-subs" to "Doctor مترجم",
        "$mainUrl/categories/doll/best#arabic-subs" to "Doll مترجم",
        "$mainUrl/categories/e-girl/best#arabic-subs" to "E-girl مترجم",
        "$mainUrl/categories/emo/best#arabic-subs" to "Emo مترجم",
        "$mainUrl/categories/escort/best#arabic-subs" to "Escort مترجم",
        "$mainUrl/categories/fantasy/best#arabic-subs" to "Fantasy مترجم",
        "$mainUrl/categories/fighting/best#arabic-subs" to "Fighting مترجم",
        "$mainUrl/categories/first-time/best#arabic-subs" to "First Time مترجم",
        "$mainUrl/categories/game/best#arabic-subs" to "Game مترجم",
        "$mainUrl/categories/gamer-girl/best#arabic-subs" to "Gamer Girl مترجم",
        "$mainUrl/categories/ghetto/best#arabic-subs" to "Ghetto مترجم",
        "$mainUrl/categories/girlfriend/best#arabic-subs" to "Girlfriend مترجم",
        "$mainUrl/categories/glory-hole/best#arabic-subs" to "Glory Hole مترجم",
        "$mainUrl/categories/gothic/best#arabic-subs" to "Gothic مترجم",
        "$mainUrl/categories/halloween/best#arabic-subs" to "Halloween مترجم",
        "$mainUrl/categories/horror/best#arabic-subs" to "Horror مترجم",
        "$mainUrl/categories/housewife/best#arabic-subs" to "Housewife مترجم",
        "$mainUrl/categories/interview/best#arabic-subs" to "Interview مترجم",
        "$mainUrl/categories/joi/best#arabic-subs" to "JOI مترجم",
        "$mainUrl/categories/maid/best#arabic-subs" to "Maid مترجم",
        "$mainUrl/categories/medical/best#arabic-subs" to "Medical مترجم",
        "$mainUrl/categories/medieval/best#arabic-subs" to "Medieval مترجم",
        "$mainUrl/categories/military/best#arabic-subs" to "Military مترجم",
        "$mainUrl/categories/mistress/best#arabic-subs" to "Mistress مترجم",
        "$mainUrl/categories/monster/best#arabic-subs" to "Monster مترجم",
        "$mainUrl/categories/morning/best#arabic-subs" to "Morning مترجم",
        "$mainUrl/categories/naughty/best#arabic-subs" to "Naughty مترجم",
        "$mainUrl/categories/neighbor/best#arabic-subs" to "Neighbor مترجم",
        "$mainUrl/categories/nerd/best#arabic-subs" to "Nerd مترجم",
        "$mainUrl/categories/nudist/best#arabic-subs" to "Nudist مترجم",
        "$mainUrl/categories/nun/best#arabic-subs" to "Nun مترجم",
        "$mainUrl/categories/nurse/best#arabic-subs" to "Nurse مترجم",
        "$mainUrl/categories/nympho/best#arabic-subs" to "Nympho مترجم",
        "$mainUrl/categories/parody/best#arabic-subs" to "Parody مترجم",
        "$mainUrl/categories/party/best#arabic-subs" to "Party مترجم",
        "$mainUrl/categories/passionate/best#arabic-subs" to "Passionate مترجم",
        "$mainUrl/categories/pick-up/best#arabic-subs" to "Pick Up مترجم",
        "$mainUrl/categories/plumber/best#arabic-subs" to "Plumber مترجم",
        "$mainUrl/categories/police/best#arabic-subs" to "Police مترجم",
        "$mainUrl/categories/princess/best#arabic-subs" to "Princess مترجم",
        "$mainUrl/categories/public-nudity/best#arabic-subs" to "Public Nudity مترجم",
        "$mainUrl/categories/public-sex/best#arabic-subs" to "Public Sex مترجم",
        "$mainUrl/categories/reverse-gangbang/best#arabic-subs" to "Reverse Gangbang مترجم",
        "$mainUrl/categories/role-play/best#arabic-subs" to "Role Play مترجم",
        "$mainUrl/categories/romantic/best#arabic-subs" to "Romantic مترجم",
        "$mainUrl/categories/secretary/best#arabic-subs" to "Secretary مترجم",
        "$mainUrl/categories/seduce/best#arabic-subs" to "Seduce مترجم",
        "$mainUrl/categories/sex-instruction/best#arabic-subs" to "Sex Instruction مترجم",
        "$mainUrl/categories/slave/best#arabic-subs" to "Slave مترجم",
        "$mainUrl/categories/sport/best#arabic-subs" to "Sport مترجم",
        "$mainUrl/categories/stranger/best#arabic-subs" to "Stranger مترجم",
        "$mainUrl/categories/stuck/best#arabic-subs" to "Stuck مترجم",
        "$mainUrl/categories/student/best#arabic-subs" to "Student مترجم",
        "$mainUrl/categories/superhero/best#arabic-subs" to "Superhero مترجم",
        "$mainUrl/categories/surprise/best#arabic-subs" to "Surprise مترجم",
        "$mainUrl/categories/swingers/best#arabic-subs" to "Swingers مترجم",
        "$mainUrl/categories/taboo/best#arabic-subs" to "Taboo مترجم",
        "$mainUrl/categories/teacher/best#arabic-subs" to "Teacher مترجم",
        "$mainUrl/categories/time-stop/best#arabic-subs" to "Time Stop مترجم",
        "$mainUrl/categories/truth-or-dare/best#arabic-subs" to "Truth or Dare مترجم",
        "$mainUrl/categories/twins/best#arabic-subs" to "Twins مترجم",
        "$mainUrl/categories/upskirt/best#arabic-subs" to "Upskirt مترجم",
        "$mainUrl/categories/valentines-day/best#arabic-subs" to "Valentine's Day مترجم",
        "$mainUrl/categories/vampire/best#arabic-subs" to "Vampire مترجم",
        "$mainUrl/categories/virgin/best#arabic-subs" to "Virgin مترجم",
        "$mainUrl/categories/voyeur/best#arabic-subs" to "Voyeur مترجم",
        "$mainUrl/categories/waitress/best#arabic-subs" to "Waitress مترجم",
        "$mainUrl/categories/wedding/best#arabic-subs" to "Wedding مترجم",
        "$mainUrl/categories/wife/best#arabic-subs" to "Wife مترجم",
        "$mainUrl/categories/wife-sharing/best#arabic-subs" to "Wife Sharing مترجم",
        "$mainUrl/categories/wife-swap/best#arabic-subs" to "Wife Swap مترجم",
        "$mainUrl/categories/xmas/best#arabic-subs" to "Xmas مترجم",
        "$mainUrl/categories/bathroom/best#arabic-subs" to "Bathroom مترجم",
        "$mainUrl/categories/beach/best#arabic-subs" to "Beach مترجم",
        "$mainUrl/categories/bus/best#arabic-subs" to "Bus مترجم",
        "$mainUrl/categories/car/best#arabic-subs" to "Car مترجم",
        "$mainUrl/categories/college/best#arabic-subs" to "College مترجم",
        "$mainUrl/categories/farm/best#arabic-subs" to "Farm مترجم",
        "$mainUrl/categories/fitness/best#arabic-subs" to "Fitness مترجم",
        "$mainUrl/categories/gym/best#arabic-subs" to "Gym مترجم",
        "$mainUrl/categories/hospital/best#arabic-subs" to "Hospital مترجم",
        "$mainUrl/categories/hotel/best#arabic-subs" to "Hotel مترجم",
        "$mainUrl/categories/jungle/best#arabic-subs" to "Jungle مترجم",
        "$mainUrl/categories/kitchen/best#arabic-subs" to "Kitchen مترجم",
        "$mainUrl/categories/office/best#arabic-subs" to "Office مترجم",
        "$mainUrl/categories/outdoor/best#arabic-subs" to "Outdoor مترجم",
        "$mainUrl/categories/pool/best#arabic-subs" to "Pool مترجم",
        "$mainUrl/categories/prison/best#arabic-subs" to "Prison مترجم",
        "$mainUrl/categories/sauna/best#arabic-subs" to "Sauna مترجم",
        "$mainUrl/categories/shower/best#arabic-subs" to "Shower مترجم",
        "$mainUrl/categories/taxi/best#arabic-subs" to "Taxi مترجم",
        "$mainUrl/categories/toilet/best#arabic-subs" to "Toilet مترجم",
        "$mainUrl/categories/train/best#arabic-subs" to "Train مترجم",
        "$mainUrl/categories/underwater/best#arabic-subs" to "Underwater مترجم",
        "$mainUrl/categories/village/best#arabic-subs" to "Village مترجم",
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

    // Listing items carry their duration (seconds) just before the title:
    // {"id":123,"duration":3523,"created":...,"title":"...",...}
    private val itemWithDurationRegex = Regex(
        """\{"id"\s*:\s*\d+\s*,\s*"duration"\s*:\s*(\d+)\s*,\s*"created"\s*:\s*\d+\s*,\s*"title"\s*:\s*"((?:[^"\\]|\\.)*)"\s*,\s*"thumbId"[^}]*?"pageURL"\s*:\s*"([^"]+)"\s*,\s*"thumbURL"\s*:\s*"([^"]*)""""
    )

    private fun parseListWithDuration(html: String): List<Pair<Int, SearchResponse>> {
        return itemWithDurationRegex.findAll(html).mapNotNull { match ->
            val durationSeconds = match.groupValues[1].toIntOrNull()
                ?: return@mapNotNull null
            val title = unescapeJson(match.groupValues[2]).trim()
                .ifEmpty { return@mapNotNull null }
            val href = fixUrl(unescapeJson(match.groupValues[3]))
            if (!href.contains("/videos/")) return@mapNotNull null
            val poster = unescapeJson(match.groupValues[4])
                .takeIf { it.isNotBlank() }?.let { fixUrl(it) }
            durationSeconds to newMovieSearchResponse(title, href, TvType.NSFW) {
                this.posterUrl = poster
            }
        }.distinctBy { it.second.url }.toList()
    }

    // Confirm each candidate on its own video page, in parallel chunks
    // of 8; failures simply drop the item. Order is preserved.
    private suspend fun keepArabicSubtitled(
        candidates: List<SearchResponse>
    ): List<SearchResponse> {
        return candidates.chunked(8).flatMap { chunk ->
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

    // Arabic AI subtitle track as embedded in a video page:
    // "label":"Arabic (auto-generated)","urls":{"vtt":".../sw_ar_1.vtt..."},"lang":"ar"
    private val arabicTrackRegex = Regex(
        """"urls"\s*:\s*\{\s*"vtt"\s*:\s*"[^"]*sw_ar_[^"]*"\s*\}\s*,\s*"lang"\s*:\s*"ar""""
    )

    private fun hasArabicSubtitles(html: String): Boolean =
        arabicTrackRegex.containsMatchIn(html)

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val arabicOnly = request.data.endsWith("#arabic-subs")
        val longestArabic = request.data.endsWith("#longest-arabic")
        // Listing pagination is a /<page> path suffix (e.g. /best/2, /2),
        // inserted before any query string (/best/2?min-duration=30).
        val base = request.data
            .removeSuffix("#arabic-subs")
            .removeSuffix("#longest-arabic")
            .trimEnd('/')
        val url = if (page > 1) {
            val queryStart = base.indexOf('?')
            if (queryStart >= 0) {
                base.substring(0, queryStart) + "/$page" + base.substring(queryStart)
            } else {
                "$base/$page"
            }
        } else {
            base
        }
        var html = app.get(url, headers = headers).text
        if (longestArabic) {
            // 30+ minutes only (the site filter already enforces it; the
            // duration check keeps the threshold if the filter changes),
            // longest first, then Arabic-subtitle confirmation.
            var candidates = parseListWithDuration(html)
                .filter { it.first >= 30 * 60 }
                .sortedByDescending { it.first }
            if (candidates.isEmpty()) {
                // Occasional short interstitial; one plain retry.
                html = app.get(url, headers = headers).text
                candidates = parseListWithDuration(html)
                    .filter { it.first >= 30 * 60 }
                    .sortedByDescending { it.first }
            }
            val items = keepArabicSubtitled(
                candidates.take(32).map { it.second }
            )
            return newHomePageResponse(
                request.name, items,
                hasNext = candidates.isNotEmpty() && page < 50
            )
        }
        var listed = parseList(html)
        if (listed.isEmpty() && base.endsWith("/best")) {
            // The site occasionally serves a short interstitial for
            // /best listings; the plain category listing is the fallback.
            val fallbackBase = base.removeSuffix("/best")
            val fallbackUrl = if (page > 1) "$fallbackBase/$page" else fallbackBase
            listed = parseList(app.get(fallbackUrl, headers = headers).text)
        }
        val items = if (!arabicOnly) {
            listed
        } else {
            // No site filter exists, so confirm each candidate on its own
            // video page.
            keepArabicSubtitled(listed.take(32))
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
