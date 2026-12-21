package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---- menu ----

/** [priceText] has no currency: append [MenuOut.currencyText]. */
@Serializable
data class MenuItemOut(
    val id: Int = 0,
    val name: String = "",
    val description: String? = null,
    val price: Int = 0,
    @SerialName("price_text") val priceText: String = "",
    @SerialName("discounted_price") val discountedPrice: Int? = null,
    @SerialName("discounted_text") val discountedText: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
    /** The price is older than 14 days and may be outdated. */
    @SerialName("price_stale") val priceStale: Boolean = false,
)

@Serializable
data class MenuSectionOut(
    val id: Int = 0,
    val name: String = "",
    val items: List<MenuItemOut> = emptyList(),
)

@Serializable
data class MenuOut(
    @SerialName("updated_text") val updatedText: String? = null,
    @SerialName("discount_percent") val discountPercent: Int? = null,
    @SerialName("currency_text") val currencyText: String = "",
    val sections: List<MenuSectionOut> = emptyList(),
)

// ---- sessions (cinema / theatre) ----

@Serializable
data class SessionDateOut(
    /** YYYY-MM-DD */
    val date: String = "",
    /** "Bugun", "Ertaga", "Sha 26" */
    val label: String = "",
)

@Serializable
data class SessionTimeOut(
    @SerialName("session_id") val sessionId: Int = 0,
    val time: String = "",
    @SerialName("starts_at") val startsAt: String = "",
    @SerialName("is_past") val isPast: Boolean = false,
    val hall: String? = null,
)

@Serializable
data class ShowOut(
    @SerialName("show_id") val showId: Int = 0,
    val title: String = "",
    /** "movie" | "play" ... */
    val kind: String = "",
    val genre: String? = null,
    @SerialName("duration_text") val durationText: String? = null,
    @SerialName("age_rating") val ageRating: String? = null,
    @SerialName("meta_text") val metaText: String = "",
    @SerialName("poster_url") val posterUrl: String? = null,
    val price: Int? = null,
    @SerialName("price_text") val priceText: String? = null,
    @SerialName("discounted_price") val discountedPrice: Int? = null,
    @SerialName("discounted_text") val discountedText: String? = null,
    val times: List<SessionTimeOut> = emptyList(),
)

@Serializable
data class SessionsOut(
    /** Selected date, YYYY-MM-DD. */
    val date: String = "",
    val dates: List<SessionDateOut> = emptyList(),
    @SerialName("updated_text") val updatedText: String? = null,
    @SerialName("discount_percent") val discountPercent: Int? = null,
    @SerialName("currency_text") val currencyText: String = "",
    val shows: List<ShowOut> = emptyList(),
)

// ---- courses (education) ----

@Serializable
data class CourseSectionOut(
    val id: Int = 0,
    val name: String = "",
)

/** [priceText] has no unit: append [priceUnitText] ("soʻm/oy"). */
@Serializable
data class CourseOut(
    val id: Int = 0,
    val title: String = "",
    val description: String? = null,
    val section: String? = null,
    @SerialName("section_id") val sectionId: Int? = null,
    /** ISO weekdays 1..7. */
    val days: List<Int> = emptyList(),
    @SerialName("days_text") val daysText: String? = null,
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("schedule_text") val scheduleText: String? = null,
    @SerialName("duration_text") val durationText: String? = null,
    @SerialName("group_text") val groupText: String? = null,
    @SerialName("price_monthly") val priceMonthly: Int = 0,
    @SerialName("price_text") val priceText: String = "",
    @SerialName("price_unit_text") val priceUnitText: String = "",
    @SerialName("discounted_price") val discountedPrice: Int? = null,
    @SerialName("discounted_text") val discountedText: String? = null,
)

@Serializable
data class CoursesOut(
    val sections: List<CourseSectionOut> = emptyList(),
    @SerialName("updated_text") val updatedText: String? = null,
    @SerialName("discount_percent") val discountPercent: Int? = null,
    val items: List<CourseOut> = emptyList(),
)

@Serializable
data class EnrollIn(
    val name: String,
    val phone: String,
    val note: String? = null,
)

@Serializable
data class EnrollOut(
    val id: Int = 0,
    val status: String = "",
)

// ---- reviews ----

@Serializable
data class ReviewOut(
    val id: Int = 0,
    @SerialName("author_name") val authorName: String = "",
    val initial: String = "",
    val rating: Int = 0,
    val text: String? = null,
    @SerialName("created_text") val createdText: String = "",
    @SerialName("created_at") val createdAt: String = "",
    val photos: List<String> = emptyList(),
    @SerialName("is_mine") val isMine: Boolean = false,
)

@Serializable
data class ReviewsOut(
    val rating: Double = 0.0,
    @SerialName("rating_count") val ratingCount: Int = 0,
    /** Keys "5".."1" → count. */
    val distribution: Map<String, Int> = emptyMap(),
    val photos: List<String> = emptyList(),
    @SerialName("photo_count") val photoCount: Int = 0,
    @SerialName("my_review") val myReview: ReviewOut? = null,
    val items: List<ReviewOut> = emptyList(),
    val total: Int = 0,
)
