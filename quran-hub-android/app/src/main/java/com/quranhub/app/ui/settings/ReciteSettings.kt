package com.quranhub.app.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.DownloadSettings
import com.quranhub.app.data.Riwayah
import com.quranhub.app.recite.HifzPrefs
import com.quranhub.app.recite.ReciteDownloads
import com.quranhub.app.recite.RevealStyle
import com.quranhub.app.recite.Strictness

/** Settings › Hifz: Recite and check, and how Test me hides words. Recite and check: the switch (turning it on downloads the model), model size, download and delete. */
@Composable
internal fun RecitePage(state: AppState) {
    val context = LocalContext.current
    val d = remember { ReciteDownloads.get(context) }
    var confirm by remember { mutableStateOf(false) }
    fun size(bytes: Long) = com.quranhub.app.ui.fileSize(context, bytes)
    val needed = d.files.sumOf { it.bytes }

    Group {
        SwitchRow(R.string.recite_check, d.enabled, onChange = { on ->
            if (!on) d.disable() else if (d.ready) d.enable() else confirm = true
        })
    }
    Footer(stringResource(R.string.recite_footer))
    if (state.riwayah == Riwayah.Warsh) Footer(stringResource(R.string.recite_hafs_only))

    // Test me: how hidden words look.
    val hifz = remember { HifzPrefs.get(context) }
    Header(R.string.hifz_hidden_words)
    Group {
        ChoiceRows(listOf(
            Triple(RevealStyle.Bars, stringResource(R.string.reveal_bars), stringResource(R.string.reveal_bars_sub)),
            Triple(RevealStyle.Blank, stringResource(R.string.reveal_blank), stringResource(R.string.reveal_blank_sub)),
        ), hifz.revealStyle, hifz::chooseRevealStyle)
    }
    Footer(stringResource(R.string.hifz_footer))

    // How sure the checker must be before a mistake counts.
    Header(R.string.hifz_mistakes)
    Group {
        ChoiceRows(listOf(
            Triple(Strictness.Strict, stringResource(R.string.hifz_strict), stringResource(R.string.hifz_strict_sub)),
            Triple(Strictness.Relaxed, stringResource(R.string.hifz_relaxed), stringResource(R.string.hifz_relaxed_sub)),
        ), hifz.strictness, hifz::chooseStrictness)
    }

    // Model and download only matter once Recite and check is on (or something is left to delete).
    if (d.enabled || d.usedBytes > 0 || d.state != ReciteDownloads.State.NotInstalled) {
    Header(R.string.recite_model)
    Group {
        ChoiceRows(d.tiers.sortedByDescending { it.tier == "full" }.map { t ->
            val full = t.tier == "full"
            Triple(t.tier, stringResource(if (full) R.string.recite_tier_full else R.string.recite_tier_lite),
                stringResource(if (full) R.string.recite_tier_full_sub else R.string.recite_tier_lite_sub, size(t.bytes)))
        }, d.tierName, d::chooseTier)
    }

    Header(R.string.recite_status)
    Group {
        when (val s = d.state) {
            ReciteDownloads.State.Installed ->
                NavRow(stringResource(R.string.recite_ready), value = size(d.usedBytes), trailing = {})
            is ReciteDownloads.State.Downloading -> Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("${(s.fraction * 100).toInt()}% · ${size((s.fraction * needed).toLong())} / ${size(needed)}")
                LinearProgressIndicator(progress = { s.fraction }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            ReciteDownloads.State.Queued -> NavRow(stringResource(
                if (DownloadSettings.wifiOnly) R.string.recite_wifi_wait else R.string.recite_waiting), trailing = {})
            is ReciteDownloads.State.Failed -> NavRow(stringResource(R.string.recite_failed, s.message),
                value = stringResource(R.string.try_again), onClick = { d.downloadMissing() }, trailing = {})
            ReciteDownloads.State.NotInstalled -> NavRow(stringResource(R.string.recite_not_downloaded), value = size(needed),
                onClick = if (d.enabled) ({ d.downloadMissing() }) else null, trailing = {})
        }
        if (d.usedBytes > 0 || d.state != ReciteDownloads.State.NotInstalled) {
            NavRow(stringResource(R.string.recite_delete), titleColor = MaterialTheme.colorScheme.error,
                onClick = { d.delete() }, trailing = {})
        }
    }
    }
    Header(R.string.sources)
    Footer(stringResource(R.string.recite_credit))

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.recite_enable_title)) },
        text = { Text(stringResource(R.string.recite_enable_body, size(needed))) },
        confirmButton = { TextButton(onClick = { confirm = false; d.enable() }) { Text(stringResource(R.string.recite_download)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
