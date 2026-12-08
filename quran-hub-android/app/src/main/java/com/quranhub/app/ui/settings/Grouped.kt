package com.quranhub.app.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.R

/* Material 3 grouped lists shared by Settings and Downloads, drawn like Android's own Settings app:
 * rounded cards of rows on a tinted background, rows split by thin gaps, section titles in the accent
 * colour, Material switches and radio buttons, no chevrons. (The iPhone app keeps iOS grouped lists.) */

/** Colours of the settings lists: the page, the cards on it, secondary text, and the switch's off track. */
internal class GroupedColors(val background: Color, val card: Color, val separator: Color, val secondary: Color, val switchOff: Color)

@Composable
internal fun groupedColors(): GroupedColors =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        GroupedColors(Color(0xFF121212), Color(0xFF202322), Color(0xFF3A3F3C), Color(0xFFBFC7C2), Color(0xFF2E3331))
    } else {
        GroupedColors(Color(0xFFF0F2EF), Color.White, Color(0xFFC3C8C4), Color(0xFF5A615D), Color(0xFFE1E5E1))
    }

private val CardShape = RoundedCornerShape(20.dp)

/** Rows of one group: each row after the first leaves a thin gap above itself. */
internal class GroupScope(val colors: GroupedColors) {
    private var rows = 0
    fun nextIsFirst(): Boolean = rows++ == 0
}

@Composable
internal fun Group(content: @Composable GroupScope.() -> Unit) {
    val colors = groupedColors()
    Column(Modifier.fillMaxWidth().clip(CardShape).background(colors.card)) {
        GroupScope(colors).content()
    }
}

/** The gap between two rows of a card (the page shows through, as in Android Settings). [inset] is ignored. */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun GroupScope.Separator(inset: Dp) {
    if (!nextIsFirst()) Box(Modifier.fillMaxWidth().height(2.dp).background(colors.background))
}

@Composable
internal fun Header(text: Int) = Header(stringResource(text))

/** A section title: accent colour, sentence case, aligned with the rows' text. */
@Composable
internal fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp))
}

@Composable
internal fun Footer(text: String) {
    Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = groupedColors().secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
}

@Composable
internal fun GroupScope.SwitchRow(
    label: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Separator(0.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            ReadingToggleIcon(icon)
            Box(Modifier.width(16.dp))
        }
        Text(stringResource(label), Modifier.weight(1f).padding(end = 12.dp), fontSize = 17.sp)
        SettingsSwitch(checked, colors)
    }
}

/** The Material 3 switch, with a check in the thumb when on. The row handles the tap. */
@Composable
internal fun SettingsSwitch(checked: Boolean, colors: GroupedColors) {
    Switch(
        checked = checked, onCheckedChange = null,
        thumbContent = if (checked) {
            { Icon(Icons.Filled.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
        } else null,
        colors = SwitchDefaults.colors(
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedThumbColor = colors.card,
            checkedIconColor = MaterialTheme.colorScheme.primary,
            uncheckedTrackColor = colors.switchOff,
            uncheckedThumbColor = colors.secondary,
            uncheckedBorderColor = colors.secondary,
        ),
    )
}

/** A Material radio button for choice rows; the row handles the tap. */
@Composable
internal fun SettingsRadio(selected: Boolean) {
    RadioButton(selected, onClick = null,
        colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary, unselectedColor = groupedColors().secondary))
}

/** Back arrow and the page title at the start, as a Material top app bar.
 *  Once content scrolls under it, the bar takes the card colour so it reads as separate from the page. */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun GroupedNavBar(title: String, backLabel: String, scrolled: Boolean = false, onBack: () -> Unit) {
    val colors = groupedColors()
    val bar by animateColorAsState(if (scrolled) colors.card else colors.background, label = "bar")
    Row(Modifier.fillMaxWidth().height(64.dp).background(bar).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
        }
        Text(title, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 16.dp))
    }
}

/** A row with a title, optional secondary line, optional value at the end, and an optional trailing slot. */
@Composable
internal fun GroupScope.NavRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    titleColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Separator(0.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 17.sp, color = titleColor,
                fontWeight = if (titleColor != Color.Unspecified) FontWeight.Medium else null)
            if (subtitle != null) Text(subtitle, fontSize = 14.sp, color = colors.secondary)
        }
        if (value != null) Text(value, fontSize = 14.sp, color = colors.secondary, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        trailing()
    }
}
