package com.nauka.yonimda.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.AfishaItem
import com.nauka.yonimda.data.api.model.CategoryCount
import com.nauka.yonimda.data.api.model.CityOut
import com.nauka.yonimda.data.api.safeApi
import com.nauka.yonimda.data.location.LatLng
import com.nauka.yonimda.ui.components.VenueCardUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeContent(
    val cityName: String,
    val categories: List<CategoryCount>,
    val afisha: List<AfishaItem>,
    val nearby: List<VenueCardUi>,
)

data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val content: HomeContent? = null,
    /** Error code of the last failed load (shown full-screen only when there is no content). */
    val error: String? = null,
    val loggedIn: Boolean = false,
    val hasLocation: Boolean = false,
    val cities: List<CityOut> = emptyList(),
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState(loggedIn = container.session.isLoggedInNow))
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var origin: LatLng? = null

    init {
        load()
        viewModelScope.launch {
            container.session.isLoggedIn.collect { logged ->
                val changed = logged != _state.value.loggedIn
                _state.update { it.copy(loggedIn = logged) }
                // is_favorite depends on the user: reload after login/logout.
                if (changed && _state.value.content != null) load(refresh = true)
            }
        }
    }

    /** Initial load / retry / pull-to-refresh. */
    fun load(refresh: Boolean = false) {
        loadJob?.cancel()
        _state.update {
            it.copy(loading = it.content == null, refreshing = refresh && it.content != null, error = null)
        }
        loadJob = viewModelScope.launch {
            val p = container.location.current()
            origin = p
            val city = container.session.citySlug.ifBlank { null }
            when (val r = safeApi { container.api.home(city = city, lat = p?.lat, lng = p?.lng) }) {
                is ApiResult.Success -> {
                    val d = r.data
                    _state.update {
                        it.copy(
                            loading = false,
                            refreshing = false,
                            hasLocation = p != null,
                            content = HomeContent(
                                cityName = d.city.name,
                                categories = d.categories,
                                afisha = d.afisha,
                                nearby = d.nearby.map { v -> v.toCardUi(p) },
                            ),
                        )
                    }
                }
                is ApiResult.Error -> _state.update {
                    it.copy(loading = false, refreshing = false, error = r.code)
                }
            }
        }
    }

    /** Called when the location permission was just granted. */
    fun onLocationGranted() = load(refresh = _state.value.content != null)

    fun loadCities() {
        if (_state.value.cities.isNotEmpty()) return
        viewModelScope.launch {
            val r = safeApi { container.api.cities() }
            if (r is ApiResult.Success) _state.update { it.copy(cities = r.data) }
        }
    }

    fun selectCity(slug: String) {
        if (slug == container.session.citySlug) return
        viewModelScope.launch {
            container.session.setCity(slug)
            load(refresh = true)
        }
    }

    /** Optimistic favorite toggle; only for logged-in users. */
    fun toggleFavorite(venueId: Int) {
        if (!_state.value.loggedIn) return
        val current = _state.value.content?.nearby?.firstOrNull { it.id == venueId } ?: return
        val newValue = !current.isFavorite
        setFavorite(venueId, newValue)
        viewModelScope.launch {
            val r = safeApi {
                if (newValue) container.api.addFavorite(venueId) else container.api.removeFavorite(venueId)
            }
            if (r is ApiResult.Error) setFavorite(venueId, !newValue)
        }
    }

    private fun setFavorite(venueId: Int, value: Boolean) {
        _state.update { s ->
            val c = s.content ?: return@update s
            s.copy(content = c.copy(nearby = c.nearby.map { if (it.id == venueId) it.copy(isFavorite = value) else it }))
        }
    }

    companion object {
        /** Ask for the location permission at most once per app process. */
        @Volatile
        var permissionAsked: Boolean = false
    }
}
