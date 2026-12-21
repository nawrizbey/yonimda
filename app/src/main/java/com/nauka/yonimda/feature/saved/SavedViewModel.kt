package com.nauka.yonimda.feature.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.FavoriteCategoryOut
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SavedUiState(
    val loggedIn: Boolean = false,
    /** First load in progress (no content yet). */
    val loading: Boolean = true,
    /** Pull-to-refresh in progress. */
    val refreshing: Boolean = false,
    val error: String? = null,
    val items: List<VenueCard> = emptyList(),
    val categories: List<FavoriteCategoryOut> = emptyList(),
    /** Selected category slug; null = "Barchasi". */
    val category: String? = null,
) {
    val visibleItems: List<VenueCard>
        get() = if (category == null) items else items.filter { it.category.slug == category }
}

sealed interface SavedEvent {
    data class Removed(val venue: VenueCard) : SavedEvent
    data object RemoveFailed : SavedEvent
}

class SavedViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SavedUiState(loggedIn = container.session.isLoggedInNow))
    val state: StateFlow<SavedUiState> = _state.asStateFlow()

    private val _events = Channel<SavedEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var loadJob: Job? = null

    /** Original positions of removed venues, for undo. */
    private val removedIndex = mutableMapOf<Int, Int>()

    /** Called on every resume and when the login state changes. */
    fun refresh(pull: Boolean = false) {
        val loggedIn = container.session.isLoggedInNow
        if (!loggedIn) {
            loadJob?.cancel()
            _state.value = SavedUiState(loggedIn = false, loading = false)
            return
        }
        loadJob?.cancel()
        _state.update {
            it.copy(
                loggedIn = true,
                loading = !pull && it.items.isEmpty(),
                refreshing = pull,
                error = if (pull) it.error else null,
            )
        }
        loadJob = viewModelScope.launch {
            val p = container.location.current()
            when (val r = safeApi { container.api.favorites(lat = p?.lat, lng = p?.lng) }) {
                is ApiResult.Success -> _state.update { s ->
                    val cats = r.data.categories.filter { it.count > 0 }
                    s.copy(
                        loading = false,
                        refreshing = false,
                        error = null,
                        items = r.data.items,
                        categories = cats,
                        category = s.category?.takeIf { slug -> cats.any { it.slug == slug } },
                    )
                }
                is ApiResult.Error -> {
                    if (r.code == ApiErrors.AUTH_REQUIRED || r.httpStatus == 401) {
                        _state.value = SavedUiState(loggedIn = false, loading = false)
                    } else {
                        _state.update {
                            // Keep showing stale content when we have some.
                            it.copy(loading = false, refreshing = false, error = if (it.items.isEmpty()) r.code else null)
                        }
                    }
                }
            }
        }
    }

    fun selectCategory(slug: String?) = _state.update { it.copy(category = slug) }

    fun remove(venue: VenueCard) {
        val index = _state.value.items.indexOfFirst { it.id == venue.id }
        if (index < 0) return
        removedIndex[venue.id] = index
        applyRemoval(venue)
        viewModelScope.launch {
            val r = safeApi { container.api.removeFavorite(venue.id) }
            if (r is ApiResult.Error && r.httpStatus != 404) {
                restore(venue)
                _events.send(SavedEvent.RemoveFailed)
            } else {
                _events.send(SavedEvent.Removed(venue))
            }
        }
    }

    fun undo(venue: VenueCard) {
        restore(venue)
        viewModelScope.launch {
            val r = safeApi { container.api.addFavorite(venue.id) }
            if (r is ApiResult.Error) {
                applyRemoval(venue)
                _events.send(SavedEvent.RemoveFailed)
            }
        }
    }

    private fun applyRemoval(venue: VenueCard) = _state.update { s ->
        val items = s.items.filterNot { it.id == venue.id }
        val cats = s.categories.map { if (it.slug == venue.category.slug) it.copy(count = it.count - 1) else it }
            .filter { it.count > 0 }
        s.copy(
            items = items,
            categories = cats,
            category = s.category?.takeIf { slug -> cats.any { it.slug == slug } },
        )
    }

    private fun restore(venue: VenueCard) = _state.update { s ->
        if (s.items.any { it.id == venue.id }) return@update s
        val items = s.items.toMutableList()
        val at = (removedIndex[venue.id] ?: 0).coerceIn(0, items.size)
        items.add(at, venue.copy(isFavorite = true))
        val cats = if (s.categories.any { it.slug == venue.category.slug }) {
            s.categories.map { if (it.slug == venue.category.slug) it.copy(count = it.count + 1) else it }
        } else {
            s.categories + FavoriteCategoryOut(
                id = venue.category.id, slug = venue.category.slug, name = venue.category.name,
                icon = venue.category.icon, kind = venue.category.kind, count = 1,
            )
        }
        s.copy(items = items, categories = cats)
    }
}
