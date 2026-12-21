package com.nauka.yonimda.feature.map

import com.nauka.yonimda.data.api.model.RouteMode
import com.nauka.yonimda.data.api.model.RouteOut
import com.nauka.yonimda.data.location.LatLng
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max

/** In-app turn-by-turn state (RouteScreen navigation mode). */
data class NavState(
    val route: RouteOut,
    val mode: String,
    val destination: LatLng,
    val destinationName: String,
    /** Where to draw the user: snapped onto the route, or the raw fix while off-route. */
    val position: LatLng? = null,
    /** Camera bearing (degrees from north), null until known. */
    val heading: Double? = null,
    /** Polyline segment the user is on (index into geometry), for drawing the remaining line. */
    val segment: Int = 0,
    /** Index into route.steps of the upcoming maneuver, -1 when the route has no steps. */
    val stepIndex: Int = -1,
    val toManeuverM: Double = 0.0,
    val remainingM: Double = 0.0,
    val remainingS: Double = 0.0,
    /** Last fix was farther from the route than the off-route limit. */
    val offRoute: Boolean = false,
    val rerouting: Boolean = false,
    val arrived: Boolean = false,
)

internal data class Projection(
    /** Metres from the route start to the snapped point. */
    val along: Double,
    /** Metres from the fix to the snapped point. */
    val offset: Double,
    val segment: Int,
    val point: LatLng,
)

/**
 * Route polyline prepared for progress tracking: local equirectangular metres (fine at city
 * scale), cumulative lengths and the along-route position of every step's maneuver.
 */
internal class RouteTrack(val route: RouteOut) {
    val points: List<LatLng> = route.geometry.mapNotNull { if (it.size >= 2) LatLng(it[0], it[1]) else null }
    private val lat0 = points.firstOrNull()?.lat ?: 0.0
    private val kx = M_PER_DEG * cos(lat0 * PI / 180)
    private val xs = DoubleArray(points.size) { points[it].lng * kx }
    private val ys = DoubleArray(points.size) { points[it].lat * M_PER_DEG }
    private val cum = DoubleArray(points.size).also { c ->
        for (i in 1 until points.size) c[i] = c[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
    }
    val length: Double = cum.lastOrNull() ?: 0.0

    /** Along-route metres of each step's maneuver point (monotonic). */
    val stepAlong: DoubleArray = DoubleArray(route.steps.size).also { out ->
        val sumSteps = route.steps.sumOf { it.distanceM }.toDouble()
        val scale = if (sumSteps > 0 && length > 0) length / sumSteps else 1.0
        var acc = 0.0
        var prev = 0.0
        route.steps.forEachIndexed { i, step ->
            val loc = step.location
            val a = if (loc != null && loc.size >= 2) {
                project(LatLng(loc[0], loc[1]), minAlong = prev).along
            } else {
                acc * scale
            }
            prev = max(prev, a.coerceAtMost(length))
            out[i] = prev
            acc += step.distanceM
        }
    }

    /**
     * Nearest point on the polyline. [hint] (last known along-distance) penalises snapping far
     * backwards or jumping far ahead, so overlapping out-and-back roads don't flip progress.
     * [minAlong] ignores segments that end before it.
     */
    fun project(p: LatLng, hint: Double? = null, minAlong: Double = 0.0): Projection {
        if (points.isEmpty()) return Projection(0.0, 0.0, 0, p)
        val px = p.lng * kx
        val py = p.lat * M_PER_DEG
        if (points.size == 1) return Projection(0.0, hypot(px - xs[0], py - ys[0]), 0, points[0])
        var best: Projection? = null
        var bestScore = Double.MAX_VALUE
        for (i in 0 until points.size - 1) {
            if (cum[i + 1] < minAlong) continue
            val dx = xs[i + 1] - xs[i]
            val dy = ys[i + 1] - ys[i]
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((px - xs[i]) * dx + (py - ys[i]) * dy) / len2).coerceIn(0.0, 1.0)
            val qx = xs[i] + t * dx
            val qy = ys[i] + t * dy
            val d = hypot(px - qx, py - qy)
            val along = cum[i] + t * (cum[i + 1] - cum[i])
            var score = d
            if (hint != null && (along < hint - BACKWARD_TOLERANCE_M || along > hint + FORWARD_JUMP_M)) score += JUMP_PENALTY_M
            if (score < bestScore) {
                bestScore = score
                best = Projection(along, d, i, LatLng(qy / M_PER_DEG, qx / kx))
            }
        }
        return best ?: Projection(length, hypot(px - xs.last(), py - ys.last()), points.size - 2, points.last())
    }

    /** Bearing (degrees from north) of polyline segment [i]. */
    fun segmentBearing(i: Int): Double? {
        if (points.size < 2) return null
        val s = i.coerceIn(0, points.size - 2)
        val dx = xs[s + 1] - xs[s]
        val dy = ys[s + 1] - ys[s]
        if (dx == 0.0 && dy == 0.0) return null
        return (atan2(dx, dy) * 180 / PI + 360) % 360
    }

    companion object {
        private const val M_PER_DEG = 6_371_000.0 * PI / 180
        private const val BACKWARD_TOLERANCE_M = 30.0
        private const val FORWARD_JUMP_M = 200.0
        private const val JUMP_PENALTY_M = 25.0
    }
}

/** Equirectangular distance in metres. */
internal fun distanceM(a: LatLng, b: LatLng): Double {
    val k = 6_371_000.0 * PI / 180
    val x = (b.lng - a.lng) * k * cos((a.lat + b.lat) / 2 * PI / 180)
    val y = (b.lat - a.lat) * k
    return hypot(x, y)
}

internal object NavTuning {
    const val ARRIVE_REMAINING_M = 20.0
    const val ARRIVE_DEST_M = 25.0
    const val OFF_ROUTE_FIXES = 2
    const val REROUTE_THROTTLE_MS = 10_000L
    /** Fixes less accurate than this don't count towards off-route. */
    const val MAX_ACCURACY_FOR_OFF_ROUTE_M = 60f
    /** A maneuver stays "upcoming" until we are this far past it. */
    const val PASSED_MANEUVER_M = 3.0

    fun offRouteM(mode: String) = if (mode == RouteMode.CAR) 50.0 else 35.0

    /** Below this speed the device bearing is noise; use the route's direction instead. */
    fun minSpeedForBearing(mode: String) = if (mode == RouteMode.CAR) 2.0f else 0.8f
}
