package com.nauka.yonimda.feature.business

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.BusinessRequestIn
import com.nauka.yonimda.data.api.model.CategoryCount
import com.nauka.yonimda.data.api.safeApi
import com.nauka.yonimda.data.location.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LocationStatus { None, Finding, Set, Failed }

data class AddVenueState(
    val categories: List<CategoryCount> = emptyList(),
    val categoriesLoading: Boolean = true,
    val categoriesError: String? = null,
    val name: String = "",
    val categoryId: Int? = null,
    val landmark: String = "",
    val address: String = "",
    val contactName: String = "",
    val phone: String = "",
    val location: LatLng? = null,
    val locationStatus: LocationStatus = LocationStatus.None,
    val showErrors: Boolean = false,
    val submitting: Boolean = false,
    val error: String? = null,
    val sent: Boolean = false,
) {
    val nameValid get() = name.trim().length >= 2
    val addressValid get() = address.trim().length >= 2
    val categoryValid get() = categoryId != null
    val isValid get() = nameValid && addressValid && categoryValid
}

class AddVenueViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AddVenueState())
    val state: StateFlow<AddVenueState> = _state.asStateFlow()

    init {
        loadCategories()
    }

    fun loadCategories() {
        _state.update { it.copy(categoriesLoading = true, categoriesError = null) }
        viewModelScope.launch {
            when (val r = safeApi { container.api.categories(container.session.citySlug) }) {
                is ApiResult.Success -> _state.update { it.copy(categories = r.data, categoriesLoading = false) }
                is ApiResult.Error -> _state.update { it.copy(categoriesLoading = false, categoriesError = r.code) }
            }
        }
    }

    fun setName(v: String) = _state.update { it.copy(name = v.take(128), error = null) }
    fun setCategory(id: Int) = _state.update { it.copy(categoryId = id, error = null) }
    fun setLandmark(v: String) = _state.update { it.copy(landmark = v.take(256), error = null) }
    fun setAddress(v: String) = _state.update { it.copy(address = v.take(256), error = null) }
    fun setContactName(v: String) = _state.update { it.copy(contactName = v.take(128), error = null) }
    fun setPhone(v: String) = _state.update { it.copy(phone = v.filter { c -> c.isDigit() || c in "+ -()" }.take(20), error = null) }

    /** Call after the location permission was granted (or refused — then it just fails). */
    fun useCurrentLocation() {
        if (_state.value.locationStatus == LocationStatus.Finding) return
        _state.update { it.copy(locationStatus = LocationStatus.Finding) }
        viewModelScope.launch {
            val p = container.location.current(timeoutMs = 10_000)
            _state.update {
                if (p != null) it.copy(location = p, locationStatus = LocationStatus.Set)
                else it.copy(location = null, locationStatus = LocationStatus.Failed)
            }
        }
    }

    fun clearLocation() = _state.update { it.copy(location = null, locationStatus = LocationStatus.None) }

    /** Returns false when the user must sign in first. */
    fun submit(): Boolean {
        if (!container.session.isLoggedInNow) return false
        val s = _state.value
        if (s.submitting) return true
        if (!s.isValid) {
            _state.update { it.copy(showErrors = true) }
            return true
        }
        _state.update { it.copy(submitting = true, showErrors = true, error = null) }
        viewModelScope.launch {
            val body = BusinessRequestIn(
                venueName = s.name.trim(),
                address = s.address.trim(),
                categoryId = s.categoryId,
                landmark = s.landmark.trim().ifBlank { null },
                lat = s.location?.lat,
                lng = s.location?.lng,
                contactName = s.contactName.trim().ifBlank { null },
                phone = s.phone.trim().ifBlank { null },
            )
            when (val r = safeApi { container.api.businessRequest(body) }) {
                is ApiResult.Success -> _state.update { it.copy(submitting = false, sent = true) }
                is ApiResult.Error -> _state.update {
                    it.copy(
                        submitting = false,
                        error = if (r.code == ApiErrors.AUTH_REQUIRED || r.httpStatus == 401) ApiErrors.AUTH_REQUIRED else r.code,
                    )
                }
            }
        }
        return true
    }
}
