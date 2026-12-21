package com.nauka.yonimda.data.api.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OtpRequestIn(val phone: String)

@Serializable
data class OtpRequestOut(
    val sent: Boolean = false,
    @SerialName("resend_after") val resendAfter: Int = 60,
    /** Only on dev servers: the 5-digit code (auto-fill in debug builds). */
    @SerialName("dev_code") val devCode: String? = null,
)

@Serializable
data class OtpVerifyIn(
    val phone: String,
    val code: String,
)

@Serializable
data class LoginOut(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    val user: UserOut = UserOut(),
    @SerialName("is_new") val isNew: Boolean = false,
)

@Serializable
data class RefreshIn(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class TokensOut(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
)
