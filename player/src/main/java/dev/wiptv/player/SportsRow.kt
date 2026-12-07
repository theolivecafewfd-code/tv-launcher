package dev.wiptv.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import dev.wiptv.design.ListRow
import dev.wiptv.design.ActionButton
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.wiptv.design.Glass
import dev.wiptv.design.SectionRow
import dev.wiptv.design.WiptvColors
import dev.wiptv.design.WiptvShapes
import dev.wiptv.design.WiptvType
import dev.wiptv.design.focusOutline
import dev.wiptv.design.glass
import dev.wiptv.design.rememberRowStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The Premier League and Champions League for Home's row and the Sports page, and the channels for each match. */
class SportsRowState(
    /** Today's matches still to finish, live ones first (Home's row); null until ESPN first answers. */
    val matches: List<Match>?,
    /** Every match today and the next two days, finished ones too, in kick-off order (the Sports page). */
    val all: List<Match>?,
    /** Whether your sports channels have been found (their guides may still be being read). */
    val guideReady: Boolean,
    /** Whether the sports channels' guides have all been read. */
    val guideComplete: Boolean,
    /** Asks for the channels and guides now (a panel is open), not only near kick-off. */
    val requestGuide: () -> Unit,
    /** The channel you chose for each match, else the one the guide says is showing it. */
    val channelFor: Map<String, Channel?>,
    /** The channels you chose, by match. */
    val picked: Map<String, Channel>,
    /** The channels to choose from for a match (empty until the guides are read). */
    val options: (Match) -> List<ChannelOption>,
    /** The UK TV listing for a match, once the listings are read. */
    val listingFor: (Match) -> TvListing?,
    /** Whether the TV listings have been read. */
    val listingsReady: Boolean,
    /** The TV listings couldn't be read. */
    val listingsFailed: Boolean,
    val setPick: (Match, Channel) -> Unit,
    /** The Live TV groups you chose to look in for every game ("Channel groups"). */
    val chosenGroups: Set<String> = emptySet(),
    /** Saves the groups and reads the channels and guides again. */
    val setGroups: (Set<String>) -> Unit = {},
) {
    /** Home shows the row while there's a match today. */
    val visible: Boolean get() = !matches.isNullOrEmpty()
}

/**
 * The Premier League and Champions League today and the next two days from ESPN, refreshed every minute while a match
 * is live (every five otherwise) while Home or Sports is open; the UK TV listings, every hour; and
 * your provider's sports channels' guides, read once there's a match today and every half hour.
 */
@Composable
fun rememberSports(login: Login): SportsRowState {
    val context = LocalContext.current
    val prefs = remember { SportsPrefs(context) }
    var matches by remember { mutableStateOf(SportsCache.matches) }
    var guide by remember { mutableStateOf(SportsCache.guide) }
    var pickedVersion by remember { mutableStateOf(0) }
    var listings by remember { mutableStateOf(SportsCache.listings) }
    var listingsFailed by remember { mutableStateOf(false) }
    var chosenGroups by remember { mutableStateOf(prefs.groups()) }

    LaunchedEffect(Unit) {
        while (true) {
            if (SportsCache.listings == null || System.currentTimeMillis() - SportsCache.listingsAt > SportsCache.LISTINGS_KEEP_MS) {
                try {
                    val found = TvListings.football()
                    SportsCache.listings = found
                    SportsCache.listingsAt = System.currentTimeMillis()
                    listingsFailed = false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The listings page didn't answer: no listing until the next try.
                    listingsFailed = SportsCache.listings == null
                }
            }
            listings = SportsCache.listings
            delay(if (listings == null) 60_000L else SportsCache.LISTINGS_KEEP_MS)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val fresh = System.currentTimeMillis() - SportsCache.matchesAt < 55_000
            var answered = true
            if (!fresh) {
                try {
                    val found = Espn.football()
                    SportsCache.matches = found
                    SportsCache.matchesAt = System.currentTimeMillis()
                    matches = found
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // ESPN didn't answer (often the Wi-Fi isn't up yet just after switching on):
                    // keep what we had and try again soon.
                    answered = false
                }
            }
            delay(
                when {
                    // Nothing yet, so no Sports row: keep trying every 20 seconds until it loads.
                    !answered && matches == null -> 20_000L
                    !answered -> 60_000L
                    matches.orEmpty().any { it.live } -> 60_000L
                    else -> 5 * 60_000L
                },
            )
        }
    }

    // The guides are read when a game is live or within the hour, or when a panel asks for them.
    var guideWanted by remember { mutableStateOf(false) }
    val needGuide = guideWanted || matches.orEmpty().any { it.live || (!it.finished && !it.notOnYet()) }
    LaunchedEffect(needGuide, chosenGroups) {
        if (!needGuide) return@LaunchedEffect
        while (true) {
            val kept = SportsCache.guide
            if (kept != null && kept.chosenGroups == chosenGroups && System.currentTimeMillis() - kept.loadedAt < SportsCache.GUIDE_KEEP_MS) {
                guide = kept
            } else {
                try {
                    guide = SportsCache.loadGuide(login, chosenGroups) { partial -> guide = partial }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The provider didn't answer: nothing to choose from until the next try.
                    guide = SportsGuide(System.currentTimeMillis(), emptyList(), emptyMap())
                }
            }
            delay(SportsCache.GUIDE_KEEP_MS)
        }
    }

    // ESPN's list from an earlier day (the player left running overnight) drops yesterday's games.
    val today = java.time.LocalDate.now()
    val all = matches?.filter { !it.day.isBefore(today) }
    val shown = all?.filter { !it.finished && it.day == today }?.sortedWith(compareByDescending<Match> { it.live }.thenBy { it.kickOff })
    val current = guide
    // A saved pick, with the guide's own copy of the channel once it's read (its logo and catch-up up to date).
    val picked = remember(all, current, pickedVersion) {
        all.orEmpty().mapNotNull { m ->
            prefs.pick(m.id)?.let { p -> m.id to (current?.channels?.firstOrNull { it.id == p.id } ?: p) }
        }.toMap()
    }
    val channels = remember(all, current, picked, listings) {
        all.orEmpty().filter { !it.finished }.associate { m ->
            m.id to (picked[m.id] ?: current?.let { SportsMatcher.channelFor(m, it, SportsMatcher.listingFor(m, listings)) })
        }
    }
    val shownListings = listings
    return SportsRowState(
        matches = shown,
        all = all,
        guideReady = current != null,
        guideComplete = current?.complete == true,
        requestGuide = { guideWanted = true },
        channelFor = channels,
        picked = picked,
        options = { m -> current?.let { SportsMatcher.options(m, it, SportsMatcher.listingFor(m, shownListings)) }.orEmpty() },
        listingFor = { m -> SportsMatcher.listingFor(m, shownListings) },
        listingsReady = shownListings != null,
        listingsFailed = listingsFailed,
        setPick = { m, channel ->
            prefs.setPick(m.id, channel, all.orEmpty().map { it.id }.toSet())
            pickedVersion++
        },
        chosenGroups = chosenGroups,
        setGroups = { ids ->
            if (ids != chosenGroups) {
                prefs.setGroups(ids)
                SportsCache.guide = null
                guide = null
                guideWanted = true
                chosenGroups = ids
            }
        },
    )
}

private val CardWidth = 400.dp
private val CardHeight = 128.dp

/** The bigger cards (the Sports page and Home's row): two fit across the screen, a little taller. */
private val LargeCardHeight = 148.dp

/** Home's bigger cards: two side by side fill the width, like the Sports page's rows. */
private val LargeCardWidth = 440.dp

/** The score (or kick-off time) column in the middle of a card. */
private val ScoreWidth = 72.dp

/** Each team's badge beside the score, and the large faint one behind its half. */
private val BadgeSize = 36.dp
private val LargeBadgeSize = 44.dp
private val FaintBadgeSize = 150.dp
private val CardShape = RoundedCornerShape(14.dp)

/**
 * The Sports row: "Premier League" or "Champions League" (or "Football" when both are on), then a card per match today, live ones first, in the Sports
 * page's bigger style (two fill the screen). A card shows LIVE and the minute (or TODAY and the
 * kick-off time), and both teams with their badges, records and the score. OK watches the channel you chose for that match, or opens the list
 * of channels to choose from; Menu (≡) opens the list to change it. All fixtures comes last.
 */
@Composable
fun SportsShelf(
    state: SportsRowState,
    edge: androidx.compose.ui.unit.Dp,
    onWatchChannel: (Channel) -> Unit,
    /** Opens the Sports page (the "All fixtures" card). */
    onSeeAll: () -> Unit,
) {
    var choosing by remember { mutableStateOf<Match?>(null) }
    val rowStart = rememberRowStart()
    val matches = state.matches.orEmpty()
    SectionRow(
        title = matches.map { it.competition }.distinct().singleOrNull()?.label ?: "Football",
        edge = edge,
        contentStart = edge,
        spacing = 14.dp,
        rowModifier = rowStart.rowModifier(matches.firstOrNull()?.id ?: "all"),
    ) {
        items(matches, key = { it.id }) { match ->
            MatchCard(
                match = match,
                state = state,
                onWatch = onWatchChannel,
                onChoose = { choosing = match },
                large = true,
                modifier = rowStart.card(match.id).width(LargeCardWidth),
            )
        }
        item(key = "all") {
            SeeAllCard(onClick = onSeeAll, modifier = rowStart.card("all"))
        }
    }
    choosing?.let { match ->
        ChannelPanel(match = match, state = state, onWatch = onWatchChannel, onDismiss = { choosing = null })
    }
}

/** The card after today's matches on Home: OK opens the Sports page with the next few days. */
@Composable
private fun SeeAllCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    SportsCardFrame(onClick = onClick, height = LargeCardHeight, modifier = modifier.width(200.dp)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = "All fixtures  ›", style = WiptvType.body.copy(fontWeight = FontWeight.SemiBold, color = WiptvColors.text))
            Spacer(Modifier.height(6.dp))
            Text(text = "Today and the next two days", style = WiptvType.hint)
        }
    }
}

/**
 * A match, in the scoreboard style: LIVE (or FULL TIME, or [label]) at the top left with
 * the competition ("Premier League", "Champions League") in the middle; the home team's name and badge, the score with the minute
 * under it (or the kick-off time), then the away team's badge and name; each team's badge large
 * and faint behind its half; and the channel along the bottom. OK watches the channel you chose
 * for it, or [onChoose]s one; Menu (≡) always opens the choice, to change it.
 *
 * [large] is the bigger card (the Sports page and Home's row): as wide as its caller makes it,
 * taller, each team's badge centred over its name (one line), and no channel line (the list of
 * channels has them).
 */
@Composable
internal fun MatchCard(
    match: Match,
    state: SportsRowState,
    onWatch: (Channel) -> Unit,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
    /** The badge before kick-off, or none (the Sports page, where each row is a day). */
    label: String? = "TODAY",
    large: Boolean = false,
) {
    val picked = state.picked[match.id]
    val notYet = match.notOnYet()
    // Before kick-off the card names the UK TV channel; nearer the time, the channel found for it.
    val found = if (notYet) null else state.channelFor[match.id]
    val listing = state.listingFor(match)
    val started = match.live || match.finished
    SportsCardFrame(
        onClick = { if (picked != null && !notYet) onWatch(picked) else onChoose() },
        height = if (large) LargeCardHeight else CardHeight,
        modifier = modifier
            .then(if (large) Modifier else Modifier.width(CardWidth))
            .onPreviewKeyEvent { event ->
                if (event.key != Key.Menu) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) onChoose()
                true
            },
    ) {
        // Each badge, large and faint, behind its own half of the card.
        Row(Modifier.fillMaxSize()) {
            FaintBadge(match.home.logo, Modifier.weight(1f), Alignment.CenterStart)
            FaintBadge(match.away.logo, Modifier.weight(1f), Alignment.CenterEnd)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = if (large) 14.dp else 12.dp, vertical = if (large) 12.dp else 10.dp)) {
            Box(Modifier.fillMaxWidth()) {
                when {
                    match.live -> Badge(text = "● LIVE", fill = WiptvColors.liveGame, colour = Color.White, large = large)
                    match.finished -> Badge(text = "FULL TIME", fill = WiptvColors.elevated, colour = WiptvColors.quiet, large = large)
                    label != null -> Badge(text = label, fill = WiptvColors.elevated, colour = WiptvColors.secondary, large = large)
                }
                Text(
                    text = match.competition.label,
                    modifier = Modifier.align(Alignment.Center),
                    style = WiptvType.hint.copy(fontSize = if (large) 13.sp else 12.sp, fontWeight = FontWeight.Medium, color = WiptvColors.secondary),
                )
                if (picked != null) {
                    Text(
                        text = "≡ change",
                        modifier = Modifier.align(Alignment.CenterEnd),
                        style = WiptvType.hint.copy(fontSize = 11.sp, color = WiptvColors.quiet),
                    )
                }
            }
            // Home name and badge · score · away badge and name. The bigger card stacks each team:
            // its badge centred, the name on one line under it, then its record.
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (large) {
                    TeamStack(match.home, Modifier.weight(1f))
                } else {
                    TeamName(match.home, TextAlign.End, Modifier.weight(1f))
                    TeamBadge(match.home.logo)
                }
                Column(modifier = Modifier.width(if (large) ScoreWidth + 8.dp else ScoreWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (started) "${match.home.score ?: 0} : ${match.away.score ?: 0}" else kickOffTime(match.kickOff),
                        maxLines = 1,
                        style = WiptvType.body.copy(
                            fontSize = when {
                                large && started -> 28.sp
                                large -> 22.sp
                                started -> 24.sp
                                else -> 19.sp
                            },
                            lineHeight = if (large) 32.sp else 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = WiptvColors.text,
                        ),
                    )
                    Text(
                        text = when {
                            match.live -> match.clock
                            match.finished -> "FT"
                            else -> "Kick-off"
                        },
                        maxLines = 1,
                        style = WiptvType.hint.copy(
                            fontSize = if (large) 12.sp else 11.sp,
                            fontWeight = if (match.live) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (match.live) WiptvColors.liveGame else WiptvColors.quiet,
                        ),
                    )
                }
                if (large) {
                    TeamStack(match.away, Modifier.weight(1f))
                } else {
                    TeamBadge(match.away.logo)
                    TeamName(match.away, TextAlign.Start, Modifier.weight(1f))
                }
            }
            // The channel, centred along the bottom (not on the Sports page, where OK opens the list).
            if (!large) Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                val channel = picked ?: found
                if (channel?.logo != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(channel.logo).size(48, 48).build(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = when {
                        match.finished -> "Full time"
                        picked != null -> "✓ " + ChannelLabels.of(picked.name).name
                        notYet && listing != null -> listing.channels.first() + if (listing.channels.size > 1) "  +${listing.channels.size - 1}" else ""
                        notYet -> "Not on yet"
                        found != null -> ChannelLabels.of(found.name).name + "  ·  OK to choose"
                        !state.guideReady -> "Looking for channels…"
                        else -> "OK to choose a channel"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = WiptvType.hint.copy(
                        fontSize = 12.sp,
                        color = if (channel != null || (notYet && listing != null)) WiptvColors.secondary else WiptvColors.quiet,
                    ),
                )
            }
        }
    }
}

/** A team's badge beside the score. */
@Composable
private fun TeamBadge(logo: String?) {
    Box(modifier = Modifier.padding(horizontal = 8.dp).size(BadgeSize), contentAlignment = Alignment.Center) {
        if (logo != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(logo).size(96, 96).build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** A team's name (up to two lines) with this season's record under it, towards the score. */
@Composable
private fun TeamName(side: Side, align: TextAlign, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = if (align == TextAlign.End) Alignment.End else Alignment.Start,
    ) {
        Text(
            text = side.shortName,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = WiptvType.body.copy(
                fontSize = 15.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = WiptvColors.text,
                textAlign = align,
            ),
        )
        if (side.record != null) {
            Text(text = side.record, maxLines = 1, style = WiptvType.hint.copy(fontSize = 11.sp, color = WiptvColors.quiet))
        }
    }
}

/**
 * A team on the bigger card: its badge centred, the name on one line under it (a little smaller
 * when it's long, so "Bournemouth" doesn't break in two), then this season's record.
 */
@Composable
private fun TeamStack(side: Side, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(LargeBadgeSize), contentAlignment = Alignment.Center) {
            if (side.logo != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(side.logo).size(132, 132).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = side.shortName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = WiptvType.body.copy(
                fontSize = if (side.shortName.length > 11) 16.sp else 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = WiptvColors.text,
                textAlign = TextAlign.Center,
            ),
        )
        if (side.record != null) {
            Text(text = side.record, maxLines = 1, style = WiptvType.hint.copy(fontSize = 12.sp, lineHeight = 15.sp, color = WiptvColors.quiet))
        }
    }
}

/** A team's badge, large and faint, half off its edge of the card. */
@Composable
private fun FaintBadge(logo: String?, modifier: Modifier, alignment: Alignment) {
    Box(modifier = modifier.fillMaxHeight().clipToBounds()) {
        if (logo != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(logo).size(192, 192).build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alpha = 0.1f,
                modifier = Modifier
                    .align(alignment)
                    .offset(x = if (alignment == Alignment.CenterStart) (-28).dp else 28.dp)
                    .size(FaintBadgeSize),
            )
        }
    }
}

/** A team: its badge, its name and (once it has kicked off) its goals. */
@Composable
private fun TeamLine(side: Side) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(WiptvColors.elevated), contentAlignment = Alignment.Center) {
            if (side.logo != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(side.logo).size(60, 60).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Row(
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = side.shortName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
                style = WiptvType.body.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = WiptvColors.text),
            )
            if (side.record != null) {
                Text(text = side.record, maxLines = 1, style = WiptvType.hint.copy(fontSize = 12.sp, color = WiptvColors.quiet))
            }
        }
        // The score in a column of its own at the right, so both teams' line up.
        Box(modifier = Modifier.width(28.dp), contentAlignment = Alignment.CenterEnd) {
            if (side.score != null) {
                Text(
                    text = side.score,
                    style = WiptvType.body.copy(fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = WiptvColors.text),
                )
            }
        }
    }
}

/** A Sports card: a dark rounded panel with a faint edge; focus is the white outline. */
@Composable
private fun SportsCardFrame(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = CardHeight,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = ClickableSurfaceDefaults.shape(shape = CardShape),
        colors = ClickableSurfaceDefaults.colors(
            // A touch see-through, so the Sports page's pitch shows faintly behind the cards.
            containerColor = WiptvColors.surface.copy(alpha = 0.9f),
            focusedContainerColor = WiptvColors.elevated,
            pressedContainerColor = WiptvColors.elevated,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = focusOutline(CardShape),
    ) {
        Box(Modifier.fillMaxSize()) { content() }
    }
}

@Composable
private fun Badge(text: String, fill: Color, colour: Color, large: Boolean = false) {
    Text(
        text = text,
        modifier = Modifier.background(fill, WiptvShapes.pill).padding(horizontal = if (large) 10.dp else 8.dp, vertical = if (large) 3.dp else 2.dp),
        style = WiptvType.hint.copy(fontSize = if (large) 12.sp else 10.sp, lineHeight = if (large) 16.sp else 14.sp, fontWeight = FontWeight.Bold, color = colour, letterSpacing = 0.6.sp),
    )
}

internal fun kickOffTime(time: Long): String = SimpleDateFormat("HH:mm", Locale.UK).format(Date(time))

/**
 * The channels for a match, in a glass panel down the right: those whose guide names both teams
 * around kick-off first ("Showing this game"), then ones with football on, then your other sports
 * channels. Each row has the channel's logo and name, what's on at kick-off and its times. OK
 * remembers it for this match and watches it.
 *
 * With [onFullScreen] (the Sports page), the list stays open: OK plays the channel in the page's
 * mini player, which shows beside the panel undimmed, so you can try one after another; OK on the
 * one playing ([playingId]) goes full screen (which saves it for the match), and Back from there
 * comes back to the list on it.
 */
@Composable
internal fun ChannelPanel(
    match: Match,
    state: SportsRowState,
    onWatch: (Channel) -> Unit,
    onDismiss: () -> Unit,
    playingId: Long? = null,
    onFullScreen: (() -> Unit)? = null,
) {
    LaunchedEffect(Unit) { state.requestGuide() }
    if (match.finished || match.notOnYet()) {
        MatchInfoPanel(match, state, onDismiss)
        return
    }
    val options = remember(match.id, state.guideReady, state.guideComplete, state.listingsReady, state.chosenGroups) { state.options(match) }
    val picked = state.picked[match.id]
    // Suggestions first, then your groups. The one you chose before goes to the top of whichever
    // set it's in. Kept from when the panel opened, so trying channels doesn't reshuffle the list.
    val firstPick = remember(match.id) { picked }
    val ordered = remember(options, firstPick) {
        val picked = firstPick
        val chosen = picked?.let { p -> options.firstOrNull { it.channel.id == p.id } ?: ChannelOption(p, null, "Your pick", showing = false) }
        (listOfNotNull(chosen) + options.filter { it.channel.id != picked?.id }).sortedBy { option ->
            when (option.tag) {
                "Your groups", "Your pick" -> 1
                "Sports channel" -> 2
                else -> 0
            }
        }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(ordered.isNotEmpty()) {
        if (ordered.isEmpty()) return@LaunchedEffect
        repeat(20) {
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
    val channelList = rememberLazyListState()
    SidePanel(
        onDismiss,
        clear = onFullScreen != null,
        restoreFocus = {
            if (ordered.isNotEmpty()) {
                channelList.scrollToItem(0)
                runCatching { first.requestFocus() }
            }
        },
    ) {
        PanelTitle(match, hint = if (onFullScreen != null) "OK plays it · OK again: full screen" else "OK watches · Back closes")
        state.listingFor(match)?.let { listing ->
            Text(
                text = "On TV: " + listing.channels.joinToString(", "),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp, bottom = 10.dp),
                style = WiptvType.hint.copy(color = WiptvColors.secondary),
            )
        }
        when {
            !state.guideReady || (ordered.isEmpty() && !state.guideComplete) -> Text(
                text = "Looking through your sports channels' guides…",
                modifier = Modifier.padding(start = 10.dp),
                style = WiptvType.metadata.copy(color = WiptvColors.quiet),
            )
            ordered.isEmpty() -> Text(
                text = "No sports channels found in your Live TV.",
                modifier = Modifier.padding(start = 10.dp),
                style = WiptvType.metadata.copy(color = WiptvColors.quiet),
            )
            else -> LazyColumn(state = channelList, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(ordered, key = { _, o -> o.channel.id }) { index, option ->
                    val playing = onFullScreen != null && option.channel.id == playingId
                    ChannelOptionRow(
                        option = option,
                        chosen = option.channel.id == picked?.id,
                        playing = playing,
                        onClick = {
                            when {
                                playing -> onFullScreen?.invoke()
                                // Only tried for now: it becomes the match's own once you go full screen on it.
                                onFullScreen != null -> onWatch(option.channel)
                                else -> {
                                    state.setPick(match, option.channel)
                                    onDismiss()
                                    onWatch(option.channel)
                                }
                            }
                        },
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        }
    }
}

/**
 * The glass panel down the right of the screen, over a dimmed page; [clear] leaves the page
 * nearly undimmed (the Sports channel list, so the mini player can be watched beside it).
 * If the highlight ever goes missing from the panel (the row it was on vanished as the guide
 * filled in, leaving the remote doing nothing), [restoreFocus] puts it back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SidePanel(
    onDismiss: () -> Unit,
    clear: Boolean = false,
    restoreFocus: (suspend () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        if (clear) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            SideEffect { window?.setDimAmount(0f) }
        }
        var inside by remember { mutableStateOf(false) }
        val restore by rememberUpdatedState(restoreFocus)
        LaunchedEffect(inside) {
            if (inside) return@LaunchedEffect
            // Give the panel's own first focus a moment, then keep trying until something has it.
            delay(400)
            repeat(30) {
                if (inside) return@LaunchedEffect
                restore?.invoke()
                delay(100)
            }
        }
        // Home's page scrolls itself by section and tells everything on it not to scroll with
        // focus; a dialog takes that on too, so the panel's lists put the ordinary scrolling back.
        CompositionLocalProvider(LocalBringIntoViewSpec provides JustInView) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxSize().background(Color.Black.copy(alpha = if (clear) 0.12f else 0.35f)))
                Column(
                    modifier = Modifier
                        .width(400.dp)
                        .fillMaxSize()
                        .padding(top = 16.dp, bottom = 16.dp, end = 16.dp)
                        .glass(WiptvShapes.panel, Glass.Drawer)
                        .onFocusChanged { inside = it.hasFocus }
                        .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 8.dp),
                    content = content,
                )
            }
        }
    }
}

/** "Everton v Liverpool", then when it is and what the keys do. */
@Composable
private fun PanelTitle(match: Match, hint: String) {
    Text(
        text = "${match.home.shortName} v ${match.away.shortName}",
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 10.dp),
        style = WiptvType.body.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    )
    Text(
        text = (if (match.live) "Live now · ${match.clock}" else "${matchDay(match)} · ${kickOffTime(match.kickOff)}") + "  ·  $hint",
        modifier = Modifier.padding(start = 10.dp, top = 2.dp, bottom = 10.dp),
        style = WiptvType.hint,
    )
}

/**
 * A game that's over (the result) or more than an hour away: the teams, kick-off, the UK TV
 * channels showing it, and your channels named for it (its match channel, either team's channel,
 * or the UK ones), which you can choose ahead so OK on the card plays it once it's on.
 */
@Composable
private fun MatchInfoPanel(match: Match, state: SportsRowState, onDismiss: () -> Unit) {
    val close = remember { FocusRequester() }
    val firstRow = remember { FocusRequester() }
    val listing = state.listingFor(match)
    val picked = state.picked[match.id]
    // Only channels that are about this game; not the "something sporty" fallbacks. Under "On TV":
    // the ones showing it (the listings or their guide say so) and the clubs' channels; then yours.
    val options = remember(match.id, state.guideReady, state.guideComplete, state.listingsReady, state.chosenGroups) {
        if (match.finished) emptyList() else state.options(match)
    }
    val onTv = remember(options) { options.filter { it.showing || it.tag == "Club channel" } }
    val yoursOnly = remember(options) { options.filter { it.yours && !(it.showing || it.tag == "Club channel") } }
    val yours = remember(onTv, yoursOnly) { onTv + yoursOnly }
    LaunchedEffect(yours.isNotEmpty()) {
        repeat(20) {
            if (runCatching { (if (yours.isNotEmpty()) firstRow else close).requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
    val yoursList = rememberLazyListState()
    SidePanel(
        onDismiss,
        restoreFocus = {
            val onRow = yours.isNotEmpty() && run {
                yoursList.scrollToItem(0)
                runCatching { firstRow.requestFocus() }.isSuccess
            }
            if (!onRow) runCatching { close.requestFocus() }
        },
    ) {
        PanelTitle(match, hint = if (yours.isNotEmpty()) "OK chooses · Back closes" else "Back closes")
        Column(Modifier.padding(start = 10.dp, end = 10.dp)) {
            TeamLine(match.home)
            Spacer(Modifier.height(6.dp))
            TeamLine(match.away)
            if (match.finished) {
                Text(
                    text = "Full time.",
                    modifier = Modifier.padding(top = 22.dp, bottom = 16.dp),
                    style = WiptvType.metadata.copy(color = WiptvColors.secondary),
                )
            } else {
                PanelLabel("ON TV")
                when {
                    listing != null -> Text(
                        text = listing.channels.joinToString(", "),
                        style = WiptvType.metadata.copy(color = WiptvColors.text),
                    )
                    state.listingsReady -> Text(text = "Not on UK TV.", style = WiptvType.metadata.copy(color = WiptvColors.quiet))
                    state.listingsFailed -> Text(text = "Couldn't reach the TV listings.", style = WiptvType.metadata.copy(color = WiptvColors.quiet))
                    else -> Text(text = "Checking the TV listings…", style = WiptvType.metadata.copy(color = WiptvColors.quiet))
                }
                if (onTv.isEmpty()) {
                    Text(
                        text = when {
                            !state.guideComplete -> "Looking through your channels…"
                            listing != null -> "None of your channels match these yet."
                            else -> "None of your channels name this game yet. Look again nearer kick-off."
                        },
                        modifier = Modifier.padding(top = 4.dp),
                        style = WiptvType.hint.copy(color = WiptvColors.quiet),
                    )
                }
                if (onTv.isEmpty() && yoursOnly.isNotEmpty()) PanelLabel("YOUR CHANNELS") else Spacer(Modifier.height(8.dp))
            }
        }
        if (!match.finished && yours.isNotEmpty()) {
            LazyColumn(state = yoursList, modifier = Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(onTv, key = { _, o -> o.channel.id }) { index, option ->
                    ChannelOptionRow(
                        option = option,
                        chosen = option.channel.id == picked?.id,
                        onClick = { state.setPick(match, option.channel) },
                        modifier = if (index == 0) Modifier.focusRequester(firstRow) else Modifier,
                    )
                }
                if (onTv.isNotEmpty() && yoursOnly.isNotEmpty()) {
                    item(key = "yours-label") { Box(Modifier.padding(start = 10.dp)) { PanelLabel("YOUR CHANNELS") } }
                }
                itemsIndexed(yoursOnly, key = { _, o -> o.channel.id }) { index, option ->
                    ChannelOptionRow(
                        option = option,
                        chosen = option.channel.id == picked?.id,
                        onClick = { state.setPick(match, option.channel) },
                        modifier = if (index == 0 && onTv.isEmpty()) Modifier.focusRequester(firstRow) else Modifier,
                    )
                }
            }
        }
        if (!match.finished) {
            Text(
                text = "Not on yet. From ${kickOffTime(match.kickOff - NOT_ON_YET_MS)} " +
                    (if (picked != null) "OK on the card plays ${ChannelLabels.of(picked.name).name}." else "you can watch it from here."),
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 16.dp, bottom = 14.dp),
                style = WiptvType.metadata.copy(color = WiptvColors.secondary),
            )
        }
        ActionButton(text = "Close", onClick = onDismiss, modifier = Modifier.padding(start = 10.dp).focusRequester(close), primary = yours.isEmpty())
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
        style = WiptvType.hint.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
    )
}

@Composable
private fun ChannelOptionRow(option: ChannelOption, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, playing: Boolean = false) {
    ListRow(
        onClick = onClick,
        modifier = modifier,
        selected = chosen,
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(width = 52.dp, height = 36.dp).clip(WiptvShapes.small).background(WiptvColors.elevated),
            contentAlignment = Alignment.Center,
        ) {
            if (option.channel.logo != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(option.channel.logo).size(104, 72).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = (if (playing) "▶ " else if (chosen) "✓ " else "") + ChannelLabels.of(option.channel.name).name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = WiptvType.control.copy(fontSize = 15.sp, lineHeight = 19.sp, color = WiptvColors.text),
            )
            val p = option.programme
            Text(
                text = when {
                    playing -> "In the mini player  ·  OK for full screen"
                    p == null -> "Nothing in the guide at kick-off"
                    else -> "${p.title}  ·  ${kickOffTime(p.start)}–${kickOffTime(p.end)}"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = if (playing) WiptvType.hint.copy(color = WiptvColors.accent) else WiptvType.hint,
            )
        }
        Text(
            text = option.tag,
            maxLines = 1,
            modifier = Modifier
                .background(if (option.showing) WiptvColors.accent.copy(alpha = 0.18f) else WiptvColors.elevated, WiptvShapes.pill)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            style = WiptvType.hint.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = if (option.showing) WiptvColors.accent else WiptvColors.quiet),
        )
    }
}

/** "Today", "Tomorrow" or the weekday a match is on. */
private fun matchDay(match: Match): String {
    val today = java.time.LocalDate.now()
    return when (match.day) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> match.day.format(java.time.format.DateTimeFormatter.ofPattern("EEEE", Locale.UK))
    }
}

/**
 * Sports' "Channel groups": every Live TV group (your Live TV order, groups you've hidden there
 * last), and OK ticks or unticks one. The channels in the groups you tick are offered for every
 * game, after the ones that are definitely showing it. Back saves and closes.
 */
@Composable
internal fun ChannelGroupsPanel(login: Login, state: SportsRowState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var groups by remember { mutableStateOf<List<Group>?>(null) }
    var hidden by remember { mutableStateOf(emptySet<String>()) }
    var failed by remember { mutableStateOf(false) }
    var ticked by remember { mutableStateOf(state.chosenGroups) }
    LaunchedEffect(login) {
        try {
            val prefs = GroupPrefs(context)
            val all = GroupPrefs.arrange(Xtream.liveGroups(login), prefs.order())
            hidden = prefs.hidden()
            groups = all.filter { it.id !in hidden } + all.filter { it.id in hidden }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    val close = {
        state.setGroups(ticked)
        onDismiss()
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(groups != null) {
        if (groups.isNullOrEmpty()) return@LaunchedEffect
        repeat(20) {
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
    SidePanel(close) {
        Text(
            text = "Channel groups",
            modifier = Modifier.padding(start = 10.dp),
            style = WiptvType.body.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        )
        Text(
            text = "Tick the groups to look in for every game. Their channels show after the ones " +
                "showing it.  OK ticks · Back saves",
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 10.dp),
            style = WiptvType.hint,
        )
        val list = groups
        when {
            failed -> Text(
                text = "Couldn't load your Live TV groups.",
                modifier = Modifier.padding(start = 10.dp),
                style = WiptvType.metadata.copy(color = WiptvColors.quiet),
            )
            list == null -> Text(
                text = "Loading your Live TV groups…",
                modifier = Modifier.padding(start = 10.dp),
                style = WiptvType.metadata.copy(color = WiptvColors.quiet),
            )
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(list, key = { _, g -> g.id }) { index, group ->
                    val on = group.id in ticked
                    Column {
                        if (group.id in hidden && (index == 0 || list[index - 1].id !in hidden)) {
                            PanelLabel("HIDDEN IN LIVE TV")
                        }
                        ListRow(
                            onClick = { ticked = if (on) ticked - group.id else ticked + group.id },
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                            selected = on,
                            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(WiptvShapes.small)
                                    .background(if (on) WiptvColors.accent else WiptvColors.elevated),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) {
                                    Text(text = "✓", style = WiptvType.hint.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = WiptvColors.onLight))
                                }
                            }
                            Text(
                                text = group.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                                style = WiptvType.control.copy(fontSize = 15.sp, lineHeight = 19.sp, color = WiptvColors.text),
                            )
                        }
                    }
                }
            }
        }
    }
}
