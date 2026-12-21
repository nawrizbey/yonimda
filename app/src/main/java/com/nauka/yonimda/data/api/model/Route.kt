package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GET /route/modes item: foot/car available, bus/taxi "Tez orada". */
@Serializable
data class ModeOut(
    val mode: String = "",
    val name: String = "",
    val available: Boolean = false,
    val label: String? = null,
)

@Serializable
data class StepOut(
    /** Localized, e.g. "Chapga buriling". */
    val instruction: String = "",
    @SerialName("distance_m") val distanceM: Int = 0,
    @SerialName("distance_text") val distanceText: String? = null,
    @SerialName("duration_s") val durationS: Int = 0,
    /** OSRM maneuver type: "depart", "turn", "arrive", ... */
    val maneuver: String = "",
    /** OSRM modifier: "left", "right", "straight", "slight left", ... */
    val modifier: String? = null,
    val street: String? = null,
    /** Maneuver point as [lat, lng] (same order as geometry); null in old responses. */
    val location: List<Double>? = null,
)

@Serializable
data class RouteOut(
    val mode: String = "",
    @SerialName("distance_m") val distanceM: Int = 0,
    @SerialName("distance_text") val distanceText: String? = null,
    @SerialName("duration_s") val durationS: Int = 0,
    @SerialName("duration_text") val durationText: String = "",
    @SerialName("duration_short") val durationShort: String = "",
    @SerialName("summary_text") val summaryText: String = "",
    /** Polyline points as [lat, lng] pairs (note: lat first). */
    val geometry: List<List<Double>> = emptyList(),
    val steps: List<StepOut> = emptyList(),
)

object RouteMode {
    const val FOOT = "foot"
    const val CAR = "car"
}
