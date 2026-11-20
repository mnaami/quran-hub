package com.quranhub.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.quranhub.app.data.DevPack
import com.quranhub.app.data.packs.PackManager
import java.util.Locale

/**
 * A surah's name in the mushaf's surah-header calligraphy (sura_names.ttf: "%03d" is a
 * ligature), as in the page-scrub bubble and the index. Falls back to [name] in the app font
 * until the core pack is installed. Screen readers read [name].
 */
@Composable
fun SurahCalligraphy(
    surah: Int, name: String, modifier: Modifier = Modifier, fontSize: TextUnit = 28.sp,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
) {
    val context = LocalContext.current
    val revision = PackManager.get(context).revision
    val font = remember(revision) { DevPack.get(context).surahNamesTypeface?.let { FontFamily(it) } }
    if (font != null) {
        Text(String.format(Locale.ROOT, "%03d", surah), fontFamily = font, fontSize = fontSize, color = color,
            lineHeight = fontSize, maxLines = 1, softWrap = false,
            modifier = modifier.semantics { contentDescription = name })
    } else {
        Text(name, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, modifier = modifier)
    }
}
