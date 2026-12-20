package tn.villaflow.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import tn.villaflow.app.R
import tn.villaflow.app.ui.theme.OutlineWidth
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.theme.bold

/*
 * Material buttons and chips dressed in direction D: ink outline, offset shadow on what is filled.
 * Same parameters as the Material ones they replace.
 */

@Composable
fun VillaButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.medium,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        modifier = if (enabled) modifier.bold(shape) else modifier,
        content = content
    )
}

@Composable
fun VillaOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = MaterialTheme.shapes.medium,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val ink = if (enabled) VillaTheme.colors.ink else MaterialTheme.colorScheme.outlineVariant
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        border = border ?: BorderStroke(OutlineWidth, ink),
        colors =
        ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        contentPadding = contentPadding,
        modifier = modifier,
        content = content
    )
}

/** Sun yellow once chosen, as on the boards. */
@Composable
fun VillaFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    val villa = VillaTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = CircleShape,
        colors =
        FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            labelColor = MaterialTheme.colorScheme.onSurface,
            iconColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = villa.sun,
            selectedLabelColor = villa.onSun,
            selectedLeadingIconColor = villa.onSun,
            selectedTrailingIconColor = villa.onSun
        ),
        border =
        FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = villa.ink,
            selectedBorderColor = villa.ink,
            borderWidth = 1.5.dp,
            selectedBorderWidth = OutlineWidth
        ),
        modifier = modifier
    )
}

/** The add button of a tab, sun yellow, framed like a card. */
@Composable
fun SunFab(onClick: () -> Unit, text: String, modifier: Modifier = Modifier) {
    val villa = VillaTheme.colors
    val shape = MaterialTheme.shapes.medium
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
        text = { Text(text, style = MaterialTheme.typography.titleSmall) },
        shape = shape,
        containerColor = villa.sun,
        contentColor = villa.onSun,
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
        modifier = modifier.bold(shape)
    )
}
