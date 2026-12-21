package com.nauka.yonimda.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.BudgetItem
import com.nauka.yonimda.data.api.model.Understood
import com.nauka.yonimda.data.api.safeApi
import com.nauka.yonimda.data.location.LatLng
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BudgetUiState(
    val query: String = "",
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val understood: Understood? = null,
    val items: List<BudgetItem> = emptyList(),
    val total: Int = 0,
    val loadingMore: Boolean = false,
    val loadMoreFailed: Boolean = false,
    val error: String? = null,
    val loaded: Boolean = false,
) {
    val canLoadMore: Boolean get() = loaded && items.size < total && !loadingMore && !loadMoreFailed
}

class BudgetViewModel(private val container: AppContainer, initialQuery: String) : ViewModel() {

    private val _state = MutableStateFlow(BudgetUiState(query = initialQuery))
    val state: StateFlow<BudgetUiState> = _state.asStateFlow()

    private var origin: LatLng? = null
    private var job: Job? = null
    /** The query the current results belong to (the field may be edited meanwhile). */
    private var searchedQuery: String = initialQuery.trim()

    init {
        search()
    }

    fun onQueryChange(q: String) = _state.update { it.copy(query = q) }

    /** Runs the budget search for the text in the field (IME action / retry / refresh). */
    fun search(refresh: Boolean = false) {
        val q = _state.value.query.trim()
        if (q.isEmpty()) return
        searchedQuery = q
        job?.cancel()
        _state.update {
            it.copy(
                loading = !refresh,
                refreshing = refresh,
                error = null,
                loadMoreFailed = false,
                loadingMore = false,
            )
        }
        job = viewModelScope.launch { fetch(offset = 0) }
    }

    fun loadMore() {
        if (!_state.value.canLoadMore || job?.isActive == true) return
        _state.update { it.copy(loadingMore = true, loadMoreFailed = false) }
        job = viewModelScope.launch { fetch(offset = _state.value.items.size) }
    }

    fun retryLoadMore() {
        _state.update { it.copy(loadMoreFailed = false) }
        loadMore()
    }

    private suspend fun fetch(offset: Int) {
        if (offset == 0) origin = container.location.current() ?: origin
        val p = origin
        val city = container.session.citySlug.ifBlank { null }
        val r = safeApi {
            container.api.searchBudget(q = searchedQuery, city = city, lat = p?.lat, lng = p?.lng, limit = PAGE, offset = offset)
        }
        when (r) {
            is ApiResult.Success -> _state.update { s ->
                val merged = if (offset == 0) r.data.items else s.items + r.data.items
                s.copy(
                    understood = r.data.understood,
                    items = merged,
                    total = if (r.data.items.isEmpty() && offset > 0) merged.size else r.data.total,
                    loading = false,
                    refreshing = false,
                    loadingMore = false,
                    loaded = true,
                    error = null,
                )
            }
            is ApiResult.Error -> _state.update { s ->
                if (offset == 0) s.copy(loading = false, refreshing = false, error = if (s.loaded && s.refreshing) null else r.code)
                else s.copy(loadingMore = false, loadMoreFailed = true)
            }
        }
    }

    private companion object {
        const val PAGE = 20
    }
}
