package com.nauka.yonimda.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Design tokens taken from the design mockups (design folder) (see docs/PLAN.md "Dizayn tizimi"). Light only. */
object YonimdaColors {
    /** Buttons, active tab, links, headers. */
    val Primary = Color(0xFF1552D9)
    /** Pressed / hover state of primary. */
    val PrimaryPressed = Color(0xFF0E3FA8)
    /** Light blue backgrounds: placeholder tiles, info notes, "MOʻLJAL" box. */
    val PrimarySoft = Color(0xFFE8EFFC)
    /** Secondary text on blue headers ("24 ta joy"), soft chips. */
    val PrimarySoft2 = Color(0xFFDCE7FB)

    /** Titles and main text. */
    val Ink = Color(0xFF0F1B2D)
    /** Secondary text (rating line, status line, inactive tab). */
    val Text2 = Color(0xFF47566B)
    /** Tertiary text: placeholders, section labels, chevrons. */
    val Text3 = Color(0xFF5C6B80)

    /** Card / chip / field borders. */
    val Border = Color(0xFFDDE3EA)
    /** Dividers inside grouped lists, tab underline track. */
    val Border2 = Color(0xFFE4E9EF)
    /** Dashed border of disabled options. */
    val BorderDisabled = Color(0xFFAEB8C5)

    val Surface = Color(0xFFFFFFFF)
    /** Screen background, icon wells in list rows. */
    val Surface2 = Color(0xFFF3F5F8)

    /** Student discount badge, rating pill, "1-dars bepul". */
    val Accent = Color(0xFFFFC02E)

    val Open = Color(0xFF177A3C)
    val OpenSoft = Color(0xFFE3F3E9)
    val Closed = Color(0xFFB42318)
    val ClosedSoft = Color(0xFFFDECEA)

    /** Striped photo placeholder (repeating 135° stripes). */
    val PlaceholderStripeA = Color(0xFFE3EAF5)
    val PlaceholderStripeB = Color(0xFFEBF0F8)
    /** Map background behind the static map preview. */
    val MapBackground = Color(0xFFE6EBF1)
    /** Bottom-sheet drag handle. */
    val Handle = Color(0xFFC9D1DB)
    /** Shadow tint used by floating buttons (rgba(15,27,45,.16)). */
    val Shadow = Color(0x290F1B2D)
    /** Scrim for photo overlays ("1 / 8" counter). */
    val Scrim = Color(0xFF0F1B2D)

    val OnPrimary = Color.White
    val OnAccent = Ink
}

internal val YonimdaLightColorScheme: ColorScheme = lightColorScheme(
    primary = YonimdaColors.Primary,
    onPrimary = YonimdaColors.OnPrimary,
    primaryContainer = YonimdaColors.PrimarySoft,
    onPrimaryContainer = YonimdaColors.Primary,
    inversePrimary = YonimdaColors.PrimarySoft2,
    secondary = YonimdaColors.Ink,
    onSecondary = Color.White,
    secondaryContainer = YonimdaColors.PrimarySoft2,
    onSecondaryContainer = YonimdaColors.Ink,
    tertiary = YonimdaColors.Accent,
    onTertiary = YonimdaColors.Ink,
    tertiaryContainer = YonimdaColors.Accent,
    onTertiaryContainer = YonimdaColors.Ink,
    background = YonimdaColors.Surface2,
    onBackground = YonimdaColors.Ink,
    surface = YonimdaColors.Surface,
    onSurface = YonimdaColors.Ink,
    surfaceVariant = YonimdaColors.Surface2,
    onSurfaceVariant = YonimdaColors.Text2,
    surfaceTint = Color.Transparent,
    inverseSurface = YonimdaColors.Ink,
    inverseOnSurface = Color.White,
    error = YonimdaColors.Closed,
    onError = Color.White,
    errorContainer = YonimdaColors.ClosedSoft,
    onErrorContainer = YonimdaColors.Closed,
    outline = YonimdaColors.Border,
    outlineVariant = YonimdaColors.Border2,
    scrim = Color(0x990F1B2D),
    surfaceBright = YonimdaColors.Surface,
    surfaceDim = YonimdaColors.Surface2,
    surfaceContainerLowest = YonimdaColors.Surface,
    surfaceContainerLow = YonimdaColors.Surface,
    surfaceContainer = YonimdaColors.Surface,
    surfaceContainerHigh = YonimdaColors.Surface,
    surfaceContainerHighest = YonimdaColors.Surface2,
)
