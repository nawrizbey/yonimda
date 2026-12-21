package com.nauka.yonimda.data.api

import com.nauka.yonimda.data.api.model.AfishaItem
import com.nauka.yonimda.data.api.model.BudgetResult
import com.nauka.yonimda.data.api.model.BusinessRequestIn
import com.nauka.yonimda.data.api.model.BusinessRequestOut
import com.nauka.yonimda.data.api.model.BusinessVenueOut
import com.nauka.yonimda.data.api.model.CategoryCount
import com.nauka.yonimda.data.api.model.CityOut
import com.nauka.yonimda.data.api.model.CoursesOut
import com.nauka.yonimda.data.api.model.DemandOut
import com.nauka.yonimda.data.api.model.EnrollIn
import com.nauka.yonimda.data.api.model.EnrollOut
import com.nauka.yonimda.data.api.model.EventIn
import com.nauka.yonimda.data.api.model.FavoritesOut
import com.nauka.yonimda.data.api.model.FeedbackIn
import com.nauka.yonimda.data.api.model.FeedbackOut
import com.nauka.yonimda.data.api.model.HomeOut
import com.nauka.yonimda.data.api.model.LoginOut
import com.nauka.yonimda.data.api.model.MePatch
import com.nauka.yonimda.data.api.model.MenuOut
import com.nauka.yonimda.data.api.model.ModeOut
import com.nauka.yonimda.data.api.model.OtpRequestIn
import com.nauka.yonimda.data.api.model.OtpRequestOut
import com.nauka.yonimda.data.api.model.OtpVerifyIn
import com.nauka.yonimda.data.api.model.PriceCompareOut
import com.nauka.yonimda.data.api.model.QrOut
import com.nauka.yonimda.data.api.model.RefreshIn
import com.nauka.yonimda.data.api.model.ReviewOut
import com.nauka.yonimda.data.api.model.ReviewsOut
import com.nauka.yonimda.data.api.model.RouteOut
import com.nauka.yonimda.data.api.model.ScanIn
import com.nauka.yonimda.data.api.model.ScanOut
import com.nauka.yonimda.data.api.model.SearchOut
import com.nauka.yonimda.data.api.model.SessionsOut
import com.nauka.yonimda.data.api.model.StatsOut
import com.nauka.yonimda.data.api.model.StudentOut
import com.nauka.yonimda.data.api.model.SuggestionsOut
import com.nauka.yonimda.data.api.model.TokensOut
import com.nauka.yonimda.data.api.model.UserOut
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.api.model.VenueDetail
import com.nauka.yonimda.data.api.model.VenueListOut
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Yonimda backend, base URL `.../api/v1/`. Language (`lang` + `Accept-Language`) and
 * `Authorization` are added by OkHttp interceptors. `city` = city slug; null → server default
 * ("urganch"). Pass `lat/lng` from [com.nauka.yonimda.data.location.LocationProvider] when known.
 * Wrap calls in [safeApi].
 */
interface YonimdaApi {

    // ---------------- catalog ----------------

    @GET("cities")
    suspend fun cities(): List<CityOut>

    @GET("categories")
    suspend fun categories(@Query("city") city: String? = null): List<CategoryCount>

    @GET("home")
    suspend fun home(
        @Query("city") city: String? = null,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
    ): HomeOut

    /**
     * @param sort "distance" | "rating" | "price"
     * @param day "today" | "tomorrow" (cinema/theatre)
     * @param section education course section name
     */
    @GET("venues")
    suspend fun venues(
        @Query("category") category: String? = null,
        @Query("city") city: String? = null,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
        @Query("sort") sort: String? = null,
        @Query("open_now") openNow: Boolean? = null,
        @Query("discount") discount: Boolean? = null,
        @Query("free") free: Boolean? = null,
        @Query("max_distance_m") maxDistanceM: Int? = null,
        @Query("tag") tag: String? = null,
        @Query("section") section: String? = null,
        @Query("day") day: String? = null,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0,
    ): VenueListOut

    @GET("venues/{id}")
    suspend fun venue(
        @Path("id") id: Int,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
    ): VenueDetail

    /** Analytics: [EventIn.TYPE_DIRECTION] when the route is opened, [EventIn.TYPE_CALL] on call. */
    @POST("venues/{id}/events")
    suspend fun venueEvent(@Path("id") id: Int, @Body body: EventIn): Response<Unit>

    @GET("map/venues")
    suspend fun mapVenues(
        @Query("city") city: String? = null,
        @Query("category") category: String? = null,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
    ): List<VenueCard>

    /** @param date YYYY-MM-DD, null = today */
    @GET("afisha")
    suspend fun afisha(
        @Query("city") city: String? = null,
        @Query("date") date: String? = null,
    ): List<AfishaItem>

    // ---------------- search ----------------

    /** @param log true only when the user submits the query (not per keystroke). */
    @GET("search")
    suspend fun search(
        @Query("q") q: String,
        @Query("city") city: String? = null,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
        @Query("log") log: Boolean? = null,
    ): SearchOut

    @GET("search/budget")
    suspend fun searchBudget(
        @Query("q") q: String,
        @Query("city") city: String? = null,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
        @Query("radius_m") radiusM: Int? = null,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0,
    ): BudgetResult

    @GET("search/suggestions")
    suspend fun searchSuggestions(@Query("city") city: String? = null): SuggestionsOut

    // ---------------- venue tabs ----------------

    @GET("venues/{id}/menu")
    suspend fun menu(@Path("id") venueId: Int): MenuOut

    /** @param date YYYY-MM-DD, null = today */
    @GET("venues/{id}/sessions")
    suspend fun sessions(@Path("id") venueId: Int, @Query("date") date: String? = null): SessionsOut

    @GET("venues/{id}/courses")
    suspend fun courses(@Path("id") venueId: Int, @Query("section") section: String? = null): CoursesOut

    /** 201. Works for guests too (name + phone required). */
    @POST("courses/{id}/enroll")
    suspend fun enroll(@Path("id") courseId: Int, @Body body: EnrollIn): EnrollOut

    @GET("venues/{id}/reviews")
    suspend fun reviews(
        @Path("id") venueId: Int,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0,
    ): ReviewsOut

    /**
     * Auth. One review per user per venue (second → 409 `already_reviewed`, use [updateMyReview]).
     * Build parts with [Multipart.text] / [Multipart.image] (name "photos", ≤ 5).
     */
    @Multipart
    @POST("venues/{id}/reviews")
    suspend fun createReview(
        @Path("id") venueId: Int,
        @Part("rating") rating: RequestBody,
        @Part("text") text: RequestBody? = null,
        @Part photos: List<MultipartBody.Part> = emptyList(),
    ): ReviewOut

    /** Keeps old photos unless new ones are sent or `clear_photos=true`. */
    @Multipart
    @PUT("venues/{id}/reviews/mine")
    suspend fun updateMyReview(
        @Path("id") venueId: Int,
        @Part("rating") rating: RequestBody? = null,
        @Part("text") text: RequestBody? = null,
        @Part("clear_photos") clearPhotos: RequestBody? = null,
        @Part photos: List<MultipartBody.Part> = emptyList(),
    ): ReviewOut

    @DELETE("venues/{id}/reviews/mine")
    suspend fun deleteMyReview(@Path("id") venueId: Int): Response<Unit>

    // ---------------- auth ----------------

    @POST("auth/otp/request")
    suspend fun otpRequest(@Body body: OtpRequestIn): OtpRequestOut

    /** On success call `session.saveTokens(access, refresh, user.id)`. */
    @POST("auth/otp/verify")
    suspend fun otpVerify(@Body body: OtpVerifyIn): LoginOut

    /** Used internally by the OkHttp authenticator; screens never need it. */
    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshIn): TokensOut

    // ---------------- me ----------------

    @GET("me")
    suspend fun me(): UserOut

    @PATCH("me")
    suspend fun patchMe(@Body body: MePatch): UserOut

    @GET("me/favorites")
    suspend fun favorites(
        @Query("category") category: String? = null,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
    ): FavoritesOut

    @PUT("me/favorites/{venueId}")
    suspend fun addFavorite(@Path("venueId") venueId: Int): Response<Unit>

    @DELETE("me/favorites/{venueId}")
    suspend fun removeFavorite(@Path("venueId") venueId: Int): Response<Unit>

    /** 201. User optional. */
    @POST("feedback")
    suspend fun feedback(@Body body: FeedbackIn): FeedbackOut

    // ---------------- student ----------------

    /** 404 `not_found` when the user never applied. */
    @GET("student")
    suspend fun student(): StudentOut

    /** 201 → status "pending". Re-submit allowed when rejected. `card_photo` part via [Multipart.image]. */
    @Multipart
    @POST("student")
    suspend fun submitStudent(
        @Part("full_name") fullName: RequestBody,
        @Part("university") university: RequestBody,
        @Part("course_year") courseYear: RequestBody?,
        @Part cardPhoto: MultipartBody.Part,
    ): StudentOut

    /** Verified students only, else 403 `student_not_verified`. Refetch after `refresh_in_seconds`. */
    @GET("student/qr")
    suspend fun studentQr(): QrOut

    @GET("student/discounts")
    suspend fun studentDiscounts(
        @Query("city") city: String? = null,
        @Query("category") category: String? = null,
        @Query("lat") lat: Double? = null,
        @Query("lng") lng: Double? = null,
    ): List<VenueCard>

    // ---------------- business ----------------

    /** 201. Auth. */
    @POST("business/requests")
    suspend fun businessRequest(@Body body: BusinessRequestIn): BusinessRequestOut

    @GET("business/venues")
    suspend fun businessVenues(): List<BusinessVenueOut>

    /** @param period [com.nauka.yonimda.data.api.model.Period] */
    @GET("business/venues/{id}/stats")
    suspend fun businessStats(@Path("id") venueId: Int, @Query("period") period: String = "week"): StatsOut

    @GET("business/venues/{id}/demand")
    suspend fun businessDemand(@Path("id") venueId: Int, @Query("period") period: String = "week"): List<DemandOut>

    @GET("business/venues/{id}/price-compare")
    suspend fun businessPriceCompare(@Path("id") venueId: Int): List<PriceCompareOut>

    /** Errors (400): `invalid_token`, `token_expired`. */
    @POST("business/venues/{id}/scan")
    suspend fun businessScan(@Path("id") venueId: Int, @Body body: ScanIn): ScanOut

    // ---------------- route ----------------

    @GET("route/modes")
    suspend fun routeModes(): List<ModeOut>

    /** @param mode "foot" | "car". Errors: 404 `no_route`, 503 `route_unavailable`. */
    @GET("route")
    suspend fun route(
        @Query("from_lat") fromLat: Double,
        @Query("from_lng") fromLng: Double,
        @Query("to_lat") toLat: Double,
        @Query("to_lng") toLng: Double,
        @Query("mode") mode: String = "foot",
    ): RouteOut
}
