package dev.wiptv.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState

// Pages made of whole sections (Home, Sports) scroll by section: focus arriving in one glides it
// to the top, as far as the page goes. The usual scroll-into-view stops as soon as the focused
// button or card fits, which left a section's top (the big card, a day's heading) or the names
// under a row cut off.

/** How long a page takes to glide from one section to the next. */
private const val GLIDE_MS = 450

/**
 * Scrolls section [index] to the top (as far as the page goes) in one smooth, eased glide, rather
 * than the quick spring of animateScrollToItem, which looked like a jump on the stick.
 */
internal suspend fun LazyListState.glideTo(index: Int) {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null) {
        animateScrollToItem(index)
        return
    }
    // Stop where the page ends rather than gliding into it, which would end with a bump.
    val last = info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 }
    val room = last?.let { (it.offset + it.size + info.afterContentPadding - info.viewportEndOffset).coerceAtLeast(0) }
    val distance = if (room != null && item.offset > room) room else item.offset
    if (distance != 0) animateScrollBy(distance.toFloat(), tween(GLIDE_MS, easing = FastOutSlowInEasing))
}

/** For a page whose sections scroll themselves into place ([glideTo]): focus alone doesn't scroll it. */
@OptIn(ExperimentalFoundationApi::class)
internal val StayPut = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * The ordinary scroll-into-view: just far enough that the focused row fits. For lists that open
 * over a [StayPut] page (a dialog takes on the page it's opened from), which would otherwise never
 * scroll as focus moves down them.
 */
@OptIn(ExperimentalFoundationApi::class)
internal val JustInView = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailing = offset + size
        return when {
            offset >= 0f && trailing <= containerSize -> 0f
            offset < 0f && trailing > containerSize -> 0f
            kotlin.math.abs(offset) < kotlin.math.abs(trailing - containerSize) -> offset
            else -> trailing - containerSize
        }
    }
}
