package com.nauka.yonimda.feature.student

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.Multipart
import com.nauka.yonimda.data.api.model.QrOut
import com.nauka.yonimda.data.api.model.StudentOut
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

sealed interface StudentUi {
    data object Loading : StudentUi
    data object Guest : StudentUi
    data class Error(val code: String) : StudentUi
    /** No application yet, or re-submitting after a rejection. */
    data object Form : StudentUi
    data class Pending(val student: StudentOut) : StudentUi
    data class Rejected(val student: StudentOut) : StudentUi
    data class Verified(val student: StudentOut) : StudentUi
}

data class StudentForm(
    val fullName: String = "",
    val university: String = "",
    val courseYear: Int = 1,
    val photo: Uri? = null,
    val submitting: Boolean = false,
    /** Show "required" hints after the first submit attempt. */
    val showErrors: Boolean = false,
    /** API / local error code of the last submit. */
    val error: String? = null,
) {
    val nameValid get() = fullName.trim().length >= 2
    val universityValid get() = university.trim().length >= 2
    val isValid get() = nameValid && universityValid && photo != null
}

data class QrState(
    val qr: QrOut? = null,
    /** [SystemClock.elapsedRealtime] when [qr] arrived; with `refresh_in_seconds` gives the countdown. */
    val receivedAt: Long = 0L,
    val loading: Boolean = false,
    val error: String? = null,
) {
    fun secondsLeft(nowElapsed: Long): Int {
        val q = qr ?: return 0
        return (q.refreshInSeconds - ((nowElapsed - receivedAt) / 1000L).toInt()).coerceAtLeast(0)
    }
}

data class DiscountsState(
    val loading: Boolean = true,
    val items: List<VenueCard> = emptyList(),
    val error: String? = null,
    /** From the nearest discount venue: percent, note ("tushlik menyusiga"), hours ("11:00–16:00"). */
    val percent: Int? = null,
    val note: String? = null,
    val hours: String? = null,
)

class StudentViewModel(
    private val container: AppContainer,
    private val appContext: Context,
) : ViewModel() {

    private val _ui = MutableStateFlow<StudentUi>(StudentUi.Loading)
    val ui: StateFlow<StudentUi> = _ui.asStateFlow()

    private val _form = MutableStateFlow(StudentForm())
    val form: StateFlow<StudentForm> = _form.asStateFlow()

    private val _qr = MutableStateFlow(QrState())
    val qr: StateFlow<QrState> = _qr.asStateFlow()

    private val _discounts = MutableStateFlow(DiscountsState())
    val discounts: StateFlow<DiscountsState> = _discounts.asStateFlow()

    private var loadJob: Job? = null
    private var discountsLoaded = false

    /** Loads the application status. [silent] keeps the current screen while reloading. */
    fun load(silent: Boolean = false) {
        if (!container.session.isLoggedInNow) {
            loadJob?.cancel()
            _ui.value = StudentUi.Guest
            return
        }
        // Don't throw away a half-filled form on resume.
        if (silent && _ui.value is StudentUi.Form) return
        loadJob?.cancel()
        val current = _ui.value
        if (!silent || current is StudentUi.Guest || current is StudentUi.Error) _ui.value = StudentUi.Loading
        loadJob = viewModelScope.launch {
            when (val r = safeApi { container.api.student() }) {
                is ApiResult.Success -> applyStudent(r.data)
                is ApiResult.Error -> when {
                    r.code == ApiErrors.NOT_FOUND || r.httpStatus == 404 -> _ui.value = StudentUi.Form
                    r.code == ApiErrors.AUTH_REQUIRED || r.httpStatus == 401 -> _ui.value = StudentUi.Guest
                    _ui.value !is StudentUi.Loading -> Unit // silent refresh failed: keep what we show
                    else -> _ui.value = StudentUi.Error(r.code)
                }
            }
        }
    }

    private fun applyStudent(s: StudentOut) {
        _ui.value = when (s.status) {
            StudentOut.STATUS_VERIFIED -> StudentUi.Verified(s)
            StudentOut.STATUS_REJECTED -> StudentUi.Rejected(s)
            else -> StudentUi.Pending(s)
        }
        if (s.status == StudentOut.STATUS_VERIFIED && !discountsLoaded) loadDiscounts()
    }

    fun resubmit() {
        val s = (_ui.value as? StudentUi.Rejected)?.student
        if (s != null) {
            _form.value = StudentForm(
                fullName = s.fullName,
                university = s.university,
                courseYear = (s.courseYear ?: 1).coerceIn(1, 6),
            )
        }
        _ui.value = StudentUi.Form
    }

    // ---------------- form ----------------

    fun setName(v: String) = _form.update { it.copy(fullName = v.take(128), error = null) }
    fun setUniversity(v: String) = _form.update { it.copy(university = v.take(128), error = null) }
    fun setCourse(v: Int) = _form.update { it.copy(courseYear = v, error = null) }
    fun setPhoto(uri: Uri?) {
        if (uri != null) _form.update { it.copy(photo = uri, error = null) }
    }

    fun submit() {
        val f = _form.value
        if (f.submitting) return
        if (!f.isValid) {
            _form.update { it.copy(showErrors = true) }
            return
        }
        val photo = f.photo ?: return
        _form.update { it.copy(submitting = true, showErrors = true, error = null) }
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { compressPhoto(appContext, photo) }.getOrNull() }
            if (bytes == null) {
                _form.update { it.copy(submitting = false, error = ERR_INVALID_PHOTO) }
                return@launch
            }
            val r = safeApi {
                container.api.submitStudent(
                    fullName = Multipart.text(f.fullName.trim()),
                    university = Multipart.text(f.university.trim()),
                    courseYear = Multipart.text(f.courseYear.toString()),
                    cardPhoto = Multipart.image(Multipart.STUDENT_CARD, bytes, "student_card.jpg", "image/jpeg"),
                )
            }
            when (r) {
                is ApiResult.Success -> {
                    _form.value = StudentForm()
                    applyStudent(r.data)
                }
                is ApiResult.Error -> {
                    if (r.code == ApiErrors.AUTH_REQUIRED || r.httpStatus == 401) {
                        _form.update { it.copy(submitting = false) }
                        _ui.value = StudentUi.Guest
                    } else {
                        _form.update { it.copy(submitting = false, error = r.code) }
                    }
                }
            }
        }
    }

    // ---------------- verified: QR + discounts ----------------

    /**
     * Fetches the QR and fetches it again when `refresh_in_seconds` runs out. Run it only
     * while the verified card is visible (cancel the calling coroutine to stop).
     */
    suspend fun runQrLoop() {
        while (true) {
            _qr.update { it.copy(loading = true) }
            when (val r = safeApi { container.api.studentQr() }) {
                is ApiResult.Success -> {
                    _qr.value = QrState(qr = r.data, receivedAt = SystemClock.elapsedRealtime())
                    delay(r.data.refreshInSeconds.coerceAtLeast(MIN_REFRESH_S) * 1000L)
                }
                is ApiResult.Error -> {
                    if (r.code == "student_not_verified" || r.httpStatus == 401 || r.httpStatus == 403) {
                        _qr.value = QrState()
                        load(silent = false)
                        return
                    }
                    // Keep showing the previous code (it may still be valid) and retry soon.
                    _qr.update { it.copy(loading = false, error = r.code) }
                    delay(RETRY_MS)
                }
            }
        }
    }

    fun loadDiscounts() {
        discountsLoaded = true
        _discounts.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val p = container.location.current()
            when (val r = safeApi { container.api.studentDiscounts(lat = p?.lat, lng = p?.lng) }) {
                is ApiResult.Success -> {
                    val items = r.data
                    val first = items.firstOrNull()
                    _discounts.value = DiscountsState(
                        loading = false,
                        items = items,
                        percent = first?.discountPercent?.takeIf { it > 0 },
                        // Offer-only venues have no percent: the offer text is the note.
                        note = first?.extra?.takeIf { it.isNotBlank() }
                            ?: first?.studentOffer?.takeIf { it.isNotBlank() && (first.discountPercent ?: 0) <= 0 },
                    )
                    if (first != null) {
                        val detail = safeApi { container.api.venue(first.id, p?.lat, p?.lng) }
                        if (detail is ApiResult.Success) {
                            val d = detail.data.discount
                            _discounts.update {
                                it.copy(
                                    percent = d?.percent?.takeIf { p -> p > 0 } ?: it.percent,
                                    note = d?.note?.takeIf { n -> n.isNotBlank() } ?: it.note,
                                    hours = d?.hours?.takeIf { h -> h.isNotBlank() }?.replace('-', '–'),
                                )
                            }
                        }
                    }
                }
                is ApiResult.Error -> _discounts.update { it.copy(loading = false, error = r.code) }
            }
        }
    }

    companion object {
        const val ERR_INVALID_PHOTO = "invalid_photo"
        private const val MIN_REFRESH_S = 5
        private const val RETRY_MS = 10_000L
        private const val MAX_SIDE = 2048
    }

    /** Downscales the picked photo to ≤ [MAX_SIDE] px, applies EXIF rotation, encodes JPEG 85. */
    private fun compressPhoto(context: Context, uri: Uri): ByteArray? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val rotation = runCatching {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }.getOrNull() ?: 0f
        val scale = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        if (rotation != 0f || scale < 1f) {
            val m = Matrix().apply {
                if (scale < 1f) postScale(scale, scale)
                if (rotation != 0f) postRotate(rotation)
            }
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (out !== bmp) bmp.recycle()
            bmp = out
        }
        return ByteArrayOutputStream().use { os ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, os)
            bmp.recycle()
            os.toByteArray()
        }
    }
}
