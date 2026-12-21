package com.nauka.yonimda.ui.components

import com.nauka.yonimda.data.api.model.VenueCard

/** API venue card → UI model for [VenueCardItem]. Shared by every venue list. */
fun VenueCard.toUi(isFavorite: Boolean = this.isFavorite): VenueCardUi = VenueCardUi(
    id = id,
    name = name,
    categoryName = category.name,
    address = address,
    rating = rating,
    ratingCount = ratingCount,
    distanceText = distanceText,
    isOpen = open?.isOpen,
    openLabel = open?.label,
    openText = open?.text,
    badge = badge,
    priceText = priceText,
    extra = extra,
    photoUrl = photoUrl,
    isFavorite = isFavorite,
    isVerified = isVerified,
    categoryIcon = category.icon.ifBlank { category.slug },
    isDemo = isDemo,
)
