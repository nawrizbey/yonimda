package com.nauka.yonimda.feature.home

import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.location.LatLng
import com.nauka.yonimda.ui.components.VenueCardUi
import com.nauka.yonimda.ui.components.bearingDegrees
import com.nauka.yonimda.ui.components.toUi

/**
 * Shared [toUi] mapping plus the compass bearing user → venue (for the distance tile arrow)
 * when the user's position [origin] is known. Used by the home, category and search features.
 */
internal fun VenueCard.toCardUi(origin: LatLng?): VenueCardUi {
    val ui = toUi()
    val bearing = if (origin != null && distanceText != null && (lat != 0.0 || lng != 0.0)) {
        bearingDegrees(origin.lat, origin.lng, lat, lng)
    } else {
        null
    }
    return ui.copy(
        openLabel = ui.openLabel?.takeIf { it.isNotBlank() },
        openText = ui.openText?.takeIf { it.isNotBlank() },
        badge = ui.badge?.takeIf { it.isNotBlank() },
        priceText = ui.priceText?.takeIf { it.isNotBlank() },
        extra = ui.extra?.takeIf { it.isNotBlank() },
        bearingDegrees = bearing,
    )
}
