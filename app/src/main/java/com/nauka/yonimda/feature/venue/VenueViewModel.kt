package com.nauka.yonimda.feature.venue

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.Multipart
import com.nauka.yonimda.data.api.model.CoursesOut
import com.nauka.yonimda.data.api.model.EnrollIn
import com.nauka.yonimda.data.api.model.EventIn
import com.nauka.yonimda.data.api.model.MenuOut
import com.nauka.yonimda.data.api.model.ReviewOut
import com.nauka.yonimda.data.api.model.ReviewsOut
import com.nauka.yonimda.data.api.model.SessionsOut
import com.nauka.yonimda.data.api.model.VenueDetail
import com.nauka.yonimda.data.api.orThrow
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MultipartBody

/** Generic load state for the page and each tab. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Error(val code: String) : Load<Nothing>
    data class Content<T>(val data: T) : Load<T>
}

data class SessionsUi(
    val load: Load<SessionsOut> = Load.Loading,
    /** Date being shown or requested (YYYY-MM-DD), null = server default (today). */
    val selectedDate: String? = null,
    /** True while another date is loading over existing content. */
    val refreshing: Boolean = false,
)

data class ReviewsUi(
    val load: Load<ReviewsOut> = Load.Loading,
    val items: List<ReviewOut> = emptyList(),
    val total: Int = 0,
    val loadingMore: Boolean = false,
    val moreError: Boolean = false,
) {
    val canLoadMore: Boolean get() = load is Load.Content && items.size < total && !loadingMore
}

sealed interface SubmitState {
    data object Idle : SubmitState
    data object Sending : SubmitState
    data class Failed(@param:StringRes val message: Int) : SubmitState
    data object Done : SubmitState
}

data class EnrollPrefill(val name: String = "", val phone: String = "")

sealed interface VenueEvent {
    data object NeedLogin : VenueEvent
    data class Message(@param:StringRes val text: Int) : VenueEvent
}

const val TAB_OVERVIEW = "overview"
const val TAB_MENU = "menu"
const val TAB_SESSIONS = "sessions"
const val TAB_COURSES = "courses"
const val TAB_REVIEWS = "reviews"
const val MAX_REVIEW_PHOTOS = 5
private const val REVIEWS_PAGE = 20

class VenueViewModel(private val venueId: Int, private val container: AppContainer) : ViewModel() {

    private val api = container.api

    private val _detail = MutableStateFlow<Load<VenueDetail>>(Load.Loading)
    val detail: StateFlow<Load<VenueDetail>> = _detail.asStateFlow()

    private val _favorite = MutableStateFlow(false)
    val favorite: StateFlow<Boolean> = _favorite.asStateFlow()

    private val _menu = MutableStateFlow<Load<MenuOut>?>(null)
    val menu: StateFlow<Load<MenuOut>?> = _menu.asStateFlow()

    private val _sessions = MutableStateFlow<SessionsUi?>(null)
    val sessions: StateFlow<SessionsUi?> = _sessions.asStateFlow()

    private val _courses = MutableStateFlow<Load<CoursesOut>?>(null)
    val courses: StateFlow<Load<CoursesOut>?> = _courses.asStateFlow()

    private val _reviews = MutableStateFlow<ReviewsUi?>(null)
    val reviews: StateFlow<ReviewsUi?> = _reviews.asStateFlow()

    private val _reviewSubmit = MutableStateFlow<SubmitState>(SubmitState.Idle)
    val reviewSubmit: StateFlow<SubmitState> = _reviewSubmit.asStateFlow()

    private val _enrollSubmit = MutableStateFlow<SubmitState>(SubmitState.Idle)
    val enrollSubmit: StateFlow<SubmitState> = _enrollSubmit.asStateFlow()

    private val _enrollPrefill = MutableStateFlow(EnrollPrefill())
    val enrollPrefill: StateFlow<EnrollPrefill> = _enrollPrefill.asStateFlow()

    val isLoggedIn: StateFlow<Boolean> = container.session.isLoggedIn
        .stateIn(viewModelScope, SharingStarted.Eagerly, container.session.isLoggedInNow)

    private val _events = Channel<VenueEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var sessionsJob: Job? = null
    private var favoriteJob: Job? = null

    init {
        loadDetail(showLoading = true)
        // After login/logout: refresh is_favorite and my_review.
        viewModelScope.launch {
            container.session.isLoggedIn.drop(1).collect {
                loadDetail(showLoading = false)
                if (_reviews.value != null) loadReviews()
                _enrollPrefill.value = EnrollPrefill()
            }
        }
    }

    // ---------------- detail ----------------

    fun retryDetail() = loadDetail(showLoading = true)

    fun refreshAll() {
        loadDetail(showLoading = false)
    }

    private fun loadDetail(showLoading: Boolean) {
        viewModelScope.launch {
            if (showLoading) _detail.value = Load.Loading
            val loc = container.location
            val p = if (loc.hasPermission()) loc.lastKnown ?: loc.current(3_000) else null
            when (val r = safeApi { api.venue(venueId, p?.lat, p?.lng) }) {
                is ApiResult.Success -> {
                    _detail.value = Load.Content(r.data)
                    if (favoriteJob?.isActive != true) _favorite.value = r.data.isFavorite
                }
                is ApiResult.Error -> if (showLoading || _detail.value !is Load.Content) _detail.value = Load.Error(r.code)
            }
        }
    }

    // ---------------- actions ----------------

    fun sendEvent(type: String) {
        container.appScope.launch { safeApi { api.venueEvent(venueId, EventIn(type)).orThrow() } }
    }

    fun toggleFavorite() {
        if (!container.session.isLoggedInNow) {
            _events.trySend(VenueEvent.NeedLogin)
            return
        }
        if (favoriteJob?.isActive == true) return
        val target = !_favorite.value
        _favorite.value = target
        favoriteJob = viewModelScope.launch {
            val r = safeApi {
                if (target) api.addFavorite(venueId).orThrow() else api.removeFavorite(venueId).orThrow()
            }
            when (r) {
                is ApiResult.Success -> _events.send(
                    VenueEvent.Message(if (target) R.string.venue_favorite_added else R.string.venue_favorite_removed)
                )
                is ApiResult.Error -> {
                    _favorite.value = !target
                    if (r.isAuthError()) _events.send(VenueEvent.NeedLogin)
                    else _events.send(VenueEvent.Message(errorMessage(r.code)))
                }
            }
        }
    }

    // ---------------- tabs ----------------

    fun ensureTab(tab: String) {
        when (tab) {
            TAB_MENU -> if (_menu.value == null) loadMenu()
            TAB_SESSIONS -> if (_sessions.value == null) selectDate(null)
            TAB_COURSES -> if (_courses.value == null) loadCourses()
            TAB_REVIEWS -> if (_reviews.value == null) loadReviews()
        }
    }

    fun loadMenu() {
        viewModelScope.launch {
            _menu.value = Load.Loading
            _menu.value = safeApi { api.menu(venueId) }.toLoad()
        }
    }

    fun loadCourses() {
        viewModelScope.launch {
            _courses.value = Load.Loading
            _courses.value = safeApi { api.courses(venueId) }.toLoad()
        }
    }

    fun selectDate(date: String?) {
        sessionsJob?.cancel()
        val current = _sessions.value
        val hasContent = current?.load is Load.Content
        _sessions.value = (current ?: SessionsUi()).copy(
            selectedDate = date,
            load = if (hasContent) current!!.load else Load.Loading,
            refreshing = hasContent,
        )
        sessionsJob = viewModelScope.launch {
            when (val r = safeApi { api.sessions(venueId, date) }) {
                is ApiResult.Success -> _sessions.value = SessionsUi(Load.Content(r.data), r.data.date.ifEmpty { date }, false)
                is ApiResult.Error -> if (hasContent) {
                    _sessions.update { it?.copy(refreshing = false, selectedDate = current?.selectedDate) }
                    _events.send(VenueEvent.Message(errorMessage(r.code)))
                } else {
                    _sessions.value = SessionsUi(Load.Error(r.code), date, false)
                }
            }
        }
    }

    fun retrySessions() = selectDate(_sessions.value?.selectedDate)

    fun loadReviews() {
        viewModelScope.launch {
            if (_reviews.value?.load !is Load.Content) _reviews.value = ReviewsUi(load = Load.Loading)
            when (val r = safeApi { api.reviews(venueId, REVIEWS_PAGE, 0) }) {
                is ApiResult.Success -> _reviews.value = ReviewsUi(
                    load = Load.Content(r.data),
                    items = r.data.items,
                    total = maxOf(r.data.total, r.data.items.size),
                )
                is ApiResult.Error -> if (_reviews.value?.load !is Load.Content) {
                    _reviews.value = ReviewsUi(load = Load.Error(r.code))
                }
            }
        }
    }

    fun loadMoreReviews() {
        val cur = _reviews.value ?: return
        if (!cur.canLoadMore) return
        _reviews.value = cur.copy(loadingMore = true, moreError = false)
        viewModelScope.launch {
            when (val r = safeApi { api.reviews(venueId, REVIEWS_PAGE, cur.items.size) }) {
                is ApiResult.Success -> _reviews.update { s ->
                    val s0 = s ?: return@update s
                    val known = s0.items.mapTo(HashSet()) { it.id }
                    val merged = s0.items + r.data.items.filter { it.id !in known }
                    s0.copy(
                        items = merged,
                        // An empty page means the server has nothing more, whatever `total` says.
                        total = if (r.data.items.isEmpty()) merged.size else maxOf(r.data.total, merged.size),
                        loadingMore = false,
                    )
                }
                is ApiResult.Error -> _reviews.update { it?.copy(loadingMore = false, moreError = true) }
            }
        }
    }

    // ---------------- review write ----------------

    fun resetReviewSubmit() {
        _reviewSubmit.value = SubmitState.Idle
    }

    /**
     * Create (or edit when [isEdit]) the user's review. [photos] are picker Uris read here off the
     * main thread; [clearPhotos] drops the old photos on edit when no new ones are picked.
     */
    fun submitReview(context: Context, isEdit: Boolean, rating: Int, text: String, photos: List<Uri>, clearPhotos: Boolean) {
        if (_reviewSubmit.value == SubmitState.Sending) return
        if (rating !in 1..5) {
            _reviewSubmit.value = SubmitState.Failed(R.string.venue_review_rating_required)
            return
        }
        val appContext = context.applicationContext
        _reviewSubmit.value = SubmitState.Sending
        viewModelScope.launch {
            val parts: List<MultipartBody.Part>? = withContext(Dispatchers.IO) {
                val list = photos.take(MAX_REVIEW_PHOTOS).map { Multipart.image(appContext, Multipart.REVIEW_PHOTOS, it) }
                if (list.any { it == null }) null else list.filterNotNull()
            }
            if (parts == null) {
                _reviewSubmit.value = SubmitState.Failed(R.string.venue_err_photo_read)
                return@launch
            }
            val trimmed = text.trim()
            val r = safeApi {
                if (isEdit) {
                    api.updateMyReview(
                        venueId,
                        rating = Multipart.text(rating.toString()),
                        // Always send text on edit so the user can clear it.
                        text = Multipart.text(trimmed),
                        clearPhotos = if (clearPhotos && parts.isEmpty()) Multipart.text("true") else null,
                        photos = parts,
                    )
                } else {
                    api.createReview(
                        venueId,
                        rating = Multipart.text(rating.toString()),
                        text = Multipart.textOrNull(trimmed),
                        photos = parts,
                    )
                }
            }
            when (r) {
                is ApiResult.Success -> {
                    _reviewSubmit.value = SubmitState.Done
                    _events.send(VenueEvent.Message(if (isEdit) R.string.venue_review_updated else R.string.venue_review_sent))
                    loadReviews()
                    loadDetail(showLoading = false)
                }
                is ApiResult.Error -> {
                    if (r.isAuthError()) {
                        _reviewSubmit.value = SubmitState.Idle
                        _events.send(VenueEvent.NeedLogin)
                    } else {
                        _reviewSubmit.value = SubmitState.Failed(errorMessage(r.code, r.httpStatus))
                        if (r.code == "already_reviewed") loadReviews()
                    }
                }
            }
        }
    }

    fun deleteReview() {
        if (_reviewSubmit.value == SubmitState.Sending) return
        _reviewSubmit.value = SubmitState.Sending
        viewModelScope.launch {
            when (val r = safeApi { api.deleteMyReview(venueId).orThrow() }) {
                is ApiResult.Success -> {
                    _reviewSubmit.value = SubmitState.Done
                    _events.send(VenueEvent.Message(R.string.venue_review_deleted))
                    loadReviews()
                    loadDetail(showLoading = false)
                }
                is ApiResult.Error -> {
                    if (r.isAuthError()) {
                        _reviewSubmit.value = SubmitState.Idle
                        _events.send(VenueEvent.NeedLogin)
                    } else {
                        _reviewSubmit.value = SubmitState.Failed(errorMessage(r.code, r.httpStatus))
                    }
                }
            }
        }
    }

    // ---------------- enroll ----------------

    fun prepareEnroll() {
        _enrollSubmit.value = SubmitState.Idle
        if (!container.session.isLoggedInNow || _enrollPrefill.value.phone.isNotEmpty()) return
        viewModelScope.launch {
            (safeApi { api.me() } as? ApiResult.Success)?.data?.let { me ->
                _enrollPrefill.value = EnrollPrefill(name = me.name.orEmpty(), phone = me.phone)
            }
        }
    }

    fun enroll(courseId: Int, name: String, phone: String, note: String) {
        if (_enrollSubmit.value == SubmitState.Sending) return
        _enrollSubmit.value = SubmitState.Sending
        viewModelScope.launch {
            val r = safeApi { api.enroll(courseId, EnrollIn(name.trim(), phone.trim(), note.trim().ifEmpty { null })) }
            _enrollSubmit.value = when (r) {
                is ApiResult.Success -> SubmitState.Done
                is ApiResult.Error -> SubmitState.Failed(errorMessage(r.code, r.httpStatus))
            }
        }
    }

    fun resetEnroll() {
        _enrollSubmit.value = SubmitState.Idle
    }
}

private fun <T> ApiResult<T>.toLoad(): Load<T> = when (this) {
    is ApiResult.Success -> Load.Content(data)
    is ApiResult.Error -> Load.Error(code)
}

private fun ApiResult.Error.isAuthError() =
    code == "auth_required" || code == "not_authenticated" || code == "invalid_token" || httpStatus == 401

/** Localized message for a server error code. */
@StringRes
internal fun errorMessage(code: String, httpStatus: Int? = null): Int = when (code) {
    "network" -> R.string.venue_err_network
    "not_found" -> R.string.venue_err_not_found
    "already_reviewed" -> R.string.venue_err_already_reviewed
    "photo_too_large", "file_too_large" -> R.string.venue_err_photo_too_large
    "invalid_photo", "invalid_image" -> R.string.venue_err_invalid_photo
    "too_many_photos" -> R.string.venue_err_too_many_photos
    "validation_error" -> R.string.venue_err_validation
    else -> when (httpStatus) {
        413 -> R.string.venue_err_photo_too_large
        422 -> R.string.venue_err_validation
        else -> R.string.venue_err_generic
    }
}
