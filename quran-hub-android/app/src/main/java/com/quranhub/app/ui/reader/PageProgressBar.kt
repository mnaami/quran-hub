package com.quranhub.app.ui.reader

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.widthIn
import android.graphics.Bitmap
import android.graphics.Paint
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.ProgressStyle
import com.quranhub.app.R
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutLine
import com.quranhub.app.data.PageGeometry
import com.quranhub.app.data.PageProgress
import com.quranhub.app.data.Mushaf
import com.quranhub.app.ui.localized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Bottom chrome page progress in the chosen style. Right to left: page 1 is on
 * the right. Reports scrubbing so the chrome stays open meanwhile. TalkBack
 * can adjust the page with custom actions and set-progress.
 */
@Composable
fun PageProgressBar(
    style: ProgressStyle,
    page: Int,
    progress: PageProgress,
    pack: DevPack,
    mushaf: Mushaf,
    onPageChange: (Int) -> Unit,
    onScrubbing: (Boolean) -> Unit,
    /** Debug/screenshot only: show the preview as if scrubbing to this page. */
    previewPage: Int? = null,
    /** The page under the finger while scrubbing the slider, null once released. */
    onScrubPage: (Int?) -> Unit = {},
    /** The small surah bubble above the thumb; off when the quick index follows the slider. */
    showsBubble: Boolean = true,
    /** Inside another card (the quick index): no card of its own. */
    embedded: Boolean = false,
) {
    val pageLabel = stringResource(R.string.page_of, page, progress.pageCount)
    val nextLabel = stringResource(R.string.next_page)
    val previousLabel = stringResource(R.string.previous_page)
    val description = stringResource(R.string.page)
    val shape = RoundedCornerShape(26.dp)
    // Not a Surface: Surface clips its content, and the scrub bubble floats above the bar.
    Box(
        modifier = (if (embedded) Modifier.fillMaxWidth() else Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .shadow(6.dp, shape, clip = false)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape))
            .semantics(mergeDescendants = true) {
                contentDescription = description
                stateDescription = pageLabel
                progressBarRangeInfo = ProgressBarRangeInfo(page.toFloat(), 1f..progress.pageCount.toFloat())
                setProgress { onPageChange(progress.clamp(it.roundToInt())); true }
                customActions = listOf(
                    CustomAccessibilityAction(nextLabel) { onPageChange(progress.clamp(page + 1)); true },
                    CustomAccessibilityAction(previousLabel) { onPageChange(progress.clamp(page - 1)); true },
                )
            },
    ) {
        Box(Modifier.padding(horizontal = if (embedded) 8.dp else 18.dp, vertical = if (embedded) 4.dp else 12.dp)) {
            when (style) {
                ProgressStyle.Books -> BooksProgress(page, progress, pack, onPageChange, onScrubbing, pack.store(mushaf), previewPage, onScrubPage, showsBubble)
                ProgressStyle.MushafMap -> MushafMapProgress(page, progress, pack, onPageChange, onScrubbing, pack.store(mushaf), previewPage, onScrubPage, showsBubble)
                ProgressStyle.Filmstrip -> FilmstripProgress(page, progress, pack, mushaf, onPageChange, onScrubbing)
            }
        }
    }
}

// region shared

@Composable
private fun CurrentSurahBubble(
    page: Int, progress: PageProgress, pack: DevPack, showsHizb: Boolean,
    surahs: List<PageProgress.SurahStart>, store: com.quranhub.app.data.MushafStore?,
    isCurrent: Boolean = false, modifier: Modifier = Modifier,
) {
    val namesFont = remember { pack.surahNamesTypeface?.let { FontFamily(it) } }
    Surface(
        shape = RoundedCornerShape(14.dp), tonalElevation = 6.dp, shadowElevation = 8.dp, modifier = modifier,
        // The page under the finger: a thin accent outline.
        border = if (isCurrent) androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Pages with several surahs (juz 30) list them all.
            if (surahs.size > 1) Text(surahs.mapNotNull { store?.surahName(it.surah) }.joinToString(" · "),
                style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.height(34.dp).wrapContentHeight())
            else progress.surah(page)?.let { surah ->
                if (namesFont != null) {
                    Text(String.format(java.util.Locale.ROOT, "%03d", surah), fontFamily = namesFont, fontSize = 30.sp,
                        modifier = Modifier.height(34.dp))
                }
            }
            Text(
                listOfNotNull(
                    progress.juz(page)?.let { stringResource(R.string.juz_n, it) },
                    if (showsHizb) progress.hizbQuarter(page)?.let { stringResource(R.string.hizb_n, it.hizb.localized() + it.fraction) } else null,
                    stringResource(R.string.page_n, page),
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Caption(page: Int, progress: PageProgress, showsHizb: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            listOfNotNull(
                stringResource(R.string.page_of, page, progress.pageCount),
                progress.juz(page)?.let { stringResource(R.string.juz_n, it) },
                if (showsHizb) progress.hizbQuarter(page)?.let { stringResource(R.string.hizb_n, it.hizb.localized() + it.fraction) } else null,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        if (!showsHizb) progress.pagesLeftInSurah(page)?.let { left ->
            Text(
                if (left == 0) stringResource(R.string.last_page_of_surah) else pluralStringResource(R.plurals.pages_left, left, left),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Drag/tap scrubbing over a right-to-left track. */
private fun Modifier.scrub(
    width: () -> Float,
    progress: PageProgress,
    snap: (Int) -> Int = { it },
    onTap: ((Int) -> Unit)? = null,
    changed: (Int) -> Unit,
    ended: () -> Unit,
) = pointerInput(progress) {
    detectDragGestures(
        onDragStart = { changed(snap(progress.pageAt(it.x, width()))) },
        onDragEnd = ended,
        onDragCancel = ended,
    ) { change, _ -> changed(snap(progress.pageAt(change.position.x, width()))) }
}.pointerInput(progress) {
    detectTapGestures { pos ->
        val p = progress.pageAt(pos.x, width())
        if (onTap != null) onTap(p) else { changed(snap(p)); ended() }
    }
}

// endregion

// region A. Books

@Composable
private fun BooksProgress(
    page: Int, progress: PageProgress, pack: DevPack,
    onPageChange: (Int) -> Unit, onScrubbing: (Boolean) -> Unit,
    store: com.quranhub.app.data.MushafStore? = null, previewPage: Int? = null,
    onScrubPage: (Int?) -> Unit = {}, showsBubble: Boolean = true,
) {
    var scrubPage by remember { mutableStateOf<Int?>(null) }
    // The bubble stays a moment after scrubbing so its neighbours can be tapped.
    var lingerPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(lingerPage) { if (lingerPage != null) { delay(2000); lingerPage = null } }
    val haptics = LocalHapticFeedback.current
    val shown = scrubPage ?: previewPage ?: lingerPage ?: page
    val isScrubbing = scrubPage != null || previewPage != null || lingerPage != null
    LaunchedEffect(Unit) {
        // Haptic tick when crossing into another surah.
        snapshotFlow { scrubPage?.let { progress.neighborhood(it)?.current?.firstOrNull()?.surah } }
            .collect { if (it != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val thumbSize by animateFloatAsState(if (scrubPage != null) 24f else 16f, label = "thumb")
    LaunchedEffect(Unit) {
        snapshotFlow { scrubPage?.let(progress::juz) }.collect { if (it != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
    val uiDirection = LocalLayoutDirection.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(36.dp)) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val x = progress.x(shown, widthPx)
                Canvas(Modifier.fillMaxSize().scrub({ widthPx }, progress, changed = {
                    if (scrubPage == null) onScrubbing(true)
                    scrubPage = it
                    onScrubPage(it)
                }, ended = {
                    scrubPage?.let { onPageChange(it); if (showsBubble) lingerPage = it }
                    scrubPage = null
                    onScrubPage(null)
                    onScrubbing(false)
                })) {
                    val cy = size.height / 2
                    drawRoundRect(track, Offset(0f, cy - 3f), Size(size.width, 6f), CornerRadius(3f))
                    drawRoundRect(accent, Offset(x, cy - 3f), Size(size.width - x, 6f), CornerRadius(3f))
                    val r = thumbSize.dp.toPx() / 2
                    drawCircle(Color.Black.copy(alpha = 0.18f), r + 1.5f, Offset(x, cy + 1.5f))
                    drawCircle(Color.White, r, Offset(x, cy))
                }
                if (isScrubbing && showsBubble) ScrubBubbleRow(shown, x, widthPx, 70.dp, progress, pack, showsHizb = false, store = store, uiDirection = uiDirection) {
                    lingerPage = null
                    onPageChange(it)
                }
            }
        }
        Caption(shown, progress, showsHizb = false)
    }
}

// endregion

// region B. Mushaf map

@Composable
private fun MushafMapProgress(
    page: Int, progress: PageProgress, pack: DevPack,
    onPageChange: (Int) -> Unit, onScrubbing: (Boolean) -> Unit,
    store: com.quranhub.app.data.MushafStore? = null, previewPage: Int? = null,
    onScrubPage: (Int?) -> Unit = {}, showsBubble: Boolean = true,
) {
    var scrubPage by remember { mutableStateOf<Int?>(null) }
    // The bubble stays a moment after scrubbing so its neighbours can be tapped.
    var lingerPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(lingerPage) { if (lingerPage != null) { delay(2000); lingerPage = null } }
    val haptics = LocalHapticFeedback.current
    val shown = scrubPage ?: previewPage ?: lingerPage ?: page
    val isScrubbing = scrubPage != null || previewPage != null || lingerPage != null
    LaunchedEffect(Unit) {
        // Haptic tick when crossing into another surah.
        snapshotFlow { scrubPage?.let { progress.neighborhood(it)?.current?.firstOrNull()?.surah } }
            .collect { if (it != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
    val currentJuz = progress.juz(shown)
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    LaunchedEffect(Unit) {
        snapshotFlow { scrubPage?.let(progress::juz) }.collect { if (it != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
    val uiDirection = LocalLayoutDirection.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp)) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val x = progress.x(shown, widthPx)
                Canvas(Modifier.fillMaxSize().scrub({ widthPx }, progress,
                    snap = { progress.juzStartNear(it, 3) ?: it },
                    onTap = { tapped -> progress.juz(tapped)?.let { onPageChange(progress.juzStarts[it - 1]) } },
                    changed = {
                        if (scrubPage == null) onScrubbing(true)
                        scrubPage = it
                        onScrubPage(it)
                    },
                    ended = {
                        scrubPage?.let { onPageChange(it); if (showsBubble) lingerPage = it }
                        scrubPage = null
                        onScrubPage(null)
                        onScrubbing(false)
                    })) {
                    val barTop = 10f
                    val barHeight = size.height - barTop
                    for (segment in progress.juzSegments) {
                        val right = progress.x(segment.startPage, widthPx)
                        val left = progress.x(segment.endPage, widthPx)
                        val color = when {
                            segment.juz == currentJuz -> accent.copy(alpha = 0.6f)
                            segment.endPage < shown -> muted.copy(alpha = 0.34f)
                            else -> muted.copy(alpha = 0.15f)
                        }
                        drawRoundRect(color, Offset(left + 1f, barTop), Size(maxOf(right - left - 2f, 1f), barHeight), CornerRadius(5f))
                    }
                    for ((_, start) in progress.surahStarts) {
                        drawCircle(muted.copy(alpha = 0.4f), 1.8f, Offset(progress.x(start, widthPx), 3f))
                    }
                    drawRoundRect(ink, Offset(x - 2.5f, barTop - 8f), Size(5f, barHeight + 16f), CornerRadius(2.5f))
                }
                if (isScrubbing && showsBubble) ScrubBubbleRow(shown, x, widthPx, 72.dp, progress, pack, showsHizb = true, store = store, uiDirection = uiDirection) {
                    lingerPage = null
                    onPageChange(it)
                }
            }
        }
        Caption(shown, progress, showsHizb = true)
    }
}

// endregion

// region C. Filmstrip

@Composable
private fun FilmstripProgress(
    page: Int, progress: PageProgress, pack: DevPack, mushaf: Mushaf,
    onPageChange: (Int) -> Unit, onScrubbing: (Boolean) -> Unit,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = page - 1)
    val haptics = LocalHapticFeedback.current
    val store = pack.store(mushaf)
    var centered by remember { mutableStateOf(page) }

    // Centred page = item under the middle of the strip.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - mid) }?.index?.plus(1)
        }.collect { it?.let { p -> if (p != centered) { centered = p; haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) } } }
    }
    // Commit once the strip has stopped moving for a moment.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) onScrubbing(true) else {
                delay(500)
                if (centered != page) onPageChange(centered)
                onScrubbing(false)
            }
        }
    }
    LaunchedEffect(page) {
        if (!listState.isScrollInProgress && centered != page) {
            centered = page
            listState.scrollToItem(page - 1)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(progress.surah(centered)?.let { store?.surahName(it) }.orEmpty(),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.page_of, centered, progress.pageCount), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(70.dp)) {
                val side = (maxWidth - 30.dp) / 2
                LazyRow(
                    state = listState,
                    reverseLayout = true, // page 1 on the right
                    flingBehavior = rememberSnapFlingBehavior(listState),
                    contentPadding = PaddingValues(horizontal = side),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(progress.pageCount, key = { it }) { index ->
                        val number = index + 1
                        PageThumbnail(number, mushaf, pack, number == centered) {
                            onPageChange(number)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageThumbnail(page: Int, mushaf: Mushaf, pack: DevPack, isCurrent: Boolean, onClick: () -> Unit) {
    val image by produceState<Bitmap?>(ThumbnailCache.cached(mushaf, page), page, mushaf) {
        if (value == null) value = withContext(Dispatchers.Default) { ThumbnailCache.render(pack, mushaf, page) }
    }
    val ink = MaterialTheme.colorScheme.onSurface
    val scale by animateFloatAsState(if (isCurrent) 1.32f else 1f, label = "thumb")
    Box(
        Modifier
            .size(width = 30.dp, height = 46.dp)
            .scale(scale)
            .shadow(if (isCurrent) 4.dp else 0.dp, RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp))
            .border(if (isCurrent) 1.6.dp else 0.5.dp,
                if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
    ) {
        image?.let {
            Image(it.asImageBitmap(), null, colorFilter = ColorFilter.tint(ink.copy(alpha = 0.75f)),
                modifier = Modifier.fillMaxSize().padding(2.dp).alpha(1f))
        }
    }
}

/** Page thumbnails drawn from [PageGeometry] off the main thread, cached. */
private object ThumbnailCache {
    private val cache = LruCache<String, Bitmap>(300)

    fun cached(mushaf: Mushaf, page: Int): Bitmap? = cache.get("${mushaf.name}-$page")

    fun render(pack: DevPack, mushaf: Mushaf, page: Int): Bitmap? {
        cached(mushaf, page)?.let { return it }
        if (mushaf.isImages) return pack.pageImage(page, mushaf)?.let { PageImages.inkMask(it, targetWidth = 100) }
            ?.also { cache.put("${mushaf.name}-$page", it) }
        val layout = pack.store(mushaf)?.page(page) ?: return null
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 100f
            typeface = pack.pageTypeface(page, mushaf)
        }
        val unit = layout.lines.map { line ->
            (line as? LayoutLine.Words)?.words?.map { paint.measureText(it.glyph) / 100f }.orEmpty()
        }
        val w = 393f; val h = 700f
        val geometry = PageGeometry(layout, unit, w, h, PageGeometry.Metrics.of(mushaf, horizontalInset = 16f, topInset = 16f, bottomInset = 16f))
        val s = 0.25f
        val bitmap = Bitmap.createBitmap((w * s * 2).toInt(), (h * s * 2).toInt(), Bitmap.Config.ALPHA_8)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.scale(s * 2, s * 2)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
        val stroke = Paint(fill).apply { style = Paint.Style.STROKE; strokeWidth = 5f }
        geometry.rowRects.zip(geometry.rows).forEach { (rect, row) ->
            when (row) {
                is PageGeometry.Row.Words -> row.words.forEach { wd ->
                    canvas.drawRoundRect(wd.frame.left, wd.frame.midY - rect.height * 0.14f, wd.frame.right,
                        wd.frame.midY + rect.height * 0.14f, 3f, 3f, fill)
                }
                is PageGeometry.Row.SurahHeader -> canvas.drawRoundRect(rect.left, rect.top + rect.height * 0.18f,
                    rect.right, rect.bottom - rect.height * 0.18f, rect.height, rect.height, stroke)
                PageGeometry.Row.Basmalah -> canvas.drawRoundRect(rect.midX - rect.width * 0.2f, rect.midY - rect.height * 0.1f,
                    rect.midX + rect.width * 0.2f, rect.midY + rect.height * 0.1f, 3f, 3f, fill)
            }
        }
        cache.put("${mushaf.name}-$page", bitmap)
        return bitmap
    }
}

// endregion

/**
 * The scrub bubble: the current surah (unchanged look) with the previous and next surahs
 * beside it, smaller and dimmed, previous on the reading-order leading side. Centred on the
 * thumb and kept inside the track; neighbours jump to their first page.
 */
@Composable
private fun ScrubBubbleRow(
    page: Int, x: Float, widthPx: Float, lift: androidx.compose.ui.unit.Dp, progress: PageProgress, pack: DevPack,
    showsHizb: Boolean, store: com.quranhub.app.data.MushafStore?, uiDirection: LayoutDirection, onJump: (Int) -> Unit,
) {
    val around = progress.neighborhood(page)
    val liftPx = with(LocalDensity.current) { lift.roundToPx() }
    androidx.compose.ui.layout.Layout(
        content = {
            CompositionLocalProvider(LocalLayoutDirection provides uiDirection) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NeighbourSlot(around?.previous, store, pack, progress, showsHizb, forward = false, onJump)
                    CurrentSurahBubble(page, progress, pack, showsHizb, around?.current.orEmpty(), store, isCurrent = true)
                    NeighbourSlot(around?.next, store, pack, progress, showsHizb, forward = true, onJump)
                }
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(androidx.compose.ui.unit.Constraints())
        // Inside the track plus the card's margins; when wider, all three shrink together.
        val margin = 18.dp.roundToPx()
        val available = widthPx.roundToInt() + 2 * margin
        val scale = if (placeable.width > available) available.toFloat() / placeable.width else 1f
        val shown = (placeable.width * scale).roundToInt()
        val center = if (shown >= available) widthPx / 2f
            else x.coerceIn(shown / 2f - margin, widthPx + margin - shown / 2f)
        val left = (center - placeable.width / 2f).roundToInt()
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(left, -liftPx) {
                scaleX = scale; scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }
        }
    }
}

@Composable
private fun NeighbourSlot(
    start: PageProgress.SurahStart?, store: com.quranhub.app.data.MushafStore?, pack: DevPack, progress: PageProgress,
    showsHizb: Boolean, forward: Boolean, onJump: (Int) -> Unit,
) {
    androidx.compose.animation.AnimatedContent(
        targetState = start,
        transitionSpec = {
            val dir = if (forward) 1 else -1
            (androidx.compose.animation.slideInHorizontally { it * dir / 2 } + androidx.compose.animation.fadeIn()) togetherWith
                (androidx.compose.animation.slideOutHorizontally { -it * dir / 2 } + androidx.compose.animation.fadeOut())
        },
        contentKey = { it?.surah },
        label = "neighbour",
    ) { s ->
        if (s != null) {
            // The same bubble as the current one, for that surah's first page.
            CurrentSurahBubble(s.page, progress, pack, showsHizb, listOf(s), store,
                modifier = Modifier.clickable { onJump(s.page) })
        }
    }
}
