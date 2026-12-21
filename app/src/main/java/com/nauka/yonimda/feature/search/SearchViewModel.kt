package com.nauka.yonimda.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.SearchOut
import com.nauka.yonimda.data.api.model.SuggestionsOut
import com.nauka.yonimda.data.api.safeApi
import com.nauka.yonimda.data.location.LatLng
import com.nauka.yonimda.feature.home.toCardUi
import com.nauka.yonimda.ui.components.VenueCardUi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    /** Result for [resultQuery] (may lag behind [query] while typing). */
    val result: SearchOut? = null,
    /** [result] venues mapped for display (with bearing). */
    val venues: List<VenueCardUi> = emptyList(),
    val resultQuery: String = "",
    val error: String? = null,
    val suggestions: SuggestionsOut = SuggestionsOut(),
)

/** A query "looks like a budget query" when it mentions a price (has digits). */
internal fun looksLikeBudget(q: String): Boolean = q.any { it.isDigit() }

@OptIn(FlowPreview::class)
class SearchViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private var origin: LatLng? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch { origin = container.location.current() }
        loadSuggestions()
        viewModelScope.launch {
            queryFlow
                .map { it.trim() }
                .debounce(300)
                .distinctUntilChanged()
                .collectLatest { q -> runSearch(q, log = false) }
        }
    }

    private fun city(): String? = container.session.citySlug.ifBlank { null }

    private fun loadSuggestions() {
        viewModelScope.launch {
            val r = safeApi { container.api.searchSuggestions(city = city()) }
            if (r is ApiResult.Success) _state.update { it.copy(suggestions = r.data) }
        }
    }

    fun onQueryChange(q: String) {
        // The screen shows suggestions whenever the field is blank; the last result is kept so a
        // quickly re-typed identical query (filtered by distinctUntilChanged) still has results.
        _state.update { it.copy(query = q) }
        queryFlow.value = q
    }

    /** IME search on a non-budget query: search again and log it. */
    fun submit() {
        val q = _state.value.query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { runSearch(q, log = true) }
    }

    fun retry() {
        val q = _state.value.query.trim()
        if (q.isEmpty()) loadSuggestions()
        else {
            searchJob?.cancel()
            searchJob = viewModelScope.launch { runSearch(q, log = false) }
        }
    }

    private suspend fun runSearch(q: String, log: Boolean) {
        if (q.isEmpty()) {
            _state.update { it.copy(loading = false, result = null, venues = emptyList(), resultQuery = "", error = null) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        val p = origin
        val r = safeApi {
            container.api.search(q = q, city = city(), lat = p?.lat, lng = p?.lng, log = if (log) true else null)
        }
        when (r) {
            is ApiResult.Success -> _state.update {
                it.copy(
                    loading = false,
                    result = r.data,
                    venues = r.data.venues.map { v -> v.toCardUi(p) },
                    resultQuery = q,
                    error = null,
                )
            }
            is ApiResult.Error -> _state.update { it.copy(loading = false, error = r.code) }
        }
    }
}
