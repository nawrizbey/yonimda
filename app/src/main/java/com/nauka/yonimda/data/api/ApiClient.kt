package com.nauka.yonimda.data.api

import com.nauka.yonimda.data.api.model.RefreshIn
import com.nauka.yonimda.data.api.model.TokensOut
import com.nauka.yonimda.data.session.SessionStore
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

private val JSON_MEDIA = "application/json".toMediaType()

fun createJson(): Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
    encodeDefaults = true
}

/**
 * Shared OkHttp client (also used by Coil). Auth/lang headers are only added to requests
 * under [baseUrl], so image requests and third-party hosts never get the token.
 */
fun createOkHttp(session: SessionStore, baseUrl: String, debug: Boolean): OkHttpClient {
    val builder = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS) // photo uploads
        .addInterceptor(SessionInterceptor(session, baseUrl))
        .authenticator(TokenAuthenticator(session, baseUrl, debug))
    if (debug) {
        builder.addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
    }
    return builder.build()
}

fun createApi(okHttp: OkHttpClient, json: Json, baseUrl: String): YonimdaApi =
    Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(okHttp)
        .addConverterFactory(json.asConverterFactory(JSON_MEDIA))
        .build()
        .create(YonimdaApi::class.java)

/** Adds `Authorization`, `Accept-Language` and `?lang=` to API requests. */
private class SessionInterceptor(
    private val session: SessionStore,
    private val baseUrl: String,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.toString().startsWith(baseUrl)) return chain.proceed(request)

        val lang = session.lang
        val url = if (request.url.queryParameter("lang") == null) {
            request.url.newBuilder().addQueryParameter("lang", lang).build()
        } else request.url
        val b = request.newBuilder().url(url).header("Accept-Language", lang)
        val token = session.accessToken
        if (!token.isNullOrEmpty() && request.header(HEADER_AUTH) == null) {
            b.header(HEADER_AUTH, "Bearer $token")
        }
        return chain.proceed(b.build())
    }
}

/**
 * On 401 for an authenticated request: refresh tokens once (synchronized, so concurrent 401s
 * share one refresh) and retry. A rejected refresh token clears the session (→ guest);
 * network failures during refresh keep the session and just fail the request.
 */
private class TokenAuthenticator(
    private val session: SessionStore,
    baseUrl: String,
    debug: Boolean,
) : Authenticator {
    private val json = createJson()
    private val refreshUrl = baseUrl.trimEnd('/') + "/auth/refresh"
    private val lock = Any()
    private val plainClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .apply {
            if (debug) addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
        }
        .build()

    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        val sentAuth = request.header(HEADER_AUTH) ?: return null // guest request: nothing to refresh
        if (request.url.toString().startsWith(refreshUrl)) return null
        if (responseCount(response) >= 2) return null
        val sentToken = sentAuth.removePrefix("Bearer ").trim()

        synchronized(lock) {
            val current = session.accessToken
            // Another thread already refreshed (or logged in again) — retry with the new token.
            if (!current.isNullOrEmpty() && current != sentToken) {
                return request.withToken(current)
            }
            val refresh = session.refreshToken
            if (refresh.isNullOrEmpty()) {
                if (current != null) session.clearAuthBlocking()
                return null
            }
            return when (val result = doRefresh(refresh)) {
                is RefreshResult.Ok -> {
                    session.saveTokensBlocking(result.tokens.accessToken, result.tokens.refreshToken)
                    request.withToken(result.tokens.accessToken)
                }
                RefreshResult.Rejected -> {
                    session.clearAuthBlocking()
                    null
                }
                RefreshResult.Failed -> null
            }
        }
    }

    private fun doRefresh(refreshToken: String): RefreshResult {
        val body = json.encodeToString(RefreshIn.serializer(), RefreshIn(refreshToken)).toRequestBody(JSON_MEDIA)
        val req = Request.Builder().url(refreshUrl).post(body).build()
        return try {
            plainClient.newCall(req).execute().use { resp ->
                when {
                    resp.isSuccessful -> {
                        val tokens = json.decodeFromString(TokensOut.serializer(), resp.body.string())
                        if (tokens.accessToken.isEmpty()) RefreshResult.Failed else RefreshResult.Ok(tokens)
                    }
                    resp.code in 400..499 -> RefreshResult.Rejected
                    else -> RefreshResult.Failed
                }
            }
        } catch (e: IOException) {
            RefreshResult.Failed
        } catch (e: Exception) {
            RefreshResult.Failed
        }
    }

    private fun Request.withToken(token: String): Request =
        newBuilder().header(HEADER_AUTH, "Bearer $token").build()

    private fun responseCount(response: Response): Int {
        var r: Response? = response
        var n = 0
        while (r != null) { n++; r = r.priorResponse }
        return n
    }

    private sealed interface RefreshResult {
        data class Ok(val tokens: TokensOut) : RefreshResult
        data object Rejected : RefreshResult
        data object Failed : RefreshResult
    }
}

private const val HEADER_AUTH = "Authorization"
