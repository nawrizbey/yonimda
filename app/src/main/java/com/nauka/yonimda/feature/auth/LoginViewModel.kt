package com.nauka.yonimda.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.MePatch
import com.nauka.yonimda.data.api.model.OtpRequestIn
import com.nauka.yonimda.data.api.model.OtpVerifyIn
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LoginStep { Phone, Code, Name }

data class LoginUiState(
    val step: LoginStep = LoginStep.Phone,
    /** National number without the +998 prefix, digits only (max 9). */
    val phoneDigits: String = "",
    val code: String = "",
    val name: String = "",
    val loading: Boolean = false,
    /** Server / client error code (see [authErrorRes]). */
    val error: String? = null,
    /** Seconds until "resend" is enabled again. */
    val resendSeconds: Int = 0,
    /** Code returned by dev servers; shown only in debug builds. */
    val devCode: String? = null,
    /** One-shot flag: a new code was sent from the Code step. */
    val codeResent: Boolean = false,
    /** Login finished: the screen calls onLoggedIn. */
    val done: Boolean = false,
) {
    val fullPhone: String get() = PHONE_PREFIX + phoneDigits
    val phoneComplete: Boolean get() = phoneDigits.length == PHONE_DIGITS
    val codeComplete: Boolean get() = code.length == CODE_LENGTH
}

const val PHONE_PREFIX = "+998"
const val PHONE_DIGITS = 9
const val CODE_LENGTH = 5

class LoginViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private var timerJob: Job? = null
    /** Phone the current code was sent to (to reuse it when the user goes back and forth). */
    private var codeSentTo: String? = null

    fun onPhoneChange(input: String) {
        val digits = input.filter { it.isDigit() }.take(PHONE_DIGITS)
        _state.update { it.copy(phoneDigits = digits, error = null) }
    }

    fun requestCode() {
        val s = _state.value
        if (s.loading) return
        if (!s.phoneComplete) {
            _state.update { it.copy(error = "invalid_phone") }
            return
        }
        // Code already sent to this number and still waiting: just go back to the code step.
        if (codeSentTo == s.fullPhone && s.resendSeconds > 0) {
            _state.update { it.copy(step = LoginStep.Code, error = null) }
            return
        }
        sendCode(fromCodeStep = false)
    }

    fun resend() {
        val s = _state.value
        if (s.loading || s.resendSeconds > 0) return
        sendCode(fromCodeStep = true)
    }

    private fun sendCode(fromCodeStep: Boolean) {
        val phone = _state.value.fullPhone
        _state.update { it.copy(loading = true, error = null, codeResent = false) }
        viewModelScope.launch {
            when (val r = safeApi { container.api.otpRequest(OtpRequestIn(phone)) }) {
                is ApiResult.Success -> {
                    codeSentTo = phone
                    _state.update {
                        it.copy(
                            loading = false,
                            step = LoginStep.Code,
                            code = "",
                            devCode = r.data.devCode,
                            codeResent = fromCodeStep,
                        )
                    }
                    startTimer(r.data.resendAfter.coerceAtLeast(1))
                }
                is ApiResult.Error -> {
                    val sameNumber = codeSentTo == phone
                    _state.update {
                        it.copy(
                            loading = false,
                            error = r.code,
                            // A code for this number was already sent recently: let the user type it.
                            step = if (r.code == "too_many_requests" && sameNumber) LoginStep.Code else it.step,
                        )
                    }
                }
            }
        }
    }

    private fun startTimer(seconds: Int) {
        timerJob?.cancel()
        _state.update { it.copy(resendSeconds = seconds) }
        timerJob = viewModelScope.launch {
            while (_state.value.resendSeconds > 0) {
                delay(1000)
                _state.update { it.copy(resendSeconds = (it.resendSeconds - 1).coerceAtLeast(0)) }
            }
        }
    }

    fun consumeCodeResent() = _state.update { it.copy(codeResent = false) }

    fun onCodeChange(input: String) {
        val code = input.filter { it.isDigit() }.take(CODE_LENGTH)
        val prev = _state.value.code
        _state.update { it.copy(code = code, error = if (code != prev) null else it.error) }
        if (code.length == CODE_LENGTH && prev.length < CODE_LENGTH) verify()
    }

    fun fillDevCode() {
        val dev = _state.value.devCode ?: return
        onCodeChange(dev)
    }

    fun changePhone() = _state.update { it.copy(step = LoginStep.Phone, code = "", error = null) }

    fun verify() {
        val s = _state.value
        if (s.loading || !s.codeComplete) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val r = safeApi { container.api.otpVerify(OtpVerifyIn(s.fullPhone, s.code)) }) {
                is ApiResult.Success -> {
                    val out = r.data
                    container.session.saveTokens(out.accessToken, out.refreshToken, out.user.id)
                    out.user.city?.slug?.takeIf { it.isNotBlank() }?.let { container.session.setCity(it) }
                    timerJob?.cancel()
                    if (out.isNew && out.user.name.isNullOrBlank()) {
                        _state.update { it.copy(loading = false, step = LoginStep.Name) }
                    } else {
                        finish()
                    }
                }
                is ApiResult.Error -> _state.update {
                    it.copy(
                        loading = false,
                        error = r.code,
                        // Expired / exhausted codes need a new one right away.
                        resendSeconds = if (r.code == "code_expired" || r.code == "too_many_attempts") 0 else it.resendSeconds,
                    )
                }
            }
        }
    }

    fun onNameChange(input: String) = _state.update { it.copy(name = input.take(128), error = null) }

    fun saveName() {
        val s = _state.value
        val name = s.name.trim()
        if (s.loading) return
        if (name.isEmpty()) {
            skipName()
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val r = safeApi { container.api.patchMe(MePatch(name = name)) }) {
                is ApiResult.Success -> finish()
                is ApiResult.Error -> _state.update { it.copy(loading = false, error = r.code) }
            }
        }
    }

    fun skipName() {
        if (_state.value.loading) return
        viewModelScope.launch { finish() }
    }

    /**
     * Marks onboarding done only now (not when leaving the onboarding screen): the NavHost
     * picks its start destination from that flag, and flipping it earlier could reset the
     * back stack while this screen is still needed.
     */
    private suspend fun finish() {
        container.session.setOnboardingDone(true)
        _state.update { it.copy(loading = false, done = true) }
    }
}
