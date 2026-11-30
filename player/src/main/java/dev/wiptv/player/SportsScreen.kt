package dev.wiptv.player

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.wiptv.design.Glass
import dev.wiptv.design.GlassPill
import dev.wiptv.design.SectionRow
import dev.wiptv.design.WiptvColors
import dev.wiptv.design.WiptvShapes
import dev.wiptv.design.WiptvType
import dev.wiptv.design.glass
import dev.wiptv.design.rememberRowStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Edge = 32.dp

/** The mini player at the top left (16:9). */
private val MiniHeight = 176.dp
private val MiniWidth = MiniHeight * 16 / 9

/** How long the match and channel show over full-screen video before fading. */
private const val INFO_MS = 4_000L

/**
 * Sports: a mini player at the top left and the focused match's details beside it, over a
 * photo of a floodlit pitch; below, the Premier League today and the next two days, a row of scoreboard
 * cards for each day. OK on a match plays the channel you chose for it in the mini player, or
 * opens the list of channels that might be showing it (choosing one plays it there); Menu (≡)
 * opens the list to change it. Up to the mini player and OK goes full screen; Back from full
 * screen comes back here with it still playing. Leaving the page stops it (one stream at a time).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SportsScreen(
    login: Login,
    header: @Composable () -> Unit,
) {
    val sports = rememberSports(login)
    val today = LocalDate.now()
    val days = (0 until SPORTS_DAYS).map { today.plusDays(it.toLong()) }
    val all = sports.all
    val byDay = all.orEmpty().groupBy { it.day }
    var choosing by remember { mutableStateOf<Match?>(null) }
    var choosingGroups by remember { mutableStateOf(false) }

    // The one player for the page: the mini player and full screen share it.
    val live = rememberLivePlayer()
    var format by remember(login) { mutableStateOf<String?>(null) }
    LaunchedEffect(login) {
        format = try {
            Xtream.signIn(login, withCatalogue = false).liveFormat
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "ts"
        }
    }
    // The channel asked for before the stream format was known; it plays once it is.
    var pending by remember { mutableStateOf<Channel?>(null) }
    LaunchedEffect(format, pending) {
        val f = format ?: return@LaunchedEffect
        val channel = pending ?: return@LaunchedEffect
        pending = null
        live.play(login, f, channel)
    }
    var playingMatchId by remember { mutableStateOf<String?>(null) }
    fun watch(match: Match, channel: Channel) {
        playingMatchId = match.id
        val f = format
        if (f == null) pending = channel else live.play(login, f, channel)
    }
    var fullScreen by remember { mutableStateOf(false) }

    // Sky Sports News starts in the mini player on opening, unless you've picked a game first.
    LaunchedEffect(login) {
        val news = try {
            SportsCache.skySportsNews(login)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return@LaunchedEffect
        if (live.channel == null && pending == null && playingMatchId == null) {
            val f = format
            if (f == null) pending = news else live.play(login, f, news)
        }
    }

    // The match whose details show at the top: the focused card's, else the one playing.
    var focusedId by remember { mutableStateOf<String?>(null) }
    val shownMatch = all?.let { list ->
        list.firstOrNull { it.id == focusedId } ?: list.firstOrNull { it.id == playingMatchId }
    }

    // Focus starts on the first match.
    val first = remember { FocusRequester() }
    val firstMatch = days.firstNotNullOfOrNull { byDay[it]?.firstOrNull() }?.id
    LaunchedEffect(firstMatch) {
        if (firstMatch == null) return@LaunchedEffect
        repeat(20) {
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }

    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize().background(WiptvColors.background)) {
        // A floodlit pitch at grass level (photo: Jonathan Petersson on Unsplash, free under the
        // Unsplash License), under a dark mask so the cards and text stand out.
        Image(
            painter = painterResource(R.drawable.sports_pitch),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to WiptvColors.background.copy(alpha = 0.8f),
                    0.5f to WiptvColors.background.copy(alpha = 0.5f),
                    1f to WiptvColors.background.copy(alpha = 0.75f),
                ),
            ),
        )
        Column(modifier = Modifier.fillMaxSize().padding(top = 20.dp)) {
            // The top menu, with Sports' own settings at the left: which channel groups to offer for every game.
            Box(modifier = Modifier.padding(horizontal = Edge)) {
                header()
                GlassPill(
                    text = "⚙  Channel groups" + if (sports.chosenGroups.isNotEmpty()) "  ·  ${sports.chosenGroups.size}" else "",
                    onClick = { choosingGroups = true },
                    loud = sports.chosenGroups.isNotEmpty(),
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }

            // The mini player and the match's details.
            Row(
                modifier = Modifier.padding(start = Edge, end = Edge, top = 14.dp).height(MiniHeight),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MiniPlayer(
                    live = live,
                    attached = !fullScreen,
                    waiting = pending != null,
                    onOpen = { fullScreen = true },
                )
                MatchDetails(match = shownMatch, state = sports, playing = shownMatch?.id == playingMatchId, live = live)
            }

            // The page scrolls by whole days, like Home: focus arriving in a day's row glides it to
            // the top, so its heading shows on the way back up.
            CompositionLocalProvider(LocalBringIntoViewSpec provides StayPut) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (all == null) {
                        item(key = "loading") {
                            Text(
                                text = "Loading fixtures…",
                                modifier = Modifier.padding(horizontal = Edge),
                                style = WiptvType.metadata.copy(color = WiptvColors.quiet),
                            )
                        }
                    }
                    var index = if (all == null) 1 else 0
                    for (day in days) {
                        val matches = byDay[day].orEmpty()
                            .sortedWith(compareByDescending<Match> { it.live }.thenBy { it.kickOff })
                        if (matches.isEmpty()) continue
                        val dayIndex = index++
                        item(key = "day:$day") {
                            val rowStart = rememberRowStart()
                            SectionRow(
                                modifier = Modifier.onFocusChanged { if (it.hasFocus) scope.launch { list.glideTo(dayIndex) } },
                                title = dayTitle(day, today),
                                edge = Edge,
                                contentStart = Edge,
                                spacing = 14.dp,
                                rowModifier = rowStart.rowModifier(matches.first().id),
                            ) {
                                items(matches, key = { it.id }) { match ->
                                    MatchCard(
                                        match = match,
                                        state = sports,
                                        onWatch = { watch(match, it) },
                                        onChoose = { choosing = match },
                                        label = null,
                                        modifier = rowStart.card(match.id)
                                            .onFocusChanged { if (it.hasFocus) focusedId = match.id else if (focusedId == match.id) focusedId = null }
                                            .then(if (match.id == firstMatch) Modifier.focusRequester(first) else Modifier),
                                    )
                                }
                            }
                        }
                    }
                    // "No games: Tomorrow · Sunday".
                    val empty = if (all == null) emptyList() else days.filter { byDay[it].isNullOrEmpty() }
                    if (empty.isNotEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = "No games: " + empty.joinToString("  ·  ") { dayTitle(it, today) },
                                modifier = Modifier.padding(horizontal = Edge),
                                style = WiptvType.metadata.copy(color = WiptvColors.quiet),
                            )
                        }
                    }
                }
            }
        }
    }

    if (choosingGroups) {
        ChannelGroupsPanel(login = login, state = sports, onDismiss = { choosingGroups = false })
    }

    choosing?.let { match ->
        // The list stays open while you try channels in the mini player; OK again on the one
        // playing goes full screen, and Back from there comes back to the list.
        ChannelPanel(
            match = match,
            state = sports,
            onWatch = { watch(match, it) },
            onDismiss = { choosing = null },
            playingId = live.channel?.id ?: pending?.id,
            onFullScreen = { fullScreen = true },
        )
    }

    if (fullScreen) {
        SportsFullScreen(
            live = live,
            match = all?.firstOrNull { it.id == playingMatchId },
            onClose = { fullScreen = false },
        )
    }
}

/**
 * The mini player: before anything plays, a dark box saying how to start one; then the channel's
 * picture, with its name along the bottom. Focusable only while something is on: OK goes full
 * screen. Focus is the white outline. The video sits in a plain Box (never a tv-material Surface,
 * where the picture goes black).
 */
@Composable
private fun MiniPlayer(live: LivePlayer, attached: Boolean, waiting: Boolean, onOpen: () -> Unit) {
    val channel = live.channel
    var focused by remember { mutableStateOf(false) }
    val shape = WiptvShapes.card
    Box(
        modifier = Modifier
            .width(MiniWidth)
            .fillMaxHeight()
            .clip(shape)
            .background(Color.Black)
            .border(if (focused) 2.dp else 1.dp, if (focused) WiptvColors.focus else WiptvColors.border, shape)
            .onFocusChanged { focused = it.isFocused }
            .then(
                if (channel != null) {
                    Modifier
                        .onPreviewKeyEvent { event ->
                            val key = event.nativeKeyEvent.keyCode
                            val ok = key == AndroidKeyEvent.KEYCODE_DPAD_CENTER || key == AndroidKeyEvent.KEYCODE_ENTER ||
                                key == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                            if (!ok) return@onPreviewKeyEvent false
                            if (event.type == KeyEventType.KeyUp) onOpen()
                            true
                        }
                        .focusable()
                } else {
                    Modifier
                },
            ),
    ) {
        if (channel == null) {
            Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = "📺", style = WiptvType.body.copy(fontSize = 26.sp))
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (waiting) "Starting…" else "Press OK on a game to watch it here",
                    style = WiptvType.hint.copy(color = WiptvColors.secondary),
                )
            }
        } else {
            PlayerSurface(live, attached = attached, modifier = Modifier.fillMaxSize())
            val message = live.error ?: if (live.buffering) "Loading…" else null
            if (message != null) {
                Text(
                    text = message,
                    maxLines = 2,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                    style = WiptvType.hint.copy(color = if (live.error != null) WiptvColors.warning else WiptvColors.text),
                )
            }
            // The channel along the bottom, and what OK does once it's focused.
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ChannelLabels.of(channel.name).name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = WiptvType.hint.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WiptvColors.text),
                )
                if (focused) {
                    Text(text = "OK  full screen", style = WiptvType.hint.copy(fontSize = 11.sp, color = WiptvColors.secondary))
                }
            }
        }
    }
}

/**
 * The details beside the mini player: both teams with their badges and records, and down the
 * right the kick-off (or the score and minute), the UK TV channels and your channel for it.
 */
@Composable
private fun MatchDetails(match: Match?, state: SportsRowState, playing: Boolean, live: LivePlayer) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .glass(WiptvShapes.card, Glass.Sheet),
    ) {
        if (match == null) {
            Text(
                text = "Highlight a game to see its details.",
                modifier = Modifier.align(Alignment.Center),
                style = WiptvType.hint.copy(color = WiptvColors.quiet),
            )
        } else {
            MatchDetailsBody(match, state, playing, live)
        }
    }
}

@Composable
private fun MatchDetailsBody(match: Match, state: SportsRowState, playing: Boolean, live: LivePlayer) {
    Row(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            DetailsTeam(match.home, match.live || match.finished)
            Spacer(Modifier.height(10.dp))
            DetailsTeam(match.away, match.live || match.finished)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Premier League  ·  " + dayTitle(match.day, LocalDate.now()).substringBefore("  ·"),
                style = WiptvType.hint.copy(color = WiptvColors.quiet),
            )
        }
        Box(Modifier.padding(horizontal = 16.dp).width(1.dp).fillMaxHeight().background(WiptvColors.border))
        Column(modifier = Modifier.width(190.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            DetailsLabel(
                when {
                    match.live -> "LIVE"
                    match.finished -> "RESULT"
                    else -> "KICK-OFF"
                },
            )
            Text(
                text = when {
                    match.live -> "${match.home.score ?: 0} : ${match.away.score ?: 0}  ·  ${match.clock}"
                    match.finished -> "${match.home.score ?: 0} : ${match.away.score ?: 0}  ·  Full time"
                    else -> kickOffTime(match.kickOff)
                },
                maxLines = 1,
                style = WiptvType.body.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = if (match.live) WiptvColors.live else WiptvColors.text,
                ),
            )
            state.listingFor(match)?.let { listing ->
                DetailsLabel("ON TV")
                Text(
                    text = listing.channels.joinToString(", "),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = WiptvType.hint.copy(color = WiptvColors.text),
                )
            }
            if (!match.finished) {
                DetailsLabel(if (playing && live.channel != null) "PLAYING" else "YOUR CHANNEL")
                val channel = if (playing) live.channel else state.picked[match.id] ?: state.channelFor[match.id]
                Text(
                    text = channel?.let { ChannelLabels.of(it.name).name } ?: "OK on the card to choose",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = WiptvType.hint.copy(color = if (channel != null) WiptvColors.text else WiptvColors.quiet),
                )
            }
        }
    }
}

@Composable
private fun DetailsTeam(side: Side, started: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            if (side.logo != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(side.logo).size(90, 90).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = side.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp).weight(1f, fill = false),
            style = WiptvType.body.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, color = WiptvColors.text),
        )
        val extra = if (started) side.score else side.record
        if (extra != null) {
            Text(
                text = extra,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp),
                style = WiptvType.metadata.copy(color = if (started) WiptvColors.text else WiptvColors.quiet),
            )
        }
    }
}

@Composable
private fun DetailsLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 8.dp, bottom = 1.dp),
        style = WiptvType.hint.copy(fontSize = 10.sp, letterSpacing = 1.sp, color = WiptvColors.quiet),
    )
}

/**
 * Full screen: the same player, filling the screen. The match and channel show for a few
 * seconds (and again on OK). Back returns to the Sports page with the game still in the mini
 * player. The video sits in a plain Box, as on the page.
 */
@Composable
private fun SportsFullScreen(live: LivePlayer, match: Match?, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    var infoTick by remember { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(true) }
    LaunchedEffect(infoTick) {
        showInfo = true
        delay(INFO_MS)
        showInfo = false
    }
    LaunchedEffect(Unit) {
        repeat(20) {
            if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent.keyCode
                    val ok = key == AndroidKeyEvent.KEYCODE_DPAD_CENTER || key == AndroidKeyEvent.KEYCODE_ENTER ||
                        key == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER || key == AndroidKeyEvent.KEYCODE_INFO
                    if (!ok) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyUp) infoTick++
                    true
                }
                .focusable(),
        ) {
            PlayerSurface(live, attached = true, modifier = Modifier.fillMaxSize())
            val channel = live.channel
            val message = live.error ?: if (live.buffering) "Loading…" else null
            if (message != null) {
                Text(
                    text = message,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .glass(WiptvShapes.pill, Glass.OverVideo)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    style = WiptvType.metadata.copy(color = if (live.error != null) WiptvColors.warning else WiptvColors.text),
                )
            }
            if (showInfo && channel != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = Edge, bottom = 28.dp)
                        .glass(WiptvShapes.card, Glass.OverVideo)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    if (match != null) {
                        Text(
                            text = if (match.live || match.finished) {
                                "${match.home.shortName}  ${match.home.score ?: 0} : ${match.away.score ?: 0}  ${match.away.shortName}"
                            } else {
                                "${match.home.shortName}  v  ${match.away.shortName}  ·  ${kickOffTime(match.kickOff)}"
                            },
                            style = WiptvType.body.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = WiptvColors.text),
                        )
                    }
                    Text(
                        text = ChannelLabels.of(channel.name).name + (if (match?.live == true) "  ·  ${match.clock}" else "") + "  ·  Back for Sports",
                        style = WiptvType.hint.copy(color = WiptvColors.secondary),
                    )
                }
            }
        }
    }
}

/** "Today", "Tomorrow", then the weekday ("Sunday"), with the date: "Sunday 29 Nov". */
private fun dayTitle(day: LocalDate, today: LocalDate): String {
    val date = day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK))
    return when (day) {
        today -> "Today  ·  $date"
        today.plusDays(1) -> "Tomorrow  ·  $date"
        else -> day.format(DateTimeFormatter.ofPattern("EEEE d MMM", Locale.UK))
    }
}
