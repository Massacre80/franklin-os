package com.jio.franklin.ui.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.collectLatest

/**
 * True once a tile that [wanted] its resting picture cached has rested for [RestBeforeCacheMs] and
 * false again as soon as [wanted] is.
 *
 * Caching a tile allocates and renders a GPU layer (about 2.5 ms each on franklin, measured). Done
 * the moment a line of six scrolls in, or the moment focus leaves a tile, that lands in the very
 * frame of the D-pad step, which is already the most expensive one. Waiting for rest keeps the
 * step frame free, and a held key scrolls uncached tiles without creating any layers. The tiles
 * of a line then cache together in one frame while nothing moves; handing them out one per
 * frame would keep frames coming and take the lazy list's idle time (see below).
 *
 * Tried and dropped (measured on franklin, Dec 2026): composing a tile's content on a later
 * frame than its shell. It kept frames coming for as long as tiles were waiting, which left the
 * lazy list no idle time to prefetch in (122 prefetched compositions per scroll run down to 12),
 * so whole rows were composed inside scroll frames instead.
 */
@Composable
fun rememberFranklinRestingCache(wanted: () -> Boolean): State<Boolean> {
    val cached = remember { mutableStateOf(false) }
    val currentWanted = androidx.compose.runtime.rememberUpdatedState(wanted)
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { currentWanted.value() }.collectLatest { want ->
            if (!want) {
                cached.value = false
            } else {
                kotlinx.coroutines.delay(RestBeforeCacheMs)
                cached.value = true
            }
        }
    }
    return cached
}

private const val RestBeforeCacheMs = 300L
