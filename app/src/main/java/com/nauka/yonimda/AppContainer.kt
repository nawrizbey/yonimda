package com.nauka.yonimda

import android.app.Activity
import android.app.Application
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.nauka.yonimda.data.api.YonimdaApi
import com.nauka.yonimda.data.api.createApi
import com.nauka.yonimda.data.api.createJson
import com.nauka.yonimda.data.api.createOkHttp
import com.nauka.yonimda.data.location.LocationProvider
import com.nauka.yonimda.data.session.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

class AppContainer(private val app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val json: Json = createJson()
    val session: SessionStore = SessionStore(app)
    val okHttp: OkHttpClient = createOkHttp(session, BuildConfig.API_BASE_URL, BuildConfig.DEBUG)
    val api: YonimdaApi = createApi(okHttp, json, BuildConfig.API_BASE_URL)
    val location: LocationProvider = LocationProvider(app)

    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(app)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttp })) }
            .build()
    }

    /** Change UI + API language and restart the activity so resources reload. */
    fun setLanguage(activity: Activity?, lang: String) {
        AppLocale.save(app, lang)
        appScope.launch { session.setLang(lang) }
        activity?.recreate()
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
