package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SearchOut(
    val categories: List<CategoryCount> = emptyList(),
    val venues: List<VenueCard> = emptyList(),
    @SerialName("total_venues") val totalVenues: Int = 0,
    /** Filled when the query looks like a budget query ("tushlik 20 000"). */
    val budget: BudgetResult? = null,
)

/** What the budget parser understood from the query. */
@Serializable
data class Understood(
    val what: String? = null,
    val tags: List<String> = emptyList(),
    @SerialName("max_price") val maxPrice: Int? = null,
    @SerialName("max_price_text") val maxPriceText: String? = null,
    @SerialName("radius_m") val radiusM: Int = 0,
    @SerialName("radius_text") val radiusText: String = "",
)

@Serializable
data class BudgetItem(
    val venue: VenueCard = VenueCard(),
    @SerialName("item_id") val itemId: Int = 0,
    @SerialName("item_name") val itemName: String = "",
    @SerialName("item_description") val itemDescription: String? = null,
    val price: Int = 0,
    @SerialName("price_text") val priceText: String = "",
    @SerialName("discounted_price") val discountedPrice: Int? = null,
    @SerialName("discounted_text") val discountedText: String? = null,
    @SerialName("no_discount_text") val noDiscountText: String? = null,
    @SerialName("price_updated_text") val priceUpdatedText: String? = null,
    /** The price is older than 14 days and may be outdated. */
    @SerialName("price_stale") val priceStale: Boolean = false,
)

@Serializable
data class BudgetResult(
    val understood: Understood = Understood(),
    val items: List<BudgetItem> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class SuggestionsOut(
    @SerialName("budget_examples") val budgetExamples: List<String> = emptyList(),
    val recent: List<String> = emptyList(),
)
