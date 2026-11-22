package com.quranhub.app.ui.settings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.AppState
import com.quranhub.app.ProgressStyle
import com.quranhub.app.R
import com.quranhub.app.ui.reader.AyahSheetStyle
import com.quranhub.app.ui.theme.LocalPageStyle
import com.quranhub.app.ui.theme.PageStyle

private val ScreenW = 112.dp
private val ScreenH = 196.dp
private val ScreenShape = RoundedCornerShape(14.dp)

/** Settings › Reading: two tiny screens in the current paper that follow the choices below them.
 *  Left: how the page turns (sideways or up), the page progress bar, and the keep-on / lock badges.
 *  Right: what a long-press on an ayah opens. */
@Composable
internal fun ReadingPreview(state: AppState) {
    val colors = groupedColors()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 16.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TurnScreen(state.verticalPages) {
                val page = LocalPageStyle.current
                Badges(state, page)
                ProgressBar(state.progressStyle, page, Modifier.align(Alignment.BottomCenter))
            }
            Text(stringResource(if (state.verticalPages) R.string.page_turning_vertical else R.string.page_turning_sideways),
                fontSize = 13.sp, color = colors.secondary, modifier = Modifier.padding(top = 8.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LongPressScreen(state.ayahSheetStyle)
            Text(stringResource(when (state.ayahSheetStyle) {
                AyahSheetStyle.Card -> R.string.ayah_sheet_card
                AyahSheetStyle.Study -> R.string.ayah_sheet_study
                AyahSheetStyle.Lift -> R.string.ayah_sheet_lift
            }), fontSize = 13.sp, color = colors.secondary, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Screen(width: Dp = ScreenW, height: Dp = ScreenH, content: @Composable BoxScope.() -> Unit) {
    val page = LocalPageStyle.current
    // Physical layout (offsets, right-hand badges); only the lines themselves run right to left.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier.size(width, height).clip(ScreenShape).background(page.background)
                .border(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), ScreenShape),
            content = content,
        )
    }
}

/** Text lines of a mini page, with a gold ayah marker; [highlightLine] gets the selection tint. */
@Composable
private fun PageLines(page: PageStyle, modifier: Modifier = Modifier, highlightLine: Int = -1, highlightAlpha: Float = 1f) {
    val widths = listOf(1f, 1f, 0.94f, 1f, 1f, 0.97f, 1f, 1f, 0.9f, 1f, 0.6f)
    // Mushaf lines run right to left whatever the app language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Column(modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        widths.forEachIndexed { i, w ->
            Box(Modifier.fillMaxWidth().height(5.dp)) {
                if (highlightLine >= 0 && (i == highlightLine || i == highlightLine + 1)) {
                    // Taller than its 5dp row: required size overflows evenly around the line.
                    Box(Modifier.fillMaxWidth().requiredHeight(9.dp)
                        .background(page.highlight.copy(alpha = 0.28f * highlightAlpha), RoundedCornerShape(2.dp)))
                }
                Row(Modifier.fillMaxWidth(w), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(3.dp).background(page.ink.copy(alpha = 0.5f), RoundedCornerShape(1.5.dp)))
                    if (i == 2 || i == 7) {
                        Box(Modifier.padding(start = 3.dp).size(6.dp).background(page.highlight.copy(alpha = 0.55f), CircleShape)
                            .border(0.8.dp, page.highlight, CircleShape))
                        Box(Modifier.padding(start = 3.dp).width(14.dp).height(3.dp).background(page.ink.copy(alpha = 0.5f), RoundedCornerShape(1.5.dp)))
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun TurnScreen(vertical: Boolean, animate: Boolean = true, overlay: @Composable BoxScope.() -> Unit = {}) {
    val page = LocalPageStyle.current
    // A slow loop: rest, half-turn to show where the next page comes from, back.
    // When still, it holds the half-turn so the direction stays readable.
    val turn = if (animate) {
        val moving by rememberInfiniteTransition(label = "turn").animateFloat(
            initialValue = 0f, targetValue = 0f,
            animationSpec = infiniteRepeatable(keyframes {
                durationMillis = 3600
                0f at 0; 0f at 1300; 1f at 1900; 1f at 2700; 0f at 3300
            }, RepeatMode.Restart), label = "turn",
        )
        moving
    } else 1f
    val peek = 34.dp * turn
    Screen {
        if (vertical) {
            // The page slides up; the next one rises from below.
            Box(Modifier.fillMaxSize().absoluteOffset(y = -peek)) { PageLines(page) }
            Box(Modifier.fillMaxSize().absoluteOffset(y = ScreenH - peek).background(page.background)) {
                Box(Modifier.fillMaxWidth().height(0.8.dp).background(page.ink.copy(alpha = 0.15f)))
                PageLines(page)
            }
        } else {
            // Like a printed mushaf: the page moves right and the next one comes in from the left.
            Box(Modifier.fillMaxSize().absoluteOffset(x = peek)) { PageLines(page) }
            Box(Modifier.fillMaxSize().absoluteOffset(x = -ScreenW + peek).background(page.background)) {
                Box(Modifier.align(AbsoluteAlignment.CenterRight).width(0.8.dp).fillMaxHeight().background(page.ink.copy(alpha = 0.15f)))
                PageLines(page)
            }
        }
        overlay()
    }
}

/** A mini screen at half size, for the option rows. */
@Composable
private fun Thumb(content: @Composable () -> Unit) {
    Box(Modifier.size(ScreenW / 2, ScreenH / 2).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize(ScreenW, ScreenH).graphicsLayer { scaleX = 0.5f; scaleY = 0.5f }) { content() }
    }
}

/** Page-turning option: only the chosen direction moves. */
@Composable
internal fun PageTurnThumb(vertical: Boolean, selected: Boolean) = Thumb { TurnScreen(vertical, animate = selected) }

@Composable
internal fun AyahSheetThumb(style: AyahSheetStyle) = Thumb { LongPressScreen(style) }

/** Progress option: that bar across a strip of the current paper. */
@Composable
internal fun ProgressStrip(style: ProgressStyle) {
    val page = LocalPageStyle.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(page.background)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        val zoom = 1.6f
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            ProgressBar(style, page, Modifier.requiredWidth(maxWidth / zoom).graphicsLayer { scaleX = zoom; scaleY = zoom },
                hairline = false)
        }
    }
}

/** Leading tile of a Reading switch; the same icons as the preview's badges. */
@Composable
internal fun ReadingToggleIcon(icon: ImageVector) {
    Box(Modifier.size(29.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
    }
}

/** Sun = keep screen on; portrait lock = lock portrait. Fade in and out with the switches. */
@Composable
private fun BoxScope.Badges(state: AppState, page: PageStyle) {
    val on by animateFloatAsState(if (state.keepScreenOn) 1f else 0f, label = "on")
    val lock by animateFloatAsState(if (state.lockPortrait) 1f else 0f, label = "lock")
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.align(AbsoluteAlignment.TopRight).absolutePadding(top = 2.dp, right = 4.dp)
            .background(page.background.copy(alpha = 0.92f * maxOf(on, lock)), RoundedCornerShape(5.dp))
            .padding(horizontal = 2.dp, vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(Icons.Outlined.ScreenLockPortrait, null, tint = page.secondary, modifier = Modifier.size(10.dp).alpha(lock))
            Icon(Icons.Outlined.LightMode, null, tint = page.secondary, modifier = Modifier.size(10.dp).alpha(on))
        }
    }
}

@Composable
private fun ProgressBar(style: ProgressStyle, page: PageStyle, modifier: Modifier, hairline: Boolean = true) {
    val green = MaterialTheme.colorScheme.primary
    val track = page.ink.copy(alpha = 0.18f)
    Box(modifier.fillMaxWidth().height(24.dp).background(page.background).padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center) {
        if (hairline) Box(Modifier.align(Alignment.TopCenter).requiredWidth(ScreenW).height(0.5.dp).background(page.ink.copy(alpha = 0.12f)))
        Crossfade(style, label = "progress") { s ->
            when (s) {
                ProgressStyle.Books -> Box(Modifier.fillMaxWidth().height(8.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth().height(2.5.dp).background(track, CircleShape))
                    Box(Modifier.fillMaxWidth(0.38f).height(2.5.dp).background(green, CircleShape))
                    Box(Modifier.absoluteOffset(x = 0.dp).fillMaxWidth(0.38f), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.size(8.dp).shadow(1.dp, CircleShape).background(Color.White, CircleShape))
                    }
                }
                ProgressStyle.MushafMap -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        repeat(15) { i ->
                            Box(Modifier.weight(1f).height(5.dp).background(if (i == 5) green else track, RoundedCornerShape(1.dp)))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        repeat(6) { Box(Modifier.size(2.dp).background(page.secondary.copy(alpha = 0.6f), CircleShape)) }
                    }
                }
                ProgressStyle.Filmstrip -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    repeat(7) { i ->
                        val current = i == 3
                        Box(Modifier.size(if (current) 10.dp else 8.dp, if (current) 15.dp else 12.dp)
                            .background(page.background, RoundedCornerShape(1.5.dp))
                            .border(if (current) 1.2.dp else 0.6.dp, if (current) green else track, RoundedCornerShape(1.5.dp)),
                            contentAlignment = Alignment.Center) {
                            Column(verticalArrangement = Arrangement.spacedBy(1.5.dp)) {
                                repeat(3) { Box(Modifier.width(5.dp).height(0.8.dp).background(track)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LongPressScreen(style: AyahSheetStyle) {
    val page = LocalPageStyle.current
    val sheet = groupedColors().card
    val green = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val faint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
    val scrim by animateFloatAsState(if (style == AyahSheetStyle.Lift) 0.08f else 0.22f, label = "scrim")
    Screen {
        // The tall study sheet would cover a mid-page ayah.
        PageLines(page, highlightLine = if (style == AyahSheetStyle.Study) 0 else 3)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrim)))
        Crossfade(style, label = "sheet") { s ->
            Box(Modifier.fillMaxSize()) {
                when (s) {
                    AyahSheetStyle.Card -> SheetBox(sheet, 88.dp, Modifier.align(Alignment.BottomCenter)) {
                        Bar(line, 1f); Bar(line, 0.7f)
                        Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(13.dp).background(green, CircleShape))
                            repeat(3) { Box(Modifier.size(13.dp).background(faint, CircleShape)) }
                        }
                        Bar(faint, 1f); Bar(faint, 0.85f)
                    }
                    AyahSheetStyle.Study -> SheetBox(sheet, 152.dp, Modifier.align(Alignment.BottomCenter)) {
                        Bar(line, 0.5f, 4.dp)
                        Box(Modifier.height(3.dp))
                        repeat(8) { Bar(faint, if (it % 3 == 2) 0.8f else 1f) }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                            repeat(3) { Box(Modifier.padding(horizontal = 2.dp).size(4.dp).background(if (it == 1) line else faint, CircleShape)) }
                        }
                    }
                    AyahSheetStyle.Lift -> Column(
                        Modifier.align(AbsoluteAlignment.TopRight).absolutePadding(top = 84.dp, right = 12.dp).width(64.dp)
                            .shadow(6.dp, RoundedCornerShape(8.dp)).background(sheet, RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        repeat(4) { i ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(6.dp).background(if (i == 0) green else line, CircleShape))
                                Box(Modifier.padding(start = 4.dp).weight(1f).height(2.5.dp).background(faint, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetBox(color: Color, height: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().height(height).shadow(4.dp, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(color, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.width(18.dp).height(2.5.dp).background(Color.Gray.copy(alpha = 0.5f), CircleShape))
        }
        content()
    }
}

@Composable
private fun Bar(color: Color, fraction: Float, height: Dp = 3.dp) {
    Box(Modifier.fillMaxWidth(fraction).height(height).background(color, CircleShape))
}


// MARK: - Other topics

/** Settings › Mushaf: the first page as the reader draws it, in the chosen riwayah and paper. */
@Composable
internal fun MushafPreview(state: AppState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pack = androidx.compose.runtime.remember { com.quranhub.app.data.DevPack.get(context) }
    val colors = groupedColors()
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp).clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Screen(width = 132.dp, height = 214.dp) {
            // Look only: taps don't reach the page.
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            }, contentAlignment = Alignment.Center) {
                // Laid out at phone size, then scaled down, so it looks like the real page.
                Box(Modifier.requiredSize(390.dp, 632.dp).graphicsLayer {
                    scaleX = 132f / 390f
                    scaleY = 132f / 390f
                }) {
                    Crossfade(state.riwayah, label = "riwayah") { riwayah ->
                        androidx.compose.runtime.key(riwayah) {
                            com.quranhub.app.ui.reader.MushafPage(page = 1, riwayah = riwayah, pack = pack, highlight = null,
                                bookmarked = emptySet(), onTap = {}, onLongPressAyah = {})
                        }
                    }
                }
            }
        }
        Text(stringResource(if (state.riwayah == com.quranhub.app.data.Riwayah.Hafs) R.string.settings_hafs_from_asim else R.string.settings_warsh_from_nafi),
            fontSize = 13.sp, color = colors.secondary, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Settings › Recitation: a page with the playing ayah and the mini player. On a half-turn the
 *  recitation moves to the next page's first ayah when "Follow page" is on, and stays put when off. */
@Composable
internal fun RecitationPreview(state: AppState) {
    val page = LocalPageStyle.current
    val colors = groupedColors()
    val follows = state.audioFollowsSwipes
    val turn by rememberInfiniteTransition(label = "turn").animateFloat(
        initialValue = 0f, targetValue = 0f,
        animationSpec = infiniteRepeatable(keyframes {
            durationMillis = 4000
            0f at 0; 0f at 1300; 1f at 2000; 1f at 3000; 0f at 3600
        }, RepeatMode.Restart), label = "turn",
    )
    val peek = 52.dp * turn
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp).clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Screen {
            Box(Modifier.fillMaxSize().absoluteOffset(x = peek)) {
                PageLines(page, highlightLine = 5, highlightAlpha = if (follows) 1f - turn else 1f)
            }
            Box(Modifier.fillMaxSize().absoluteOffset(x = -ScreenW + peek).background(page.background)) {
                Box(Modifier.align(AbsoluteAlignment.CenterRight).width(0.8.dp).fillMaxHeight().background(page.ink.copy(alpha = 0.15f)))
                PageLines(page, highlightLine = if (follows) 0 else -1, highlightAlpha = turn)
            }
            MiniPlayer(page, Modifier.align(Alignment.BottomCenter))
        }
        Text(stringResource(if (follows) R.string.settings_follows_swipes else R.string.off),
            fontSize = 13.sp, color = colors.secondary, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun MiniPlayer(page: PageStyle, modifier: Modifier) {
    val green = MaterialTheme.colorScheme.primary
    val faint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
    Row(
        modifier.padding(6.dp).fillMaxWidth().height(24.dp).shadow(3.dp, RoundedCornerShape(8.dp))
            .background(groupedColors().card, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(13.dp).background(green, CircleShape), contentAlignment = Alignment.Center) {
            // Pause bars.
            Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                repeat(2) { Box(Modifier.width(1.5.dp).height(5.dp).background(Color.White)) }
            }
        }
        Column(Modifier.padding(start = 5.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Bar(faint.copy(alpha = 0.45f), 0.8f, 2.5.dp)
            Bar(faint, 0.5f, 2.dp)
        }
    }
}

/** Settings › Numbers: a page's juz and page number in the chosen digits. */
@Composable
internal fun NumbersPreview(state: AppState) {
    val page = LocalPageStyle.current
    val colors = groupedColors()
    val language = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language
    val locale = java.util.Locale.Builder().setLanguage("en")
        .setUnicodeLocaleKeyword("nu", state.digitStyle.numberingSystem(language)).build()
    fun n(value: Int) = com.quranhub.app.data.Digits.format(value, locale)
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp).clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Screen(width = 228.dp, height = 118.dp) {
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Crossfade(n(3), label = "juz") {
                        Text(stringResource(R.string.juz) + " " + it, fontSize = 12.sp, color = page.secondary)
                    }
                    Box(Modifier.weight(1f))
                    com.quranhub.app.ui.SurahCalligraphy(2, "البقرة", fontSize = 18.sp, color = page.ink)
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) { i ->
                            Box(Modifier.fillMaxWidth(if (i == 2) 0.7f else 1f).height(3.dp).align(Alignment.End)
                                .background(page.ink.copy(alpha = 0.45f), RoundedCornerShape(1.5.dp)))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Crossfade(n(50), label = "page") {
                        Text(it, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = page.ink)
                    }
                }
            }
        }
        Text(stringResource(when (state.digitStyle) {
            com.quranhub.app.data.DigitStyle.Automatic -> R.string.digits_automatic
            com.quranhub.app.data.DigitStyle.ArabicIndic -> R.string.digits_arabic_indic
            com.quranhub.app.data.DigitStyle.Western -> R.string.digits_western
        }), fontSize = 13.sp, color = colors.secondary, modifier = Modifier.padding(top = 8.dp))
    }
}
