package com.nauka.yonimda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.theme.Barlow
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme
import java.text.NumberFormat

private val PillShape5 = RoundedCornerShape(5.dp)

/**
 * Yellow accent pill: "Talaba −10%", "1-dars bepul", "−15% tushlik", or a free-form offer
 * ("Talaba kombo 22 000"). Always one line; long text is ellipsized at [maxWidth].
 */
@Composable
fun DiscountBadge(text: String, modifier: Modifier = Modifier, maxWidth: Dp = DiscountBadgeMaxWidth) {
    Box(
        modifier = modifier
            .widthIn(max = maxWidth)
            .height(20.dp)
            .background(YonimdaColors.Accent, YonimdaShape.Badge)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = YonimdaText.Badge,
            color = YonimdaColors.OnAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Default max width of a [DiscountBadge] (~22 condensed characters). */
val DiscountBadgeMaxWidth: Dp = 150.dp

private val DemoBg = Color(0xFFEEF1F5)
private val DemoText = Color(0xFF5C6B80)
private val StaleBg = Color(0xFFFEF0C7)
private val StaleText = Color(0xFFB54708)
private val SmallLabelStyle = TextStyle(
    fontFamily = Barlow,
    fontWeight = FontWeight.SemiBold,
    fontSize = 11.sp,
    lineHeight = 14.sp,
)

/** Neutral grey "Demo" pill for sample listings (server `is_demo`). */
@Composable
fun DemoPill(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(18.dp)
            .background(DemoBg, YonimdaShape.Badge)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.ui_demo), style = SmallLabelStyle, color = DemoText, maxLines = 1)
    }
}

/**
 * Small amber label for prices older than 14 days (server `price_stale`):
 * "Narx eskirgan boʻlishi mumkin" / "Eskirgan narx".
 */
@Composable
fun StalePriceLabel(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .heightIn(min = 18.dp)
            .background(StaleBg, YonimdaShape.Badge)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = SmallLabelStyle, color = StaleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Formats a rating like the designs: "4,7" (uz/ru), "4.7" (en). */
@Composable
fun formatRating(rating: Double): String {
    val locale = LocalConfiguration.current.locales[0]
    return NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }.format(rating)
}

/** Yellow pill with a star and the rating number. [large] = venue page size. */
@Composable
fun RatingPill(rating: Double, modifier: Modifier = Modifier, large: Boolean = false) {
    Row(
        modifier = modifier
            .height(if (large) 20.dp else 18.dp)
            .background(YonimdaColors.Accent, if (large) YonimdaShape.Badge else PillShape5)
            .padding(start = if (large) 4.dp else 3.dp, end = if (large) 6.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            Icons.Rounded.Star, contentDescription = null, tint = YonimdaColors.OnAccent,
            modifier = Modifier.size(if (large) 13.dp else 12.dp),
        )
        Text(
            formatRating(rating),
            style = if (large) YonimdaText.Time else YonimdaText.Badge,
            color = YonimdaColors.OnAccent,
        )
    }
}

/**
 * Rating pill followed by secondary text, e.g. `RatingRow(4.7, "(128) · Kafe")` on cards or
 * `RatingRow(4.7, "128 ta sharh", large = true)` on the venue page. With [ratingCount] = 0 a
 * "Yangi" pill is shown instead of the star.
 */
@Composable
fun RatingRow(
    rating: Double,
    text: String?,
    modifier: Modifier = Modifier,
    ratingCount: Int = 1,
    large: Boolean = false,
) {
    val ratingCd = stringResource(R.string.ui_rating_cd, formatRating(rating), ratingCount)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (large) 8.dp else 6.dp),
    ) {
        if (ratingCount > 0) {
            RatingPill(rating, large = large, modifier = Modifier.clearAndSetSemantics { contentDescription = ratingCd })
        } else {
            SoftPill(stringResource(R.string.ui_no_rating))
        }
        if (!text.isNullOrEmpty()) {
            Text(
                text,
                style = if (large) YonimdaText.Secondary.copy(lineHeight = YonimdaText.Body.lineHeight) else YonimdaText.Secondary,
                color = YonimdaColors.Text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Light-blue pill with primary text (e.g. "Yangi", tags). */
@Composable
fun SoftPill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(18.dp)
            .background(YonimdaColors.PrimarySoft2, PillShape5)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = YonimdaText.Badge, color = YonimdaColors.Primary, maxLines = 1)
    }
}

/** Status dot: green when open, red when closed, grey when unknown. */
@Composable
fun StatusDot(isOpen: Boolean?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(8.dp)
            .background(openColor(isOpen), CircleShape)
    )
}

fun openColor(isOpen: Boolean?): Color = when (isOpen) {
    true -> YonimdaColors.Open
    false -> YonimdaColors.Closed
    null -> YonimdaColors.Text3
}

/**
 * "● Ochiq · 23:00 gacha · ~35 000 soʻm": coloured bold [label] (falls back to Ochiq/Yopiq from
 * [isOpen]), then [text] and an optional bold ink [trailingBold] (price).
 */
@Composable
fun OpenStatusText(
    isOpen: Boolean?,
    label: String?,
    text: String?,
    modifier: Modifier = Modifier,
    trailingBold: String? = null,
    showDot: Boolean = true,
    style: TextStyle = YonimdaText.Caption,
) {
    val resolvedLabel = label ?: when (isOpen) {
        true -> stringResource(R.string.ui_open)
        false -> stringResource(R.string.ui_closed)
        null -> null
    }
    val annotated: AnnotatedString = buildAnnotatedString {
        val parts = mutableListOf<() -> Unit>()
        if (!resolvedLabel.isNullOrEmpty()) parts += {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = openColor(isOpen))) { append(resolvedLabel) }
        }
        if (!text.isNullOrEmpty()) parts += { append(text) }
        if (!trailingBold.isNullOrEmpty()) parts += {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = YonimdaColors.Ink)) { append(trailingBold) }
        }
        parts.forEachIndexed { i, part ->
            if (i > 0) append(" · ")
            part()
        }
    }
    if (annotated.isEmpty()) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showDot && isOpen != null) StatusDot(isOpen)
        Text(annotated, style = style, color = YonimdaColors.Text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Price in condensed bold ("32 000 soʻm"). With [oldPrice], shows the discounted [price]
 * followed by the struck-through original price.
 */
@Composable
fun PriceLine(
    price: String,
    modifier: Modifier = Modifier,
    oldPrice: String? = null,
    color: Color = YonimdaColors.Ink,
    style: TextStyle = YonimdaText.Price,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(price, style = style, color = color, maxLines = 1)
        if (!oldPrice.isNullOrEmpty()) {
            Text(
                oldPrice,
                style = style.copy(fontSize = style.fontSize * 0.85f, fontWeight = FontWeight.SemiBold),
                color = YonimdaColors.Text3,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 1,
            )
        }
    }
}

/** Blue time pill ("19:30") used on afisha cards. */
@Composable
fun TimePill(time: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(22.dp)
            .background(YonimdaColors.Primary, YonimdaShape.Badge)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(time, style = YonimdaText.Time, color = Color.White, maxLines = 1)
    }
}

/** Blue square-ish number badge (bus route numbers "5", "12"). */
@Composable
fun NumberPill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 28.dp)
            .height(24.dp)
            .background(YonimdaColors.Primary, YonimdaShape.Badge)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = YonimdaText.Time, color = Color.White, maxLines = 1)
    }
}

/**
 * Light-blue note box with an icon (Restoran/Kinoteatr screens:
 * "Har chorshanba talabalar uchun chipta 20 000 soʻm."). Pass an [AnnotatedString] for bold parts.
 */
@Composable
fun InfoNote(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Sell,
) {
    Row(
        modifier = modifier
            .background(YonimdaColors.PrimarySoft, YonimdaShape.Medium)
            .padding(PaddingValues(horizontal = 12.dp, vertical = 10.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(18.dp))
        Text(text, style = YonimdaText.Secondary, color = YonimdaColors.Ink, modifier = Modifier.weight(1f))
    }
}

@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Outlined.Sell) =
    InfoNote(AnnotatedString(text), modifier, icon)

@Preview(showBackground = true)
@Composable
private fun BadgesPreview() {
    YonimdaTheme {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DiscountBadge("Talaba −10%")
            DiscountBadge("Talaba kombo 22 000 + choy bepul")
            DemoPill()
            StalePriceLabel("Narx eskirgan boʻlishi mumkin")
            RatingRow(4.7, "(128) · Kafe", ratingCount = 128)
            RatingRow(4.7, "128 ta sharh", ratingCount = 128, large = true)
            RatingRow(0.0, "Kafe", ratingCount = 0)
            OpenStatusText(true, "Ochiq", "23:00 gacha")
            OpenStatusText(false, "Yopiq", "11:00 da", trailingBold = "~60 000 soʻm")
            PriceLine("22 500 soʻm", oldPrice = "25 000 soʻm")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TimePill("19:30"); NumberPill("5"); NumberPill("127")
            }
            InfoNote(buildAnnotatedString {
                append("Har chorshanba talabalar uchun chipta ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("20 000 soʻm") }
                append(".")
            })
        }
    }
}
