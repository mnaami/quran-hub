package com.quranhub.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.ThemeChoice

@Composable
fun SettingsScreen(state: AppState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary)
        val labels = mapOf(
            ThemeChoice.System to R.string.theme_system, ThemeChoice.Light to R.string.theme_light,
            ThemeChoice.Sepia to R.string.theme_sepia, ThemeChoice.Dark to R.string.theme_dark,
        )
        ThemeChoice.entries.forEach { choice ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = state.theme == choice) { state.updateTheme(choice) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = state.theme == choice, onClick = null)
                Text(stringResource(labels.getValue(choice)), modifier = Modifier.padding(start = 12.dp))
            }
        }
        Text(stringResource(R.string.language), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
        Text(
            stringResource(R.string.change_language),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().clickable {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                } else {
                    Intent(Settings.ACTION_LOCALE_SETTINGS)
                }
                context.startActivity(intent)
            }.padding(vertical = 8.dp),
        )
        Text(stringResource(R.string.language_footer), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
