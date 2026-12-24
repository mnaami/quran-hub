package com.quranhub.app.ui

import com.quranhub.app.R
import com.quranhub.app.data.Mushaf

/** The edition's name, as a string resource. */
val Mushaf.label: Int get() = when (this) {
    Mushaf.Hafs -> R.string.hafs
    Mushaf.Warsh -> R.string.warsh
    Mushaf.Muhammadi -> R.string.warsh_muhammadi
    Mushaf.MuhammadiText -> R.string.warsh_muhammadi_text
}
