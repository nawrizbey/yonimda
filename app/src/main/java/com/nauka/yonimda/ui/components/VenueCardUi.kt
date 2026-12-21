package com.nauka.yonimda.ui.components

import androidx.compose.runtime.Immutable

/**
 * UI model for [VenueCardItem]. Feature code maps the API `VenueCard` DTO to this.
 * All texts are server-localized and shown as-is.
 *
 * @param categoryIcon backend category icon name (`restaurant`, `local_cafe`, …) or slug;
 *   used for the placeholder tile when [photoUrl] is null. See [categoryIcon].
 * @param openLabel "Ochiq"/"Yopiq" (server `open.label`); falls back to a local string.
 * @param openText "23:00 gacha" / "11:00 da" (server `open.text`).
 * @param extra category-specific text that replaces [openText] in the status line
 *   ("seans 19:30", "bugun 20:00").
 * @param priceText bold price at the end of the status line ("~35 000 soʻm").
 * @param bearingDegrees optional compass bearing user→venue (0 = up/north) to rotate the
 *   arrow in the distance tile; null shows a straight-up arrow.
 * @param isDemo sample listing (server `is_demo`): a grey "Demo" pill is shown on the rating line.
 */
@Immutable
data class VenueCardUi(
    val id: Int,
    val name: String,
    val categoryName: String,
    val address: String? = null,
    val rating: Double = 0.0,
    val ratingCount: Int = 0,
    val distanceText: String? = null,
    val isOpen: Boolean? = null,
    val openLabel: String? = null,
    val openText: String? = null,
    val badge: String? = null,
    val priceText: String? = null,
    val extra: String? = null,
    val photoUrl: String? = null,
    val isFavorite: Boolean = false,
    val isVerified: Boolean = false,
    val categoryIcon: String? = null,
    val bearingDegrees: Float? = null,
    val isDemo: Boolean = false,
)
