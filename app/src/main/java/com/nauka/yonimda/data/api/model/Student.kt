package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StudentOut(
    @SerialName("full_name") val fullName: String = "",
    val university: String = "",
    @SerialName("course_year") val courseYear: Int? = null,
    /** [STATUS_PENDING] | [STATUS_VERIFIED] | [STATUS_REJECTED] */
    val status: String = "",
    @SerialName("reject_reason") val rejectReason: String? = null,
) {
    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_VERIFIED = "verified"
        const val STATUS_REJECTED = "rejected"
    }
}

/** Rotating student QR. Render [token] as the QR; show [code] ("YON · 4821") as text. */
@Serializable
data class QrOut(
    val token: String = "",
    val code: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
    @SerialName("refresh_in_seconds") val refreshInSeconds: Int = 0,
    @SerialName("full_name") val fullName: String = "",
    val university: String = "",
    @SerialName("course_year") val courseYear: Int? = null,
)
