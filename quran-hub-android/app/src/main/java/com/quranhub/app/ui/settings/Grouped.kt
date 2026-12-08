package com.quranhub.app.ui.settings

import android.os.Build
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.draw.shadow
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

/* Grouped lists shared by Settings and Downloads, drawn like the phone's own Settings app.
 * Xiaomi phones (HyperOS): rounded cards with no lines between rows, rounded-square icons, the value and
 * a chevron at the end, grey section titles, a large page title under the back arrow, the HyperOS switch.
 * Other Android phones (Material 3, as on Pixel): rows split by thin gaps, accent section titles,
 * Material switches and radio buttons, no chevrons.
 * The iPhone app keeps iOS grouped lists. */

/** Which phone Settings app to look like. */
internal object SettingsLook {
    /** Debug override (`--es debug.settingsLook hyperos|material`); null follows the phone. */
    var forced: Boolean? = null

    private val xiaomi: Boolean = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
        Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")

    val hyperOs: Boolean get() = forced ?: xiaomi
}

/** Colours of the settings lists: the page, the cards on it, secondary text, and the switch's off track. */
internal class GroupedColors(
    val background: Color,
    val card: Color,
    val separator: Color,
    val secondary: Color,
    val switchOff: Color,
    val hyperOs: Boolean,
)

@Composable
internal fun groupedColors(): GroupedColors {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return if (SettingsLook.hyperOs) {
        if (dark) GroupedColors(Color.Black, Color(0xFF232323), Color(0xFF333333), Color(0xFF8C8C8C), Color(0xFF474747), true)
        else GroupedColors(Color(0xFFF7F7F7), Color.White, Color(0xFFE5E5E5), Color(0xFF8C8C8C), Color(0xFFE2E2E2), true)
    } else {
        if (dark) GroupedColors(Color(0xFF121212), Color(0xFF202322), Color(0xFF3A3F3C), Color(0xFFBFC7C2), Color(0xFF2E3331), false)
        else GroupedColors(Color(0xFFF0F2EF), Color.White, Color(0xFFC3C8C4), Color(0xFF5A615D), Color(0xFFE1E5E1), false)
    }
}

/** Rows of one group: on Material each row after the first leaves a thin gap above itself. */
internal class GroupScope(val colors: GroupedColors) {
    private var rows = 0
    fun nextIsFirst(): Boolean = rows++ == 0
}

@Composable
internal fun Group(content: @Composable GroupScope.() -> Unit) {
    val colors = groupedColors()
    val shape = RoundedCornerShape(if (colors.hyperOs) 24.dp else 20.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(colors.card)) {
        GroupScope(colors).content()
    }
}

/** Material: the gap between two rows (the page shows through). HyperOS: nothing. [inset] is ignored. */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun GroupScope.Separator(inset: Dp) {
    if (!nextIsFirst() && !colors.hyperOs) Box(Modifier.fillMaxWidth().height(2.dp).background(colors.background))
}

@Composable
internal fun Header(text: Int) = Header(stringResource(text))

/** A section title, aligned with the rows' text: grey on HyperOS, the accent colour on Material. */
@Composable
internal fun Header(text: String) {
    val colors = groupedColors()
    Text(text, fontSize = 14.sp, fontWeight = if (colors.hyperOs) null else FontWeight.Medium,
        color = if (colors.hyperOs) colors.secondary else MaterialTheme.colorScheme.primary,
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

/** The phone's switch: HyperOS (white knob sliding on a pill) or Material 3 (check in the thumb). The row handles the tap. */
@Composable
internal fun SettingsSwitch(checked: Boolean, colors: GroupedColors) {
    if (colors.hyperOs) {
        val offset by animateDpAsState(if (checked) 22.dp else 0.dp, label = "knob")
        val track by animateColorAsState(if (checked) MaterialTheme.colorScheme.primary else colors.switchOff, label = "track")
        Box(Modifier.size(52.dp, 30.dp).background(track, CircleShape).padding(3.dp)) {
            Box(Modifier.offset(x = offset).size(24.dp).shadow(1.dp, CircleShape).background(Color.White, CircleShape))
        }
        return
    }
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

/** The selection mark of a choice row: a check on HyperOS, a Material radio button elsewhere. The row handles the tap. */
@Composable
internal fun SettingsRadio(selected: Boolean) {
    val colors = groupedColors()
    if (colors.hyperOs) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
        }
        return
    }
    RadioButton(selected, onClick = null,
        colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary, unselectedColor = colors.secondary))
}

/** HyperOS: a back arrow, and the page title large under it. Material: back arrow and title in one top app bar.
 *  Once content scrolls under it, the bar takes the card colour so it reads as separate from the page. */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun GroupedNavBar(title: String, backLabel: String, scrolled: Boolean = false, onBack: () -> Unit) {
    val colors = groupedColors()
    val bar by animateColorAsState(if (scrolled) colors.card else colors.background, label = "bar")
    if (colors.hyperOs) {
        Column(Modifier.fillMaxWidth().background(bar).padding(bottom = 12.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 4.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
            }
            Text(title, fontSize = 32.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp))
        }
        return
    }
    Row(Modifier.fillMaxWidth().height(64.dp).background(bar).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
        }
        Text(title, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 16.dp))
    }
}

/** A row with a title, optional secondary line, optional value at the end, and an optional trailing slot.
 *  With no trailing slot, a row that opens something shows a chevron on HyperOS (Material shows none). */
@Composable
internal fun GroupScope.NavRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    titleColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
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
        if (value != null) Text(value, fontSize = if (colors.hyperOs) 15.sp else 14.sp, color = colors.secondary, maxLines = 1,
            modifier = Modifier.padding(start = 8.dp))
        when {
            trailing != null -> trailing()
            onClick != null && colors.hyperOs -> Chevron()
        }
    }
}

/** HyperOS's grey chevron at the end of a row that opens a page (Material rows have none). */
@Composable
internal fun GroupScope.Chevron() {
    if (!colors.hyperOs) return
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.secondary.copy(alpha = 0.6f),
        modifier = Modifier.padding(start = 4.dp).size(24.dp))
}
