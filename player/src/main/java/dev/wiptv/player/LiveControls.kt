package dev.wiptv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import dev.wiptv.design.Glass
import dev.wiptv.design.KeyHints
import dev.wiptv.design.WiptvColors
import dev.wiptv.design.WiptvShapes
import dev.wiptv.design.glass
import kotlinx.coroutines.delay

/** The buttons along the bottom of Live TV full screen, in order. */
internal enum class LiveControl(val label: String) {
    RESTART("Play from start"),
    CHANNELS("Channels"),
    GUIDE("Guide"),
    SPORT("Sport"),
    SLEEP("Sleep timer"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
}

/**
 * Over the live picture: along the top, the channel's logo, its number and name with LIVE and its
 * quality, what's on with its times and a line or two about it, and the clock; along the bottom,
 * how far through the programme it is, the round buttons (Play from start on catch-up channels,
 * Channels, Guide, Sport, Sleep timer), then Audio and Subtitles. The highlighted button is white
 * with its name above it; with none highlighted, a quiet line says what the remote does.
 */
@Composable
internal fun LiveOverlay(
    channel: Channel,
    programme: Programme?,
    next: Programme?,
    favourite: Boolean,
    groupName: String,
    index: Int,
    total: Int,
    previous: Channel?,
    pictureQuality: String?,
    controls: List<LiveControl>,
    lit: LiveControl?,
    subtitlesOn: Boolean,
    note: String?,
) {
    val now = rememberNow()
    Box(modifier = Modifier.fillMaxSize()) {
        // Soft dark bands behind the text at the top and bottom.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(190.dp)
                .background(Brush.verticalGradient(listOf(WiptvColors.background.copy(alpha = 0.88f), WiptvColors.background.copy(alpha = 0.55f), Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(200.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, WiptvColors.background.copy(alpha = 0.8f), WiptvColors.background.copy(alpha = 0.92f)))),
        )

        // The channel and what's on.
        Row(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = 42.dp, end = 42.dp, top = 26.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 60.dp)
                    .background(WiptvColors.elevated.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (channel.logo != null) {
                    AsyncImage(model = channel.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                } else {
                    Text(channel.number.toString(), style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = WiptvColors.text))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                val label = remember(channel.name) { ChannelLabels.of(channel.name) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${channel.number}  " + (if (favourite) "★ " else "") + label.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = WiptvColors.text),
                    )
                    Text(
                        text = "LIVE",
                        modifier = Modifier
                            .background(WiptvColors.live, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color.White),
                    )
                    label.quality?.let { QualityBadge(it) }
                    pictureQuality?.let { QualityBadge(it) }
                    if (channel.catchUp) CatchUpBadge()
                }
                if (programme != null) {
                    Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = programme.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = WiptvColors.text),
                        )
                        Text(
                            text = "  ·  " + timeRange(programme),
                            maxLines = 1,
                            style = TextStyle(fontSize = 13.sp, color = WiptvColors.secondary),
                        )
                    }
                    if (programme.description.isNotBlank()) {
                        Text(
                            text = programme.description,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp).fillMaxWidth(0.8f),
                            style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, color = WiptvColors.secondary),
                        )
                    }
                } else {
                    Text(
                        text = "No guide for this channel",
                        modifier = Modifier.padding(top = 4.dp),
                        style = TextStyle(fontSize = 13.sp, color = WiptvColors.quiet),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(text = timeOf(now), style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = WiptvColors.text))
                Text(
                    text = "$groupName · ${index + 1} of $total",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(220.dp).padding(top = 2.dp),
                    style = TextStyle(fontSize = 11.sp, color = WiptvColors.quiet, textAlign = androidx.compose.ui.text.style.TextAlign.End),
                )
            }
        }

        // How far through, the buttons, and what the remote does.
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 42.dp, end = 42.dp, bottom = 22.dp),
        ) {
            if (programme != null) {
                if (next != null) {
                    Text(
                        text = "Next  ${timeOf(next.start)}  ${next.title}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.End).padding(bottom = 4.dp),
                        style = TextStyle(fontSize = 11.sp, color = WiptvColors.quiet),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = timeOf(programme.start), style = TextStyle(fontSize = 11.sp, color = WiptvColors.secondary))
                    val length = (programme.end - programme.start).coerceAtLeast(1)
                    val fraction = ((now - programme.start).toFloat() / length).coerceIn(0f, 1f)
                    Box(modifier = Modifier.weight(1f).padding(horizontal = 12.dp).height(12.dp), contentAlignment = Alignment.CenterStart) {
                        Box(Modifier.fillMaxWidth().height(4.dp).background(WiptvColors.elevated, RoundedCornerShape(2.dp)))
                        Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(WiptvColors.progress, RoundedCornerShape(2.dp)))
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .offset(x = (maxWidth * fraction - 5.dp).coerceAtLeast(0.dp))
                                    .size(10.dp)
                                    .background(WiptvColors.focus, CircleShape),
                            )
                        }
                    }
                    Text(text = timeOf(programme.end), style = TextStyle(fontSize = 11.sp, color = WiptvColors.secondary))
                }
            }

            Row(modifier = Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                    controls.filter { it != LiveControl.AUDIO && it != LiveControl.SUBTITLES }.forEach { control ->
                        Labelled(label = control.label, lit = lit == control) {
                            RoundButton(
                                glyph = when (control) {
                                    LiveControl.RESTART -> PlayerGlyph.RESTART
                                    LiveControl.CHANNELS -> PlayerGlyph.LIST
                                    LiveControl.GUIDE -> PlayerGlyph.GUIDE
                                    LiveControl.SPORT -> PlayerGlyph.TROPHY
                                    else -> PlayerGlyph.SLEEP
                                },
                                lit = lit == control,
                                size = 40,
                                // A dot while the sleep timer is on.
                                marked = control == LiveControl.SLEEP && SleepTimer.stopAt != null,
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .width(1.dp)
                        .height(24.dp)
                        .background(WiptvColors.quiet.copy(alpha = 0.5f)),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    TrackPill(PlayerGlyph.AUDIO, "Audio", lit = lit == LiveControl.AUDIO)
                    TrackPill(PlayerGlyph.SUBTITLES, if (subtitlesOn) "Subtitles On" else "Subtitles Off", lit = lit == LiveControl.SUBTITLES)
                }
                Spacer(Modifier.weight(1f))
                SleepTimer.describe()?.let {
                    Text(
                        text = it,
                        modifier = Modifier.padding(bottom = 12.dp),
                        style = TextStyle(fontSize = 11.sp, color = WiptvColors.secondary),
                    )
                }
            }

            if (note != null) {
                Text(
                    text = note,
                    modifier = Modifier.padding(top = 10.dp),
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = WiptvColors.text),
                )
            } else {
                KeyHints(
                    hints = if (lit == null) {
                        listOfNotNull(
                            "OK options",
                            "▲▼ change channel",
                            "◀ channels",
                            previous?.let { "▶ back to ${ChannelLabels.of(it.name).name}" },
                            "≡ favourite",
                        )
                    } else {
                        listOf("◀ ▶ choose", "OK select", "▲▼ or Back to leave the buttons")
                    },
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

/** A button with its name over it while it's highlighted, like a tooltip. */
@Composable
internal fun Labelled(label: String, lit: Boolean, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // As wide as the button, so a longer name spills either side of it rather than spacing the row out.
        Box(modifier = Modifier.width(40.dp).height(30.dp), contentAlignment = Alignment.Center) {
            if (lit) {
                Text(
                    text = label,
                    softWrap = false,
                    modifier = Modifier
                        .wrapContentWidth(unbounded = true)
                        .glass(WiptvShapes.pill, Glass.OverVideo)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = WiptvColors.text),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        content()
    }
}

/** Audio or Subtitles: a pill with its symbol, white while highlighted. */
@Composable
internal fun TrackPill(glyph: PlayerGlyph, text: String, lit: Boolean) {
    Row(
        modifier = Modifier
            .padding(bottom = 4.dp)
            .height(36.dp)
            .background(if (lit) WiptvColors.focus else WiptvColors.elevated.copy(alpha = 0.9f), WiptvShapes.pill)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val colour = if (lit) WiptvColors.onLight else WiptvColors.text
        Glyph(glyph, colour, Modifier.size(15.dp))
        Text(text = text, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colour))
    }
}

/** The sleep timer's last minute, at the top of the picture. */
@Composable
internal fun SleepReminder(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    if (!SleepTimer.endingSoon(now)) return
    val left = ((SleepTimer.stopAt ?: now) - now).coerceAtLeast(0) / 1000
    Text(
        text = "Sleep timer: stopping in ${left}s. Press any key to keep watching.",
        modifier = modifier
            .glass(WiptvShapes.pill, Glass.OverVideo)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = WiptvColors.text),
    )
}

/**
 * Sport, over the right of the live picture: the score centre (today's games with their scores, or
 * the fixtures). OK on a game plays the channel you chose for it, or opens its channel list (Menu
 * always does), and the channel picked plays here full screen. The picture stays undimmed.
 */
@Composable
internal fun LiveSportPanel(login: Login, playingId: Long?, onWatch: (Channel) -> Unit, onDismiss: () -> Unit) {
    val sports = rememberSports(login)
    var choosing by remember { mutableStateOf<Match?>(null) }
    val first = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    val loaded = !sports.all.isNullOrEmpty()

    fun open(match: Match) {
        val picked = sports.picked[match.id]
        if (picked != null && !match.notOnYet()) onWatch(picked) else choosing = match
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        // Onto the first game once the list is there.
        LaunchedEffect(loaded) {
            if (!loaded) return@LaunchedEffect
            repeat(40) {
                if (inside) return@LaunchedEffect
                runCatching { first.requestFocus() }
                delay(50)
            }
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            Box(
                modifier = Modifier
                    .width(470.dp)
                    .fillMaxHeight()
                    .padding(top = 24.dp, bottom = 24.dp, end = 24.dp)
                    .onFocusChanged { inside = it.hasFocus },
            ) {
                ScoreCentre(
                    matches = sports.all,
                    litId = null,
                    playingId = sports.all?.firstOrNull { m -> playingId != null && sports.picked[m.id]?.id == playingId }?.id,
                    onOpen = { open(it) },
                    onChoose = { choosing = it },
                    first = first,
                )
            }
        }
    }
    choosing?.let { match ->
        ChannelPanel(match = match, state = sports, onWatch = onWatch, onDismiss = { choosing = null })
    }
}
