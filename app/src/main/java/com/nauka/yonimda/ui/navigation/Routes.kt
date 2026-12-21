package com.nauka.yonimda.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation routes. Bottom tabs: [Home], [MapTab], [Saved], [Profile]. */
sealed interface Route {
    @Serializable data object Onboarding : Route
    @Serializable data object Login : Route

    @Serializable data object Home : Route
    @Serializable data object MapTab : Route
    @Serializable data object Saved : Route
    @Serializable data object Profile : Route

    @Serializable data class Category(val slug: String) : Route
    @Serializable data object Search : Route
    @Serializable data class Budget(val query: String) : Route
    @Serializable data class Venue(val id: Int, val tab: String? = null) : Route
    @Serializable data class Directions(val venueId: Int) : Route
    @Serializable data object Student : Route
    @Serializable data object AddVenue : Route
    @Serializable data object Business : Route
    @Serializable data object Scan : Route
    @Serializable data object Help : Route
}
