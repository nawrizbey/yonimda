package com.nauka.yonimda.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.CategoryCount
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.api.safeApi
import com.nauka.yonimda.data.location.LatLng
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition

data class MapUiState(
    val categories: List<CategoryCount> = emptyList(),
    /** Selected category slug, null = "Barchasi". */
    val category: String? = null,
    val venues: List<VenueCard> = emptyList(),
    val loading: Boolean = true,
    /** API error code of the last venues load, null when OK. */
    val error: String? = null,
    val selectedId: Int? = null,
    val userLocation: LatLng? = null,
    val locating: Boolean = false,
) {
    val selected: VenueCard? get() = selectedId?.let { id -> venues.firstOrNull { it.id == id } }
}

/** One-off messages for the screen (snackbar). */
enum class MapMessage { LOCATION_DENIED, LOCATION_UNKNOWN }

class MapViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(MapUiState(userLocation = container.location.lastKnown))
    val state: StateFlow<MapUiState> = _state.asStateFlow()

    /** Camera moves requested by the VM (centre on the user). */
    private val _camera = Channel<LatLng>(Channel.CONFLATED)
    val cameraRequests = _camera.receiveAsFlow()

    private val _messages = Channel<MapMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    /** Last camera of the destroyed MapView, restored when the tab comes back. */
    var savedCamera: CameraPosition? = null

    private var venuesJob: Job? = null

    init {
        loadCategories()
        viewModelScope.launch {
            // Centre on the user at first open when the permission is already there.
            if (container.location.hasPermission()) {
                val p = container.location.current()
                if (p != null) {
                    _state.update { it.copy(userLocation = p) }
                    if (savedCamera == null) _camera.trySend(p)
                }
            }
            loadVenues()
        }
    }

    fun hasLocationPermission(): Boolean = container.location.hasPermission()

    private fun loadCategories() {
        viewModelScope.launch {
            val r = safeApi { container.api.categories() }
            if (r is ApiResult.Success) _state.update { it.copy(categories = r.data.filter { c -> c.venueCount > 0 }) }
        }
    }

    fun selectCategory(slug: String?) {
        if (slug == _state.value.category) return
        _state.update { it.copy(category = slug) }
        loadVenues()
    }

    fun retry() {
        if (_state.value.categories.isEmpty()) loadCategories()
        loadVenues()
    }

    private fun loadVenues() {
        venuesJob?.cancel()
        venuesJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val s = _state.value
            val p = s.userLocation
            when (val r = safeApi { container.api.mapVenues(category = s.category, lat = p?.lat, lng = p?.lng) }) {
                is ApiResult.Success -> _state.update { st ->
                    val keep = st.selectedId?.takeIf { id -> r.data.any { it.id == id } }
                    st.copy(venues = r.data, loading = false, error = null, selectedId = keep)
                }
                is ApiResult.Error -> _state.update { it.copy(loading = false, error = r.code) }
            }
        }
    }

    fun select(id: Int?) {
        _state.update { it.copy(selectedId = id) }
    }

    /** "My location" button, after the permission dialog (or directly when already granted). */
    fun locate(permissionGranted: Boolean) {
        if (!permissionGranted) {
            _messages.trySend(MapMessage.LOCATION_DENIED)
            return
        }
        // Instant move to the last fix, then refine.
        _state.value.userLocation?.let { _camera.trySend(it) }
        viewModelScope.launch {
            _state.update { it.copy(locating = true) }
            val p = container.location.current()
            val hadLocation = _state.value.userLocation != null
            _state.update { it.copy(locating = false, userLocation = p ?: it.userLocation) }
            if (p == null) {
                if (!hadLocation) _messages.trySend(MapMessage.LOCATION_UNKNOWN)
                return@launch
            }
            _camera.trySend(p)
            // Distances in the preview card need the location: reload once we have it.
            if (!hadLocation) loadVenues()
        }
    }
}
