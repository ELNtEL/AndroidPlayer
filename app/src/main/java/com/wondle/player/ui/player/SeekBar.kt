package com.wondle.player.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.wondle.player.ui.formatDuration
import kotlinx.coroutines.delay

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

/** Like a tuning dial: a thin line and an upright needle. */
@Composable
fun SeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val duration by rememberUpdatedState(durationMs)
    val seek by rememberUpdatedState(onSeek)
    val fraction = dragFraction
        ?: if (durationMs > 0) (positionMs / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val shownMs = dragFraction?.let { (it * durationMs).toLong() } ?: positionMs.coerceAtMost(durationMs)

    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                    contentDescription = "Position"
                    stateDescription = "${formatDuration(shownMs)} of ${formatDuration(durationMs)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { target ->
                        seek((target.coerceIn(0f, 1f) * duration).toLong())
                        true
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                        val down = awaitFirstDown()
                        if (duration <= 0) return@awaitEachGesture
                        down.consume()
                        try {
                            dragFraction = at(down.position.x)
                            val finished = horizontalDrag(down.id) {
                                it.consume()
                                dragFraction = at(it.position.x)
                            }
                            // Seek once on release: seeking continuously would stutter.
                            if (finished) dragFraction?.let { seek((it * duration).toLong()) }
                        } finally {
                            dragFraction = null
                        }
                    }
                },
        ) {
            val y = size.height / 2
            val x = size.width * fraction
            drawLine(inactive, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
            drawLine(active, Offset(0f, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
            val needle = (if (dragFraction != null) 13.dp else 9.dp).toPx()
            drawLine(active, Offset(x, y - needle), Offset(x, y + needle), 4.dp.toPx(), StrokeCap.Round)
        }
        Row(Modifier.fillMaxWidth()) {
            val style = MaterialTheme.typography.labelMedium
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Text(formatDuration(shownMs), style = style, color = color)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(durationMs), style = style, color = color)
        }
    }
}
