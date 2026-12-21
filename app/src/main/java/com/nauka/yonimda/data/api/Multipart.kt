package com.nauka.yonimda.data.api

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/** Helpers to build multipart parts for [YonimdaApi.createReview] / [YonimdaApi.submitStudent]. */
object Multipart {
    private val TEXT = "text/plain; charset=utf-8".toMediaType()

    fun text(value: String): RequestBody = value.toRequestBody(TEXT)

    fun textOrNull(value: String?): RequestBody? = value?.takeIf { it.isNotBlank() }?.let(::text)

    fun image(name: String, bytes: ByteArray, fileName: String = "photo.jpg", mime: String = "image/jpeg"): MultipartBody.Part =
        MultipartBody.Part.createFormData(name, fileName, bytes.toRequestBody(mime.toMediaTypeOrNull()))

    /**
     * Reads a content Uri (photo picker / camera) into a part. Call off the main thread.
     * Returns null when the Uri can't be read.
     */
    fun image(context: Context, name: String, uri: Uri): MultipartBody.Part? {
        val resolver = context.contentResolver
        val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return null
        val mime = resolver.getType(uri) ?: "image/jpeg"
        val fileName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: ("photo." + (mime.substringAfter('/', "jpg")))
        return image(name, bytes, fileName, mime)
    }

    /** Part names expected by the backend. */
    const val REVIEW_PHOTOS = "photos"
    const val STUDENT_CARD = "card_photo"
}
