package com.nauka.yonimda.feature.map

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.ModeOut
import com.nauka.yonimda.data.api.model.RouteMode
import com.nauka.yonimda.data.api.model.RouteOut
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.api.safeApi
import com.nauka.yonimda.data.location.LatLng
import com.nauka.yonimda.data.location.LocationFix
import com.nauka.yonimda.data.location.URGANCH_CENTER
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface RouteState {
    data object Loading : RouteState
    data class Ready(val route: RouteOut) : RouteState
    /** `no_route` (404), `route_unavailable` (503), `network`, … */
    data class Failed(val code: String) : RouteState
}

enum class OriginKind { NONE, ME, DEMO }

/** Why there is no origin yet. */
enum class LocationProblem { NEEDS_PERMISSION, UNAVAILABLE }

data class RouteUiState(
    val venue: VenueCard? = null,
    val venueLoading: Boolean = true,
    val venueError: String? = null,
    val origin: LatLng? = null,
    val originKind: OriginKind = OriginKind.NONE,
    val locating: Boolean = false,
    val locationProblem: LocationProblem? = null,
    /** Server modes (foot, car available; bus, taxi "Tez orada"). Null until loaded / on error. */
    val modes: List<ModeOut>? = null,
    val mode: String = RouteMode.FOOT,
    val routes: Map<String, RouteState> = emptyMap(),
    /** true = from the venue back to the origin. */
    val swapped: Boolean = false,
    /** Non-null while in-app navigation mode is on. */
    val nav: NavState? = null,
) {
    val current: RouteState? get() = routes[mode]
}

class RouteViewModel(private val container: AppContainer, private val venueId: Int) : ViewModel() {

    private val _state = MutableStateFlow(RouteUiState())
    val state: StateFlow<RouteUiState> = _state.asStateFlow()

    private var routeJobs: List<Job> = emptyList()
    private var locationStarted = false

    init {
        loadVenue()
        viewModelScope.launch {
            val r = safeApi { container.api.routeModes() }
            if (r is ApiResult.Success) _state.update { it.copy(modes = r.data) }
        }
    }

    fun hasLocationPermission(): Boolean = container.location.hasPermission()

    /** Called once by the screen: true when the origin flow still has to start. */
    fun needsOrigin(): Boolean = !locationStarted

    fun loadVenue() {
        viewModelScope.launch {
            _state.update { it.copy(venueLoading = true, venueError = null) }
            // /map/venues has the coordinates and does not count as a venue "view".
            val list = safeApi { container.api.mapVenues() }
            val fromList = (list as? ApiResult.Success)?.data?.firstOrNull { it.id == venueId }
            val result: ApiResult<VenueCard> = if (fromList != null) {
                ApiResult.Success(fromList)
            } else {
                when (val d = safeApi { container.api.venue(venueId) }) {
                    is ApiResult.Success -> ApiResult.Success(d.data.toCard())
                    is ApiResult.Error -> d
                }
            }
            when (result) {
                is ApiResult.Success -> {
                    _state.update { it.copy(venue = result.data, venueLoading = false) }
                    loadRoutes()
                }
                is ApiResult.Error -> _state.update { it.copy(venueLoading = false, venueError = result.code) }
            }
        }
    }

    /** Permission granted (or already there): find the user. */
    fun useMyLocation() {
        locationStarted = true
        viewModelScope.launch {
            _state.update { it.copy(locating = true, locationProblem = null) }
            val p = container.location.current()
            if (p == null) {
                _state.update { it.copy(locating = false, locationProblem = LocationProblem.UNAVAILABLE) }
            } else {
                _state.update { it.copy(locating = false, origin = p, originKind = OriginKind.ME, locationProblem = null) }
                loadRoutes()
            }
        }
    }

    fun permissionDenied() {
        locationStarted = true
        if (_state.value.originKind == OriginKind.NONE) {
            _state.update { it.copy(locating = false, locationProblem = LocationProblem.NEEDS_PERMISSION) }
        }
    }

    /** Demo: route from Urganch centre. */
    fun useDemoOrigin() {
        locationStarted = true
        _state.update { it.copy(origin = URGANCH_CENTER, originKind = OriginKind.DEMO, locationProblem = null, locating = false) }
        loadRoutes()
    }

    fun selectMode(mode: String) {
        _state.update { it.copy(mode = mode) }
        if (_state.value.routes[mode] is RouteState.Failed) loadRoutes(only = mode)
    }

    fun swap() {
        _state.update { it.copy(swapped = !it.swapped) }
        loadRoutes()
    }

    fun retryRoute() = loadRoutes(only = _state.value.mode)

    // ------------------------------------------------------------ in-app navigation

    private var track: RouteTrack? = null
    private var lastAlong: Double? = null
    private var offRouteCount = 0
    private var lastRerouteAt = 0L
    private var rerouteJob: Job? = null
    private var lastFix: LocationFix? = null

    /** Navigation needs the real location: the demo origin can't be navigated. */
    fun canNavigate(): Boolean = _state.value.originKind == OriginKind.ME

    /**
     * "Boshlash": navigate the current route. The destination is the venue, or the user's
     * starting point when the route is swapped. [destinationName] is the label for the arrival card.
     */
    fun startNavigation(destinationName: String) {
        val s = _state.value
        if (s.nav != null || !canNavigate()) return
        val route = (s.current as? RouteState.Ready)?.route ?: return
        val venue = s.venue ?: return
        val origin = s.origin ?: return
        val destination = if (s.swapped) origin else LatLng(venue.lat, venue.lng)
        val t = RouteTrack(route)
        track = t
        lastAlong = null
        offRouteCount = 0
        lastRerouteAt = 0L
        lastFix = null
        val start = container.location.lastKnown ?: t.points.firstOrNull() ?: origin
        _state.update {
            it.copy(
                nav = NavState(
                    route = route,
                    mode = s.mode,
                    destination = destination,
                    destinationName = destinationName,
                    remainingM = route.distanceM.toDouble(),
                    remainingS = route.durationS.toDouble(),
                )
            )
        }
        applyPosition(start, fix = null)
    }

    fun endNavigation() {
        rerouteJob?.cancel()
        rerouteJob = null
        track = null
        lastFix = null
        _state.update { it.copy(nav = null) }
    }

    /** Collects live fixes until cancelled (the screen runs this only while navigating and visible). */
    suspend fun trackLocation() {
        container.location.updates(1000).collect { fix ->
            val nav = _state.value.nav ?: return@collect
            if (nav.arrived) return@collect
            lastFix = fix
            applyPosition(fix.position, fix)
        }
    }

    /** [fix] is null for the seed position at start (no off-route / arrival decisions from it). */
    private fun applyPosition(p: LatLng, fix: LocationFix?) {
        val bearing = fix?.bearing
        val speed = fix?.speed
        val accuracy = fix?.accuracy
        val nav = _state.value.nav ?: return
        val t = track ?: return
        val route = nav.route
        val proj = t.project(p, hint = lastAlong)
        val limit = NavTuning.offRouteM(nav.mode)
        val off = proj.offset > limit
        if (!off) lastAlong = proj.along

        // Off-route → reroute from here (2 consecutive fixes, throttled).
        val isRealFix = fix != null
        if (isRealFix) {
            if (off && (accuracy == null || accuracy <= NavTuning.MAX_ACCURACY_FOR_OFF_ROUTE_M)) offRouteCount++
            else if (!off) offRouteCount = 0
            if (offRouteCount >= NavTuning.OFF_ROUTE_FIXES && !nav.rerouting &&
                SystemClock.elapsedRealtime() - lastRerouteAt >= NavTuning.REROUTE_THROTTLE_MS
            ) {
                reroute(p)
            }
        }

        val along = if (off) (lastAlong ?: proj.along) else proj.along
        val ratio = if (t.length > 0) ((t.length - along) / t.length).coerceIn(0.0, 1.0) else 0.0
        val remainingM = if (route.distanceM > 0) route.distanceM * ratio else t.length - along
        val remainingS = route.durationS * ratio

        // Upcoming maneuver: first step (after "depart") whose point is still ahead.
        val steps = route.steps
        var idx = -1
        if (steps.isNotEmpty()) {
            idx = steps.lastIndex
            for (i in 1 until steps.size) {
                if (t.stepAlong[i] > along - NavTuning.PASSED_MANEUVER_M) { idx = i; break }
            }
        }
        val toManeuver = if (idx >= 0) (t.stepAlong[idx] - along).coerceAtLeast(0.0) else t.length - along

        val minSpeed = NavTuning.minSpeedForBearing(nav.mode)
        val heading = if (bearing != null && speed != null && speed >= minSpeed) {
            bearing.toDouble()
        } else {
            t.segmentBearing(proj.segment) ?: nav.heading
        }

        val arrived = isRealFix && (remainingM < NavTuning.ARRIVE_REMAINING_M && !off ||
            distanceM(p, nav.destination) < NavTuning.ARRIVE_DEST_M)

        _state.update { st ->
            val cur = st.nav ?: return@update st
            if (cur.route !== route) return@update st // rerouted meanwhile
            st.copy(
                nav = cur.copy(
                    position = if (off) p else proj.point,
                    offRoute = off,
                    heading = heading,
                    segment = proj.segment,
                    stepIndex = idx,
                    toManeuverM = toManeuver,
                    remainingM = remainingM,
                    remainingS = remainingS,
                    arrived = cur.arrived || arrived,
                )
            )
        }
    }

    private fun reroute(from: LatLng) {
        val nav = _state.value.nav ?: return
        lastRerouteAt = SystemClock.elapsedRealtime()
        offRouteCount = 0
        _state.update { st -> st.copy(nav = st.nav?.copy(rerouting = true)) }
        rerouteJob = viewModelScope.launch {
            val r = safeApi { container.api.route(from.lat, from.lng, nav.destination.lat, nav.destination.lng, nav.mode) }
            if (_state.value.nav == null) return@launch
            val newRoute = (r as? ApiResult.Success)?.data?.takeIf { it.geometry.size >= 2 }
            if (newRoute == null) {
                _state.update { st -> st.copy(nav = st.nav?.copy(rerouting = false)) }
                return@launch
            }
            track = RouteTrack(newRoute)
            lastAlong = null
            offRouteCount = 0
            _state.update { st -> st.copy(nav = st.nav?.copy(route = newRoute, rerouting = false, segment = 0)) }
            val f = lastFix
            applyPosition(f?.position ?: from, f)
        }
    }

    private fun loadRoutes(only: String? = null) {
        val s = _state.value
        val venue = s.venue ?: return
        val origin = s.origin ?: return
        val modes = only?.let { listOf(it) } ?: listOf(RouteMode.FOOT, RouteMode.CAR)
        if (only == null) routeJobs.forEach { it.cancel() }
        val (from, to) = if (s.swapped) LatLng(venue.lat, venue.lng) to origin else origin to LatLng(venue.lat, venue.lng)
        _state.update { st -> st.copy(routes = st.routes + modes.associateWith { RouteState.Loading }) }
        routeJobs = routeJobs.filter { it.isActive } + modes.map { mode ->
            viewModelScope.launch {
                val r = safeApi { container.api.route(from.lat, from.lng, to.lat, to.lng, mode) }
                val rs = when (r) {
                    is ApiResult.Success -> if (r.data.geometry.isEmpty()) RouteState.Failed("no_route") else RouteState.Ready(r.data)
                    is ApiResult.Error -> RouteState.Failed(r.code)
                }
                _state.update { st -> st.copy(routes = st.routes + (mode to rs)) }
            }
        }
    }
}
