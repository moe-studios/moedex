package moe.studios.moedex.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import moe.studios.moedex.core.model.PostStatus
import moe.studios.moedex.core.model.TagCategory
import moe.studios.moedex.data.ThemeMode

// Moekura's palette: page white or deep blue-black, flat link blue, hairlines.

private val LightColors = lightColorScheme(
    primary = Color(0xFF0062CC),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEAF1FB),
    onPrimaryContainer = Color(0xFF00418A),
    secondary = Color(0xFF00418A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE9EEF7),
    onSecondaryContainer = Color(0xFF1E1E22),
    tertiary = Color(0xFF006E20),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF1E1E22),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1E1E22),
    surfaceVariant = Color(0xFFF4F5F8),
    onSurfaceVariant = Color(0xFF63636E),
    surfaceTint = Color(0xFF0062CC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9F9FB),
    surfaceContainer = Color(0xFFF4F5F8),
    surfaceContainerHigh = Color(0xFFEEF0F5),
    surfaceContainerHighest = Color(0xFFE9EEF7),
    outline = Color(0xFF85869A),
    outlineVariant = Color(0xFFD4D6DE),
    error = Color(0xFFC4161C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFF0F0),
    onErrorContainer = Color(0xFF8A0E12),
    inverseSurface = Color(0xFF22222E),
    inverseOnSurface = Color(0xFFE4E4EC),
    inversePrimary = Color(0xFF4AA8FF),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4AA8FF),
    onPrimary = Color(0xFF10101A),
    primaryContainer = Color(0xFF2C2E42),
    onPrimaryContainer = Color(0xFF9DD0FF),
    secondary = Color(0xFF9DD0FF),
    onSecondary = Color(0xFF10101A),
    secondaryContainer = Color(0xFF2B2C3D),
    onSecondaryContainer = Color(0xFFE4E4EC),
    tertiary = Color(0xFF35C64A),
    onTertiary = Color(0xFF10101A),
    background = Color(0xFF1B1B25),
    onBackground = Color(0xFFE4E4EC),
    surface = Color(0xFF1B1B25),
    onSurface = Color(0xFFE4E4EC),
    surfaceVariant = Color(0xFF22222E),
    onSurfaceVariant = Color(0xFFA3A3B6),
    surfaceTint = Color(0xFF4AA8FF),
    surfaceContainerLowest = Color(0xFF15151D),
    surfaceContainerLow = Color(0xFF1F1F2A),
    surfaceContainer = Color(0xFF22222E),
    surfaceContainerHigh = Color(0xFF2B2C3D),
    surfaceContainerHighest = Color(0xFF32334A),
    outline = Color(0xFF6C6D82),
    outlineVariant = Color(0xFF393A4C),
    error = Color(0xFFFF7D7D),
    onError = Color(0xFF10101A),
    errorContainer = Color(0xFF4A1C22),
    onErrorContainer = Color(0xFFFFD6D6),
    inverseSurface = Color(0xFFE4E4EC),
    inverseOnSurface = Color(0xFF1B1B25),
    inversePrimary = Color(0xFF0062CC),
    scrim = Color(0xFF000000),
)

/** Colours that carry meaning, shared by every theme: Danbooru's tag and thumbnail-border colours. */
@Immutable
data class BooruColors(
    val general: Color,
    val artist: Color,
    val copyright: Color,
    val character: Color,
    val meta: Color,
    val other: Color,
    val pending: Color,
    val flagged: Color,
    val deleted: Color,
    val parent: Color,
    val children: Color,
) {
    fun tag(category: TagCategory): Color = when (category) {
        TagCategory.General -> general
        TagCategory.Artist -> artist
        TagCategory.Copyright -> copyright
        TagCategory.Character -> character
        TagCategory.Meta -> meta
        TagCategory.Other, TagCategory.Unknown -> other
    }

    fun border(status: PostStatus, hasParent: Boolean, hasChildren: Boolean): Color? = when {
        status == PostStatus.Pending -> pending
        status == PostStatus.Flagged -> flagged
        status == PostStatus.Deleted -> deleted
        hasChildren -> children
        hasParent -> parent
        else -> null
    }
}

private val LightBooruColors = BooruColors(
    general = Color(0xFF0061D4),
    artist = Color(0xFFC00004),
    copyright = Color(0xFFA800AA),
    character = Color(0xFF006E20),
    meta = Color(0xFF934C00),
    other = Color(0xFF63636E),
    pending = Color(0xFF0000FF),
    flagged = Color(0xFFFF0000),
    deleted = Color(0xFF000000),
    parent = Color(0xFFC0A000),
    children = Color(0xFF00A000),
)

private val DarkBooruColors = BooruColors(
    general = Color(0xFF4FA3FF),
    artist = Color(0xFFFF8A8B),
    copyright = Color(0xFFD98CFF),
    character = Color(0xFF35C64A),
    meta = Color(0xFFFFB54A),
    other = Color(0xFFA3A3B6),
    pending = Color(0xFF6B9BFF),
    flagged = Color(0xFFFF6B6B),
    deleted = Color(0xFFF0F0F0),
    parent = Color(0xFFE6CC00),
    children = Color(0xFF35C64A),
)

val LocalBooruColors = staticCompositionLocalOf { LightBooruColors }

/** Flat, small corners, as on the web booru. */
private val MoedexShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun MoedexTheme(
    themeMode: ThemeMode = ThemeMode.System,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val colors: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalBooruColors provides if (dark) DarkBooruColors else LightBooruColors) {
        MaterialTheme(colorScheme = colors, shapes = MoedexShapes, content = content)
    }
}

/** The viewer is always on black, whatever the theme. */
@Composable
fun ViewerTheme(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalBooruColors provides DarkBooruColors) {
        MaterialTheme(colorScheme = DarkColors.copy(background = Color.Black, surface = Color.Black), shapes = MoedexShapes, content = content)
    }
}
