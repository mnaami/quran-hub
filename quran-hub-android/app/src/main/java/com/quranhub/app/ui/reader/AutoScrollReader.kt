package com.quranhub.app.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutStore
import com.quranhub.app.data.Riwayah
import com.quranhub.app.ui.localized
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Auto-scroll reading: the pages as one vertical strip drifting up at [speed] lines a minute.
 * Each page is as tall as the screen (portrait) so starting looks like the paged reader setting
 * off; in landscape pages are full width. Tap pauses or resumes; dragging moves the strip by
 * hand and it carries on from there; pinch zooms (the pace in lines stays the same).
 */
@Composable
fun AutoScrollReader(
    startPage: Int,
    riwayah: Riwayah,
    pack: DevPack,
    speed: Int,
    running: Boolean,
    held: Boolean,
    bottomInset: Dp,
    highlight: (Int) -> AyahRef?,
    bookmarked: (Int) -> Set<AyahRef>,
    onRunningChange: (Boolean) -> Unit,
    onSpeedChange: (Int) -> Unit,
    onPageInView: (Int) -> Unit,
    onLongPressAyah: (Int, AyahRef) -> Unit,
    onClose: () -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startPage - 1)
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    val zoom = remember { ZoomState() }
    /** Controls show while paused and for a moment after each touch on them. */
    var controlsTouch by remember { mutableIntStateOf(0) }
    var controlsShown by remember { mutableStateOf(true) }
    LaunchedEffect(running, controlsTouch) {
        controlsShown = true
        if (running) { delay(2500); controlsShown = false }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageHeight: Dp = if (maxWidth > maxHeight) maxWidth * 1.62f else maxHeight
        val pageHeightPx = with(LocalDensity.current) { pageHeight.toPx() }
        val pageInView by remember(pageHeightPx) {
            derivedStateOf {
                AutoScroll.pageInView(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, pageHeightPx.toInt())
            }
        }
        LaunchedEffect(Unit) { snapshotFlow { pageInView }.collect(onPageInView) }

        // The drift: frame by frame, so it is smooth at any speed. Stops while a finger is on
        // the strip or a sheet is open (held), and at the end of the mushaf.
        LaunchedEffect(running, held, dragged, speed, pageHeightPx) {
            if (!running || held || dragged) return@LaunchedEffect
            var last = 0L
            while (isActive) {
                withFrameNanos { now ->
                    if (last != 0L) {
                        val seconds = (now - last) / 1_000_000_000f
                        // The strip is drawn zoomed, so it moves less in its own units.
                        listState.dispatchRawDelta(AutoScroll.velocity(pageHeightPx, speed) * seconds / zoom.scale)
                    }
                    last = now
                }
                if (!listState.canScrollForward) { onRunningChange(false); break }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().pinchZoom(zoom, panVertically = false).zoomed(zoom),
        ) {
            items(LayoutStore.PAGE_COUNT, key = { it }) { index ->
                val page = index + 1
                Box(Modifier.fillMaxWidth().height(pageHeight)) {
                    MushafPage(
                        page = page, riwayah = riwayah, pack = pack, highlight = highlight(page),
                        bookmarked = bookmarked(page),
                        onTap = { onRunningChange(!running) },
                        onLongPressAyah = { onLongPressAyah(page, it) },
                    )
                    // A hairline where one page meets the next.
                    if (page < LayoutStore.PAGE_COUNT) Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.6f).height(1.dp)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsShown,
            enter = ChromeMotion.enter(fromTop = false),
            exit = ChromeMotion.exit(toTop = false),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 16.dp),
        ) {
            AutoScrollControls(
                speed = speed, running = running,
                onToggle = { controlsTouch++; onRunningChange(!running) },
                onSlower = { controlsTouch++; onSpeedChange(AutoScroll.step(speed, -1)) },
                onFaster = { controlsTouch++; onSpeedChange(AutoScroll.step(speed, 1)) },
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun AutoScrollControls(
    speed: Int, running: Boolean,
    onToggle: () -> Unit, onSlower: () -> Unit, onFaster: () -> Unit, onClose: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 420.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, stringResource(R.string.auto_scroll_stop)) }
            IconButton(onClick = onSlower, enabled = speed > AutoScroll.MIN_SPEED) {
                Icon(Icons.Outlined.Remove, stringResource(R.string.auto_scroll_slower))
            }
            val speedLabel = stringResource(R.string.auto_scroll_speed_a11y, speed)
            Column(
                Modifier.widthIn(min = 76.dp).semantics { contentDescription = speedLabel },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(speed, label = "speed") { value ->
                    Text(value.localized(), style = MaterialTheme.typography.titleMedium)
                }
                Text(stringResource(R.string.auto_scroll_unit), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onFaster, enabled = speed < AutoScroll.MAX_SPEED) {
                Icon(Icons.Outlined.Add, stringResource(R.string.auto_scroll_faster))
            }
            Surface(
                onClick = onToggle,
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(start = 4.dp).size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        stringResource(if (running) R.string.pause else R.string.play))
                }
            }
        }
    }
}
