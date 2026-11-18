package com.quranhub.app.ui.reader

/** When the reader keeps the screen on (Settings › Reading › Keep screen on while reading); same rules as iOS. */
object KeepAwake {
    /** After this long without a touch, and with no recitation playing, the phone may sleep again. */
    const val IDLE_LIMIT_MS = 20 * 60 * 1000L

    fun shouldKeepAwake(enabled: Boolean, readerVisible: Boolean, foreground: Boolean, audioPlaying: Boolean, idleMs: Long) =
        enabled && readerVisible && foreground && (audioPlaying || idleMs < IDLE_LIMIT_MS)
}
