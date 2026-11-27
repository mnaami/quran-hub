package com.quranhub.app.ui.settings

import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBackIos
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R

/* iOS-style grouped lists shared by Settings and Downloads (the Android app matches the iPhone look). */

/** iOS grouped-list colours (systemGroupedBackground and friends). */
internal class GroupedColors(val background: Color, val card: Color, val separator: Color, val secondary: Color, val switchOff: Color)

@Composable
internal fun groupedColors(): GroupedColors =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        GroupedColors(Color.Black, Color(0xFF1C1C1E), Color(0x73545458), Color(0xFF8D8D93), Color(0x52787880))
    } else {
        GroupedColors(Color(0xFFF2F2F7), Color.White, Color(0x2E3C3C43), Color(0xFF8A8A8E), Color(0x29787880))
    }

/** Rows of one group: each row after the first draws a hairline above itself. */
internal class GroupScope(val colors: GroupedColors) {
    private var rows = 0
    fun nextIsFirst(): Boolean = rows++ == 0
}

@Composable
internal fun Group(content: @Composable GroupScope.() -> Unit) {
    val colors = groupedColors()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.card)) {
        GroupScope(colors).content()
    }
}

/** Hairline above a row, inset to where the row's text starts. */
@Composable
internal fun GroupScope.Separator(inset: Dp) {
    if (!nextIsFirst()) {
        Box(Modifier.fillMaxWidth().padding(start = inset).height(0.5.dp).background(colors.separator))
    }
}

@Composable
internal fun Header(text: Int) = Header(stringResource(text))

@Composable
internal fun Footer(text: String) {
    Text(text, fontSize = 13.sp, lineHeight = 17.sp, color = groupedColors().secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp))
}

@Composable
internal fun GroupScope.SwitchRow(
    label: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Separator(if (icon != null) 57.dp else 16.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            ReadingToggleIcon(icon)
            Box(Modifier.width(12.dp))
        }
        Text(stringResource(label), Modifier.weight(1f).padding(end = 12.dp), fontSize = 17.sp)
        IosSwitch(checked, colors)
    }
}

/** The iOS switch: 51×31 track, white knob that slides across. */
@Composable
internal fun IosSwitch(checked: Boolean, colors: GroupedColors) {
    val offset by animateDpAsState(if (checked) 20.dp else 0.dp, label = "knob")
    val track by animateColorAsState(if (checked) MaterialTheme.colorScheme.primary else colors.switchOff, label = "track")
    Box(Modifier.size(51.dp, 31.dp).background(track, CircleShape).padding(2.dp)) {
        Box(Modifier.offset(x = offset).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}


@Composable
internal fun Header(text: String) {
    Text(text.uppercase(), fontSize = 13.sp, color = groupedColors().secondary, letterSpacing = 0.2.sp,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 7.dp))
}

/** "‹ Back" on the leading side, the title centred. */
@Composable
internal fun GroupedNavBar(title: String, backLabel: String, scrolled: Boolean = false, onBack: () -> Unit) {
    // Once content scrolls under it, a hairline separates the bar (as an iOS navigation bar does),
    // so a half-cut section label reads as scrolled content, not as a layout glitch.
    val line = if (scrolled) groupedColors().separator else Color.Transparent
    Box(Modifier.fillMaxWidth().height(52.dp).drawBehind {
        drawLine(line, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height), 1f)
    }) {
        Row(
            Modifier.align(Alignment.CenterStart).clickable(onClick = onBack).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBackIos, stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(backLabel, color = MaterialTheme.colorScheme.primary, fontSize = 17.sp, maxLines = 1)
        }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).widthIn(max = 200.dp))
    }
}

/** A row with a title, optional grey subtitle, optional value, and a trailing slot (a chevron by default). */
@Composable
internal fun GroupScope.NavRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    titleColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = { Chevron() },
) {
    Separator(16.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = titleColor)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = colors.secondary)
        }
        if (value != null) Text(value, fontSize = 17.sp, color = colors.secondary, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        trailing()
    }
}

@Composable
internal fun GroupScope.Chevron() {
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.secondary.copy(alpha = 0.7f),
        modifier = Modifier.padding(start = 4.dp).size(22.dp))
}
