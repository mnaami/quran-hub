package com.quranhub.app.ui.reader

import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * One motion for the reader chrome (top bar, progress card, tab bar, mini player): a
 * critically damped spring of about 0.35 s; fades only when animations are turned off
 * (Android's "Remove animations", the counterpart of Reduce Motion).
 */
object ChromeMotion {
    private val slide = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)
    private val fade = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f)

    @Volatile var reduceMotion = false

    fun enter(fromTop: Boolean): EnterTransition =
        if (reduceMotion) fadeIn(fade) else fadeIn(fade) + slideInVertically(slide) { if (fromTop) -it else it }

    fun exit(toTop: Boolean): ExitTransition =
        if (reduceMotion) fadeOut(fade) else fadeOut(fade) + slideOutVertically(slide) { if (toTop) -it else it }

    /** Bottom inset for the reader's floating chrome, gliding with the tab bar. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun bottomInset(chromeShown: Boolean): Dp {
        reduceMotion = Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        val gesture = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
        // Material 3 navigation bar: 80 dp plus the gesture area.
        val target = if (chromeShown) 80.dp + gesture else gesture
        val inset by animateDpAsState(target, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 380f), label = "chromeInset")
        return inset
    }
}
