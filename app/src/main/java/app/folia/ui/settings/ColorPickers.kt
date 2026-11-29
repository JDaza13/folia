package app.folia.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.folia.R
import app.folia.core.model.Appearance
import app.folia.core.model.BrandSwatches
import app.folia.core.model.hsl
import app.folia.core.model.parseHex
import app.folia.core.model.toHex
import app.folia.core.model.toHsl
import app.folia.ui.theme.Brand
import app.folia.ui.theme.brandFor

/** Light / dark / follow the device, as a native segmented button with icons. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearancePicker(selected: Appearance, onSelect: (Appearance) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(
        Triple(Appearance.SYSTEM, Icons.Filled.BrightnessAuto, R.string.appearance_system),
        Triple(Appearance.LIGHT, Icons.Filled.LightMode, R.string.appearance_light),
        Triple(Appearance.DARK, Icons.Filled.DarkMode, R.string.appearance_dark),
    )
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, icon, label) ->
            SegmentedButton(
                selected = selected == value,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                icon = { SegmentedButtonDefaults.Icon(active = selected == value) { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) } },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

/**
 * The main color: one-tap swatches plus "Custom", which opens [ColorPickerDialog]. The selected
 * swatch shows a check; a custom color shows on the Custom swatch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrandColorPicker(selected: Int, onSelect: (Int) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val isCustom = selected !in BrandSwatches.ALL
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BrandSwatches.ALL.forEach { c ->
            Swatch(color = Color(c), selected = c == selected, label = stringResource(R.string.brand_swatch, toHex(c))) { onSelect(c) }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Swatch(
                color = if (isCustom) Color(selected) else null,
                selected = isCustom,
                label = stringResource(R.string.brand_custom),
                icon = Icons.Filled.Palette,
            ) { picking = true }
        }
    }
    if (picking) {
        ColorPickerDialog(initial = selected, onDismiss = { picking = false }) { onSelect(it); picking = false }
    }
}

/** A round color swatch; [color] null draws a rainbow ring (the "Custom" entry). */
@Composable
private fun Swatch(color: Color?, selected: Boolean, label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    val ring = MaterialTheme.colorScheme.onBackground
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .border(if (selected) BorderStroke(3.dp, ring) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline), CircleShape)
            .padding(if (selected) 5.dp else 0.dp)
            .clip(CircleShape)
            .background(color?.let { Brush.linearGradient(listOf(it, it)) } ?: Brush.sweepGradient(RAINBOW))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = label
                role = Role.RadioButton
                this.selected = selected
            },
    ) {
        val tint = if (color != null && color.luminanceApprox() < 0.5f) Color.White else Color.Black
        when {
            selected && icon == null -> Icon(Icons.Filled.Check, contentDescription = null, tint = tint)
            icon != null -> Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.85f)) {
                Icon(icon, contentDescription = null, tint = Color.Black, modifier = Modifier.padding(4.dp).size(18.dp))
            }
        }
    }
}

/**
 * Pick any main color: hue and intensity sliders (native Material sliders), or type a hex code.
 * A live preview shows the light and dark app built from it.
 */
@Composable
fun ColorPickerDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val start = remember { toHsl(initial) }
    var hue by rememberSaveable { mutableFloatStateOf(start.first) }
    var sat by rememberSaveable { mutableFloatStateOf(start.second.coerceIn(0.15f, 1f)) }
    // Lightness of the seed matters little (the palette sets its own tones); keep a mid value.
    val color = hsl(hue, sat, 0.40f)
    var hex by rememberSaveable { mutableStateOf(toHex(initial)) }
    var hexError by rememberSaveable { mutableStateOf(false) }
    val current = if (hexError) color else (parseHex(hex)?.takeIf { toHex(it) != toHex(color) } ?: color)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_picker_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Preview(brandFor(current, dark = false), Modifier.weight(1f))
                    Preview(brandFor(current, dark = true), Modifier.weight(1f))
                }
                Text(stringResource(R.string.color_hue), style = MaterialTheme.typography.labelLarge)
                Box(
                    Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient(RAINBOW)),
                )
                Slider(
                    value = hue,
                    onValueChange = { hue = it; hex = toHex(hsl(it, sat, 0.40f)); hexError = false },
                    valueRange = 0f..359f,
                    colors = SliderDefaults.colors(thumbColor = Color(color), activeTrackColor = Color(color)),
                )
                Text(stringResource(R.string.color_intensity), style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = sat,
                    onValueChange = { sat = it; hex = toHex(hsl(hue, it, 0.40f)); hexError = false },
                    valueRange = 0.15f..1f,
                    colors = SliderDefaults.colors(thumbColor = Color(color), activeTrackColor = Color(color)),
                )
                OutlinedTextField(
                    value = hex,
                    onValueChange = { v ->
                        hex = v.take(7)
                        val parsed = parseHex(hex)
                        hexError = parsed == null
                        if (parsed != null) {
                            val (h, s, _) = toHsl(parsed)
                            hue = h; sat = s.coerceIn(0.15f, 1f)
                        }
                    },
                    label = { Text(stringResource(R.string.color_hex)) },
                    isError = hexError,
                    supportingText = if (hexError) {
                        { Text(stringResource(R.string.color_hex_error)) }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(if (hexError) color else (parseHex(hex) ?: color)) }) {
                Text(stringResource(R.string.color_apply))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A tiny mock of the app in [brand]: a card with a service tag, text and a button. */
@Composable
private fun Preview(brand: Brand, modifier: Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(brand.ground)
            .border(1.dp, brand.outline, RoundedCornerShape(12.dp)).padding(10.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(brand.surface).padding(8.dp),
        ) {
            Text(
                stringResource(R.string.color_preview_chip),
                color = brand.onPrimaryContainer,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(brand.primaryContainer).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Text("Valentina H.", color = brand.ink, style = MaterialTheme.typography.bodyMedium)
            Text("28 nov · 18:24", color = brand.muted, style = MaterialTheme.typography.labelSmall)
        }
        Text(
            stringResource(R.string.color_preview_button),
            color = brand.onPrimary,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(brand.primary).padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

private val RAINBOW = (0..6).map { Color(hsl(it * 60f % 360f, 0.85f, 0.5f)) }

private fun Color.luminanceApprox(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
