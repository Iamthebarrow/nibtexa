package io.github.iamthebarrow.nibtexa.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The app's menus, rows and chips (Phase 41), each with an icon and its label, so that every menu, list and dialog looks alike.
 * The icon repeats what the label says, so screen readers get the label only.
 */

/** A menu with the dialogs' round corners. Fill it with [NibMenuItem] and [NibMenuDivider]. */
@Composable
fun NibMenu(expanded: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, modifier = modifier, shape = RoundedCornerShape(16.dp), content = content)
}

/** One choice in a [NibMenu]. [danger] is for what takes something away; [count] is a small number at the end; [chosen] ticks it. */
@Composable
fun NibMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    danger: Boolean = false,
    chosen: Boolean = false,
    count: Int = 0,
    tint: Color? = null,
) {
    val p = Nib.palette
    val color = if (danger) p.error else p.ink
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        trailingIcon = when {
            chosen -> { { Icon(NibIcons.Check, contentDescription = null, tint = p.primary) } }
            count > 0 -> { { CountBadge(count) } }
            else -> null
        },
        onClick = onClick,
        enabled = enabled,
        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = tint ?: if (danger) p.error else p.primary),
    )
}

@Composable
fun NibMenuDivider() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Nib.palette.line)

@Composable
private fun CountBadge(count: Int) {
    val p = Nib.palette
    Text(
        "$count",
        style = MaterialTheme.typography.labelMedium,
        color = p.primaryInk,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(p.primarySoft).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** An icon on a soft square of colour, at the start of a [NibRow]. */
@Composable
fun IconTile(icon: ImageVector, tint: Color = Nib.palette.primaryInk, background: Color = Nib.palette.primarySoft, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

/** A row in a list: [tile], a title with a short line under it, and what is at the end. What a tap does is in [modifier]. */
@Composable
fun NibRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
    tile: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = Nib.palette
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        tile()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (enabled) p.ink else p.muted)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** Rows that belong together, in a card under a small heading. */
@Composable
fun NibGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val p = Nib.palette
    val shape = RoundedCornerShape(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = p.muted, modifier = Modifier.padding(start = 12.dp))
        Column(Modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.line, shape), content = content)
    }
}

/** A choice among a few, with a small drawing of what it does. */
@Composable
fun NibChip(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
    )
}
