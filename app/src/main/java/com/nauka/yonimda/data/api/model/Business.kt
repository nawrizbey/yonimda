package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** "Maskan qoʻshish" form. */
@Serializable
data class BusinessRequestIn(
    @SerialName("venue_name") val venueName: String,
    val address: String,
    @SerialName("category_id") val categoryId: Int? = null,
    val landmark: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("contact_name") val contactName: String? = null,
    val phone: String? = null,
    val note: String? = null,
)

@Serializable
data class BusinessRequestOut(
    val id: Int = 0,
    val status: String = "",
)

@Serializable
data class SubscriptionOut(
    val plan: String? = null,
    @SerialName("plan_name") val planName: String? = null,
    val until: String? = null,
    @SerialName("days_left") val daysLeft: Int? = null,
    @SerialName("is_active") val isActive: Boolean = false,
    @SerialName("detail_text") val detailText: String? = null,
    val text: String = "",
)

@Serializable
data class BusinessVenueOut(
    val venue: VenueCard = VenueCard(),
    val subscription: SubscriptionOut = SubscriptionOut(),
)

/** [key] = "qr_visit" | "view" | "direction" | "call". */
@Serializable
data class MetricOut(
    val key: String = "",
    val label: String = "",
    val value: Int = 0,
    @SerialName("value_text") val valueText: String = "",
    @SerialName("change_percent") val changePercent: Int? = null,
    @SerialName("change_text") val changeText: String? = null,
)

@Serializable
data class StatsOut(
    val period: String = "",
    val metrics: List<MetricOut> = emptyList(),
)

@Serializable
data class DemandOut(
    val label: String = "",
    val count: Int = 0,
    @SerialName("count_text") val countText: String = "",
)

@Serializable
data class PriceCompareOut(
    @SerialName("item_id") val itemId: Int = 0,
    @SerialName("item_name") val itemName: String = "",
    val price: Int = 0,
    @SerialName("price_text") val priceText: String = "",
    @SerialName("avg_price") val avgPrice: Int = 0,
    @SerialName("avg_price_text") val avgPriceText: String = "",
    @SerialName("venues_compared") val venuesCompared: Int = 0,
    val text: String = "",
)

@Serializable
data class ScanIn(val token: String)

@Serializable
data class ScanStudentOut(
    @SerialName("full_name") val fullName: String = "",
    val university: String = "",
    @SerialName("course_year") val courseYear: Int? = null,
)

@Serializable
data class ScanOut(
    val valid: Boolean = false,
    val student: ScanStudentOut = ScanStudentOut(),
    @SerialName("discount_percent") val discountPercent: Int? = null,
    @SerialName("discount_note") val discountNote: String? = null,
    @SerialName("discount_hours") val discountHours: String? = null,
    /** Offer-only venues: no [discountPercent]; [discountNote] / [studentOffer] hold the offer text. */
    @SerialName("student_offer") val studentOffer: String? = null,
) {
    /** Percent when it is a real discount (> 0), else null. */
    val percentOrNull: Int? get() = discountPercent?.takeIf { it > 0 }

    /** Offer text for offer-only venues: [discountNote], falling back to [studentOffer]. */
    val offerText: String?
        get() = discountNote?.takeIf { it.isNotBlank() } ?: studentOffer?.takeIf { it.isNotBlank() }
}

/** Period values for business stats / demand. */
object Period {
    const val TODAY = "today"
    const val WEEK = "week"
    const val MONTH = "month"
}
