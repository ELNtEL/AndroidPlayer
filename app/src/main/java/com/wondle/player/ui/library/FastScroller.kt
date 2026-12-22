package com.wondle.player.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/** Drag the right edge to jump through a long list. Hidden when the list is short. */
@Composable
fun FastScroller(
    listState: LazyListState,
    itemCount: Int,
    label: (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    if (itemCount < 60) return
    val count by rememberUpdatedState(itemCount)
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val scrollFraction by remember {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo.size
            (listState.firstVisibleItemIndex / (count - visible).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        }
    }

    // One collector that drops stale positions, instead of one scroll request per touch event.
    LaunchedEffect(listState) {
        snapshotFlow { dragFraction?.let { (it * (count - 1)).roundToInt() } }
            .collectLatest { index -> if (index != null) listState.scrollToItem(index) }
    }

    BoxWithConstraints(modifier.fillMaxHeight().width(24.dp)) {
        val thumbHeight = 52.dp
        val travelPx = with(LocalDensity.current) { (maxHeight - thumbHeight).toPx() }.coerceAtLeast(1f)
        val halfThumbPx = with(LocalDensity.current) { thumbHeight.toPx() / 2 }

        Box(
            Modifier.fillMaxHeight().width(24.dp).pointerInput(travelPx) {
                fun fractionAt(y: Float) = ((y - halfThumbPx) / travelPx).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    try {
                        dragFraction = fractionAt(down.position.y)
                        verticalDrag(down.id) {
                            it.consume()
                            dragFraction = fractionAt(it.position.y)
                        }
                    } finally {
                        dragFraction = null
                    }
                }
            },
        )
        val dragging = dragFraction != null
        Box(
            Modifier
                .align(Alignment.TopEnd)
                // Reading the position inside this lambda moves the thumb without recomposing.
                .offset { IntOffset(-6.dp.roundToPx(), ((dragFraction ?: scrollFraction) * travelPx).roundToInt()) }
                .size(width = 4.dp, height = thumbHeight)
                .clip(CircleShape)
                .background(if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        )
        val bubble = dragFraction?.let { label((it * (count - 1)).roundToInt()) }
        if (bubble != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(-36.dp.roundToPx(), ((dragFraction ?: 0f) * travelPx).roundToInt()) }
                    .wrapContentSize(Alignment.TopEnd, unbounded = true)
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(bubble, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
