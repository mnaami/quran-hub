package com.quranhub.app.data

import com.quranhub.app.ui.reader.KeepAwake
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same cases as iOS KeepAwakeTests. */
class KeepAwakeTest {
    private fun keep(enabled: Boolean = true, visible: Boolean = true, foreground: Boolean = true, audio: Boolean = false, idleMs: Long = 60_000) =
        KeepAwake.shouldKeepAwake(enabled, visible, foreground, audio, idleMs)

    @Test fun onWhileReading() = assertTrue(keep())
    @Test fun offWhenSettingOff() = assertFalse(keep(enabled = false))
    @Test fun offOutsideTheReader() = assertFalse(keep(visible = false))
    @Test fun offInBackground() = assertFalse(keep(foreground = false))
    @Test fun sleepsAfterLongIdle() = assertFalse(keep(idleMs = 21 * 60_000L))
    @Test fun audioKeepsItOnWhenIdle() = assertTrue(keep(audio = true, idleMs = 60 * 60_000L))
}

/** Same cases as iOS PageThemeTests. */
class PageThemeTest {
    @Test fun automaticFollowsTheAppearance() {
        org.junit.Assert.assertEquals(com.quranhub.app.PageTheme.Sepia, com.quranhub.app.PageTheme.Automatic.resolved(dark = false))
        org.junit.Assert.assertEquals(com.quranhub.app.PageTheme.Night, com.quranhub.app.PageTheme.Automatic.resolved(dark = true))
        org.junit.Assert.assertEquals(com.quranhub.app.PageTheme.Black, com.quranhub.app.PageTheme.Black.resolved(dark = false))
    }

    @Test fun darkPagesAreMarkedDark() {
        assertTrue(com.quranhub.app.ui.theme.PageStyle.of(com.quranhub.app.PageTheme.Night).isDark)
        assertFalse(com.quranhub.app.ui.theme.PageStyle.of(com.quranhub.app.PageTheme.Sepia).isDark)
    }
}
