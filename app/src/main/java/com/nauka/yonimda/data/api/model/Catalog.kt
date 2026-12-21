package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GET /cities item. */
@Serializable
data class CityOut(
    val id: Int = 0,
    val slug: String = "",
    val name: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
)

/** Short city reference inside [UserOut]. */
@Serializable
data class CityRef(
    val slug: String = "",
    val name: String = "",
)

/**
 * Category. [icon] is a Material icon name ("restaurant", "local_cafe", "theater_comedy",
 * "movie", "school", "sports_esports"); [kind] is "food" | "cinema" | "theatre" | "education" | "general".
 */
@Serializable
data class CategoryOut(
    val id: Int = 0,
    val slug: String = "",
    val name: String = "",
    val icon: String = "",
    val kind: String = "",
)

/** Category with a venue count (GET /categories, /home, /search). */
@Serializable
data class CategoryCount(
    val id: Int = 0,
    val slug: String = "",
    val name: String = "",
    val icon: String = "",
    val kind: String = "",
    @SerialName("venue_count") val venueCount: Int = 0,
)

/** Open status: [label] "Ochiq"/"Yopiq", [text] "23:00 gacha" (localized, show as-is). */
@Serializable
data class OpenOut(
    @SerialName("is_open") val isOpen: Boolean = false,
    val label: String = "",
    val text: String = "",
)

/** The single venue list shape used everywhere. */
@Serializable
data class VenueCard(
    val id: Int = 0,
    val name: String = "",
    val category: CategoryOut = CategoryOut(),
    val address: String? = null,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val rating: Double = 0.0,
    @SerialName("rating_count") val ratingCount: Int = 0,
    @SerialName("distance_m") val distanceM: Int? = null,
    @SerialName("distance_text") val distanceText: String? = null,
    val open: OpenOut? = null,
    @SerialName("discount_percent") val discountPercent: Int? = null,
    val badge: String? = null,
    @SerialName("price_text") val priceText: String? = null,
    val extra: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    /** Sample listing: menu, prices and discounts not yet confirmed by the venue. */
    @SerialName("is_demo") val isDemo: Boolean = false,
    /** Free-form student offer ("Choy bepul"); [badge] already shows it when there is no percent. */
    @SerialName("student_offer") val studentOffer: String? = null,
)

@Serializable
data class TransitOut(
    val stop: String = "",
    @SerialName("distance_m") val distanceM: Int? = null,
    @SerialName("distance_text") val distanceText: String? = null,
    val routes: List<String> = emptyList(),
)

@Serializable
data class WalkOut(
    @SerialName("distance_text") val distanceText: String = "",
    val minutes: Int = 0,
)

/**
 * Student discount. Offer-only venues have no [percent]; then [note] (= [offer]) is the
 * free-form offer text ("Choy bepul") and should be shown as the headline.
 */
@Serializable
data class DiscountOut(
    val percent: Int? = null,
    val note: String? = null,
    val hours: String? = null,
    /** Same text as [note] for offer-only venues; kept for completeness, don't render both. */
    val offer: String? = null,
)

/** GET /venues/{id}: all [VenueCard] fields + detail fields. */
@Serializable
data class VenueDetail(
    val id: Int = 0,
    val name: String = "",
    val category: CategoryOut = CategoryOut(),
    val address: String? = null,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val rating: Double = 0.0,
    @SerialName("rating_count") val ratingCount: Int = 0,
    @SerialName("distance_m") val distanceM: Int? = null,
    @SerialName("distance_text") val distanceText: String? = null,
    val open: OpenOut? = null,
    @SerialName("discount_percent") val discountPercent: Int? = null,
    val badge: String? = null,
    @SerialName("price_text") val priceText: String? = null,
    val extra: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    @SerialName("is_favorite") val isFavorite: Boolean = false,
    val description: String? = null,
    val landmark: String? = null,
    val phone: String? = null,
    @SerialName("hours_lines") val hoursLines: List<String> = emptyList(),
    val photos: List<String> = emptyList(),
    @SerialName("photo_count") val photoCount: Int = 0,
    val transit: TransitOut? = null,
    val walk: WalkOut? = null,
    /** "overview", then "menu" | "sessions" | "courses", then "reviews". */
    val tabs: List<String> = emptyList(),
    val discount: DiscountOut? = null,
    @SerialName("listing_updated_at") val listingUpdatedAt: String? = null,
    /** Sample listing: menu, prices and discounts not yet confirmed by the venue. */
    @SerialName("is_demo") val isDemo: Boolean = false,
) {
    fun toCard(): VenueCard = VenueCard(
        id = id, name = name, category = category, address = address, lat = lat, lng = lng,
        rating = rating, ratingCount = ratingCount, distanceM = distanceM, distanceText = distanceText,
        open = open, discountPercent = discountPercent, badge = badge, priceText = priceText,
        extra = extra, photoUrl = photoUrl, isVerified = isVerified, isFavorite = isFavorite,
        isDemo = isDemo,
    )
}

/** Today's upcoming session (home afisha, GET /afisha). */
@Serializable
data class AfishaItem(
    @SerialName("session_id") val sessionId: Int = 0,
    @SerialName("show_id") val showId: Int = 0,
    @SerialName("venue_id") val venueId: Int = 0,
    @SerialName("venue_name") val venueName: String = "",
    val title: String = "",
    @SerialName("kind_label") val kindLabel: String = "",
    @SerialName("starts_at") val startsAt: String = "",
    val time: String = "",
    @SerialName("poster_url") val posterUrl: String? = null,
    val price: Int? = null,
    @SerialName("discounted_price") val discountedPrice: Int? = null,
)

@Serializable
data class HomeOut(
    val city: CityOut = CityOut(),
    val categories: List<CategoryCount> = emptyList(),
    val afisha: List<AfishaItem> = emptyList(),
    val nearby: List<VenueCard> = emptyList(),
)

@Serializable
data class ListHeader(
    val title: String = "",
    val subtitle: String = "",
    val hint: String? = null,
)

@Serializable
data class VenueListOut(
    val items: List<VenueCard> = emptyList(),
    val total: Int = 0,
    val header: ListHeader = ListHeader(),
)

/** POST /venues/{id}/events body. [type] = [TYPE_DIRECTION] | [TYPE_CALL]. */
@Serializable
data class EventIn(val type: String) {
    companion object {
        const val TYPE_DIRECTION = "direction"
        const val TYPE_CALL = "call"
    }
}
