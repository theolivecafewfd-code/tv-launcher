package dev.wiptv.player

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import dev.wiptv.design.ListRow
import dev.wiptv.design.WiptvColors
import dev.wiptv.design.WiptvType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One choice in the Menu (≡) panel. [run] may reach the provider (a whole series' episodes). */
internal class WatchAction(val label: String, val run: suspend () -> Unit)

/** What the Menu panel shows: the title, a line under it, and the choices. */
internal class WatchOptions(val title: String, val subtitle: String?, val actions: List<WatchAction>)

/**
 * The Menu (≡) panel for films, series and episodes: [open] shows it, a choice runs and closes
 * it, and [version] goes up after every change so the page can read the watched marks again.
 */
@Stable
internal class WatchMenuState(private val scope: CoroutineScope, private val context: Context) {
    var options by mutableStateOf<WatchOptions?>(null)
        private set
    var version by mutableIntStateOf(0)
        private set

    fun open(options: WatchOptions) {
        this.options = options
    }

    fun close() {
        options = null
    }

    fun pick(action: WatchAction) {
        options = null
        scope.launch {
            try {
                action.run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, "Couldn't reach your provider. Try again.", Toast.LENGTH_SHORT).show()
            }
            version++
        }
    }
}

@Composable
internal fun rememberWatchMenu(): WatchMenuState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember { WatchMenuState(scope, context) }
}

/**
 * Menu (≡) on a card or page opens [onMenu]: acted on when the key is let go, so one press opens
 * the panel once (and its release doesn't land in the panel).
 */
internal fun Modifier.onMenuKey(onMenu: () -> Unit): Modifier = onKeyEvent { event ->
    if (event.key != Key.Menu) return@onKeyEvent false
    if (event.type == KeyEventType.KeyUp) onMenu()
    true
}

/** The panel itself, down the right like the Sports panels: the title, then one row per choice. */
@Composable
internal fun WatchMenuHost(state: WatchMenuState) {
    val options = state.options ?: return
    val first = remember(options) { FocusRequester() }
    LaunchedEffect(options) {
        repeat(20) {
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
    SidePanel(onDismiss = state::close, restoreFocus = { runCatching { first.requestFocus() } }) {
        Text(
            text = options.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp),
            style = WiptvType.body.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
        )
        Text(
            text = listOfNotNull(options.subtitle, "OK chooses · Back closes").joinToString("  ·  "),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 10.dp, top = 2.dp, bottom = 14.dp),
            style = WiptvType.hint,
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
            itemsIndexed(options.actions, key = { i, a -> "$i:${a.label}" }) { index, action ->
                ListRow(
                    onClick = { state.pick(action) },
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = action.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = WiptvType.control.copy(fontSize = 16.sp, color = WiptvColors.text),
                    )
                }
            }
        }
    }
}

/**
 * The choices for each kind of thing Menu can be pressed on. Each reads the marks as they are
 * now, so the labels say what pressing does ("Mark as watched" or "Mark as unwatched").
 */
internal object WatchChoices {

    /** A film: from a poster, its page or Continue watching. */
    fun film(
        store: VodStore,
        id: Long,
        name: String,
        item: VodItem?,
        playFromStart: (() -> Unit)?,
        onListChanged: (Boolean) -> Unit = {},
    ): WatchOptions {
        val key = "movie:$id"
        val watched = key in store.watched()
        val started = store.resumePoint(key) != null
        val actions = buildList {
            if (playFromStart != null) add(WatchAction("Play from the beginning") { playFromStart() })
            add(WatchAction(if (watched) "Mark as unwatched" else "Mark as watched") { store.setWatched(listOf(key), !watched) })
            if (started) add(WatchAction("Remove from Continue watching") { store.removeResume(key) })
            if (item != null) add(myList(store, item, onListChanged))
        }
        return WatchOptions(name, if (watched) "Film · watched" else "Film", actions)
    }

    /** A series: from a poster or its page. [details] when they're loaded; else they're fetched. */
    fun series(
        store: VodStore,
        login: Login,
        item: VodItem,
        details: SeriesDetails?,
        onListChanged: (Boolean) -> Unit = {},
    ): WatchOptions {
        val watched = "series:${item.id}" in store.watched()
        val started = store.resumePoints().any { it.seriesId == item.id }
        val actions = buildList {
            add(wholeSeries(store, login, item, details, !watched))
            if (started) add(WatchAction("Remove from Continue watching") { store.removeSeriesResume(item.id) })
            add(myList(store, item, onListChanged))
        }
        return WatchOptions(item.name, if (watched) "TV show · watched" else "TV show", actions)
    }

    /** An episode on its series' page. */
    fun episode(
        store: VodStore,
        login: Login,
        item: VodItem,
        details: SeriesDetails,
        episode: Episode,
        playFromStart: () -> Unit,
    ): WatchOptions {
        val all = details.seasons.flatMap { details.episodes[it].orEmpty() }
        val allKeys = all.map { "episode:${it.id}" }
        val key = "episode:${episode.id}"
        val marks = store.watched()
        val watched = key in marks
        val season = details.episodes[episode.season].orEmpty().map { "episode:${it.id}" }
        val seasonWatched = season.isNotEmpty() && marks.containsAll(season)
        val upToHere = allKeys.take(allKeys.indexOf(key) + 1)
        fun change(keys: List<String>, value: Boolean) {
            store.setWatched(keys, value)
            store.syncSeriesWatched(item.id, allKeys)
        }
        val actions = buildList {
            add(WatchAction("Play from the beginning") { playFromStart() })
            add(WatchAction(if (watched) "Mark as unwatched" else "Mark as watched") { change(listOf(key), !watched) })
            if (upToHere.size > 1 && !marks.containsAll(upToHere)) {
                add(WatchAction("Mark all up to here as watched") { change(upToHere, true) })
            }
            if (details.seasons.size > 1) {
                add(WatchAction(if (seasonWatched) "Mark season ${episode.season} as unwatched" else "Mark season ${episode.season} as watched") {
                    change(season, !seasonWatched)
                })
            }
            add(wholeSeries(store, login, item, details, !("series:${item.id}" in marks)))
            if (store.resumePoint(key) != null) add(WatchAction("Remove from Continue watching") { store.removeResume(key) })
        }
        val label = "S${episode.season} E${episode.number}"
        return WatchOptions(item.name, if (watched) "$label · watched" else label, actions)
    }

    /** A Continue watching card: a film or an episode you've started. */
    fun resume(
        store: VodStore,
        login: Login,
        point: ResumePoint,
        playFromStart: () -> Unit,
        onEpisodes: () -> Unit,
    ): WatchOptions {
        val seriesId = point.seriesId
        val actions = buildList {
            add(WatchAction("Play from the beginning") { playFromStart() })
            add(WatchAction("Mark as watched") { store.setWatched(listOf(point.key), true) })
            add(WatchAction("Remove from Continue watching") { store.removeResume(point.key) })
            if (seriesId != null) {
                add(WatchAction("Go to the episodes") { onEpisodes() })
                val series = VodItem(VodKind.SERIES, seriesId, point.title, point.poster, "", null, null)
                add(wholeSeries(store, login, series, null, true))
            }
        }
        val episode = point.subtitle?.substringBefore(" · ")?.ifBlank { null }
        return WatchOptions(point.title, episode ?: "Film", actions)
    }

    /** Marks every episode of a series watched (or not), fetching its episodes if need be. */
    private fun wholeSeries(store: VodStore, login: Login, item: VodItem, details: SeriesDetails?, value: Boolean) =
        WatchAction(if (value) "Mark whole series as watched" else "Mark whole series as unwatched") {
            val d = details ?: Xtream.seriesDetails(login, item)
            val keys = d.seasons.flatMap { d.episodes[it].orEmpty() }.map { "episode:${it.id}" }
            store.setWatched(keys, value)
            store.removeSeriesResume(item.id)
            store.syncSeriesWatched(item.id, keys)
        }

    private fun myList(store: VodStore, item: VodItem, onListChanged: (Boolean) -> Unit): WatchAction {
        val inList = store.favourites().any { it.key == item.key }
        return WatchAction(if (inList) "Remove from My List" else "Add to My List") {
            onListChanged(store.toggleFavourite(item))
        }
    }
}

/** The Menu choices for a Continue watching card on Home or My Page. */
internal fun resumeChoices(store: VodStore, login: Login, point: ResumePoint, onResume: (ResumePoint, ResumeAs) -> Unit) =
    WatchChoices.resume(
        store,
        login,
        point,
        playFromStart = { onResume(point, ResumeAs.START_OVER) },
        onEpisodes = { onResume(point, ResumeAs.EPISODES) },
    )
