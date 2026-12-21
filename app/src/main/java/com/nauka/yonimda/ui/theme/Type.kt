package com.nauka.yonimda.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nauka.yonimda.R

/** Barlow: body text, titles (designs use it as the main family). */
val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
    Font(R.font.barlow_extrabold, FontWeight.ExtraBold),
)

/** Barlow Semi Condensed: badges, distances, prices, times, category tile labels. */
val BarlowSemiCondensed = FontFamily(
    Font(R.font.barlow_semi_condensed_regular, FontWeight.Normal),
    Font(R.font.barlow_semi_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_semi_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_semi_condensed_bold, FontWeight.Bold),
    Font(R.font.barlow_semi_condensed_extrabold, FontWeight.ExtraBold),
)

private val Centered = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun barlow(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
    fontFamily = Barlow,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.em,
    lineHeightStyle = Centered,
)

private fun condensed(size: Int, line: Int, weight: FontWeight = FontWeight.Bold) = TextStyle(
    fontFamily = BarlowSemiCondensed,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    lineHeightStyle = Centered,
)

/**
 * Named text styles from the designs. Use these directly when the Material slot name
 * is not obvious; the Material [Typography] below maps the same styles to M3 slots.
 */
object YonimdaText {
    /** "Qayerga boramiz?", "Saqlangan" — 32/40 ExtraBold. */
    val Display = barlow(32, 40, FontWeight.ExtraBold, -0.01)
    /** Venue name on the venue page — 30/34 ExtraBold. */
    val VenueTitle = barlow(30, 34, FontWeight.ExtraBold, -0.01)
    /** Screen title in the blue top bar ("Kafe", "Mehmon") — 26/30 ExtraBold. */
    val ScreenTitle = barlow(26, 30, FontWeight.ExtraBold, -0.01)
    /** Logo word "Yonimda" — 22/28 ExtraBold. */
    val Logo = barlow(22, 28, FontWeight.ExtraBold, -0.01)
    /** Section heading ("Bugun nima bor?", "Yaqin atrofda") — 20/24 Bold. */
    val SectionTitle = barlow(20, 24, FontWeight.Bold)
    /** Venue card title — 17/22 Bold. */
    val CardTitle = barlow(17, 22, FontWeight.Bold)
    /** Smaller card title / button text — 16/20 Bold. */
    val Button = barlow(16, 20, FontWeight.Bold)
    /** List row title (settings rows, menu item names) — 16/20 SemiBold. */
    val RowTitle = barlow(16, 20, FontWeight.SemiBold)
    /** Input text — 16/20 Medium. */
    val Input = barlow(16, 20, FontWeight.Medium)
    /** Default body — 15/20 Medium. */
    val Body = barlow(15, 20, FontWeight.Medium)
    /** Chip label (unselected) / links — 15/20 SemiBold. */
    val Label = barlow(15, 20, FontWeight.SemiBold)
    /** Secondary line (rating/address) — 14/18 Medium. */
    val Secondary = barlow(14, 18, FontWeight.Medium)
    /** Status line / captions — 13/16 Medium. */
    val Caption = barlow(13, 16, FontWeight.Medium)
    /** Bottom nav labels — 12/14 SemiBold. */
    val NavLabel = barlow(12, 14, FontWeight.SemiBold)
    /** Uppercase section label ("SOZLAMALAR", "TOIFALAR") — 12/16 Bold, 0.08em. Text3 color. */
    val Overline = barlow(12, 16, FontWeight.Bold, 0.08)
    /** Small uppercase label inside boxes ("MOʻLJAL") — 11/14 Bold, 0.08em. */
    val OverlineSmall = barlow(11, 14, FontWeight.Bold, 0.08)

    /** Distance in the distance tile ("350 m") — condensed 15/16 Bold. */
    val Distance = condensed(15, 16)
    /** Badges ("Talaba −10%", rating "4,7") — condensed 13/16 Bold. */
    val Badge = condensed(13, 16)
    /** Time pill ("19:30"), route numbers — condensed 14/16 Bold. */
    val Time = condensed(14, 16)
    /** Prices ("32 000 soʻm") — condensed 16/20 Bold. */
    val Price = condensed(16, 20)
    /** Category tile label — condensed 15/18 SemiBold. */
    val TileLabel = condensed(15, 18, FontWeight.SemiBold)
}

val YonimdaTypography = Typography(
    displayLarge = YonimdaText.Display.copy(fontSize = 40.sp, lineHeight = 48.sp),
    displayMedium = YonimdaText.Display.copy(fontSize = 36.sp, lineHeight = 44.sp),
    displaySmall = YonimdaText.Display,
    headlineLarge = YonimdaText.Display,
    headlineMedium = YonimdaText.VenueTitle,
    headlineSmall = YonimdaText.ScreenTitle,
    titleLarge = YonimdaText.SectionTitle,
    titleMedium = YonimdaText.CardTitle,
    titleSmall = YonimdaText.Button,
    bodyLarge = YonimdaText.Input,
    bodyMedium = YonimdaText.Body,
    bodySmall = YonimdaText.Secondary,
    labelLarge = YonimdaText.Label,
    labelMedium = YonimdaText.Caption,
    labelSmall = YonimdaText.Overline,
)
