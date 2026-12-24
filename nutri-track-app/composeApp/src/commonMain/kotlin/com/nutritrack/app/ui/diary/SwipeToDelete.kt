package com.nutritrack.app.ui.diary

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_delete
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/**
 * A diary row that is deleted by one swipe towards the start of the line (left, in the app's languages), S5-03. The
 * row follows the finger over a red field with the bin; let go past [SwipeToDelete.DISTANCE] of its width, or
 * flicked, it goes, and [onDelete] shows the Undo. Let go earlier, it comes back.
 *
 * Only that direction is taken, and only once the finger has clearly moved sideways: a swipe the other way on a row
 * still changes the day, and scrolling the list is not disturbed. The same delete is an accessibility action of the
 * row and a button of its sheet, so nobody needs the gesture.
 *
 * @param enabled false while entries are being selected: there a swipe would be one gesture too many
 */
@Composable
internal fun SwipeToDelete(
    enabled: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val delete by rememberUpdatedState(onDelete)
    // Towards the start of the line: -1 where lines run left to right.
    val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    Box(
        modifier
            .clipToBounds()
            .pointerInput(enabled, towardsStart) {
                if (!enabled) return@pointerInput
                val flick = SwipeToDelete.FLICK.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var taken = false
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        // The other way is not this row's: it is left to the day.
                        if (over * towardsStart > 0f) {
                            change.consume()
                            taken = true
                        }
                    }
                    if (start == null || !taken) return@awaitEachGesture
                    val velocity = VelocityTracker()
                    velocity.addPosition(start.uptimeMillis, start.position)
                    var moved = offset.value
                    val ended = horizontalDrag(start.id) { change ->
                        velocity.addPosition(change.uptimeMillis, change.position)
                        // Never past its place the other way.
                        moved += change.positionChange().x
                        moved = if (towardsStart < 0f) moved.coerceAtMost(0f) else moved.coerceAtLeast(0f)
                        val to = moved
                        scope.launch { offset.snapTo(to) }
                        change.consume()
                    }
                    val width = size.width.toFloat()
                    val speed = velocity.calculateVelocity().x * towardsStart
                    val far = abs(moved) > width * SwipeToDelete.DISTANCE
                    val flicked = speed > flick && abs(moved) > width * SwipeToDelete.FLICK_DISTANCE
                    scope.launch {
                        if (ended && (far || flicked)) {
                            offset.animateTo(width * towardsStart)
                            delete()
                        } else {
                            offset.animateTo(0f)
                        }
                    }
                }
            },
    ) {
        if (offset.value != 0f) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.errorContainer)) {
                Icon(
                    painterResource(Res.drawable.ic_delete),
                    // The row says what it does; this is only what is seen under it.
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(horizontal = 24.dp).size(24.dp),
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) { content() }
    }
}

internal object SwipeToDelete {
    /** The part of the row's width past which letting go deletes. */
    const val DISTANCE = 0.4f

    /** A flick deletes from here already. */
    const val FLICK_DISTANCE = 0.15f

    /** How fast a flick is. */
    val FLICK = 800.dp
}
