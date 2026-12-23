package com.wondle.player.ui.library

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import com.wondle.player.ui.pixel.Area
import com.wondle.player.ui.pixel.LocalGrid
import com.wondle.player.ui.pixel.at
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The header and the keys move away with the finger while a list scrolls down, and come back as
 * soon as it scrolls up. When the list stops, they glide the rest of the way.
 *
 * [hidden] is only read while drawing, so moving the bars never measures or composes anything again.
 */
@Stable
class HidingBars(private val scope: CoroutineScope) {
    /** How far the bars can move, in real pixels. */
    var distance = 0f

    /** How far they have moved. */
    var hidden by mutableFloatStateOf(0f)
        private set

    internal var list: LazyListState? = null
    private var goingDown = false
    private var glide: Job? = null

    val scrolling = object : NestedScrollConnection {
        // What the list really moved, so the bars stay when there is nothing to scroll.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y != 0f) {
                glide?.cancel()
                goingDown = consumed.y < 0
                hidden = (hidden - consumed.y).coerceIn(0f, distance)
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle()
            return Velocity.Zero
        }
    }

    private fun settle() {
        val list = list ?: return show()
        // Near the start, hiding the header would leave a hole above the first song.
        val nearStart = list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < distance
        glideTo(if (goingDown && !nearStart && list.canScrollForward) distance else 0f)
    }

    fun show() = glideTo(0f)

    private fun glideTo(target: Float) {
        glide?.cancel()
        if (hidden == target) return
        glide = scope.launch {
            animate(hidden, target, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                hidden = value.coerceIn(0f, distance)
            }
        }
    }
}

/**
 * Where a list goes in a [LibraryFrame]. It fills the [whole] screen and runs on below the bars.
 * [area] is what the bars leave free, on the same grid.
 */
class ListSpace(val whole: Area, val area: Area, val bars: HidingBars)

/** A list that hides the bars around it. */
@Composable
fun BoxScope.HidingList(space: ListSpace, state: LazyListState, content: LazyListScope.() -> Unit) {
    val unit = LocalGrid.current.unit
    val bars = space.bars
    DisposableEffect(bars, state) {
        bars.list = state
        onDispose {
            bars.list = null
            bars.show()
        }
    }
    LaunchedEffect(bars, state) {
        // Also after jumping to the start, which isn't scrolling.
        snapshotFlow { state.canScrollBackward }.collect { if (!it) bars.show() }
    }
    val padding = with(LocalDensity.current) {
        PaddingValues(
            top = ((space.area.y - space.whole.y) * unit).toDp(),
            bottom = ((space.whole.bottom - space.area.bottom) * unit).toDp(),
        )
    }
    LazyColumn(Modifier.at(unit, space.whole).nestedScroll(bars.scrolling), state, padding, content = content)
}
