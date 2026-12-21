package com.nauka.yonimda.data.api

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.HttpException
import java.io.IOException

sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>

    /**
     * [code]: server `detail` code (`not_found`, `auth_required`, `invalid_code`, ...),
     * `validation_error` (422 list detail), `http_<status>` (no parsable detail),
     * `network` (IO failure), `parse` (bad JSON), `unknown`.
     */
    data class Error(val code: String, val httpStatus: Int? = null, val message: String? = null) : ApiResult<Nothing>
}

object ApiErrors {
    const val NETWORK = "network"
    const val UNKNOWN = "unknown"
    const val PARSE = "parse"
    const val VALIDATION = "validation_error"
    const val AUTH_REQUIRED = "auth_required"
    const val NOT_FOUND = "not_found"
}

private val errorJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * Runs an API call and maps failures to [ApiResult.Error]. A `Response<*>` result
 * (204 endpoints) that is not 2xx is treated like an [HttpException].
 */
suspend fun <T> safeApi(block: suspend () -> T): ApiResult<T> = try {
    val result = block()
    if (result is retrofit2.Response<*> && !result.isSuccessful) throw HttpException(result)
    ApiResult.Success(result)
} catch (e: CancellationException) {
    throw e
} catch (e: HttpException) {
    val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
    val (code, msg) = parseDetail(body)
    ApiResult.Error(code ?: "http_${e.code()}", e.code(), msg ?: e.message())
} catch (e: IOException) {
    ApiResult.Error(ApiErrors.NETWORK, message = e.message)
} catch (e: SerializationException) {
    ApiResult.Error(ApiErrors.PARSE, message = e.message)
} catch (e: Exception) {
    ApiResult.Error(ApiErrors.UNKNOWN, message = e.message)
}

/** `{"detail": "code"}` → code; `{"detail": [ {msg,...} ]}` → validation_error + first msg. */
internal fun parseDetail(body: String?): Pair<String?, String?> {
    if (body.isNullOrBlank()) return null to null
    val obj = runCatching { errorJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null to null
    return when (val d = obj["detail"]) {
        is JsonPrimitive -> d.contentOrNull to null
        is JsonArray -> {
            val first = (d.firstOrNull() as? JsonObject)?.get("msg") as? JsonPrimitive
            ApiErrors.VALIDATION to first?.contentOrNull
        }
        else -> null to null
    }
}

fun <T> ApiResult<T>.getOrNull(): T? = (this as? ApiResult.Success)?.data

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(data))
    is ApiResult.Error -> this
}

inline fun <T> ApiResult<T>.onSuccess(action: (T) -> Unit): ApiResult<T> {
    if (this is ApiResult.Success) action(data)
    return this
}

inline fun <T> ApiResult<T>.onError(action: (ApiResult.Error) -> Unit): ApiResult<T> {
    if (this is ApiResult.Error) action(this)
    return this
}

/**
 * Throws [HttpException] for a non-2xx `Response`. Optional: [safeApi] already does this for a
 * returned `Response<*>`; useful when the Response isn't the block's last expression.
 */
fun <T> retrofit2.Response<T>.orThrow(): retrofit2.Response<T> {
    if (!isSuccessful) throw HttpException(this)
    return this
}
