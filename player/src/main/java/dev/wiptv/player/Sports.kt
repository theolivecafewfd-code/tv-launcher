package dev.wiptv.player

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One side of a match. */
data class Side(
    val name: String,
    val shortName: String,
    val logo: String?,
    /** The goals so far (once it has kicked off). */
    val score: String?,
    /** This season's wins, draws and losses, "9-2-1", when ESPN has it. */
    val record: String? = null,
)

/** How many days the Sports page shows: today and the next two. */
const val SPORTS_DAYS = 3

/**
 * A competition the Sports features follow: its name on the cards, ESPN's code for it, and the
 * listings page with its UK TV channels.
 */
enum class Competition(
    val label: String,
    internal val espn: String,
    internal val listingsPage: String,
    /** Whether a listing's competition ("UEFA Champions League League Phase") is this one. */
    internal val listed: (String) -> Boolean,
) {
    PREMIER_LEAGUE(
        "Premier League",
        "eng.1",
        "https://www.live-footballontv.com/live-premier-league-football-on-tv.html",
        { it.trim().equals("Premier League", ignoreCase = true) },
    ),
    CHAMPIONS_LEAGUE(
        "Champions League",
        "uefa.champions",
        "https://www.live-footballontv.com/live-champions-league-football-on-tv.html",
        { it.contains("Champions League", ignoreCase = true) },
    ),
}

/**
 * Runs [load] for every competition at once and puts the results together, so one that doesn't
 * answer doesn't lose the others; fails only if none answer.
 */
private suspend fun <T> everyCompetition(load: suspend (Competition) -> List<T>): List<T> = coroutineScope {
    val results = Competition.entries.map { c ->
        async {
            try {
                Result.success(load(c))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }.awaitAll()
    if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
    results.flatMap { it.getOrDefault(emptyList()) }
}

/** One Premier League or Champions League match from ESPN. */
data class Match(
    val id: String,
    /** Kick-off, in milliseconds since 1970. */
    val kickOff: Long,
    val live: Boolean,
    val finished: Boolean,
    /** Where a live match is: "35'", "HT", "45'+2'". */
    val clock: String,
    val home: Side,
    val away: Side,
    val competition: Competition = Competition.PREMIER_LEAGUE,
) {
    /** The day it kicks off, on the TV's clock. */
    val day: LocalDate get() = Instant.ofEpochMilli(kickOff).atZone(ZoneId.systemDefault()).toLocalDate()

    /** Not started and more than an hour from kick-off (most games have an hour's build-up): too soon to watch. */
    fun notOnYet(now: Long = System.currentTimeMillis()): Boolean = !live && !finished && kickOff - now > NOT_ON_YET_MS
}

/** How long before kick-off a match's channels can be chosen. */
const val NOT_ON_YET_MS = 60 * 60_000L

/** A game on UK TV, from the listings: the teams as written there and the channels showing it. */
class TvListing(val day: LocalDate, val time: String, val teams: String, val channels: List<String>)

/**
 * Which UK channels show each Premier League and Champions League game, from live-footballontv.com's
 * listings pages (public web pages; nothing about the viewer is sent). Saturday 3pm games aren't
 * on UK TV, so they aren't listed. If a page changes or doesn't answer, there's just no listing.
 */
object TvListings {
    /** The day anchors ("2026Nov28"), each game's time, teams and competition, and its channels, in page order. */
    private val TOKEN = Regex(
        "<a id=\"(\\d{4})([A-Z][a-z]{2})(\\d{2})\"|fixture__time\">([^<]*)<|fixture__teams\">([^<]*)<|" +
            "fixture__competition\">([^<]*)<|channel-pill\"[^>]*>([^<]*)<",
    )
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** Every competition's listings together. */
    suspend fun football(): List<TvListing> = everyCompetition { listings(it) }

    suspend fun listings(competition: Competition): List<TvListing> = withContext(Dispatchers.IO) {
        val connection = (URL(competition.listingsPage).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "WIPTVPlayer/${BuildConfig.VERSION_NAME}")
        }
        val html = try {
            if (connection.responseCode !in 200..299) error("Listings answered ${connection.responseCode}")
            connection.inputStream.bufferedReader().readText()
        } finally {
            connection.disconnect()
        }
        parse(html, competition)
    }

    fun parse(html: String, competition: Competition = Competition.PREMIER_LEAGUE): List<TvListing> {
        val found = mutableListOf<TvListing>()
        var day: LocalDate? = null
        var time = ""
        var teams = ""
        var listedAs = ""
        var channels = mutableListOf<String>()
        fun finish() {
            val d = day
            if (d != null && teams.isNotBlank() && competition.listed(listedAs) && channels.isNotEmpty()) {
                found += TvListing(d, time, teams, channels.distinct())
            }
            time = ""
            teams = ""
            listedAs = ""
            channels = mutableListOf()
        }
        for (m in TOKEN.findAll(html)) {
            val g = m.groupValues
            when {
                g[1].isNotEmpty() -> {
                    finish()
                    val month = MONTHS.indexOf(g[2]) + 1
                    day = if (month > 0) runCatching { LocalDate.of(g[1].toInt(), month, g[3].toInt()) }.getOrNull() else null
                }
                g[4].isNotEmpty() -> {
                    finish()
                    time = g[4].trim()
                }
                g[5].isNotEmpty() -> teams = unescape(g[5]).trim()
                g[6].isNotEmpty() -> listedAs = unescape(g[6])
                g[7].isNotEmpty() -> unescape(g[7]).trim().takeIf { it.isNotEmpty() }?.let { channels += it }
            }
        }
        finish()
        return found
    }

    private fun unescape(text: String) =
        text.replace("&amp;", "&").replace("&#039;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&nbsp;", " ")
}

/**
 * Premier League and Champions League fixtures and live scores from ESPN's public scoreboard (no key, nothing about
 * the viewer is sent). It isn't an official feed for apps, so if it stops answering the Sports
 * row just doesn't show.
 */
object Espn {
    private const val SCOREBOARD = "https://site.api.espn.com/apis/site/v2/sports/soccer/%s/scoreboard"

    /** Every competition's matches today and the next [days] - 1 days, in kick-off order. */
    suspend fun football(days: Int = SPORTS_DAYS): List<Match> =
        everyCompetition { matches(it, days) }.sortedBy { it.kickOff }

    /** [competition]'s matches today and the next [days] - 1 days (Irish time), in kick-off order. */
    suspend fun matches(competition: Competition, days: Int = SPORTS_DAYS): List<Match> = withContext(Dispatchers.IO) {
        val scoreboard = SCOREBOARD.format(competition.espn)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val last = today.plusDays((days - 1).toLong())
        // One request a day (ESPN's scoreboard doesn't take a range), then trimmed to local days.
        val events = (0 until days).flatMap { offset ->
            val date = today.plusDays(offset.toLong()).format(DateTimeFormatter.BASIC_ISO_DATE)
            val list = JSONObject(get("$scoreboard?dates=$date")).optJSONArray("events")
            if (list == null) emptyList() else (0 until list.length()).mapNotNull { list.optJSONObject(it) }
        }.distinctBy { it.optString("id") }
        events.mapIndexedNotNull { i, event ->
            val game = event.optJSONArray("competitions")?.optJSONObject(0) ?: return@mapIndexedNotNull null
            val kickOff = parseTime(game.optString("date").ifBlank { event.optString("date") }) ?: return@mapIndexedNotNull null
            val day = Instant.ofEpochMilli(kickOff).atZone(zone).toLocalDate()
            if (day.isBefore(today) || day.isAfter(last)) return@mapIndexedNotNull null
            val status = game.optJSONObject("status")
            val type = status?.optJSONObject("type")
            val state = type?.optString("state").orEmpty()
            val sides = game.optJSONArray("competitors") ?: return@mapIndexedNotNull null
            val list = (0 until sides.length()).mapNotNull { sides.optJSONObject(it) }
            val home = list.firstOrNull { it.optString("homeAway") == "home" } ?: list.getOrNull(0) ?: return@mapIndexedNotNull null
            val away = list.firstOrNull { it.optString("homeAway") == "away" } ?: list.getOrNull(1) ?: return@mapIndexedNotNull null
            val started = state == "in" || state == "post"
            Match(
                id = event.optString("id").ifBlank { "${competition.espn}-$i" },
                kickOff = kickOff,
                live = state == "in",
                finished = state == "post" || type?.optBoolean("completed") == true,
                clock = type?.optString("shortDetail").orEmpty().ifBlank { status?.optString("displayClock").orEmpty() },
                home = side(home, started),
                away = side(away, started),
                competition = competition,
            )
        }.sortedBy { it.kickOff }
    }

    private fun side(item: JSONObject, started: Boolean): Side {
        val team = item.optJSONObject("team") ?: JSONObject()
        val name = team.optString("displayName").ifBlank { team.optString("name") }.ifBlank { "?" }
        return Side(
            name = name,
            shortName = team.optString("shortDisplayName").ifBlank { name },
            logo = team.optString("logo").takeIf { it.startsWith("https://") },
            score = if (started) item.optString("score").takeIf { it.isNotBlank() && it != "null" } else null,
            record = item.optJSONArray("records")?.optJSONObject(0)?.optString("summary")
                ?.takeIf { it.matches(RECORD) },
        )
    }

    private val RECORD = Regex("\\d+-\\d+-\\d+")

    private fun parseTime(text: String): Long? =
        runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmX")).toInstant().toEpochMilli() }.getOrNull()

    private fun get(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "WIPTVPlayer/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode !in 200..299) error("ESPN answered ${connection.responseCode}")
            return connection.inputStream.bufferedReader().readText()
        } finally {
            connection.disconnect()
        }
    }
}

/** The channel you chose for each match, so OK on its card goes straight there next time. */
class SportsPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("sports", Context.MODE_PRIVATE)

    fun pick(matchId: String): Channel? {
        val text = prefs.getString("pick.$matchId", null) ?: return null
        return runCatching {
            val o = JSONObject(text)
            Channel(
                id = o.getLong("id"),
                number = 0,
                name = o.getString("name"),
                logo = o.optString("logo").takeIf { it.startsWith("http") },
                groupId = o.optString("group"),
                guideId = null,
                catchUp = false,
            )
        }.getOrNull()
    }

    /** Saves [channel] for [matchId], and forgets picks for matches no longer in [keep]. */
    fun setPick(matchId: String, channel: Channel, keep: Set<String>) {
        val o = JSONObject().put("id", channel.id).put("name", channel.name).put("logo", channel.logo ?: "").put("group", channel.groupId)
        val edit = prefs.edit().putString("pick.$matchId", o.toString())
        prefs.all.keys.filter { it.startsWith("pick.") && it.removePrefix("pick.") !in keep && it != "pick.$matchId" }.forEach { edit.remove(it) }
        edit.apply()
    }

    /** The Live TV groups you chose to look in for every game (Sports' "Channel groups"). */
    fun groups(): Set<String> = prefs.getStringSet("groups", emptySet())?.toSet() ?: emptySet()

    fun setGroups(ids: Set<String>) {
        prefs.edit().putStringSet("groups", ids.toSet()).apply()
    }
}

/** Your provider's sports channels and what's on them, kept while the player runs. */
class SportsGuide(
    val loadedAt: Long,
    val channels: List<Channel>,
    val programmes: Map<Long, List<Programme>>,
    /** The groups named for the Premier League ("EPL", "Premier League"), where channels are for one game or team. */
    val leagueGroups: Set<String> = emptySet(),
    /** The groups you chose in Sports' "Channel groups": their channels are offered for every game. */
    val chosenGroups: Set<String> = emptySet(),
    /** False while only the channels are known and their guides are still being read. */
    val complete: Boolean = true,
    /**
     * The other channels in the groups looked through, whose guides weren't read (there wasn't
     * room): still offered when the UK listings name them for a game, or they're a club's channel.
     */
    val more: List<Channel> = emptyList(),
)

/** A channel that might show a match, for the list you choose from. */
class ChannelOption(
    val channel: Channel,
    /** What the guide has on it at kick-off. */
    val programme: Programme?,
    /** "Showing this game", "On TV for this game", "Club channel", "Football on", "Your groups" or "Sports channel". */
    val tag: String,
    /** The guide names both teams on it around kick-off. */
    val showing: Boolean,
    /** It's in one of the groups you chose in "Channel groups". */
    val yours: Boolean = false,
)

/** Kept between visits to Home, so coming back doesn't ask ESPN or the provider again at once. */
object SportsCache {
    var matches: List<Match>? = null
    var matchesAt = 0L
    var guide: SportsGuide? = null
    var listings: List<TvListing>? = null
    var listingsAt = 0L

    /** How long the TV listings are kept before they're read again. */
    const val LISTINGS_KEEP_MS = 60 * 60_000L

    /** How long the sports channels' guides are kept before they're read again. */
    const val GUIDE_KEEP_MS = 30 * 60_000L

    /** The most channels whose guides are read (a few at a time), to spare the Fire Stick. */
    private const val MAX_CHANNELS = 150

    /** The most groups looked through for sports channels. */
    private const val MAX_GROUPS = 20

    /**
     * Places kept for the big broadcasters' channels (Sky Sports, TNT and so on), so a lot of
     * Premier League or chosen groups' channels can't crowd them out, and groups kept for ones
     * that aren't Premier League groups (like "UK | Sky Sports").
     */
    private const val BROADCASTER_CHANNELS = 50
    private const val OTHER_GROUPS = 10

    /** The most groups named for a big broadcaster ("UK | Sky Sports") that are always looked through. */
    private const val BROADCASTER_GROUPS = 8

    /**
     * Finds your provider's sports channels without you choosing a group: the Premier League groups
     * first (every channel in them), then the groups named for sport (UK and Irish ones before
     * others) and the channels in them that look like sport (Sky Sports, TNT, Premier Sports,
     * Amazon, DAZN, match and event channels…); then reads the next day or so of each one's guide.
     * The groups you chose ([chosen]) are always looked through, every channel in them, first.
     */
    suspend fun loadGuide(login: Login, chosen: Set<String> = emptySet(), onChannels: (SportsGuide) -> Unit = {}): SportsGuide {
        val all = Xtream.liveGroups(login)
        val yours = all.filter { it.id in chosen }.map { it to SportsChannels.groupScore(it.name) }
        val ranked = all
            .filter { it.id !in chosen }
            .map { it to SportsChannels.groupScore(it.name) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
        // Premier League groups first, but never all the places: the groups named for the big
        // broadcasters ("UK | Sky Sports") always come too, then the other sports groups.
        val (leagueRanked, otherRanked) = ranked.partition { SportsChannels.isLeagueGroup(it.first.name) }
        val leagues = leagueRanked.take(MAX_GROUPS - OTHER_GROUPS)
        val broadcasterGroups = otherRanked.filter { SportsChannels.isBroadcasterGroup(it.first.name) }.take(BROADCASTER_GROUPS)
        val others = otherRanked.filter { it !in broadcasterGroups }.take((MAX_GROUPS - leagues.size - broadcasterGroups.size).coerceAtLeast(0))
        val groups = yours + leagues + broadcasterGroups + others
        val found = mutableListOf<Pair<Channel, Int>>()
        val leagueGroups = mutableSetOf<String>()
        for ((group, groupScore) in groups) {
            val inGroup = try {
                Xtream.liveChannels(login, group.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val sportsGroup = SportsChannels.isSportsGroup(group.name)
            val league = SportsChannels.isLeagueGroup(group.name)
            if (league) leagueGroups += group.id
            val mine = group.id in chosen
            inGroup.forEach { channel ->
                val score = SportsChannels.channelScore(channel.name)
                // In a sports group or one you chose every channel counts; elsewhere only ones
                // named for sport. The Premier League groups' and your groups' channels always make the cut.
                if (score > 0 || sportsGroup || mine) {
                    found += channel to (score + groupScore + (if (league) 100 else 0) + (if (mine) 150 else 0))
                }
            }
        }
        val best = found.distinctBy { it.first.id }.sortedByDescending { it.second }.map { it.first }
        // The big broadcasters' channels always get in, even when the Premier League groups and
        // yours have more channels than there's room for.
        val broadcasters = best
            .filter { it.groupId !in chosen && it.groupId !in leagueGroups && SportsChannels.channelScore(it.name) >= 4 }
            .take(BROADCASTER_CHANNELS)
            .map { it.id }
            .toSet()
        val keep = broadcasters + best.filter { it.id !in broadcasters }.take(MAX_CHANNELS - broadcasters.size).map { it.id }
        val channels = best.filter { it.id in keep }
        val more = best.filter { it.id !in keep }
        // The channels first, so ones named for a game or team show while the guides are read.
        onChannels(SportsGuide(System.currentTimeMillis(), channels, emptyMap(), leagueGroups, chosen, complete = false, more = more))
        val programmes = mutableMapOf<Long, List<Programme>>()
        for (batch in channels.chunked(4)) {
            coroutineScope {
                batch.map { channel ->
                    async {
                        channel.id to try {
                            Xtream.shortGuide(login, channel.id, limit = 30)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            emptyList()
                        }
                    }
                }.awaitAll()
            }.forEach { (id, list) -> programmes[id] = list }
        }
        return SportsGuide(System.currentTimeMillis(), channels, programmes, leagueGroups, chosen, more = more).also { guide = it }
    }

    /** Your provider's Sky Sports News, once found (null: not found), and whose login that was. */
    private var news: Channel? = null
    private var newsFor: Login? = null

    /**
     * Sky Sports News on your provider, for the Sports page's mini player to start on: looked for
     * in the sports groups (UK and Irish first), an HD one preferred. Found once per sign-in.
     */
    suspend fun skySportsNews(login: Login): Channel? {
        if (newsFor == login) return news
        val groups = Xtream.liveGroups(login)
            .map { it to SportsChannels.groupScore(it.name) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(MAX_GROUPS)
        var best: Pair<Channel, Int>? = null
        for ((group, _) in groups) {
            val inGroup = try {
                Xtream.liveChannels(login, group.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            for (channel in inGroup) {
                val score = SportsChannels.newsScore(channel.name)
                if (score > 0 && score > (best?.second ?: 0)) best = channel to score
            }
            // An HD one is good enough to stop looking.
            if ((best?.second ?: 0) >= SportsChannels.NEWS_HD) break
        }
        news = best?.first
        newsFor = login
        return news
    }
}

/** How sporty a group or channel name looks. */
object SportsChannels {
    private val HOME = Regex("(^|[^a-z])(uk|ie|irl|ireland|gb|eng|england)([^a-z]|$)")
    private val BROADCASTERS = listOf(
        "sky sports", "tnt sport", "bt sport", "premier sports", "amazon", "prime video", "dazn",
        "viaplay", "premier league", "mutv", "lfc tv", "lfctv", "chelsea tv", "virgin media",
    )
    private val SPORTY = listOf("sport", "football", "soccer", "match", "event", "bein", "espn", "setanta", "fubo")

    /** Short names that must stand alone ("epl", not the middle of "replay"). */
    private val WORDS = Regex("(^|[^a-z])(epl|ppv|rte)([^a-z]|$)")

    /** A group named for one of the big broadcasters ("UK | Sky Sports", "TNT Sports"), not the league itself. */
    fun isBroadcasterGroup(name: String) = name.lowercase().let { n ->
        !isLeagueGroup(n) && BROADCASTERS.any { it != "premier league" && it in n }
    }

    fun isSportsGroup(name: String) = name.lowercase().let { n ->
        "sport" in n || "football" in n || "event" in n || isLeagueGroup(n) || WORDS.containsMatchIn(n)
    }

    /** A group for the Premier League or Champions League itself ("EPL", "Premier League", "PL Hub", "UCL"). */
    fun isLeagueGroup(name: String) = name.lowercase().let { n ->
        "premier league" in n || "champions league" in n || LEAGUE.containsMatchIn(n)
    }
    private val LEAGUE = Regex("(^|[^a-z])(epl|pl|ucl)([^a-z]|$)")

    /** A group's score: Premier League groups, then sports groups, Irish and UK ones before others; 0 to skip it. */
    fun groupScore(name: String): Int {
        val n = name.lowercase()
        val home = HOME.containsMatchIn(n)
        return when {
            isLeagueGroup(n) -> 8
            isSportsGroup(n) && home -> 4
            isSportsGroup(n) -> 2
            home -> 1
            else -> 0
        }
    }

    /** Sky Sports News: 0 if it isn't, more for HD and then a UK or Irish tag. */
    fun newsScore(name: String): Int {
        val n = SportsMatcher.normalise(name).replace(" sports ", " sport ")
        if (" sky sport news " !in n) return 0
        val hd = listOf(" hd ", " fhd ", " uhd ", " 4k ", " 1080p ").any { it in n }
        return 1 + (if (hd) NEWS_HD - 1 else 0) + (if (HOME.containsMatchIn(n.trim())) 1 else 0)
    }
    const val NEWS_HD = 3

    /** A channel's score: big UK and Irish broadcasters first, then anything sporty; 0 if not sport. */
    fun channelScore(name: String): Int {
        val n = name.lowercase()
        val home = if (HOME.containsMatchIn(n)) 1 else 0
        return when {
            BROADCASTERS.any { it in n } -> 4 + home
            SPORTY.any { it in n } || WORDS.containsMatchIn(n) -> 2 + home
            else -> 0
        }
    }
}

/**
 * Finds the channel showing a match: a programme on one of your sports channels that names both
 * teams and is on around kick-off. Names in guides vary ("Man Utd", "Manchester United"), so each
 * team has a few versions; a programme naming both in its title beats one naming them only in its
 * description, "Live" helps, and highlights or replays don't count.
 */
object SportsMatcher {
    /** The channel most likely to be showing [match], or null. */
    fun channelFor(match: Match, guide: SportsGuide, listing: TvListing? = null): Channel? =
        options(match, guide, listing).firstOrNull { it.showing }?.channel

    /** The UK TV listing for [match]: same day, both teams named. */
    fun listingFor(match: Match, listings: List<TvListing>?): TvListing? {
        val home = aliases(match.home)
        val away = aliases(match.away)
        return listings.orEmpty().firstOrNull { l ->
            val teams = normalise(l.teams)
            l.day == match.day && home.any { it in teams } && away.any { it in teams }
        }
    }

    /** "Sky Sports Main Event" as it might be named by a provider: "sky sport main event", "sky sport pl"… */
    private fun channelKeys(name: String): List<String> {
        val n = normalise(name).replace(" sports ", " sport ")
        return listOf(n, n.replace(" premier league ", " pl ")).distinct()
    }

    /**
     * Whether a provider's channel ([provider], normalised) is the listed one ([listed]): the listed
     * name, then nothing or a quality or country tag (whatever follows that), so "Sky Sports+" isn't
     * every Sky Sports channel and "TNT Sports 1" isn't "TNT Sports 10".
     */
    private fun sameChannel(listed: String, provider: String): Boolean {
        val at = provider.indexOf(listed)
        if (at < 0) return false
        val rest = provider.substring(at + listed.length).trim()
        return rest.isEmpty() || rest.split(' ').first() in TAGS
    }

    private val TAGS = setOf(
        "hd", "fhd", "uhd", "sd", "4k", "8k", "hdr", "hevc", "h265", "h264", "raw", "backup", "alt", "vip", "plus",
        "uk", "ie", "irl", "ireland", "gb", "1080p", "720p", "50fps", "60fps", "fps",
    )

    /**
     * Channels to choose from for [match], best first:
     * - "Showing this game": its guide names both teams around kick-off, or its own name does
     *   (a provider's channel for the one game);
     * - "On TV for this game": the UK listings name it for this game;
     * - "Club channel": a club's own channel (LFC TV, MUTV…), or a Premier League group's channel
     *   named for one of the teams;
     * - "Football on": football is on at kick-off, your groups' channels first;
     * - then the rest of the channels in the groups you chose ("Channel groups"): "Your groups";
     * - "Sports channel": a few of the big UK and Irish sports channels, in case; only while you
     *   haven't chosen any groups.
     */
    fun options(match: Match, guide: SportsGuide, listing: TvListing? = null, others: Int = 8): List<ChannelOption> {
        val home = aliases(match.home)
        val away = aliases(match.away)
        val listed = listing?.channels.orEmpty().flatMap { channelKeys(it) }
        val clubTv = clubChannels(match)
        val showing = mutableListOf<Pair<ChannelOption, Int>>()
        val onTv = mutableListOf<ChannelOption>()
        val team = mutableListOf<ChannelOption>()
        val football = mutableListOf<ChannelOption>()
        val yoursFootball = mutableListOf<ChannelOption>()
        val yours = mutableListOf<ChannelOption>()
        val rest = mutableListOf<ChannelOption>()
        for (channel in guide.channels) {
            val programmes = guide.programmes[channel.id].orEmpty()
            // On around kick-off: starts before it's well under way and runs past the start.
            val around = programmes.filter { p -> p.start <= match.kickOff + 45 * 60_000L && p.end >= match.kickOff + 10 * 60_000L }
            var best: Programme? = null
            var bestScore = 0
            for (p in around) {
                val title = normalise(p.title)
                val all = title + normalise(p.description)
                if (home.none { it in all } || away.none { it in all }) continue
                var score = if (home.any { it in title } && away.any { it in title }) 3 else 1
                if (" live " in title) score += 1
                if (NOT_LIVE.any { it in title }) score -= 3
                if (score > bestScore) {
                    bestScore = score
                    best = p
                }
            }
            val atKickOff = around.firstOrNull { match.kickOff in it.start until it.end } ?: around.firstOrNull()
            val name = normalise(channel.name)
            val inLeagueGroup = channel.groupId in guide.leagueGroups
            val keys = channelKeys(channel.name)
            val mine = channel.groupId in guide.chosenGroups
            val footballOn = atKickOff != null && FOOTBALL.any { it in normalise(atKickOff.title + " " + atKickOff.description) }
            when {
                best != null -> showing += ChannelOption(channel, best, "Showing this game", showing = true, yours = mine) to bestScore
                home.any { it in name } && away.any { it in name } ->
                    showing += ChannelOption(channel, atKickOff, "Showing this game", showing = true, yours = mine) to 5
                listed.any { l -> keys.any { k -> sameChannel(l, k) } } ->
                    onTv += ChannelOption(channel, atKickOff, "On TV for this game", showing = true, yours = mine)
                clubTv.any { it in name } || inLeagueGroup && (home.any { it in name } || away.any { it in name }) ->
                    team += ChannelOption(channel, atKickOff, "Club channel", showing = false, yours = mine)
                mine && footballOn -> yoursFootball += ChannelOption(channel, atKickOff, "Football on", showing = false, yours = true)
                mine -> yours += ChannelOption(channel, atKickOff, "Your groups", showing = false, yours = true)
                footballOn -> football += ChannelOption(channel, atKickOff, "Football on", showing = false)
                SportsChannels.channelScore(channel.name) >= 4 -> rest += ChannelOption(channel, atKickOff, "Sports channel", showing = false)
            }
        }
        // Channels whose guides weren't read: only the ones the listings name, and clubs' own.
        val read = guide.channels.mapTo(HashSet()) { it.id }
        for (channel in guide.more) {
            if (channel.id in read) continue
            val name = normalise(channel.name)
            val keys = channelKeys(channel.name)
            val mine = channel.groupId in guide.chosenGroups
            when {
                listed.any { l -> keys.any { k -> sameChannel(l, k) } } ->
                    onTv += ChannelOption(channel, null, "On TV for this game", showing = true, yours = mine)
                clubTv.any { it in name } -> team += ChannelOption(channel, null, "Club channel", showing = false, yours = mine)
            }
        }
        val fallback = if (guide.chosenGroups.isEmpty()) rest.take(others) else emptyList()
        return showing.sortedByDescending { it.second }.map { it.first } + onTv + team + yoursFootball + football + yours + fallback
    }

    /** The clubs' own channels, by the club's name as ESPN gives it (normalised). */
    private val CLUB_TV = mapOf(
        "liverpool" to listOf(" lfc tv ", " lfctv "),
        "manchester united" to listOf(" mutv "),
        "chelsea" to listOf(" chelsea tv "),
        "real madrid" to listOf(" real madrid tv "),
        "barcelona" to listOf(" barca tv ", " barca one "),
        "celtic" to listOf(" celtic tv "),
        "rangers" to listOf(" rangers tv "),
    )

    private fun clubChannels(match: Match): List<String> =
        listOf(match.home, match.away).flatMap { side ->
            listOf(side.name, side.shortName).flatMap { CLUB_TV[normalise(it).trim()].orEmpty() }
        }.distinct()

    private val FOOTBALL = listOf(" premier league ", " champions league ", " football ", " soccer ", " epl ", " ucl ")

    private val NOT_LIVE = listOf(" highlights ", " replay ", " reaction ", " classic ", " review ", " rewind ")

    /** Words that start more than one club's name, so they can't stand for a team on their own. */
    private val SHARED_FIRST_WORDS = setOf("manchester", "west", "aston", "crystal", "nottingham", "sheffield", "afc", "real", "the")

    private val EXTRA = mapOf(
        "manchester united" to listOf("man utd", "man united"),
        "manchester city" to listOf("man city"),
        "tottenham hotspur" to listOf("spurs", "tottenham"),
        "wolverhampton wanderers" to listOf("wolves"),
        "brighton and hove albion" to listOf("brighton"),
        "nottingham forest" to listOf("forest", "nottm forest", "nott m forest"),
        "west ham united" to listOf("west ham"),
        "aston villa" to listOf("villa"),
        "crystal palace" to listOf("palace"),
        "afc bournemouth" to listOf("bournemouth"),
        "sheffield united" to listOf("sheff utd", "sheffield utd"),
    )

    private fun aliases(side: Side): List<String> {
        val names = listOf(side.name, side.shortName).map { normalise(it).trim() }.filter { it.isNotEmpty() }
        val extra = names.flatMap { EXTRA[it].orEmpty() }
        // "AFC Bournemouth", "AS Roma", "FC Porto", "Sabah FK" as the listings and guides write them.
        val trimmed = names.map {
            it.removePrefix("afc ").removePrefix("as ").removePrefix("fc ")
                .removeSuffix(" fc").removeSuffix(" afc").removeSuffix(" fk")
        }
        val firstWords = names.mapNotNull { it.substringBefore(' ').takeIf { w -> w.length >= 4 && w !in SHARED_FIRST_WORDS } }
        return (names + extra + trimmed + firstWords).distinct().map { " $it " }
    }

    /** Lower case, no accents, "&" as "and", anything else between words as one space, padded. */
    fun normalise(text: String): String {
        val plain = Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase().replace("&", " and ")
        return " " + plain.replace(NON_WORD, " ").trim() + " "
    }

    private val ACCENTS = Regex("\\p{M}+")
    private val NON_WORD = Regex("[^a-z0-9]+")
}
