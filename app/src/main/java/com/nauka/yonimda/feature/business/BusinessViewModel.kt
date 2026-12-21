package com.nauka.yonimda.feature.business

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.BusinessVenueOut
import com.nauka.yonimda.data.api.model.DemandOut
import com.nauka.yonimda.data.api.model.Period
import com.nauka.yonimda.data.api.model.PriceCompareOut
import com.nauka.yonimda.data.api.model.StatsOut
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Venue chosen in the business panel; the scanner uses the same one. Process-wide. */
internal object BusinessSelection {
    @Volatile var venueId: Int? = null
}

sealed interface VenuesState {
    data object Loading : VenuesState
    /** Not signed in. */
    data object LoginRequired : VenuesState
    /** 403, or no owned venues. */
    data object Forbidden : VenuesState
    data class Error(val code: String) : VenuesState
    data class Ready(val venues: List<BusinessVenueOut>) : VenuesState
}

data class PanelData(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** Reloading for another period while the old numbers stay visible. */
    val updating: Boolean = false,
    val error: String? = null,
    val stats: StatsOut? = null,
    val demand: List<DemandOut> = emptyList(),
    val prices: List<PriceCompareOut> = emptyList(),
)

data class BusinessUiState(
    val venues: VenuesState = VenuesState.Loading,
    val selectedId: Int? = null,
    val period: String = Period.WEEK,
    val data: PanelData = PanelData(),
) {
    val selected: BusinessVenueOut?
        get() = (venues as? VenuesState.Ready)?.venues?.let { list -> list.firstOrNull { it.venue.id == selectedId } ?: list.firstOrNull() }
}

/** Maps an owner-endpoint error to a venues state, or null when it's an ordinary error. */
internal fun ownerErrorState(code: String, httpStatus: Int?): VenuesState? = when {
    code == ApiErrors.AUTH_REQUIRED || httpStatus == 401 -> VenuesState.LoginRequired
    httpStatus == 403 -> VenuesState.Forbidden
    else -> null
}

class BusinessViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(BusinessUiState())
    val state: StateFlow<BusinessUiState> = _state.asStateFlow()

    private var dataJob: Job? = null

    init {
        loadVenues()
    }

    fun loadVenues() {
        if (!container.session.isLoggedInNow) {
            _state.update { it.copy(venues = VenuesState.LoginRequired) }
            return
        }
        _state.update { it.copy(venues = VenuesState.Loading) }
        viewModelScope.launch {
            when (val r = safeApi { container.api.businessVenues() }) {
                is ApiResult.Success -> {
                    val list = r.data
                    if (list.isEmpty()) {
                        _state.update { it.copy(venues = VenuesState.Forbidden) }
                    } else {
                        val keep = _state.value.selectedId ?: BusinessSelection.venueId
                        val id = list.firstOrNull { it.venue.id == keep }?.venue?.id ?: list.first().venue.id
                        BusinessSelection.venueId = id
                        _state.update { it.copy(venues = VenuesState.Ready(list), selectedId = id) }
                        loadData()
                    }
                }
                is ApiResult.Error -> _state.update {
                    it.copy(venues = ownerErrorState(r.code, r.httpStatus) ?: VenuesState.Error(r.code))
                }
            }
        }
    }

    fun selectVenue(id: Int) {
        if (id == _state.value.selectedId) return
        BusinessSelection.venueId = id
        _state.update { it.copy(selectedId = id, data = PanelData()) }
        loadData()
    }

    fun selectPeriod(period: String) {
        if (period == _state.value.period) return
        _state.update { it.copy(period = period) }
        loadData()
    }

    fun refresh() = loadData(pull = true)

    private fun loadData(pull: Boolean = false) {
        val id = _state.value.selected?.venue?.id ?: return
        val period = _state.value.period
        dataJob?.cancel()
        _state.update {
            it.copy(
                data = it.data.copy(
                    loading = !pull && it.data.stats == null,
                    refreshing = pull,
                    updating = !pull && it.data.stats != null,
                    error = null,
                )
            )
        }
        dataJob = viewModelScope.launch {
            val stats = async { safeApi { container.api.businessStats(id, period) } }
            val demand = async { safeApi { container.api.businessDemand(id, period) } }
            val prices = async { safeApi { container.api.businessPriceCompare(id) } }
            val s = stats.await()
            val d = demand.await()
            val p = prices.await()
            if (s is ApiResult.Error) {
                ownerErrorState(s.code, s.httpStatus)?.let { st ->
                    _state.update { it.copy(venues = st) }
                    return@launch
                }
            }
            _state.update { st ->
                val old = st.data
                st.copy(
                    data = PanelData(
                        loading = false,
                        refreshing = false,
                        stats = (s as? ApiResult.Success)?.data ?: old.stats,
                        demand = (d as? ApiResult.Success)?.data ?: old.demand,
                        prices = (p as? ApiResult.Success)?.data ?: old.prices,
                        error = (s as? ApiResult.Error)?.code?.takeIf { old.stats == null },
                    )
                )
            }
        }
    }
}
