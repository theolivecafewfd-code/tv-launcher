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
import androidx.compose.foundation.lazy.itemsIndexed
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
import dev.wiptv.design.ListRow
import dev.wiptv.design.PivotScrolling
import androidx.compose.ui.text.style.TextAlign
import dev.wiptv.design.GlassPill
import dev.wiptv.design.SectionHeading
import dev.wiptv.design.WiptvColors
import dev.wiptv.design.WiptvShapes
import dev.wiptv.design.WiptvType
import dev.wiptv.design.glass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Edge = 32.dp

/** The space between the two cards in a row. */
private val CardGap = 16.dp

/** A day's games in the order they're shown: those being played first, then by kick-off. */
private fun ordered(matches: List<Match>): List<Match> =
    matches.sortedWith(compareByDescending<Match> { it.live }.thenBy { it.kickOff })

/** The mini player at the top left (16:9). */
private val MiniHeight = 176.dp
private val MiniWidth = MiniHeight * 16 / 9

/** How long the match and channel show over full-screen video before fading. */
private const val INFO_MS = 4_000L

/**
 * Sports: a mini player at the top left and the focused match's details beside it, over a
 * photo of a floodlit pitch; below, the Premier League and Champions League today and the next two days, each day's
 * scoreboard cards two to a row (no scrolling sideways; Down goes on to the next row or day). Beside the mini player, the score centre lists the games (today's with
 * their scores, else the coming fixtures). OK on a match, a card or a score centre row, plays the
 * channel you chose for it in the mini player, or opens the list of channels that might be
 * showing it (each one tried plays there; OK again on it goes full screen); Menu (≡) opens the
 * list to change it. A channel becomes the match's own once you go full screen on it. Up to the
 * mini player and OK goes full screen; Back from full screen comes back here with it still
 * playing. Leaving the page stops it (one stream at a time).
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

    // The focused card's match, lit in the score centre.
    var focusedId by remember { mutableStateOf<String?>(null) }

    // Full screen; the channel playing becomes the match's own (OK on its card plays it next time).
    fun openFullScreen() {
        val match = all?.firstOrNull { it.id == playingMatchId }
        val channel = live.channel
        if (match != null && channel != null && !match.finished) sports.setPick(match, channel)
        fullScreen = true
    }

    // OK on a game (a card or the score centre): its own channel, else the list to choose from.
    fun open(match: Match) {
        val picked = sports.picked[match.id]
        if (picked != null && !match.notOnYet()) watch(match, picked) else choosing = match
    }

    // Focus starts on the first match.
    val first = remember { FocusRequester() }
    val firstMatch = days.firstNotNullOfOrNull { ordered(byDay[it].orEmpty()).firstOrNull() }?.id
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
                    onOpen = { openFullScreen() },
                )
                ScoreCentre(
                    matches = all,
                    litId = focusedId,
                    playingId = playingMatchId.takeIf { live.channel != null || pending != null },
                    onOpen = { open(it) },
                    onChoose = { choosing = it },
                )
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
                    // Each day's games, two cards to a row: the day's heading sits over its first
                    // row, and a row arriving in focus glides to the top.
                    var index = if (all == null) 1 else 0
                    for (day in days) {
                        val pairs = ordered(byDay[day].orEmpty()).chunked(2)
                        pairs.forEachIndexed { row, pair ->
                            val rowIndex = index++
                            item(key = "day:$day:$row") {
                                var active by remember { mutableStateOf(false) }
                                Column(
                                    modifier = Modifier.fillMaxWidth().onFocusChanged {
                                        active = it.hasFocus
                                        if (it.hasFocus) scope.launch { list.glideTo(rowIndex) }
                                    },
                                ) {
                                    if (row == 0) {
                                        Box(Modifier.padding(start = Edge, end = Edge, bottom = 8.dp)) {
                                            SectionHeading(dayTitle(day, today), active)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = Edge),
                                        horizontalArrangement = Arrangement.spacedBy(CardGap),
                                    ) {
                                        for (match in pair) {
                                            MatchCard(
                                                match = match,
                                                state = sports,
                                                onWatch = { watch(match, it) },
                                                onChoose = { choosing = match },
                                                label = null,
                                                large = true,
                                                modifier = Modifier.weight(1f)
                                                    .onFocusChanged { if (it.hasFocus) focusedId = match.id else if (focusedId == match.id) focusedId = null }
                                                    .then(if (match.id == firstMatch) Modifier.focusRequester(first) else Modifier),
                                            )
                                        }
                                        // An odd game out keeps a card's width, not the whole row.
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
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
            playingId = if (playingMatchId == match.id) live.channel?.id ?: pending?.id else null,
            onFullScreen = { openFullScreen() },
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

/**
 * The score centre beside the mini player: today's games in kick-off order, each as
 * "LIVE 35'  Home [badge] 1 : 0 [badge] Away", or, on a day without games, the coming fixtures
 * with their day and kick-off. It scrolls when there are more than fit. OK on a game does what OK
 * on its card does; Menu (≡) opens its channel list. The focused card's game is lit (and scrolled
 * to), and the one playing is marked ▶. When both the Premier League and the Champions League
 * are on, each has its own small heading, with its games under it.
 */
@Composable
internal fun ScoreCentre(
    matches: List<Match>?,
    litId: String?,
    playingId: String?,
    onOpen: (Match) -> Unit,
    onChoose: (Match) -> Unit,
    /** Put on the first game, for a panel that starts there. */
    first: FocusRequester? = null,
) {
    val today = LocalDate.now()
    val todays = matches.orEmpty().filter { it.day == today }.sortedBy { it.kickOff }
    val fixtures = todays.isEmpty()
    val board = if (fixtures) matches.orEmpty().filter { !it.finished }.sortedBy { it.kickOff } else todays
    // The games, each competition's under its heading when there's more than one.
    val lines: List<Any> = remember(board) {
        val competitions = board.map { it.competition }.distinct()
        if (competitions.size < 2) board
        else competitions.sortedBy { it.ordinal }.flatMap { c -> listOf<Any>(c) + board.filter { it.competition == c } }
    }
    val firstGame = lines.indexOfFirst { it is Match }
    val list = rememberLazyListState()
    // Follows the focused card, unless you're moving through the score centre itself.
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(litId, lines.size) {
        val index = lines.indexOfFirst { it is Match && it.id == litId }
        if (index >= 0 && !inside && list.layoutInfo.totalItemsCount > index) list.animateScrollToItem(maxOf(0, index - 1))
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .glass(WiptvShapes.card, Glass.Sheet)
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 6.dp),
    ) {
        Text(
            text = if (fixtures) "FIXTURES" else "TODAY'S SCORES",
            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
            style = WiptvType.hint.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = WiptvColors.quiet),
        )
        when {
            matches == null -> Text(
                text = "Loading fixtures…",
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                style = WiptvType.hint.copy(color = WiptvColors.quiet),
            )
            board.isEmpty() -> Text(
                text = "No games in the next few days.",
                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                style = WiptvType.hint.copy(color = WiptvColors.quiet),
            )
            else -> PivotScrolling(pivot = 4.dp) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().onFocusChanged { inside = it.hasFocus },
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    itemsIndexed(lines, key = { _, line -> if (line is Match) line.id else "heading-$line" }) { index, line ->
                        if (line is Competition) {
                            Text(
                                text = line.label.uppercase(),
                                modifier = Modifier.padding(start = 8.dp, top = if (index == 0) 0.dp else 6.dp, bottom = 2.dp),
                                style = WiptvType.hint.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = WiptvColors.secondary),
                            )
                            return@itemsIndexed
                        }
                        val match = line as Match
                        ScoreLine(
                            match = match,
                            fixtures = fixtures,
                            lit = match.id == litId,
                            playing = match.id == playingId,
                            onClick = { onOpen(match) },
                            modifier = (if (index == firstGame && first != null) Modifier.focusRequester(first) else Modifier).onPreviewKeyEvent { event ->
                                if (event.nativeKeyEvent.keyCode != AndroidKeyEvent.KEYCODE_MENU) return@onPreviewKeyEvent false
                                if (event.type == KeyEventType.KeyUp) onChoose(match)
                                true
                            },
                        )
                    }
                }
            }
        }
    }
}

/** One game in the score centre: its state, the teams either side of the score (or kick-off). */
@Composable
private fun ScoreLine(match: Match, fixtures: Boolean, lit: Boolean, playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val started = match.live || match.finished
    ListRow(
        onClick = onClick,
        modifier = modifier,
        selected = lit,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = when {
                match.live -> "● ${match.clock}"
                match.finished -> "FT"
                fixtures -> dayTitle(match.day, LocalDate.now()).substringBefore("  ·").let { if (it.length > 9) it.take(3) else it }
                else -> ""
            },
            maxLines = 1,
            modifier = Modifier.width(64.dp),
            style = WiptvType.hint.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (match.live) WiptvColors.liveGame else WiptvColors.quiet,
            ),
        )
        Text(
            text = match.home.shortName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
            style = WiptvType.control.copy(fontSize = 15.sp, lineHeight = 19.sp, color = WiptvColors.text),
        )
        ScoreBadge(match.home.logo)
        Text(
            text = if (started) "${match.home.score ?: 0} : ${match.away.score ?: 0}" else kickOffTime(match.kickOff),
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(56.dp),
            style = WiptvType.control.copy(
                fontSize = if (started) 16.sp else 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    match.live -> WiptvColors.text
                    match.finished -> WiptvColors.secondary
                    else -> WiptvColors.secondary
                },
            ),
        )
        ScoreBadge(match.away.logo)
        Text(
            text = match.away.shortName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
            style = WiptvType.control.copy(fontSize = 15.sp, lineHeight = 19.sp, color = WiptvColors.text),
        )
        Text(
            text = if (playing) "▶" else "",
            modifier = Modifier.width(14.dp),
            style = WiptvType.hint.copy(fontSize = 12.sp, color = WiptvColors.accent),
        )
    }
}

@Composable
private fun ScoreBadge(logo: String?) {
    Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        if (logo != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(logo).size(66, 66).build(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
