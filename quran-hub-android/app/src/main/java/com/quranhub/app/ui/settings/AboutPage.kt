package com.quranhub.app.ui.settings

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R

/** Settings › About: the app, its version, what it does with your data, and where its texts come from (same as iOS). */
@Composable
internal fun AboutPage(onSources: () -> Unit) {
    val context = LocalContext.current
    val (version, build) = remember { appVersion(context) }
    val colors = groupedColors()
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(76.dp, 17.dp)
        Text(stringResource(R.string.app_name), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.about_version, version, build), fontSize = 15.sp, color = colors.secondary, modifier = Modifier.padding(top = 2.dp))
        Text(stringResource(R.string.about_tagline), fontSize = 13.sp, lineHeight = 17.sp, color = colors.secondary,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
    }
    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
    Group { NavRow(stringResource(R.string.about_sources), onClick = onSources) }
    Footer(stringResource(R.string.about_sources_footer))
    Header(R.string.about_privacy)
    Group {
        Text(stringResource(R.string.about_privacy_text), fontSize = 15.sp, lineHeight = 20.sp, color = colors.secondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}

/** versionName and versionCode of the installed app. */
internal fun appVersion(context: Context): Pair<String, String> = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toString() else @Suppress("DEPRECATION") info.versionCode.toString()
    (info.versionName ?: "—") to code
} catch (e: Exception) {
    "—" to "—"
}

/** The app's icon as the launcher shows it (About, and the first-launch screen). */
@Composable
internal fun AppIcon(size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp) {
    val shape = RoundedCornerShape(corner)
    Box(Modifier.size(size).clip(shape).border(0.5.dp, groupedColors().separator, shape)) {
        Image(painterResource(R.mipmap.ic_launcher_background), null, Modifier.fillMaxSize().scale(1.5f), contentScale = ContentScale.Crop)
        // Adaptive layers are 108dp with the visible 72dp in the middle: scale by 1.5 to show what the launcher shows.
        Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.fillMaxSize().scale(1.5f), contentScale = ContentScale.Crop)
    }
}
