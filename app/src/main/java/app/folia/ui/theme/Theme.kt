package app.folia.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.folia.R
import app.folia.core.model.ThemePreset

/**
 * One business = one look. A preset is a small set of brand colors, one set for light and one
 * for dark mode; everything else in the Material color scheme is derived from them, so adding a
 * preset is a few lines.
 *
 * Later: a custom seed color picked by the business can produce the same [Brand] shape.
 */
data class Brand(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    /** Very light tint used for the window and card backgrounds. */
    val ground: Color,
    val surface: Color = Color.White,
    val ink: Color = Color(0xFF14202B),
    val muted: Color = Color(0xFF5B6670),
    val outline: Color = Color(0xFFD5DAE0),
)

/** The light-mode brand (also used for the preset swatches in Settings). */
val ThemePreset.brand: Brand
    get() = when (this) {
        ThemePreset.TEAL -> Brand(
            primary = Color(0xFF0F766E), onPrimary = Color.White,
            primaryContainer = Color(0xFFE0F0EE), onPrimaryContainer = Color(0xFF0B5C56),
            ground = Color(0xFFF6F7F9),
        )
        ThemePreset.ROSE -> Brand(
            primary = Color(0xFFA8435E), onPrimary = Color.White,
            primaryContainer = Color(0xFFF8E3E8), onPrimaryContainer = Color(0xFF6E2238),
            ground = Color(0xFFFBF7F6), ink = Color(0xFF2A1E21), muted = Color(0xFF6A5A5E),
            outline = Color(0xFFE5D8DA),
        )
        ThemePreset.SLATE -> Brand(
            primary = Color(0xFF334155), onPrimary = Color.White,
            primaryContainer = Color(0xFFE2E8F0), onPrimaryContainer = Color(0xFF1E293B),
            ground = Color(0xFFF7F8FA), ink = Color(0xFF0F172A), muted = Color(0xFF526071),
            outline = Color(0xFFD5DBE3),
        )
        ThemePreset.FOREST -> Brand(
            primary = Color(0xFF3F6B3A), onPrimary = Color.White,
            primaryContainer = Color(0xFFE3EEDC), onPrimaryContainer = Color(0xFF26431F),
            ground = Color(0xFFF7F8F4), ink = Color(0xFF1B2318), muted = Color(0xFF5A6555),
            outline = Color(0xFFD8DED2),
        )
    }

/**
 * Dark-mode brand: a lighter tone of the same hue for accents, deep containers, and near-black
 * grounds tinted toward the hue. Text and accents keep at least 4.5:1 contrast.
 */
val ThemePreset.darkBrand: Brand
    get() = when (this) {
        ThemePreset.TEAL -> Brand(
            primary = Color(0xFF6ED3C6), onPrimary = Color(0xFF003732),
            primaryContainer = Color(0xFF1A4A46), onPrimaryContainer = Color(0xFFBDEDE6),
            ground = Color(0xFF0F1416), surface = Color(0xFF182022),
            ink = Color(0xFFE2E8EA), muted = Color(0xFFA2AEB2), outline = Color(0xFF33403F),
        )
        ThemePreset.ROSE -> Brand(
            primary = Color(0xFFF2A7BA), onPrimary = Color(0xFF4F1325),
            primaryContainer = Color(0xFF5A2A37), onPrimaryContainer = Color(0xFFFFD9E1),
            ground = Color(0xFF161112), surface = Color(0xFF221A1C),
            ink = Color(0xFFEFE3E5), muted = Color(0xFFB8A7AB), outline = Color(0xFF45373A),
        )
        ThemePreset.SLATE -> Brand(
            primary = Color(0xFFB4C3D8), onPrimary = Color(0xFF1C2838),
            primaryContainer = Color(0xFF334155), onPrimaryContainer = Color(0xFFDCE4EF),
            ground = Color(0xFF0F1216), surface = Color(0xFF1A1E24),
            ink = Color(0xFFE3E7EC), muted = Color(0xFFA3ACB8), outline = Color(0xFF363D47),
        )
        ThemePreset.FOREST -> Brand(
            primary = Color(0xFFA6CF98), onPrimary = Color(0xFF173311),
            primaryContainer = Color(0xFF2F4A29), onPrimaryContainer = Color(0xFFD5EBCB),
            ground = Color(0xFF111410), surface = Color(0xFF1B1F19),
            ink = Color(0xFFE3E8DF), muted = Color(0xFFA7B0A1), outline = Color(0xFF384034),
        )
    }

@get:StringRes
val ThemePreset.labelRes: Int
    get() = when (this) {
        ThemePreset.TEAL -> R.string.theme_teal
        ThemePreset.ROSE -> R.string.theme_rose
        ThemePreset.SLATE -> R.string.theme_slate
        ThemePreset.FOREST -> R.string.theme_forest
    }

private fun Brand.toColorScheme(dark: Boolean): ColorScheme = (if (dark) ::darkScheme else ::lightScheme)(this)

private fun lightScheme(b: Brand): ColorScheme = with(b) {
    lightColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = primary,
    onSecondary = onPrimary,
    secondaryContainer = primaryContainer,
    onSecondaryContainer = onPrimaryContainer,
    tertiary = primary,
    onTertiary = onPrimary,
    background = ground,
    onBackground = ink,
    surface = ground,
    onSurface = ink,
    surfaceVariant = outline,
    onSurfaceVariant = muted,
    surfaceContainerLowest = surface,
    surfaceContainerLow = surface,
    surfaceContainer = surface,
    surfaceContainerHigh = surface,
    surfaceContainerHighest = surface,
    outline = outline,
    outlineVariant = outline,
    // Snackbar action text sits on the dark inverse surface; keep it on-brand.
    inversePrimary = primaryContainer,
    )
}

private fun darkScheme(b: Brand): ColorScheme = with(b) {
    darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        tertiary = primary,
        onTertiary = onPrimary,
        background = ground,
        onBackground = ink,
        surface = ground,
        onSurface = ink,
        surfaceVariant = outline,
        onSurfaceVariant = muted,
        // Cards sit one step above the ground; dialogs and menus a bit higher.
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surface,
        outline = outline,
        outlineVariant = outline,
        inverseSurface = ink,
        inverseOnSurface = ground,
        // Snackbars are light in dark mode: the action text uses the deep brand tone.
        inversePrimary = onPrimary,
    )
}

private val FoliaTypography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** Small caps-style section label used across screens. */
val SectionLabel = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)

/** True while the app is drawn in dark mode (for the few colors outside the scheme). */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun FoliaTheme(preset: ThemePreset, dark: Boolean = false, content: @Composable () -> Unit) {
    val brand = if (dark) preset.darkBrand else preset.brand
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = brand.toColorScheme(dark),
            typography = FoliaTypography,
            content = content,
        )
    }
}

/**
 * Avatar colors (background to foreground), all pass 4.5:1 contrast. The index is what is
 * stored; dark mode shows the same hue from [AvatarPaletteDark].
 */
val AvatarPalette: List<Pair<Color, Color>> = listOf(
    Color(0xFFDCE7F7) to Color(0xFF1E3A66),
    Color(0xFFE0F0EE) to Color(0xFF0B5C56),
    Color(0xFFF5E6D6) to Color(0xFF6B3A12),
    Color(0xFFEDE4F5) to Color(0xFF4B2A6B),
    Color(0xFFF7E1E4) to Color(0xFF7A1F2E),
    Color(0xFFE6ECD9) to Color(0xFF3D4F17),
    Color(0xFFE3E6EA) to Color(0xFF2E3A46),
    Color(0xFFFBEBC9) to Color(0xFF6B4B00),
)

/** Deep tones of the same hues for dark mode, light text on top. */
val AvatarPaletteDark: List<Pair<Color, Color>> = listOf(
    Color(0xFF233A5C) to Color(0xFFD3E2F8),
    Color(0xFF1A4A46) to Color(0xFFBDEDE6),
    Color(0xFF4F3420) to Color(0xFFF5DCC4),
    Color(0xFF3B2B4F) to Color(0xFFE6D8F5),
    Color(0xFF52262E) to Color(0xFFF7D3D9),
    Color(0xFF34401F) to Color(0xFFDDE8C6),
    Color(0xFF2E353D) to Color(0xFFDCE1E7),
    Color(0xFF4A3B12) to Color(0xFFF7E2B0),
)

@Composable
@ReadOnlyComposable
fun avatarPalette(): List<Pair<Color, Color>> = if (LocalDarkTheme.current) AvatarPaletteDark else AvatarPalette

@Composable
@ReadOnlyComposable
fun avatarColors(index: Int): Pair<Color, Color> = avatarPalette().let { it[Math.floorMod(index, it.size)] }
