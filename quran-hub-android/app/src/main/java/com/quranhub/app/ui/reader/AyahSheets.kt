package com.quranhub.app.ui.reader

import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.WindowInsets
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R
import com.quranhub.app.data.AyahRef
import com.quranhub.app.data.AyahText
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.LayoutLine
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.Mushaf
import com.quranhub.app.data.Riwayah
import com.quranhub.app.data.TafsirBook
import com.quranhub.app.data.TafsirEntry
import com.quranhub.app.data.packs.PackManager
import com.quranhub.app.ui.audio.playFrom
import com.quranhub.app.ui.isArabicUi
import kotlinx.coroutines.launch

/** Settings › Reading › Ayah long-press: how the sheet for a long-pressed ayah looks. */
enum class AyahSheetStyle {
    /** One sheet: the ayah, play and three quiet actions, a tafsir preview that pulls up to the full text. */
    Card,
    /** Tafsir first: books as tabs, actions as a toolbar, swipe sideways between ayahs. */
    Study,
    /** A small menu beside the ayah with a one-line tafsir glance; the tafsir opens its own sheet. */
    Lift,
}

/** The ayah a sheet shows and what can be done with it, shared by the three styles. */
@Stable
internal class AyahActions(
    private val context: Context,
    private val pack: DevPack,
    val mushaf: Mushaf,
    val store: MushafStore?,
    private val pressedPage: Int,
    private val pressed: AyahRef,
) {
    private val riwayah: Riwayah get() = mushaf.riwayah
    var ayah by mutableStateOf(pressed)
        private set
    var copied by mutableStateOf(false)
        private set
    var bookmarked by mutableStateOf(pack.bookmarks.isBookmarked(pressed, riwayah))
        private set
    /** "Test me from here": set by the reader. */
    var onTestMe: ((AyahRef) -> Unit)? = null

    fun testMe() { onTestMe?.invoke(ayah) }

    /** Page the shown ayah starts on (the long-pressed page for the long-pressed ayah). */
    val page: Int get() = if (ayah == pressed) pressedPage else store?.pageOf(ayah) ?: pressedPage
    /** Tafsir text uses Hafs ayah numbers; Warsh numbering differs, so Warsh has none yet. */
    val offersTafsir: Boolean get() = riwayah == Riwayah.Hafs

    fun moveTo(target: AyahRef) {
        if (target == ayah) return
        ayah = target
        copied = false
        bookmarked = pack.bookmarks.isBookmarked(target, riwayah)
    }

    fun play() = playFrom(context, ayah, riwayah, store)

    private fun text(): String =
        AyahText.copyText(store?.ayahWords(ayah).orEmpty(), ayah, context.resources.configuration.locales[0])

    fun copy() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("ayah", text()))
        copied = true
    }

    fun share() {
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text()) }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun toggleBookmark() { bookmarked = pack.bookmarks.toggle(ayah, page, mushaf) }
}

@Composable
internal fun rememberAyahActions(pack: DevPack, mushaf: Mushaf, page: Int, ayah: AyahRef): AyahActions {
    val context = LocalContext.current
    return remember(mushaf, page, ayah) { AyahActions(context, pack, mushaf, pack.store(mushaf), page, ayah) }
}

// ---------------------------------------------------------------- shared pieces

/** An ayah's words and its end-of-ayah medallion in its page's mushaf font. */
internal class AyahGlyphs(val font: FontFamily, val words: String, val end: String?)

/** Null when the page or its font is not installed, or the ayah runs onto another page. */
@Composable
internal fun rememberAyahGlyphs(pack: DevPack, actions: AyahActions, ayah: AyahRef = actions.ayah): AyahGlyphs? {
    val page = if (ayah == actions.ayah) actions.page else actions.store?.pageOf(ayah) ?: actions.page
    return remember(actions.mushaf, page, ayah) {
        val words = actions.store?.page(page)?.lines.orEmpty().filterIsInstance<LayoutLine.Words>()
            .flatMap { it.words }.filter { it.surah == ayah.surah && it.ayah == ayah.ayah }
        if (words.isEmpty() || words.first().wordIndex > 1 || words.none { it.charType == "end" }) return@remember null
        val typeface = pack.pageTypeface(page, actions.mushaf) ?: return@remember null
        AyahGlyphs(FontFamily(typeface), words.joinToString(" ") { it.glyph }, words.firstOrNull { it.charType == "end" }?.glyph)
    }
}

/** The ayah in the mushaf's own glyphs, or its Uthmani text when those are not available. */
@Composable
internal fun AyahVerse(pack: DevPack, actions: AyahActions, fontSize: Int, modifier: Modifier = Modifier,
                       ayah: AyahRef = actions.ayah, maxLines: Int = Int.MAX_VALUE) {
    val glyphs = rememberAyahGlyphs(pack, actions, ayah)
    val fallback = remember(ayah, actions.mushaf) { actions.store?.ayahWords(ayah).orEmpty().joinToString(" ") }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Text(
            glyphs?.words ?: fallback,
            fontFamily = glyphs?.font,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.8f).sp,
            textAlign = TextAlign.Center,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/** The mushaf's end-of-ayah medallion, in gold, for sheet headers. */
@Composable
internal fun AyahMedal(pack: DevPack, actions: AyahActions) {
    val glyphs = rememberAyahGlyphs(pack, actions)
    val gold = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFFD2AE68) else Color(0xFFA8843B)
    Box(Modifier.widthIn(min = 44.dp), contentAlignment = Alignment.Center) {
        if (glyphs?.end != null) {
            Text(glyphs.end, fontFamily = glyphs.font, fontSize = 34.sp, color = gold, softWrap = false,
                style = LocalTextStyle.current.copy(textDirection = TextDirection.Rtl))
        } else {
            Box(Modifier.size(36.dp).background(gold.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                Text("${actions.ayah.ayah}", color = gold, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
internal fun surahTitle(actions: AyahActions): String {
    val surah = actions.store?.surahs?.firstOrNull { it.number == actions.ayah.surah }
    val name = if (isArabicUi()) surah?.nameArabic.orEmpty() else surah?.nameSimple.orEmpty()
    return name
}

/** "Al-Baqarah · Ayah 148" over "Page 23 · Juz 2", the medallion before them. */
@Composable
private fun SheetHeader(pack: DevPack, actions: AyahActions, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AyahMedal(pack, actions)
        Column(Modifier.weight(1f)) {
            Text("${surahTitle(actions)} · ${stringResource(R.string.ayah_n, actions.ayah.ayah)}",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            val juz = actions.store?.juzForPage(actions.page)
            Text(listOfNotNull(stringResource(R.string.page_n, actions.page), juz?.let { stringResource(R.string.juz_n, it) })
                .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun CloseButton(onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(32.dp), colors = quietTonal()) {
        Icon(Icons.Filled.Close, stringResource(R.string.close), Modifier.size(18.dp))
    }
}

/** Previous / next ayah under the tafsir, in the UI's reading direction. */
@Composable
private fun AyahNavBar(actions: AyahActions, entry: TafsirEntry?) {
    val haptics = LocalHapticFeedback.current
    val next = tafsirNext(actions.store, entry, actions.ayah, 1)
    val previous = tafsirNext(actions.store, entry, actions.ayah, -1)
    HorizontalDivider()
    AyahStepButtons(
        onNext = { next?.let { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); actions.moveTo(it) } },
        hasNext = next != null,
        onPrevious = { previous?.let { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); actions.moveTo(it) } },
        hasPrevious = previous != null,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

private val quoteStyle @Composable get() = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)

/** Paragraphs of [entry] as list items (Ibn Kathir runs to 100,000 characters for an ayah). */
private fun LazyListScope.tafsirItems(book: TafsirBook, entry: TafsirEntry, quote: SpanStyle, horizontal: Dp = 18.dp) {
    val paragraphs = entry.text.split('\n').filter { it.isNotBlank() }
    if (entry.isGroup) item(key = "together") {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(Modifier.fillMaxWidth().padding(horizontal = horizontal, vertical = 4.dp)) {
                Text(stringResource(R.string.ayahs_explained_together, entry.firstAyah, entry.lastAyah),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp))
            }
        }
    }
    items(paragraphs.size) { i ->
        val styledText = remember(paragraphs[i], quote) { styled(paragraphs[i], quote) }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            SelectionContainer {
                Text(styledText, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 32.sp),
                    textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth().padding(horizontal = horizontal, vertical = 5.dp))
            }
        }
    }
    item(key = "source") {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Text("${book.name} · ${book.author}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth().padding(horizontal = horizontal, vertical = 8.dp))
        }
    }
}

/** First paragraph that says something (As-Sa'di opens by quoting the ayah again). */
private fun previewParagraph(entry: TafsirEntry): String {
    val paragraphs = entry.text.split('\n').filter { it.isNotBlank() }
    return paragraphs.firstOrNull { p -> !(p.trim().startsWith("﴿") && p.trim().trimEnd('.', ' ').endsWith("﴾")) }
        ?: paragraphs.firstOrNull().orEmpty()
}

private fun Modifier.fadeBottom() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(0.45f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

private fun bookTitle(book: TafsirBook, arabic: Boolean) = if (arabic) book.name else book.nameEn

/** A box of the download state for a book not installed yet. */
@Composable
private fun DownloadBox(book: TafsirBook, height: Dp) {
    val context = LocalContext.current
    val packs = remember { PackManager.get(context) }
    Box(Modifier.fillMaxWidth().height(height)) { TafsirDownload(book, packs) }
}

// ---------------------------------------------------------------- A: Ayah Card

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AyahCardSheet(pack: DevPack, actions: AyahActions, startOnTafsir: Boolean, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    // Landscape: too short for the peek, so the sheet opens full; the tafsir link opens at the tafsir itself.
    val short = LocalConfiguration.current.screenHeightDp < 480
    var expanded by remember { mutableStateOf((startOnTafsir || short) && actions.offersTafsir) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val choice = rememberTafsirChoice()
    val entry = if (actions.offersTafsir) rememberTafsirEntry(choice.book, actions.ayah) else null
    val quote = quoteStyle

    val header: @Composable () -> Unit = { SheetHeader(pack, actions) { CloseButton(onDismiss) } }
    val actionRow: @Composable () -> Unit = { Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // Narrow phones (Xiaomi, 375 dp) cut "Play from here" short with the default padding:
            // tighter padding, and the label shrinks a step rather than truncating.
            Button(onClick = { actions.play(); onDismiss() }, modifier = Modifier.weight(1f).height(48.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                // The theme leaves onPrimary at Material's purple in dark mode; deep green reads on the mint.
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    contentColor = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF0D281E) else Color.White)) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.play_from_here), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize))
            }
            RoundAction(if (actions.bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                stringResource(if (actions.bookmarked) R.string.remove_bookmark else R.string.bookmark), on = actions.bookmarked) {
                actions.toggleBookmark(); haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            }
            RoundAction(if (actions.copied) Icons.Filled.Check else Icons.Outlined.ContentCopy,
                stringResource(if (actions.copied) R.string.copied else R.string.copy), on = actions.copied) {
                actions.copy(); haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            }
            RoundAction(Icons.Outlined.Share, stringResource(R.string.share), on = false) { actions.share() }
        }
        if (actions.onTestMe != null) TextButton(onClick = actions::testMe, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.test_me_from_here))
        }
    } }
    val tafsirHeader: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            HorizontalDivider(Modifier.padding(top = 18.dp, bottom = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tafsir), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                BookMenu(choice)
            }
        }
    }

    val expandOnSwipeUp = Modifier.onSwipeUp(enabled = !expanded) { expanded = true; scope.launch { sheetState.expand() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface,
        modifier = expandOnSwipeUp, // the handle too; the content below watches for itself
        contentWindowInsets = { sheetInsets() },
    ) {
        if (!expanded) {
            Column(Modifier.fillMaxWidth().then(expandOnSwipeUp).animateContentSize().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                header()
                AyahVerse(pack, actions, fontSize = 24, maxLines = 3, modifier = Modifier.padding(horizontal = 20.dp))
                actionRow()
                if (actions.offersTafsir) {
                    tafsirHeader()
                    if (entry != null) {
                        val preview = remember(entry, quote) { styled(previewParagraph(entry), quote) }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            Text(preview, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 31.sp),
                                maxLines = 3, overflow = TextOverflow.Clip,
                                modifier = Modifier.fillMaxWidth().fadeBottom()
                                    .clickable(interactionSource = null, indication = null) { expanded = true; scope.launch { sheetState.expand() } }
                                    .padding(horizontal = 18.dp))
                        }
                        TextButton(onClick = { expanded = true; scope.launch { sheetState.expand() } },
                            modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(stringResource(R.string.read_full_tafsir))
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
                        }
                    } else {
                        DownloadBox(choice.book, 220.dp)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().nestedScroll(KeepUpwardScroll).sheetHeight(0.98f)) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = remember(actions.ayah, choice.book) { LazyListState(if (short && startOnTafsir) 3 else 0) },
                    contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item(key = "header") { header() }
                    item(key = "ayah") { AyahVerse(pack, actions, fontSize = 24, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
                    item(key = "actions") { actionRow() }
                    if (actions.offersTafsir) item(key = "tafsirHeader") { tafsirHeader() }
                    if (entry != null) tafsirItems(choice.book, entry, quote)
                    else if (actions.offersTafsir) item(key = "download") { DownloadBox(choice.book, 280.dp) }
                }
                AyahNavBar(actions, entry)
            }
        }
    }
}

/**
 * Calls [onSwipeUp] when a finger moves clearly upward. A sheet already as tall as its content has
 * nowhere to drag up to, so it needs this. Only watches: downward drags still close the sheet.
 */
private fun Modifier.onSwipeUp(enabled: Boolean, onSwipeUp: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var swipedUp = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                val move = change.position - down.position
                // Acts when the finger lifts: growing the sheet during its own drag can make it settle closed.
                if (!change.pressed) {
                    if (swipedUp) onSwipeUp()
                    return@awaitEachGesture
                }
                if (move.y > viewConfiguration.touchSlop) return@awaitEachGesture
                if (-move.y > viewConfiguration.touchSlop * 2 && -move.y > kotlin.math.abs(move.x)) swipedUp = true
            }
        }
    }

/** A soft fill from the theme's ink, not Material's lavender secondary container. */
@Composable
private fun quietTonal(content: Color = MaterialTheme.colorScheme.onSurface) = IconButtonDefaults.filledTonalIconButtonColors(
    containerColor = if (content == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    else content.copy(alpha = 0.12f),
    contentColor = content,
)

@Composable
private fun RoundAction(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick, modifier = Modifier.size(48.dp),
        colors = if (on) quietTonal(MaterialTheme.colorScheme.primary) else quietTonal(),
    ) { Icon(icon, label) }
}

/** The book's name with a chevron; opens the five books with their authors. */
@Composable
private fun BookMenu(choice: TafsirChoice) {
    val context = LocalContext.current
    val packs = remember { PackManager.get(context) }
    val arabic = isArabicUi()
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(bookTitle(choice.book, arabic), fontWeight = FontWeight.SemiBold)
            Icon(Icons.Filled.ExpandMore, null, Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(14.dp)) {
            TafsirBook.all.forEach { book ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(bookTitle(book, arabic), style = MaterialTheme.typography.bodyLarge)
                            Text(if (arabic) book.author else book.authorEn, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    leadingIcon = {
                        Box(Modifier.size(20.dp)) {
                            if (book.id == choice.book.id) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingIcon = {
                        if (!packs.isInstalled(book.packId)) Icon(Icons.Outlined.Download, null, Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.outline)
                    },
                    onClick = { choice.select(book); open = false },
                    modifier = Modifier.widthIn(min = 240.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- B: Study Sheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudySheet(pack: DevPack, actions: AyahActions, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val choice = rememberTafsirChoice()
    val quote = quoteStyle
    val arabic = isArabicUi()
    // Every ayah of the mushaf is a page of the pager, so a swipe moves one ayah.
    val ayahs = remember(actions.store) {
        actions.store?.surahs.orEmpty().flatMap { s -> (1..s.versesCount).map { AyahRef(s.number, it) } }
    }
    val start = remember { ayahs.indexOf(actions.ayah).coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = start) { ayahs.size.coerceAtLeast(1) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { i ->
            ayahs.getOrNull(i)?.let { if (it != actions.ayah) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); actions.moveTo(it) } }
        }
    }
    fun go(i: Int) { if (i in ayahs.indices) scope.launch { pager.animateScrollToPage(i) } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { sheetInsets() }) {
        Column(Modifier.fillMaxWidth().nestedScroll(KeepUpwardScroll).sheetHeight(0.82f)) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ayah_n, actions.ayah.ayah), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    Text("${surahTitle(actions)} · ${stringResource(R.string.page_n, actions.page)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val tint = MaterialTheme.colorScheme.primary
                IconButton(onClick = { actions.play(); onDismiss() }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.play_from_here), tint = tint) }
                IconButton(onClick = { actions.toggleBookmark(); haptics.performHapticFeedback(HapticFeedbackType.ContextClick) }) {
                    Icon(if (actions.bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        stringResource(if (actions.bookmarked) R.string.remove_bookmark else R.string.bookmark), tint = tint)
                }
                IconButton(onClick = { actions.copy(); haptics.performHapticFeedback(HapticFeedbackType.Confirm) }) {
                    Icon(if (actions.copied) Icons.Filled.Check else Icons.Outlined.ContentCopy,
                        stringResource(if (actions.copied) R.string.copied else R.string.copy), tint = tint)
                }
                IconButton(onClick = actions::share) { Icon(Icons.Outlined.Share, stringResource(R.string.share), tint = tint) }
                if (actions.onTestMe != null) IconButton(onClick = actions::testMe) {
                    Icon(Icons.Outlined.VisibilityOff, stringResource(R.string.test_me_from_here), tint = tint)
                }
            }
            if (actions.offersTafsir) {
                // Book tabs, underlined, in reading order of the UI.
                // Lazy and scrolled to the chosen book, so a book far along the bar is in view.
                val tabs = androidx.compose.foundation.lazy.rememberLazyListState()
                LaunchedEffect(choice.book) {
                    val i = TafsirBook.all.indexOfFirst { it.id == choice.book.id }
                    if (i >= 0) tabs.animateScrollToItem((i - 1).coerceAtLeast(0))
                }
                androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth(), state = tabs,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    items(TafsirBook.all.size) { bi -> val book = TafsirBook.all[bi]
                        val on = book.id == choice.book.id
                        Column(Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
                            role = Role.Tab) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); choice.select(book) }
                            .padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(bookTitle(book, arabic), style = MaterialTheme.typography.titleSmall,
                                color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(Modifier.padding(top = 8.dp).height(2.dp).width(28.dp)
                                .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(1.dp)))
                        }
                    }
                }
            }
            HorizontalDivider()
            // The next ayah waits on the left, as in the mushaf: drag the text to the right to read it.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                HorizontalPager(state = pager, reverseLayout = true, modifier = Modifier.weight(1f).fillMaxWidth(), key = { it }) { i ->
                    val ayah = ayahs.getOrNull(i) ?: return@HorizontalPager
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        val entry = if (actions.offersTafsir) rememberTafsirEntry(choice.book, ayah) else null
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 14.dp)) {
                            item(key = "ayah") {
                                AyahVerse(pack, actions, fontSize = 23, ayah = ayah,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.045f), RoundedCornerShape(16.dp))
                                        .padding(horizontal = 12.dp, vertical = 12.dp))
                            }
                            item(key = "gap") { Spacer(Modifier.height(10.dp)) }
                            if (actions.offersTafsir) {
                                if (entry != null) tafsirItems(choice.book, entry, quote)
                                else item(key = "download") { DownloadBox(choice.book, 260.dp) }
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            // Stepper: arrows and the neighbouring ayah numbers; next on the left in Arabic, on the right in English.
            val stepRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val current = pager.currentPage
                val leftStep = if (stepRtl) 1 else -1
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { go(current + leftStep) }, enabled = (current + leftStep) in ayahs.indices) {
                        Icon(Icons.Filled.ChevronLeft, stringResource(if (stepRtl) R.string.next_ayah else R.string.previous_ayah))
                    }
                    Row(Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), CircleShape).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(current + leftStep, current, current - leftStep).forEach { i ->
                            val a = ayahs.getOrNull(i)
                            val on = i == current
                            Box(Modifier.widthIn(min = 48.dp).height(32.dp)
                                .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent, CircleShape)
                                .clickable(enabled = a != null && !on) { go(i) }.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center) {
                                Text(a?.let { "%d".format(LocalConfiguration.current.locales[0], it.ayah) }.orEmpty(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    IconButton(onClick = { go(current - leftStep) }, enabled = (current - leftStep) in ayahs.indices) {
                        Icon(Icons.Filled.ChevronRight, stringResource(if (stepRtl) R.string.previous_ayah else R.string.next_ayah))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- C: Inline Lift

/**
 * A small menu beside the long-pressed ayah ([anchorY] is the press, in the reader's pixels):
 * below it in the upper part of the page, above it lower down. The tafsir opens its own sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiftMenu(pack: DevPack, actions: AyahActions, anchorY: Float, startOnTafsir: Boolean, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var reading by remember { mutableStateOf(startOnTafsir && actions.offersTafsir) }
    BackHandler(onBack = onDismiss)
    if (!reading) BoxWithConstraints(
        Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        val density = LocalDensity.current
        val y = with(density) { (if (anchorY.isNaN()) constraints.maxHeight * 0.4f else anchorY).toDp() }
        val below = y < maxHeight * 0.55f
        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = shown,
            enter = fadeIn() + scaleIn(initialScale = 0.92f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (below) 0f else 1f)),
            modifier = Modifier.align(if (below) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(top = if (below) y + 30.dp else 0.dp, bottom = if (below) 0.dp else (maxHeight - y + 30.dp))
                .padding(horizontal = 14.dp).widthIn(max = 480.dp),
        ) {
            Column(Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(18.dp), shadowElevation = 10.dp, tonalElevation = 2.dp) {
                    Row(Modifier.padding(6.dp)) {
                        LiftAction(Icons.Filled.PlayArrow, stringResource(R.string.play)) { actions.play(); onDismiss() }
                        if (actions.offersTafsir) LiftAction(Icons.AutoMirrored.Outlined.MenuBook, stringResource(R.string.tafsir)) { reading = true }
                        LiftAction(if (actions.bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            stringResource(if (actions.bookmarked) R.string.remove_bookmark else R.string.bookmark)) {
                            actions.toggleBookmark(); haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                        LiftAction(if (actions.copied) Icons.Filled.Check else Icons.Outlined.ContentCopy,
                            stringResource(if (actions.copied) R.string.copied else R.string.copy)) {
                            actions.copy(); haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        }
                        LiftAction(Icons.Outlined.Share, stringResource(R.string.share)) { actions.share() }
                        if (actions.onTestMe != null) LiftAction(Icons.Outlined.VisibilityOff, stringResource(R.string.test_me)) { actions.testMe() }
                    }
                }
                if (actions.offersTafsir) TafsirGlance(actions) { reading = true }
            }
        }
    }
    if (reading) LiftReader(pack, actions, onDismiss)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.LiftAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One line of the chosen book's tafsir; opens the full text. */
@Composable
private fun TafsirGlance(actions: AyahActions, onOpen: () -> Unit) {
    val choice = rememberTafsirChoice()
    val entry = rememberTafsirEntry(choice.book, actions.ayah)
    val arabic = isArabicUi()
    Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 10.dp, tonalElevation = 2.dp, onClick = onOpen) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${stringResource(R.string.tafsir)} ${bookTitle(choice.book, arabic)} · ${stringResource(R.string.ayah_n, actions.ayah.ayah)}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Text(entry?.let { previewParagraph(it) } ?: stringResource(R.string.tafsir_not_downloaded),
                        style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth())
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiftReader(pack: DevPack, actions: AyahActions, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { sheetInsets() }) {
        Column(Modifier.fillMaxWidth().nestedScroll(KeepUpwardScroll).sheetHeight(0.98f)) {
            SheetHeader(pack, actions) { CloseButton(onDismiss) }
            Spacer(Modifier.height(8.dp))
            TafsirPanel(actions.ayah, actions.store, onAyahChange = actions::moveTo,
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
        }
    }
}

/**
 * Insets for a tall ModalBottomSheet: the navigation bar only. With Material's default, a fast upward fling
 * overshot the sheet past the status bar, where the top inset changed its size, which restarted the settle
 * animation with its velocity, forever (the full tafsir bounced by itself on the Xiaomi).
 */
@Composable
internal fun sheetInsets(): WindowInsets = WindowInsets.navigationBars

/**
 * Keeps what is left of an upward scroll or fling inside the sheet's content, so reaching the end of a long
 * tafsir doesn't throw the sheet upward. Downward leftovers still reach the sheet: pulling down closes it.
 */
internal object KeepUpwardScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (available.y < 0f) Offset(0f, available.y) else Offset.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
        if (available.y < 0f) Velocity(0f, available.y) else Velocity.Zero
}

/** As tall as its content, up to the room below the status bar. */
@Composable
internal fun Modifier.sheetMaxHeight(): Modifier = heightIn(max = sheetRoom())

/** A share of the room a tall sheet has: the window less the status bar, the navigation bar and the drag handle. */
@Composable
internal fun Modifier.sheetHeight(fraction: Float): Modifier = height(sheetRoom() * fraction)

@Composable
private fun sheetRoom(): Dp {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    val bars = WindowInsets.statusBars.getTop(density) + WindowInsets.navigationBars.getBottom(density)
    val handle = with(density) { 64.dp.roundToPx() }
    return with(density) { (window - bars - handle).coerceAtLeast(0).toDp() }
}
