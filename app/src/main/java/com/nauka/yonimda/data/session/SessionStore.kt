package com.nauka.yonimda.data.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException

private val Context.yonimdaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "yonimda_session",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class SessionState(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val userId: Int? = null,
    val lang: String = SessionStore.DEFAULT_LANG,
    val citySlug: String = SessionStore.DEFAULT_CITY,
    val onboardingDone: Boolean = false,
) {
    val isLoggedIn: Boolean get() = !accessToken.isNullOrEmpty()
}

/**
 * Persistent session (DataStore Preferences) with an in-memory snapshot for OkHttp
 * interceptors. Create once (AppContainer); the first read blocks briefly at startup.
 */
class SessionStore(context: Context) {

    private val dataStore = context.applicationContext.yonimdaDataStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state: MutableStateFlow<SessionState>

    init {
        val initial = runBlocking(Dispatchers.IO) {
            runCatching { dataStore.data.first() }.getOrDefault(emptyPreferences()).toState()
        }
        _state = MutableStateFlow(initial)
        scope.launch {
            dataStore.data
                .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
                .collect { prefs -> _state.value = prefs.toState() }
        }
    }

    // ---- flows ----
    val state: StateFlow<SessionState> = _state.asStateFlow()
    val isLoggedIn: Flow<Boolean> = _state.map { it.isLoggedIn }.distinctUntilChanged()
    val onboardingDone: Flow<Boolean> = _state.map { it.onboardingDone }.distinctUntilChanged()
    val langFlow: Flow<String> = _state.map { it.lang }.distinctUntilChanged()
    val citySlugFlow: Flow<String> = _state.map { it.citySlug }.distinctUntilChanged()
    val userIdFlow: Flow<Int?> = _state.map { it.userId }.distinctUntilChanged()

    // ---- synchronous snapshots (interceptors, attachBaseContext) ----
    val accessToken: String? get() = _state.value.accessToken
    val refreshToken: String? get() = _state.value.refreshToken
    val userId: Int? get() = _state.value.userId
    val lang: String get() = _state.value.lang
    val citySlug: String get() = _state.value.citySlug
    val isLoggedInNow: Boolean get() = _state.value.isLoggedIn
    val isOnboardingDoneNow: Boolean get() = _state.value.onboardingDone

    // ---- writes (memory snapshot updated immediately, then persisted) ----

    suspend fun saveTokens(access: String, refresh: String, userId: Int? = null) {
        _state.update { it.copy(accessToken = access, refreshToken = refresh, userId = userId ?: it.userId) }
        dataStore.edit { p ->
            p[KEY_ACCESS] = access
            p[KEY_REFRESH] = refresh
            if (userId != null) p[KEY_USER_ID] = userId
        }
    }

    suspend fun clearAuth() {
        _state.update { it.copy(accessToken = null, refreshToken = null, userId = null) }
        dataStore.edit { p ->
            p.remove(KEY_ACCESS)
            p.remove(KEY_REFRESH)
            p.remove(KEY_USER_ID)
        }
    }

    /** [lang] = "uz" | "ru" | "en"; anything else falls back to "uz". */
    suspend fun setLang(lang: String) {
        val l = lang.takeIf { it in SUPPORTED_LANGS } ?: DEFAULT_LANG
        _state.update { it.copy(lang = l) }
        dataStore.edit { it[KEY_LANG] = l }
    }

    suspend fun setCity(slug: String) {
        _state.update { it.copy(citySlug = slug) }
        dataStore.edit { it[KEY_CITY] = slug }
    }

    suspend fun setOnboardingDone(done: Boolean = true) {
        _state.update { it.copy(onboardingDone = done) }
        dataStore.edit { it[KEY_ONBOARDING] = done }
    }

    /** Blocking variants for OkHttp's Authenticator thread. */
    internal fun saveTokensBlocking(access: String, refresh: String) = runBlocking { saveTokens(access, refresh) }
    internal fun clearAuthBlocking() = runBlocking { clearAuth() }

    private fun Preferences.toState() = SessionState(
        accessToken = this[KEY_ACCESS],
        refreshToken = this[KEY_REFRESH],
        userId = this[KEY_USER_ID],
        lang = this[KEY_LANG]?.takeIf { it in SUPPORTED_LANGS } ?: DEFAULT_LANG,
        citySlug = this[KEY_CITY] ?: DEFAULT_CITY,
        onboardingDone = this[KEY_ONBOARDING] ?: false,
    )

    companion object {
        const val DEFAULT_LANG = "uz"
        const val DEFAULT_CITY = "urganch"
        val SUPPORTED_LANGS = listOf("uz", "ru", "en")

        private val KEY_ACCESS = stringPreferencesKey("access_token")
        private val KEY_REFRESH = stringPreferencesKey("refresh_token")
        private val KEY_USER_ID = intPreferencesKey("user_id")
        private val KEY_LANG = stringPreferencesKey("lang")
        private val KEY_CITY = stringPreferencesKey("city_slug")
        private val KEY_ONBOARDING = booleanPreferencesKey("onboarding_done")
    }
}
