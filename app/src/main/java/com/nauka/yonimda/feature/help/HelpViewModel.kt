package com.nauka.yonimda.feature.help

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nauka.yonimda.AppContainer
import com.nauka.yonimda.data.api.ApiResult
import com.nauka.yonimda.data.api.model.FeedbackIn
import com.nauka.yonimda.data.api.safeApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HelpUiState(
    val message: String = "",
    val contact: String = "",
    val sending: Boolean = false,
    /** Error code of the last send attempt ("network", ...). */
    val error: String? = null,
    val sent: Boolean = false,
) {
    val canSend: Boolean get() = message.isNotBlank() && !sending
}

const val HELP_MESSAGE_MAX = 4000
const val HELP_CONTACT_MAX = 128

class HelpViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(HelpUiState())
    val state: StateFlow<HelpUiState> = _state.asStateFlow()

    fun onMessageChange(v: String) = _state.update { it.copy(message = v.take(HELP_MESSAGE_MAX), error = null) }

    fun onContactChange(v: String) = _state.update { it.copy(contact = v.take(HELP_CONTACT_MAX), error = null) }

    fun send() {
        val s = _state.value
        if (!s.canSend) return
        _state.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            val body = FeedbackIn(message = s.message.trim(), contact = s.contact.trim().ifEmpty { null })
            when (val r = safeApi { container.api.feedback(body) }) {
                is ApiResult.Success -> _state.update { HelpUiState(sent = true) }
                is ApiResult.Error -> _state.update { it.copy(sending = false, error = r.code) }
            }
        }
    }

    fun writeAnother() = _state.update { HelpUiState() }
}
