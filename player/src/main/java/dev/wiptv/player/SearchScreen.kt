package dev.wiptv.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.wiptv.design.Glass
import dev.wiptv.design.PivotScrolling
import dev.wiptv.design.PosterCard
import dev.wiptv.design.SearchIcon
import dev.wiptv.design.SectionRow
import dev.wiptv.design.WatchedBadge
import dev.wiptv.design.WiptvColors
import dev.wiptv.design.WiptvShapes
import dev.wiptv.design.WiptvType
import dev.wiptv.design.glass
import dev.wiptv.design.rememberRowStart
import dev.wiptv.design.wiptvSpotlight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * What you've typed in Search and what it found. The player holds it while a result's page is
 * open, so closing that page comes back to the same results, on the poster you opened.
 */
class SearchState {
    var query by mutableStateOf("")
    internal var found by mutableStateOf<SearchFound?>(null)

    /** Goes up when the saved lists have been refreshed, to search them again. */
    internal var lists by mutableIntStateOf(0)

    /** The card you opened, to come back to. */
    internal var opened: String? = null

    /** The key on the on-screen keyboard you were last on (Left from the results goes back to it). */
    internal var key by mutableStateOf("a")

    fun clear() {
        query = ""
        found = null
        opened = null
        key = "a"
    }
}

/** The matches for [query], and how far along each row and the page are. */
internal class SearchFound(
    val query: String,
    val lists: Int,
    val films: List<IndexedTitle>,
    val shows: List<IndexedTitle>,
    val channels: List<Channel>,
) {
    val page = LazyListState()
    val filmRow = LazyListState()
    val showRow = LazyListState()
    val channelRow = LazyListState()

    val empty: Boolean get() = films.isEmpty() && shows.isEmpty() && channels.isEmpty()
    val firstKey: String? get() = films.firstOrNull()?.cardKey ?: shows.firstOrNull()?.cardKey ?: channels.firstOrNull()?.cardKey
}

private val IndexedTitle.cardKey: String get() = "${kind.name}:$id"
private val Channel.cardKey: String get() = "channel:$id"

private val Edge = 32.dp

/** The space between the keyboard and the results. */
private val ResultsEdge = 24.dp

/** How long after the last letter the search runs. */
private const val PAUSE_MS = 250L

/** The most matches in each row. */
private const val ROW_LIMIT = 30

private const val SPACE = "space"
private const val DELETE = "delete"
private const val CLEAR = "clear"
private const val KEY_COLUMNS = 6
private val KeyRows: List<List<String>> = (('a'..'z') + ('0'..'9')).map { it.toString() }.chunked(KEY_COLUMNS)
private val KeyWidth = 40.dp
private val KeyHeight = 36.dp
private val KeyGap = 4.dp
private val WideKeyWidth = KeyWidth * 2 + KeyGap
private val KeyboardWidth = KeyWidth * KEY_COLUMNS + KeyGap * (KEY_COLUMNS - 1)

/**
 * Search: an on-screen keyboard at the left and, beside it, what your provider has as you type —
 * a row each of films, TV shows and live channels. It looks in the lists kept on the TV
 * ([CatalogIndex]), so nothing is downloaded while you type. OK on a poster opens its page (and
 * closing that comes back here); Menu (≡) does what it does on posters elsewhere; OK on a channel
 * plays it full screen. Right from the keyboard goes to the results; Left from a row's first card
 * goes back to the key you were on.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    login: Login,
    store: VodStore,
    state: SearchState,
    header: @Composable () -> Unit,
    onDetails: (VodKind, Long) -> Unit,
    onResume: (ResumePoint, ResumeAs) -> Unit,
    onWatchChannel: (Channel) -> Unit,
) {
    val context = LocalContext.current
    val menu = rememberWatchMenu()
    val watched = remember(menu.version) { store.watched() }

    val keys = remember { mutableMapOf<String, FocusRequester>() }
    fun keyFocus(key: String) = keys.getOrPut(key) { FocusRequester() }
    val cardFocus = remember { FocusRequester() }
    // A card to move focus to: the one you'd opened, or the first when the results change under you.
    var target by remember { mutableStateOf(state.opened.takeIf { state.found != null }) }
    var inResults by remember { mutableStateOf(false) }

    suspend fun focusOn(requester: FocusRequester): Boolean {
        repeat(20) {
            if (runCatching { requester.requestFocus() }.isSuccess) return true
            delay(50)
        }
        return false
    }
    LaunchedEffect(Unit) {
        if (target == null) focusOn(keyFocus(state.key))
        state.opened = null
    }
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (!focusOn(cardFocus)) focusOn(keyFocus(state.key))
        target = null
    }

    // The saved lists: refreshed if they're a day old, and searched again once that's done (unless
    // you're already looking through the results).
    var status by remember { mutableStateOf<CatalogIndex.Status?>(null) }
    LaunchedEffect(login) {
        CatalogIndex.refreshIfStale(context, login)
        var refreshing = false
        while (true) {
            val now = try {
                withContext(Dispatchers.IO) { CatalogIndex.status(context) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                break
            }
            status = now
            if (refreshing && !now.refreshing && !inResults) state.lists++
            refreshing = now.refreshing
            if (!refreshing) break
            delay(3_000)
        }
    }

    // Shortly after you stop typing, rather than on every letter.
    val text = state.query.trim()
    LaunchedEffect(text, state.lists) {
        if (text.length < 2) {
            state.found = null
            return@LaunchedEffect
        }
        if (state.found?.let { it.query == text && it.lists == state.lists } == true) return@LaunchedEffect
        delay(PAUSE_MS)
        val lists = state.lists
        val found = try {
            withContext(Dispatchers.IO) {
                SearchFound(
                    query = text,
                    lists = lists,
                    films = CatalogIndex.search(context, text, ROW_LIMIT, VodKind.MOVIE, GroupPrefs(context, "movie-groups").hidden()),
                    shows = CatalogIndex.search(context, text, ROW_LIMIT, VodKind.SERIES, GroupPrefs(context, "series-groups").hidden()),
                    channels = CatalogIndex.searchChannels(context, text, ROW_LIMIT, GroupPrefs(context).hidden()),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SearchFound(text, lists, emptyList(), emptyList(), emptyList())
        }
        // Moved on to the old results already: carry on from the first of the new ones.
        val moved = inResults
        state.found = found
        if (moved) {
            val first = found.firstKey
            if (first != null) target = first else focusOn(keyFocus(state.key))
        }
    }

    fun press(key: String) {
        state.key = key
        when (key) {
            // One space at a time, and none before the first letter.
            SPACE -> if (state.query.isNotEmpty() && !state.query.endsWith(' ')) state.query += " "
            DELETE -> state.query = state.query.dropLast(1)
            CLEAR -> state.query = ""
            else -> state.query += key
        }
    }

    val open: (IndexedTitle) -> Unit = { title ->
        state.opened = title.cardKey
        onDetails(title.kind, title.id)
    }
    // Menu on a poster: the same choices as in Movies, TV Shows and My Page.
    val posterMenu: (IndexedTitle) -> Unit = { t ->
        val item = VodItem(t.kind, t.id, t.name, t.poster, t.categoryId, null, t.extension, year = t.year)
        menu.open(
            if (t.kind == VodKind.MOVIE) {
                val point = store.resumePoint("movie:${t.id}")
                val startOver: (() -> Unit)? = point?.let { p ->
                    {
                        state.opened = t.cardKey
                        onResume(p, ResumeAs.START_OVER)
                    }
                }
                WatchChoices.film(store, t.id, t.name, item, startOver)
            } else {
                WatchChoices.series(store, login, item, null)
            },
        )
    }

    val found = state.found
    val hasResults = found != null && !found.empty

    Box(modifier = Modifier.fillMaxSize().wiptvSpotlight()) {
        Column(modifier = Modifier.fillMaxSize().padding(top = 20.dp)) {
            Box(modifier = Modifier.padding(horizontal = Edge)) { header() }
            Row(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 18.dp)) {
                Column(modifier = Modifier.padding(start = Edge).width(KeyboardWidth)) {
                    QueryBox(state.query)
                    Column(modifier = Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(KeyGap)) {
                        // With nothing found there's nowhere to go to the right.
                        val edge = if (hasResults) FocusRequester.Default else FocusRequester.Cancel
                        for (row in KeyRows) {
                            Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
                                for (key in row) {
                                    KeyButton(
                                        label = key.uppercase(),
                                        onClick = { press(key) },
                                        modifier = Modifier
                                            .width(KeyWidth)
                                            .focusRequester(keyFocus(key))
                                            .focusProperties { if (key == row.last()) right = edge }
                                            .onFocusChanged { if (it.isFocused) state.key = key },
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(KeyGap)) {
                            for ((key, label) in listOf(SPACE to "Space", DELETE to "Delete", CLEAR to "Clear")) {
                                KeyButton(
                                    label = label,
                                    onClick = { press(key) },
                                    modifier = Modifier
                                        .width(WideKeyWidth)
                                        .focusRequester(keyFocus(key))
                                        .focusProperties {
                                            down = FocusRequester.Cancel
                                            if (key == CLEAR) right = edge
                                        }
                                        .onFocusChanged { if (it.isFocused) state.key = key },
                                )
                            }
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight().onFocusChanged { inResults = it.hasFocus }) {
                    if (found != null && hasResults) {
                        // A new page for each search, so it starts at its top.
                        key(found) {
                            PivotScrolling(pivot = 34.dp, alwaysAlign = true) {
                                LazyColumn(
                                    state = found.page,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = 40.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    val back = keyFocus(state.key)
                                    for ((title, titles, row) in listOf(
                                        Triple("Films", found.films, found.filmRow),
                                        Triple("TV shows", found.shows, found.showRow),
                                    )) {
                                        if (titles.isNotEmpty()) item(key = title) {
                                            ResultRow(title, titles, { it.cardKey }, row, target) { t, first, modifier ->
                                                PosterCard(
                                                    name = t.name,
                                                    posterUrl = t.poster,
                                                    onClick = { open(t) },
                                                    modifier = modifier
                                                        .resultFocus(t.cardKey == target, cardFocus, back.takeIf { first })
                                                        .onMenuKey { posterMenu(t) },
                                                    badges = { if ("${t.kind.name.lowercase()}:${t.id}" in watched) WatchedBadge() },
                                                )
                                            }
                                        }
                                    }
                                    if (found.channels.isNotEmpty()) item(key = "channels") {
                                        ResultRow("Live channels", found.channels, { it.cardKey }, found.channelRow, target) { channel, first, modifier ->
                                            ChannelCard(
                                                channel = channel,
                                                onClick = { onWatchChannel(channel) },
                                                modifier = modifier.resultFocus(channel.cardKey == target, cardFocus, back.takeIf { first }),
                                                showQuality = true,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = when {
                                text.length < 2 -> "Type the name of a film, a TV show or a channel."
                                found == null || found.query != text -> "Searching…"
                                status?.refreshing == true ->
                                    "Still reading your provider's list. Anything that matches shows here as soon as it's done."
                                status?.let { it.films + it.series == 0 } == true ->
                                    "Couldn't read your provider's list. It tries again each time you open Search."
                                else -> "Nothing found for “$text”."
                            },
                            modifier = Modifier.padding(start = ResultsEdge, top = 10.dp, end = Edge),
                            style = WiptvType.body.copy(color = WiptvColors.secondary),
                        )
                    }
                }
            }
        }
    }
    WatchMenuHost(menu)
}

/** One row of results. Moving into it lands on its first card, or on [target] when that's in it. */
@Composable
private fun <T> ResultRow(
    title: String,
    items: List<T>,
    keyOf: (T) -> String,
    state: LazyListState,
    target: String?,
    card: @Composable (item: T, first: Boolean, modifier: Modifier) -> Unit,
) {
    val rowStart = rememberRowStart()
    val start = target?.takeIf { wanted -> items.any { keyOf(it) == wanted } } ?: keyOf(items.first())
    SectionRow(title = title, edge = ResultsEdge, rowModifier = rowStart.rowModifier(start), state = state) {
        itemsIndexed(items, key = { _, item -> keyOf(item) }) { index, item ->
            card(item, index == 0, rowStart.card(keyOf(item)))
        }
    }
}

/** [requester] when this card is the one to focus, and Left to the keyboard from a row's first card. */
private fun Modifier.resultFocus(wanted: Boolean, requester: FocusRequester, back: FocusRequester?): Modifier =
    then(if (wanted) Modifier.focusRequester(requester) else Modifier)
        .then(if (back != null) Modifier.focusProperties { left = back } else Modifier)

/** What you've typed, with a cursor. It isn't focusable: the keyboard under it does the typing. */
@Composable
private fun QueryBox(query: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .glass(WiptvShapes.card, Glass.Sheet)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SearchIcon(color = WiptvColors.secondary, size = 16.dp)
        Text(
            // The end of a long search, where you're typing.
            text = if (query.isEmpty()) "Films, shows, channels" else (if (query.length > 22) "…" + query.takeLast(21) else query) + "|",
            maxLines = 1,
            softWrap = false,
            style = WiptvType.control.copy(color = if (query.isEmpty()) WiptvColors.quiet else WiptvColors.text),
        )
    }
}

/** A key on the on-screen keyboard: a dark fill, turning white with dark text when focused. */
@Composable
private fun KeyButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(KeyHeight),
        shape = ClickableSurfaceDefaults.shape(shape = WiptvShapes.small),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = WiptvColors.buttonFill,
            contentColor = WiptvColors.text,
            focusedContainerColor = WiptvColors.focus,
            focusedContentColor = WiptvColors.onLight,
            pressedContainerColor = WiptvColors.focus,
            pressedContentColor = WiptvColors.onLight,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = label, maxLines = 1, style = WiptvType.control)
        }
    }
}
