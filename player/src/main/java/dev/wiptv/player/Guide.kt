package dev.wiptv.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import dev.wiptv.design.ListRow
import dev.wiptv.design.WiptvColors
import dev.wiptv.design.WiptvShapes
import dev.wiptv.design.WiptvType
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** How much of the day the guide shows at once, and the width of the channel column. */
private const val WINDOW_MINUTES = 120
private const val WINDOW_MS = WINDOW_MINUTES * 60_000L
private const val HALF_HOUR_MS = 30 * 60_000L
internal val ChannelCellWidth = 248.dp

/**
 * What's on each channel, loaded a channel at a time as rows come on screen, and refreshed
 * every half hour. Kept for as long as the Live TV screen is open.
 */
@Stable
class GuideStore(private val login: Login) {
    private class Entry(val programmes: List<Programme>, val fetched: Long)

    private val entries = mutableStateMapOf<Long, Entry>()

    /** The channel's programmes, or null while they're loading. */
    fun programmes(channelId: Long): List<Programme>? = entries[channelId]?.programmes

    fun nowShowing(channel: Channel, now: Long = System.currentTimeMillis()): Programme? =
        programmes(channel.id)?.firstOrNull { it.isOn(now) }

    /** What's on after the current programme (or the next one to start, between programmes). */
    fun upNext(channel: Channel, now: Long = System.currentTimeMillis()): Programme? {
        val after = nowShowing(channel, now)?.end ?: now
        return programmes(channel.id)?.firstOrNull { it.start >= after }
    }

    /** Loads the channel's guide unless a fresh copy is already here. */
    suspend fun ensure(channel: Channel) {
        val now = System.currentTimeMillis()
        val existing = entries[channel.id]
        if (existing != null && now - existing.fetched < HALF_HOUR_MS) return
        try {
            entries[channel.id] = Entry(Xtream.shortGuide(login, channel.id), now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No guide for this channel right now; show it as empty rather than loading forever.
            if (existing == null) entries[channel.id] = Entry(emptyList(), now)
        }
    }
}

/** The time now, updated every 30 seconds, for the guide's "now" line and progress bars. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** Where the guide starts: the half hour before now. */
fun guideStart(now: Long): Long = now - now % HALF_HOUR_MS

private val clock = DateTimeFormatter.ofPattern("HH:mm")
internal fun timeOf(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(clock)
internal fun timeRange(p: Programme): String = "${timeOf(p.start)}–${timeOf(p.end)}"

/** The times along the top of the guide, every half hour. */
@Composable
fun TimeRuler(windowStart: Long, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Spacer(Modifier.width(ChannelCellWidth))
        BoxWithConstraints(modifier = Modifier.weight(1f).height(18.dp)) {
            val slots = WINDOW_MINUTES / 30
            for (i in 0 until slots) {
                Text(
                    text = timeOf(windowStart + i * HALF_HOUR_MS),
                    modifier = Modifier.offset(x = maxWidth * (i.toFloat() / slots) + 6.dp),
                    style = WiptvType.hint.copy(color = WiptvColors.secondary),
                )
            }
        }
    }
}

/**
 * One channel in the guide: number, logo and name, then its programmes across the next two hours.
 * The whole row is one focusable item; OK on it previews the channel (OK again goes full screen).
 *
 * Programmes are dark blocks, like the full guide's. Focus is a soft fill across the whole row and
 * a short bright bar at its left edge, and what's on now turns white with dark text. The channel
 * in the preview keeps its ▶ and a favourite its ★, whatever has focus.
 */
@Composable
fun GuideRow(
    channel: Channel,
    programmes: List<Programme>?,
    windowStart: Long,
    now: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    favourite: Boolean = false,
    onMenu: (() -> Unit)? = null,
    /** Right on the row: the full guide, opened at this channel. */
    onGuide: (() -> Unit)? = null,
) {
    val label = remember(channel.name) { ChannelLabels.of(channel.name) }
    // The shared list row: no box, a hairline underneath, the soft fill and bar on focus.
    ListRow(
        onClick = onClick,
        modifier = modifier
            // The remote's Menu (≡) button: adds the channel to Favourites, or takes it off.
            // (Holding OK didn't reach the app reliably on the Fire Stick.)
            .onPreviewKeyEvent { event ->
                val action = when (event.nativeKeyEvent.keyCode) {
                    android.view.KeyEvent.KEYCODE_MENU -> onMenu
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> onGuide
                    else -> null
                } ?: return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) action()
                true
            }
            .height(52.dp),
        hairline = true,
        contentPadding = PaddingValues(0.dp),
        horizontalArrangement = Arrangement.Start,
    ) { focused ->
        // Channel: number (▶ when it's in the preview), logo, name (★ when it's a favourite), quality.
        ChannelCell(channel = channel, label = label, playing = playing, favourite = favourite)

        // Programmes, across the same width as the time ruler above, as dark blocks. On the row
        // with focus, what's on now turns white with dark text.
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
            val windowEnd = windowStart + WINDOW_MS
            val shown = withoutOverlaps(programmes.orEmpty()).filter { it.end > windowStart && it.start < windowEnd }
            when {
                programmes == null -> GuideNote("Loading guide…")
                shown.isEmpty() -> GuideNote("Programme information unavailable")
            }
            for (p in shown) {
                val from = (maxOf(p.start, windowStart) - windowStart).toFloat() / WINDOW_MS
                val to = (minOf(p.end, windowEnd) - windowStart).toFloat() / WINDOW_MS
                val on = p.isOn(now)
                val lit = focused && on
                val cellWidth = (maxWidth * (to - from)).coerceAtLeast(2.dp)
                // Room for text inside the block's 10 dp side padding (and its 4 dp gap).
                val room = cellWidth - 24.dp
                Box(
                    modifier = Modifier
                        .offset(x = maxWidth * from)
                        .width(cellWidth)
                        .fillMaxHeight()
                        .padding(end = 4.dp, top = 3.dp, bottom = 3.dp)
                        .background(if (lit) WiptvColors.focus else WiptvColors.surface, RoundedCornerShape(8.dp)),
                ) {
                    if (room >= 16.dp) {
                        Column(
                            modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 10.dp),
                        ) {
                            Text(
                                text = p.title,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                    color = when {
                                        lit -> WiptvColors.onLight
                                        on -> WiptvColors.text
                                        else -> WiptvColors.secondary
                                    },
                                ),
                            )
                            // The time only when it fits: the full range for what's on, the start for later ones.
                            val time = when {
                                on && room >= 84.dp -> timeRange(p)
                                !on && room >= 40.dp -> timeOf(p.start)
                                else -> null
                            }
                            if (time != null) {
                                Text(
                                    text = time,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        lineHeight = 14.sp,
                                        color = if (lit) WiptvColors.onLight.copy(alpha = 0.7f) else WiptvColors.quiet,
                                    ),
                                )
                            }
                        }
                    }
                    // What's on now: how far through it is.
                    if (on) {
                        val progress = ((now - p.start).toFloat() / (p.end - p.start)).coerceIn(0f, 1f)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 4.dp)
                                .height(2.dp)
                                .background(
                                    if (lit) WiptvColors.onLight.copy(alpha = 0.2f) else WiptvColors.elevated,
                                    RoundedCornerShape(1.dp),
                                ),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .fillMaxHeight()
                                    .background(if (lit) WiptvColors.onLight else WiptvColors.progress, RoundedCornerShape(1.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A channel at the left of a guide row (the Live TV guide and the full guide): number, or ▶ when
 * it's in the preview; logo; ★ for a favourite; name; quality and catch-up badges.
 */
@Composable
internal fun ChannelCell(channel: Channel, label: ChannelLabel, playing: Boolean, favourite: Boolean) {
    Row(
        modifier = Modifier.width(ChannelCellWidth).padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (playing) "▶" else channel.number.toString(),
            modifier = Modifier.width(24.dp),
            style = TextStyle(fontSize = 12.sp, color = if (playing) WiptvColors.positive else WiptvColors.quiet),
        )
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 22.dp)
                .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (channel.logo != null) {
                AsyncImage(
                    model = channel.logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (favourite) {
            Text(text = "★", style = TextStyle(fontSize = 13.sp, color = WiptvColors.warning))
        }
        Text(
            text = label.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium,
                color = WiptvColors.text,
            ),
        )
        label.quality?.let { QualityBadge(it) }
        if (channel.catchUp) CatchUpBadge(short = true)
    }
}

/** A small quality tag (FHD, HD, SD) after a channel's name. */
@Composable
internal fun QualityBadge(text: String) {
    SmallBadge(text)
}

/** ⟲ beside a channel's name when it keeps catch-up (the full guide replays its past programmes). */
@Composable
internal fun CatchUpBadge(short: Boolean = false) {
    SmallBadge(if (short) "⟲" else "⟲ Catch-up")
}

/** A small quiet badge after a channel's name (quality, catch-up). */
@Composable
private fun SmallBadge(text: String) {
    Text(
        text = text,
        maxLines = 1,
        modifier = Modifier
            .background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        style = TextStyle(fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold, color = WiptvColors.secondary),
    )
}

/**
 * The provider's guide sometimes lists two programmes in the same slot (both "11:00"), which drew
 * one title on top of the other. Keeps the first of any that start before the previous one ends.
 */
internal fun withoutOverlaps(programmes: List<Programme>): List<Programme> {
    val kept = ArrayList<Programme>(programmes.size)
    for (p in programmes.sortedBy { it.start }) {
        val last = kept.lastOrNull()
        if (last == null || p.start >= last.end) kept += p
    }
    return kept
}

@Composable
private fun GuideNote(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        Text(text = text, style = WiptvType.hint)
    }
}

/** Next to the preview: the channel, what's on now with a progress bar, and what's next. */
@Composable
fun NowPanel(channel: Channel?, programmes: List<Programme>?, now: Long, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (channel == null) {
            Text(
                text = "OK on a channel previews it here. OK again, or Play/Pause, watches it full screen. Right opens the full guide (⟲ channels have catch-up). Menu (≡) adds a favourite.",
                style = TextStyle(fontSize = 13.sp, color = Palette.quiet),
            )
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (channel.logo != null) {
                AsyncImage(
                    model = channel.logo,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 36.dp, height = 22.dp),
                )
            }
            val label = remember(channel.name) { ChannelLabels.of(channel.name) }
            Text(
                text = "▶ ${channel.number} · ${label.name.uppercase()}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
                style = TextStyle(fontSize = 12.sp, letterSpacing = 0.6.sp, color = WiptvColors.secondary),
            )
            label.quality?.let { QualityBadge(it) }
            if (channel.catchUp) CatchUpBadge()
        }

        val current = programmes?.firstOrNull { it.isOn(now) }
        val next = programmes?.firstOrNull { it.start >= (current?.end ?: now) }
        when {
            current != null -> {
                Text(
                    text = current.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, color = WiptvColors.text),
                )
                val minutesLeft = ((current.end - now) / 60_000).coerceAtLeast(0)
                val progress = ((now - current.start).toFloat() / (current.end - current.start)).coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${timeRange(current)} · $minutesLeft min left",
                        style = TextStyle(fontSize = 13.sp, color = WiptvColors.secondary),
                    )
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .height(4.dp)
                            .background(WiptvColors.elevated, RoundedCornerShape(2.dp)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(120.dp * progress)
                                .background(WiptvColors.progress, RoundedCornerShape(2.dp)),
                        )
                    }
                }
                if (current.description.isNotBlank()) {
                    Text(
                        text = current.description,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = WiptvColors.secondary),
                    )
                }
            }
            programmes == null -> Text(text = "Loading guide…", style = TextStyle(fontSize = 13.sp, color = Palette.quiet))
            else -> Text(
                text = "Programme information unavailable",
                style = TextStyle(fontSize = 13.sp, color = Palette.quiet),
            )
        }
        if (next != null) {
            Text(
                text = "Next  ${timeOf(next.start)}  ${next.title}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 12.sp, color = Palette.quiet),
            )
        }
    }
}
