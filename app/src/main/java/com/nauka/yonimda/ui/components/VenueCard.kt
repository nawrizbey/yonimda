package com.nauka.yonimda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** What the second line of a [VenueCardItem] shows after the rating. */
enum class VenueCardSubtitle {
    /** "(128) · Kafe" — mixed-category lists (Home, Saved, Search). */
    Category,
    /** "(128) · Xonqa koʻchasi, 12" — single-category lists; falls back to the category. */
    Address,
}

/**
 * Venue list row (Main / Toifa / Restoran / Kinoteatr / Saqlangan).
 *
 * @param showThumbnail 60dp photo/category tile at the start (Home, Saved). Category screens
 *   (all venues share one category) hide it.
 * @param onToggleFavorite shows a bookmark toggle before the distance tile when non-null.
 */
@Composable
fun VenueCardItem(
    card: VenueCardUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleFavorite: (() -> Unit)? = null,
    showThumbnail: Boolean = true,
    subtitle: VenueCardSubtitle = VenueCardSubtitle.Category,
) {
    val secondary = when (subtitle) {
        VenueCardSubtitle.Category -> card.categoryName
        VenueCardSubtitle.Address -> card.address?.takeIf { it.isNotBlank() } ?: card.categoryName
    }
    val countText = if (card.ratingCount > 0) "(${card.ratingCount}) · $secondary" else secondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 82.dp)
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = if (showThumbnail) 10.dp else 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showThumbnail) VenueThumb(card.photoUrl, card.categoryIcon)
        val badge = card.badge?.takeIf { it.isNotBlank() }
        // Long names would be squeezed to "IT …" by the badge: move the badge down to the rating line.
        // Badge characters (condensed 13sp) are ~0.6 of a title character (17sp bold); the limits
        // keep the old behaviour for "Talaba −10%" (name > 12 chars, or > 9 with the bookmark).
        val badgeOnRatingLine = badge != null &&
            card.name.length + (if (card.isVerified) 2 else 0) + badge.length * BADGE_CHAR_RATIO >
            (if (onToggleFavorite != null) 9 else 12) + REFERENCE_BADGE_CHARS * BADGE_CHAR_RATIO
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    card.name,
                    style = YonimdaText.CardTitle,
                    color = YonimdaColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (card.isVerified) {
                    Icon(
                        Icons.Rounded.Verified,
                        contentDescription = stringResource(R.string.ui_verified),
                        tint = YonimdaColors.Primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (badge != null && !badgeOnRatingLine) DiscountBadge(badge)
            }
            if (badgeOnRatingLine || card.isDemo) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RatingRow(
                        rating = card.rating,
                        text = countText,
                        ratingCount = card.ratingCount,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (card.isDemo) DemoPill()
                    if (badge != null && badgeOnRatingLine) {
                        // The discount is what students look for: it keeps its full width (DiscountBadge caps
                        // itself at 150dp) and the rating row's count/category text ellipsizes instead.
                        DiscountBadge(badge)
                    }
                }
            } else {
                RatingRow(rating = card.rating, text = countText, ratingCount = card.ratingCount)
            }
            OpenStatusText(
                isOpen = card.isOpen,
                label = card.openLabel,
                text = card.extra?.takeIf { it.isNotBlank() } ?: card.openText,
                trailingBold = card.priceText,
            )
        }
        if (onToggleFavorite != null) {
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    if (card.isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = stringResource(if (card.isFavorite) R.string.ui_unsave else R.string.ui_save),
                    tint = if (card.isFavorite) YonimdaColors.Primary else YonimdaColors.Text3,
                )
            }
        }
        if (!card.distanceText.isNullOrBlank()) {
            DistanceTile(card.distanceText, bearingDegrees = card.bearingDegrees)
        }
    }
}

/** Width of a badge character relative to a card title character (see [VenueCardItem]). */
private const val BADGE_CHAR_RATIO = 0.6f

/** Length of the reference badge "Talaba −10%" the name limits were tuned for. */
private const val REFERENCE_BADGE_CHARS = 11

/**
 * Blue square with a direction arrow and the distance ("350 m"), inner white ring.
 * [size] 60dp on cards, 76dp on the venue page.
 */
@Composable
fun DistanceTile(
    distanceText: String,
    modifier: Modifier = Modifier,
    bearingDegrees: Float? = null,
    size: Dp = 60.dp,
) {
    val large = size >= 72.dp
    val radius = if (large) 12.dp else 10.dp
    val cd = stringResource(R.string.ui_distance_cd, distanceText)
    Box(
        modifier = modifier
            .size(size)
            .background(YonimdaColors.Primary, RoundedCornerShape(radius))
            .clearAndSetSemantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        // inset 0 0 0 3px primary, inset 0 0 0 5px white → 2dp white ring, 3dp from the edge
        Box(
            Modifier
                .matchParentSize()
                .padding(3.dp)
                .border(2.dp, Color.White, RoundedCornerShape(radius - 3.dp))
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(
                Icons.Rounded.ArrowUpward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .size(if (large) 28.dp else 22.dp)
                    .rotate(bearingDegrees ?: 0f),
            )
            Text(
                distanceText,
                style = if (large) YonimdaText.Distance.copy(fontSize = YonimdaText.Distance.fontSize * 1.2f, lineHeight = YonimdaText.Distance.lineHeight * 1.25f) else YonimdaText.Distance,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

/**
 * Initial compass bearing (degrees, 0 = north, clockwise) from one point to another; use it as
 * [VenueCardUi.bearingDegrees]. Rotating by the device heading is optional.
 */
fun bearingDegrees(fromLat: Double, fromLng: Double, toLat: Double, toLng: Double): Float {
    val p1 = Math.toRadians(fromLat)
    val p2 = Math.toRadians(toLat)
    val dl = Math.toRadians(toLng - fromLng)
    val y = sin(dl) * cos(p2)
    val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
    return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
}

internal val sampleCards = listOf(
    VenueCardUi(
        id = 1, name = "Lola kafesi", categoryName = "Kafe", address = "Xonqa koʻchasi, 12",
        rating = 4.7, ratingCount = 128, distanceText = "350 m", isOpen = true, openLabel = "Ochiq",
        openText = "23:00 gacha", badge = "Talaba −10%", categoryIcon = "local_cafe", bearingDegrees = 45f,
    ),
    VenueCardUi(
        id = 2, name = "Yulduz kinoteatri", categoryName = "Kinoteatr", address = "Xonqa koʻchasi, 58",
        rating = 4.5, ratingCount = 96, distanceText = "850 m", isOpen = true, openLabel = "Ochiq",
        openText = "23:30 gacha", extra = "seans 19:30", priceText = "25 000 soʻm", categoryIcon = "movie",
        bearingDegrees = -90f, isFavorite = true, isVerified = true,
    ),
    VenueCardUi(
        id = 3, name = "Sahro restorani", categoryName = "Restoran", address = "Amir Temur koʻchasi, 3",
        rating = 4.6, ratingCount = 74, distanceText = "1,2 km", isOpen = false, openLabel = "Yopiq",
        openText = "11:00 da", priceText = "~60 000 soʻm", categoryIcon = "restaurant", bearingDegrees = 120f,
    ),
    VenueCardUi(
        id = 4, name = "Yangi oʻquv markazi juda uzun nomli", categoryName = "Oʻquv markazi",
        rating = 0.0, ratingCount = 0, badge = "1-dars bepul", categoryIcon = "school",
    ),
    VenueCardUi(
        id = 5, name = "Choyxona", categoryName = "Kafe", rating = 4.2, ratingCount = 12,
        distanceText = "600 m", isOpen = true, openLabel = "Ochiq", openText = "22:00 gacha",
        badge = "Talaba kombo 22 000", categoryIcon = "local_cafe", isDemo = true,
    ),
)

@Preview(showBackground = true, backgroundColor = 0xFFF3F5F8, widthDp = 390)
@Composable
private fun VenueCardPreview() {
    YonimdaTheme {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VenueCardItem(sampleCards[0], onClick = {})
            VenueCardItem(sampleCards[1], onClick = {}, onToggleFavorite = {})
            VenueCardItem(sampleCards[2], onClick = {}, showThumbnail = false, subtitle = VenueCardSubtitle.Address)
            VenueCardItem(sampleCards[3], onClick = {})
            VenueCardItem(sampleCards[4], onClick = {}, onToggleFavorite = {})
        }
    }
}
