package com.quranhub.app.ui.downloads

import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quranhub.app.R
import com.quranhub.app.data.DownloadSettings
import com.quranhub.app.recite.ReciteDownloads
import com.quranhub.app.ui.settings.Footer
import com.quranhub.app.ui.settings.Group
import com.quranhub.app.ui.settings.Header
import com.quranhub.app.ui.settings.NavRow
import com.quranhub.app.ui.settings.groupedColors

/** Settings › Downloads › Hifz: the listening model (Tilawa) and its Quran reference, as one download. */
@Composable
internal fun HifzModelDownloads() {
    val context = LocalContext.current
    val d = remember { ReciteDownloads.get(context) }
    var asking by remember { mutableStateOf(false) }
    fun size(b: Long) = Formatter.formatShortFileSize(context, b)
    val needed = d.files.sumOf { it.bytes }
    val tier = stringResource(if (d.tierName == "full") R.string.recite_tier_full else R.string.recite_tier_lite)
    val title = stringResource(R.string.hifz_model_title, tier)
    Header(R.string.hifz)
    Group {
        when (val s = d.state) {
            ReciteDownloads.State.Installed -> NavRow(title, stringResource(R.string.downloaded_size, size(d.usedBytes)), trailing = {
                IconButton(onClick = { asking = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete), tint = groupedColors().secondary) }
                Icon(Icons.Filled.CheckCircle, stringResource(R.string.downloaded), tint = Color(0xFF2E9E5B))
            })
            is ReciteDownloads.State.Downloading, ReciteDownloads.State.Queued -> {
                val f = (s as? ReciteDownloads.State.Downloading)?.fraction
                val sub = if (f == null) stringResource(if (DownloadSettings.wifiOnly) R.string.recite_wifi_wait else R.string.recite_waiting)
                    else "${(f * 100).toInt()}% · ${size(needed)}"
                NavRow(title, sub, trailing = {
                    IconButton(onClick = { d.disable() }) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { (f ?: 0f).coerceAtLeast(0.02f) }, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        }
                    }
                })
            }
            is ReciteDownloads.State.Failed -> NavRow(title, stringResource(R.string.recite_failed, s.message), trailing = {
                IconButton(onClick = { d.enable() }) { Icon(Icons.Outlined.Download, stringResource(R.string.download), tint = MaterialTheme.colorScheme.primary) }
            })
            ReciteDownloads.State.NotInstalled -> NavRow(title, stringResource(R.string.not_downloaded_size, size(needed)), trailing = {
                IconButton(onClick = { d.enable() }) { Icon(Icons.Outlined.Download, stringResource(R.string.download), tint = MaterialTheme.colorScheme.primary) }
            })
        }
    }
    Footer(stringResource(R.string.hifz_model_footer))
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.recite_delete)) },
        text = { Text(stringResource(R.string.hifz_model_delete_body)) },
        confirmButton = { TextButton(onClick = { asking = false; d.disable(); d.delete() }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Bytes the listening model uses, for the total at the top of Downloads. */
internal fun hifzModelBytes(context: android.content.Context): Long = ReciteDownloads.get(context).usedBytes
