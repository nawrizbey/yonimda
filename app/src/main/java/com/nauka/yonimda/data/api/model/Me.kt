package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UserOut(
    val id: Int = 0,
    val phone: String = "",
    val name: String? = null,
    val lang: String = "uz",
    val city: CityRef? = null,
    /** "user" | "owner" | "admin" */
    val role: String = "user",
    val student: StudentOut? = null,
    @SerialName("owned_venue_ids") val ownedVenueIds: List<Int> = emptyList(),
) {
    val isOwner: Boolean get() = role == "owner" || role == "admin" || ownedVenueIds.isNotEmpty()
}

/** PATCH /me body; null fields are omitted (Json has explicitNulls = false). */
@Serializable
data class MePatch(
    val name: String? = null,
    /** "uz" | "ru" | "en" */
    val lang: String? = null,
    /** city slug */
    val city: String? = null,
)

@Serializable
data class FavoriteCategoryOut(
    val id: Int = 0,
    val slug: String = "",
    val name: String = "",
    val icon: String = "",
    val kind: String = "",
    val count: Int = 0,
)

@Serializable
data class FavoritesOut(
    val items: List<VenueCard> = emptyList(),
    val total: Int = 0,
    val categories: List<FavoriteCategoryOut> = emptyList(),
)

@Serializable
data class FeedbackIn(
    val message: String,
    val contact: String? = null,
)

@Serializable
data class FeedbackOut(
    val id: Int = 0,
    val status: String = "",
)
