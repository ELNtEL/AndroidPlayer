package com.wondle.player.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.wondle.player.eq.TONE_RANGE
import com.wondle.player.eq.Tone
import com.wondle.player.ui.edition.edition
import com.wondle.player.ui.eq.formatNumber
import com.wondle.player.ui.formatDuration
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.BigCover
import com.wondle.player.ui.pixel.DIAL_SWEEP
import com.wondle.player.ui.pixel.DeviceScreen
import com.wondle.player.ui.pixel.Icon
import com.wondle.player.ui.pixel.KeyStyle
import com.wondle.player.ui.pixel.LocalDevice
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.MENU_ROW_HEIGHT
import com.wondle.player.ui.pixel.PixelKey
import com.wondle.player.ui.pixel.PlayerLayout
import com.wondle.player.ui.pixel.TONE_TRACK_WIDTH
import com.wondle.player.ui.pixel.at
import com.wondle.player.ui.pixel.drawDial
import com.wondle.player.ui.pixel.drawHeader
import com.wondle.player.ui.pixel.drawMenuRow
import com.wondle.player.ui.pixel.drawPlayerTop
import com.wondle.player.ui.pixel.drawTone
import com.wondle.player.ui.pixel.pixelHeight
import com.wondle.player.ui.pixel.pixels
import com.wondle.player.ui.theme.ListText
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

class PlayerActions(
    val togglePlay: () -> Unit = {},
    val next: () -> Unit = {},
    val previous: () -> Unit = {},
    val seekTo: (Long) -> Unit = {},
    val toggleShuffle: () -> Unit = {},
    val cycleRepeat: () -> Unit = {},
    val setTone: (Tone) -> Unit = {},
    val openQueue: () -> Unit = {},
    val openEq: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val setTimer: (minutes: Int) -> Unit = {},
    val stopAfterSong: () -> Unit = {},
    val cancelTimer: () -> Unit = {},
    val keep: () -> Unit = {},
    val close: () -> Unit = {},
)

/** Polls the position, because players don't send an event for every moment that passes. */
@Composable
fun rememberPosition(mediaId: String?, isPlaying: Boolean, position: () -> Long): Long {
    var value by remember(mediaId) { mutableLongStateOf(position()) }
    LaunchedEffect(mediaId, isPlaying) {
        while (true) {
            value = position()
            delay(if (isPlaying) 200 else 500)
        }
    }
    return value
}

private enum class Menu { Main, Timer }

/** Whether a song from YouTube is on the phone too. */
sealed interface KeepState {
    data object NotKept : KeepState
    data object Kept : KeepState
    data class Saving(val percent: Int?) : KeepState
}

/**
 * @param timer describes the running sleep timer, or is null when it is off.
 * @param keep null for songs that are on the phone anyway.
 */
@Composable
fun PlayerScreen(
    state: PlayerUiState,
    position: () -> Long,
    cover: BigCover?,
    actions: PlayerActions,
    eqOn: Boolean = false,
    tone: Tone = Tone(),
    timer: String? = null,
    keep: KeepState? = null,
) {
    val item = state.current ?: return
    val grid = LocalGrid.current
    val colors = LocalDevice.current
    val layout = remember(grid) { PlayerLayout(grid, edition.playerEnd) }
    var menu by rememberSaveable { mutableStateOf<Menu?>(null) }

    val positionMs = rememberPosition(item.mediaId, state.isPlaying, position)
    var turned by remember(item.mediaId) { mutableStateOf<Float?>(null) } // While the dial is held
    val played = if (state.durationMs > 0) (positionMs / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val fraction = turned ?: played
    var seeks by remember(item.mediaId) { mutableIntStateOf(0) }
    val shownMs = turned?.let { (it * state.durationMs).toLong() } ?: positionMs.coerceAtMost(maxOf(state.durationMs, 0))

    val time = formatDuration(shownMs)

    val picture = remember(cover, layout) {
        cover?.let { it.colors.pixelate(it.source, layout.picture.width, layout.picture.height) }
    }

    DeviceScreen(
        layout.screen,
        edition.playerLabel,
        lightOn = state.isPlaying,
        paint = {
            if (menu == null) {
                drawPlayerTop(colors, layout.lcd, if (state.isLoading) "TUNING IN" else edition.trackLabel(state.index + 1, state.queue.size), eqOn)
                val at = layout.picture
                if (picture != null) image(picture, at.x, at.y, colors.lcdInk) else rect(at.x, at.y, at.width, at.height, colors.lcdDim)
            } else {
                drawHeader(colors, layout.lcd, if (menu == Menu.Main) "MENU" else "SLEEP TIMER", back = true)
            }
        },
        grille = layout.end == null,
        lines = Area(layout.lcd.x, layout.lcd.y, layout.lcd.width, layout.picture.bottom + 1 - layout.lcd.y),
    ) {
        if (menu == null) {
            val ink = Color(colors.lcdInk)
            Column(Modifier.at(grid.unit, layout.text).clearAndSetSemantics { }, Arrangement.Center) {
                Text(item.title, Modifier.weight(1f, fill = false), ink, style = ListText.large, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(item.artist ?: "Unknown artist", Modifier.weight(1f), ink, style = ListText.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(time, color = ink, style = ListText.detail, maxLines = 1)
                }
            }
            val close by rememberUpdatedState(actions.close)
            Box(
                Modifier
                    .at(grid.unit, layout.lcd)
                    .semantics { contentDescription = "${item.title}, ${item.artist ?: "unknown artist"}" }
                    .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Open menu") { menu = Menu.Main }
                    // Swipe down to go back to the library.
                    .pointerInput(Unit) {
                        var distance = 0f
                        detectVerticalDragGestures(
                            onDragStart = { distance = 0f },
                            onDragEnd = { if (distance > size.height / 5) close() },
                        ) { change, delta ->
                            change.consume()
                            distance += delta
                        }
                    },
            )
        } else {
            PlayerMenu(layout, menu!!, { menu = it }, state, timer, eqOn, actions)
        }

        Dial(
            layout.dial, fraction, state.durationMs, shownMs,
            onTurn = { turned = it },
            onSeek = {
                turned = it
                actions.seekTo((it * state.durationMs).toLong())
                seeks++
            },
        )
        // The player needs a moment to get there, so hold the dial where the finger left it.
        LaunchedEffect(seeks) {
            if (seeks == 0) return@LaunchedEffect
            for (attempt in 1..15) {
                delay(100)
                val held = turned ?: break
                if (abs(position() - held * state.durationMs) < 1_500) break
            }
            turned = null
        }

        ToneSlider(layout.tones[0], "LOW", "Low tones", tone.low, eqOn, actions.openEq) { actions.setTone(tone.copy(low = it)) }
        ToneSlider(layout.tones[1], "MID", "Middle tones", tone.mid, eqOn, actions.openEq) { actions.setTone(tone.copy(mid = it)) }
        ToneSlider(layout.tones[2], "HI", "High tones", tone.high, eqOn, actions.openEq) { actions.setTone(tone.copy(high = it)) }

        PixelKey(layout.playKeys[0], "Previous", actions.previous, KeyStyle.Cream, icon = Icon.Previous)
        PixelKey(
            layout.playKeys[1], if (state.isPlaying) "Pause" else "Play", actions.togglePlay, KeyStyle.Main,
            icon = if (state.isPlaying) Icon.Pause else Icon.BigPlay,
        )
        PixelKey(layout.playKeys[2], "Next", actions.next, KeyStyle.Cream, icon = Icon.Next)
        PixelKey(layout.bottomKeys[0], "Library", actions.close, text = "LIBRARY")
        PixelKey(layout.bottomKeys[1], "Queue", actions.openQueue, text = "QUEUE")
        // Shuffle is in the menu too, so this key can offer to save the song instead.
        if (edition.hasPlayerKey) {
            edition.PlayerKey(layout.bottomKeys[2], item, keep, actions.keep)
        } else if (keep != null) {
            PixelKey(
                layout.bottomKeys[2],
                when (keep) {
                    KeepState.NotKept -> "Keep on this phone"
                    KeepState.Kept -> "Kept on this phone"
                    is KeepState.Saving -> "Saving to this phone"
                },
                actions.keep, KeyStyle.Main,
                text = when (keep) {
                    KeepState.NotKept -> "KEEP"
                    KeepState.Kept -> "KEPT"
                    is KeepState.Saving -> keep.percent?.let { "$it%" } ?: "SAVING"
                },
                lit = keep != KeepState.NotKept, enabled = keep == KeepState.NotKept,
            )
        } else PixelKey(
            layout.bottomKeys[2], "Shuffle", actions.toggleShuffle, text = "SHUFFLE", lit = state.shuffled,
            state = if (state.shuffled) "On" else "Off",
        )
        layout.end?.let { edition.PlayerEnd(it) }
    }
}

/** Turning works from wherever the finger lands, so touching the dial never makes the song jump. */
@Composable
private fun Dial(
    at: Area,
    fraction: Float,
    durationMs: Long,
    shownMs: Long,
    onTurn: (Float?) -> Unit,
    onSeek: (Float) -> Unit,
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(fraction)
    val turn by rememberUpdatedState(onTurn)
    val seek by rememberUpdatedState(onSeek)
    val canSeek by rememberUpdatedState(durationMs > 0)
    // A hundred steps are enough to see it move, and save drawing it five times a second.
    val drawn = (fraction * 100).roundToInt() / 100f
    Box(
        Modifier
            .at(unit, at)
            .semantics {
                contentDescription = "Position in the song"
                stateDescription = "${formatDuration(shownMs)} of ${formatDuration(durationMs)}"
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress {
                    onSeek(it.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                fun angle(p: Offset) =
                    Math.toDegrees(atan2((p.x - size.width / 2).toDouble(), (size.height / 2 - p.y).toDouble())).toFloat()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    if (!canSeek) return@awaitEachGesture
                    var last = angle(down.position)
                    var value = current
                    var step = (value * 40).toInt()
                    var moved = false
                    val finished = drag(down.id) { change ->
                        change.consume()
                        // Right in the middle, the smallest movement would be half a turn.
                        val fromMiddle = hypot(change.position.x - size.width / 2, change.position.y - size.height / 2)
                        val now = angle(change.position)
                        var delta = now - last
                        if (delta > 180) delta -= 360 else if (delta < -180) delta += 360
                        last = now
                        if (fromMiddle < 5 * unit) return@drag
                        moved = true
                        value = (value + delta / DIAL_SWEEP).coerceIn(0f, 1f)
                        turn(value)
                        if ((value * 40).toInt() != step) {
                            step = (value * 40).toInt()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    if (finished && moved) seek(value) else turn(null)
                }
            }
            .pixels(unit) { drawDial(colors, drawn) },
    )
}

/** Drag sideways to change it, tap to open the equalizer. */
@Composable
private fun ToneSlider(
    at: Area,
    label: String,
    description: String,
    gain: Double,
    on: Boolean,
    onTap: () -> Unit,
    onChange: (Double) -> Unit,
) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val current by rememberUpdatedState(gain)
    val change by rememberUpdatedState(onChange)
    val tap by rememberUpdatedState(onTap)
    val limit = TONE_RANGE.endInclusive
    fun tidy(value: Double) = (value * 2).roundToInt() / 2.0 // Half a decibel at a time
    Box(
        Modifier
            .at(unit, at)
            .semantics {
                contentDescription = description
                stateDescription = "${formatNumber(gain, 1)} decibels"
                progressBarRangeInfo = ProgressBarRangeInfo(gain.toFloat(), -limit.toFloat()..limit.toFloat(), 23)
                setProgress {
                    change(tidy(it.toDouble().coerceIn(TONE_RANGE)))
                    true
                }
                onClick("Open equalizer") {
                    tap()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val start = current
                    var moved = false
                    val finished = drag(down.id) {
                        val distance = it.position.x - down.position.x
                        if (moved || abs(distance) > viewConfiguration.touchSlop / 2) {
                            moved = true
                            change(tidy((start + distance / (TONE_TRACK_WIDTH * unit) * 2 * limit).coerceIn(TONE_RANGE)))
                        }
                        it.consume()
                    }
                    if (finished && !moved) tap()
                }
            }
            .pixels(unit) {
                val value = if (gain > 0) "+${formatNumber(gain, 1)}" else formatNumber(gain, 1)
                drawTone(colors, label, (gain / limit).toFloat(), value, on)
            },
    )
}

@Composable
private fun PlayerMenu(
    layout: PlayerLayout,
    menu: Menu,
    onMenu: (Menu?) -> Unit,
    state: PlayerUiState,
    timer: String?,
    eqOn: Boolean,
    actions: PlayerActions,
) {
    val unit = LocalGrid.current.unit
    fun back() = onMenu(if (menu == Menu.Timer) Menu.Main else null)
    BackHandler { back() }
    val lcd = layout.lcd
    Box(
        Modifier.at(unit, Area(lcd.x, lcd.y, lcd.width, 12))
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Back", role = Role.Button) { back() }
            .semantics { contentDescription = "Back" },
    )
    Column(Modifier.at(unit, Area(lcd.x, lcd.y + 13, lcd.width, lcd.height - 14)).verticalScroll(rememberScrollState())) {
        when (menu) {
            Menu.Main -> {
                MenuRow(
                    "REPEAT",
                    when (state.repeatMode) {
                        Player.REPEAT_MODE_ONE -> "ONE SONG"
                        Player.REPEAT_MODE_ALL -> "ALL"
                        else -> "OFF"
                    },
                    actions.cycleRepeat,
                )
                MenuRow("SHUFFLE", if (state.shuffled) "ON" else "OFF", actions.toggleShuffle)
                MenuRow("SLEEP", timer ?: "OFF") { onMenu(Menu.Timer) }
                MenuRow("EQUALIZER", if (eqOn) "ON" else "OFF") {
                    onMenu(null)
                    actions.openEq()
                }
                MenuRow("SETTINGS", "") {
                    onMenu(null)
                    actions.openSettings()
                }
            }
            Menu.Timer -> {
                fun choose(action: () -> Unit) {
                    action()
                    onMenu(null)
                }
                if (timer != null) MenuRow("TURN OFF", timer) { choose(actions.cancelTimer) }
                for (minutes in listOf(10, 20, 30, 45, 60, 90)) MenuRow("$minutes MIN", "") { choose { actions.setTimer(minutes) } }
                MenuRow("END OF SONG", "") { choose(actions.stopAfterSong) }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, value: String, onClick: () -> Unit) {
    val unit = LocalGrid.current.unit
    val colors = LocalDevice.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        Modifier
            .pixelHeight(unit, MENU_ROW_HEIGHT)
            .semantics {
                contentDescription = label
                stateDescription = value
            }
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .pixels(unit) { drawMenuRow(colors, label, value, pressed) },
    )
}
