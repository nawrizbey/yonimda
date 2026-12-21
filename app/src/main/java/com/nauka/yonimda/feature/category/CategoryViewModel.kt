package com.nauka.yonimda.feature.category

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.ListHeader
import com.nauka.yonimda.data.api.safeApi
import com.nauka.yonimda.data.location.LatLng
import com.nauka.yonimda.feature.home.toCardUi
import com.nauka.yonimda.ui.components.VenueCardUi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Category kinds from the backend (`CategoryOut.kind`). */
object CategoryKind {
    const val FOOD = "food"
    const val CINEMA = "cinema"
    const val THEATRE = "theatre"
    const val EDUCATION = "education"
    const val GENERAL = "general"

    /** Best guess before the API tells us (seeded slugs). */
    fun fromSlug(slug: String): String? = when (slug) {
        "restoran", "kafe" -> FOOD
        "kinoteatr" -> CINEMA
        "teatr" -> THEATRE
        "oquv-markazi" -> EDUCATION
        "kongilochar" -> GENERAL
        else -> null
    }
}

object SortKey {
    const val DISTANCE = "distance"
    const val PRICE = "price"
    const val RATING = "rating"
}

data class CategoryFilters(
    val sort: String = SortKey.DISTANCE,
    val openNow: Boolean = false,
    val discount: Boolean = false,
    val within1km: Boolean = false,
    val free: Boolean = false,
    /** "today" | "tomorrow" | null */
    val day: String? = null,
    val kids: Boolean = false,
    /** Course section name for education ("Tillar", "IT", "Aniq fanlar"). */
    val section: String? = null,
) {
    val isDefault: Boolean get() = this == CategoryFilters()
}

data class CategoryUiState(
    val kind: String? = null,
    val header: ListHeader? = null,
    val filters: CategoryFilters = CategoryFilters(),
    val items: List<VenueCardUi> = emptyList(),
    val total: Int = 0,
    /** First page loading (filters changed or first open). */
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val loadMoreFailed: Boolean = false,
    /** Error of the first page. */
    val error: String? = null,
    /** True when at least one page was loaded for the current filters. */
    val loaded: Boolean = false,
) {
    val canLoadMore: Boolean get() = loaded && items.size < total && !loadingMore && !loadMoreFailed
}

class CategoryViewModel(
    private val container: AppContainer,
    private val slug: String,
) : ViewModel() {

    private val _state = MutableStateFlow(CategoryUiState(kind = CategoryKind.fromSlug(slug)))
    val state: StateFlow<CategoryUiState> = _state.asStateFlow()

    private var origin: LatLng? = null
    private var locationResolved = false
    private var pageJob: Job? = null

    init {
        if (_state.value.kind == null) resolveKind()
        reload()
    }

    private fun resolveKind() {
        viewModelScope.launch {
            val r = safeApi { container.api.categories(city = city()) }
            if (r is ApiResult.Success) {
                r.data.firstOrNull { it.slug == slug }?.kind?.let { k -> _state.update { it.copy(kind = k) } }
            }
        }
    }

    private fun city(): String? = container.session.citySlug.ifBlank { null }

    fun setFilters(transform: (CategoryFilters) -> CategoryFilters) {
        val next = transform(_state.value.filters)
        if (next == _state.value.filters) return
        _state.update { it.copy(filters = next) }
        reload()
    }

    fun resetFilters() = setFilters { CategoryFilters() }

    /** First page for the current filters (initial load, filter change, retry). */
    fun reload(refresh: Boolean = false) {
        pageJob?.cancel()
        _state.update {
            it.copy(
                loading = !refresh,
                refreshing = refresh,
                error = null,
                loadMoreFailed = false,
                loadingMore = false,
                loaded = if (refresh) it.loaded else false,
            )
        }
        pageJob = viewModelScope.launch { fetch(offset = 0) }
    }

    fun loadMore() {
        val s = _state.value
        if (!s.canLoadMore || pageJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true, loadMoreFailed = false) }
        pageJob = viewModelScope.launch { fetch(offset = s.items.size) }
    }

    fun retryLoadMore() {
        _state.update { it.copy(loadMoreFailed = false) }
        loadMore()
    }

    private suspend fun fetch(offset: Int) {
        if (!locationResolved || offset == 0) {
            origin = container.location.current() ?: origin
            locationResolved = true
        }
        val p = origin
        val f = _state.value.filters
        val r = safeApi {
            container.api.venues(
                category = slug,
                city = city(),
                lat = p?.lat,
                lng = p?.lng,
                sort = f.sort,
                openNow = f.openNow.takeIf { it },
                discount = f.discount.takeIf { it },
                free = f.free.takeIf { it },
                maxDistanceM = if (f.within1km) 1000 else null,
                tag = if (f.kids) "kids" else null,
                section = f.section,
                day = f.day,
                limit = PAGE_SIZE,
                offset = offset,
            )
        }
        when (r) {
            is ApiResult.Success -> {
                val page = r.data.items.map { it.toCardUi(p) }
                val kindFromData = r.data.items.firstOrNull()?.category?.kind?.takeIf { it.isNotBlank() }
                _state.update { s ->
                    val merged = if (offset == 0) page else (s.items + page).distinctBy { it.id }
                    s.copy(
                        kind = kindFromData ?: s.kind,
                        header = r.data.header,
                        items = merged,
                        // Guard against a server total that disagrees with an empty page.
                        total = if (page.isEmpty() && offset > 0) merged.size else r.data.total,
                        loading = false,
                        refreshing = false,
                        loadingMore = false,
                        loaded = true,
                        error = null,
                    )
                }
            }
            is ApiResult.Error -> _state.update { s ->
                if (offset == 0) {
                    s.copy(loading = false, refreshing = false, error = if (s.loaded) null else r.code)
                } else {
                    s.copy(loadingMore = false, loadMoreFailed = true)
                }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
