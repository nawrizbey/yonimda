package com.nauka.yonimda.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.CityOut
import com.nauka.yonimda.data.api.model.MePatch
import com.nauka.yonimda.data.api.model.UserOut
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val loggedIn: Boolean = false,
    /** Last loaded /me (null for guests or before the first load). */
    val user: UserOut? = null,
    val meLoading: Boolean = false,
    /** /me failed (and nothing cached): header falls back to a minimal "logged in" view. */
    val meError: Boolean = false,
    val citySlug: String = "",
    val cities: List<CityOut> = emptyList(),
    val citiesLoading: Boolean = false,
    val citiesError: Boolean = false,
    /** One-shot message resource for a snackbar. */
    val message: Int? = null,
) {
    /** City shown in the "Shahar" row. */
    val cityName: String?
        get() = cities.firstOrNull { it.slug == citySlug }?.name
            ?: user?.city?.takeIf { it.slug == citySlug }?.name
}

class ProfileViewModel(private val container: AppContainer) : ViewModel() {

    private val session = container.session
    private val _state = MutableStateFlow(
        ProfileUiState(loggedIn = session.isLoggedInNow, citySlug = session.citySlug),
    )
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private var meJob: Job? = null

    init {
        viewModelScope.launch {
            session.state.map { it.isLoggedIn to it.citySlug }.distinctUntilChanged().collect { (logged, city) ->
                val wasLogged = _state.value.loggedIn
                _state.update {
                    it.copy(
                        loggedIn = logged,
                        citySlug = city,
                        user = if (logged) it.user else null,
                        meError = if (logged) it.meError else false,
                    )
                }
                if (logged && !wasLogged) refresh()
            }
        }
        loadCities()
    }

    /** Reload /me (called whenever the screen resumes). */
    fun refresh() {
        if (!session.isLoggedInNow) return
        if (meJob?.isActive == true) return
        _state.update { it.copy(meLoading = true) }
        meJob = viewModelScope.launch {
            when (val r = safeApi { container.api.me() }) {
                is ApiResult.Success -> {
                    val user = r.data
                    _state.update { it.copy(user = user, meLoading = false, meError = false) }
                    val serverCity = user.city?.slug
                    if (!serverCity.isNullOrBlank() && serverCity != session.citySlug) session.setCity(serverCity)
                }
                is ApiResult.Error -> {
                    if (r.code == ApiErrors.AUTH_REQUIRED || r.httpStatus == 401) {
                        // Tokens are no longer valid (refresh failed): continue as a guest.
                        session.clearAuth()
                    }
                    _state.update { it.copy(meLoading = false, meError = it.user == null) }
                }
            }
        }
    }

    fun loadCities() {
        if (_state.value.citiesLoading) return
        _state.update { it.copy(citiesLoading = true, citiesError = false) }
        viewModelScope.launch {
            when (val r = safeApi { container.api.cities() }) {
                is ApiResult.Success -> _state.update { it.copy(cities = r.data, citiesLoading = false) }
                is ApiResult.Error -> _state.update { it.copy(citiesLoading = false, citiesError = true) }
            }
        }
    }

    fun selectCity(city: CityOut) {
        if (city.slug == _state.value.citySlug) return
        val previous = _state.value.citySlug
        viewModelScope.launch {
            session.setCity(city.slug)
            if (!session.isLoggedInNow) return@launch
            when (val r = safeApi { container.api.patchMe(MePatch(city = city.slug)) }) {
                is ApiResult.Success -> _state.update { it.copy(user = r.data) }
                is ApiResult.Error -> {
                    session.setCity(previous)
                    _state.update { it.copy(message = R.string.profile_city_save_error) }
                }
            }
        }
    }

    /**
     * Saves the language on the server for logged-in users (best effort). The UI switch itself
     * is done by the screen with [AppContainer.setLanguage] (it recreates the activity; this
     * ViewModel survives the recreation, so the request still completes).
     */
    fun syncLanguage(lang: String) {
        if (!session.isLoggedInNow) return
        container.appScope.launch {
            safeApi { container.api.patchMe(MePatch(lang = lang)) }
        }
    }

    fun logout() {
        viewModelScope.launch {
            meJob?.cancel()
            session.clearAuth()
            _state.update { it.copy(user = null, loggedIn = false, meError = false) }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }
}
