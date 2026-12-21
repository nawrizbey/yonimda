package com.nauka.yonimda.feature.business

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.ScanIn
import com.nauka.yonimda.data.api.model.ScanOut
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ScanError { InvalidToken, Expired, Used, NotVerified, Other }

sealed interface ScanPhase {
    /** Camera is looking for a QR. */
    data object Scanning : ScanPhase
    data object Checking : ScanPhase
    data class Valid(val result: ScanOut) : ScanPhase
    data class Failed(val error: ScanError) : ScanPhase
}

data class ScanUiState(
    val venues: VenuesState = VenuesState.Loading,
    val selectedId: Int? = null,
    val phase: ScanPhase = ScanPhase.Scanning,
) {
    val selectedName: String?
        get() = (venues as? VenuesState.Ready)?.venues?.firstOrNull { it.venue.id == selectedId }?.venue?.name
}

class ScanViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /** Last token we sent and when the user resumed scanning; the same QR is ignored for a while. */
    private var lastToken: String? = null
    private var resumedAt = 0L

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
                        val keep = BusinessSelection.venueId
                        val id = list.firstOrNull { it.venue.id == keep }?.venue?.id ?: list.first().venue.id
                        BusinessSelection.venueId = id
                        _state.update { it.copy(venues = VenuesState.Ready(list), selectedId = id) }
                    }
                }
                is ApiResult.Error -> _state.update {
                    it.copy(venues = ownerErrorState(r.code, r.httpStatus) ?: VenuesState.Error(r.code))
                }
            }
        }
    }

    fun selectVenue(id: Int) {
        BusinessSelection.venueId = id
        _state.update { it.copy(selectedId = id) }
    }

    /** Called from the camera analyzer (main thread). One QR → one request. */
    fun onQrDetected(value: String) {
        val s = _state.value
        val venueId = s.selectedId ?: return
        if (s.phase != ScanPhase.Scanning || value.isBlank()) return
        if (value == lastToken && SystemClock.elapsedRealtime() - resumedAt < SAME_TOKEN_PAUSE_MS) return
        lastToken = value
        _state.update { it.copy(phase = ScanPhase.Checking) }
        viewModelScope.launch {
            val phase = when (val r = safeApi { container.api.businessScan(venueId, ScanIn(value)) }) {
                is ApiResult.Success ->
                    if (r.data.valid) ScanPhase.Valid(r.data) else ScanPhase.Failed(ScanError.InvalidToken)
                is ApiResult.Error -> {
                    val st = ownerErrorState(r.code, r.httpStatus)
                    if (st != null && r.code != "student_not_verified") {
                        _state.update { it.copy(venues = st, phase = ScanPhase.Scanning) }
                        return@launch
                    }
                    when (r.code) {
                        "invalid_token" -> ScanPhase.Failed(ScanError.InvalidToken)
                        "token_expired" -> ScanPhase.Failed(ScanError.Expired)
                        "token_used" -> ScanPhase.Failed(ScanError.Used) // 409: already redeemed
                        "student_not_verified" -> ScanPhase.Failed(ScanError.NotVerified)
                        else -> if (r.httpStatus == 409) ScanPhase.Failed(ScanError.Used) else {
                            lastToken = null // network etc.: allow the same QR again right away
                            ScanPhase.Failed(ScanError.Other)
                        }
                    }
                }
            }
            _state.update { it.copy(phase = phase) }
        }
    }

    fun scanAgain() {
        resumedAt = SystemClock.elapsedRealtime()
        _state.update { it.copy(phase = ScanPhase.Scanning) }
    }

    private companion object {
        const val SAME_TOKEN_PAUSE_MS = 4_000L
    }
}
