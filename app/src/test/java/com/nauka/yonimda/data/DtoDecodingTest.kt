package com.nauka.yonimda.data

import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.createJson
import com.nauka.yonimda.data.api.model.BudgetResult
import com.nauka.yonimda.data.api.model.CoursesOut
import com.nauka.yonimda.data.api.model.HomeOut
import com.nauka.yonimda.data.api.model.LoginOut
import com.nauka.yonimda.data.api.model.MePatch
import com.nauka.yonimda.data.api.model.MenuOut
import com.nauka.yonimda.data.api.model.QrOut
import com.nauka.yonimda.data.api.model.ReviewsOut
import com.nauka.yonimda.data.api.model.RouteOut
import com.nauka.yonimda.data.api.model.SessionsOut
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.api.model.VenueDetail
import com.nauka.yonimda.data.api.model.VenueListOut
import com.nauka.yonimda.data.api.parseDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DtoDecodingTest {
    private val json = createJson()

    @Test fun home() {
        val h = json.decodeFromString<HomeOut>(Samples.HOME)
        assertEquals("urganch", h.city.slug)
        assertTrue(h.categories.isNotEmpty())
        assertTrue(h.nearby.isNotEmpty())
        assertTrue(h.categories.all { it.slug.isNotEmpty() })
    }

    @Test fun venuesAndDetail() {
        val l = json.decodeFromString<VenueListOut>(Samples.VENUES)
        assertTrue(l.items.isNotEmpty())
        assertTrue(l.header.title.isNotEmpty())
        val d = json.decodeFromString<VenueDetail>(Samples.DETAIL)
        assertEquals(1, d.id)
        assertTrue(d.tabs.contains("overview"))
        assertEquals(d.id, d.toCard().id)
    }

    @Test fun tabs() {
        assertTrue(json.decodeFromString<MenuOut>(Samples.MENU).sections.isNotEmpty())
        val s = json.decodeFromString<SessionsOut>(Samples.SESSIONS)
        assertTrue(s.dates.isNotEmpty())
        assertTrue(json.decodeFromString<CoursesOut>(Samples.COURSES).items.isNotEmpty())
        val r = json.decodeFromString<ReviewsOut>(Samples.REVIEWS)
        assertEquals(95, r.distribution["5"])
        assertNull(r.myReview)
    }

    @Test fun searchRouteAuth() {
        json.decodeFromString<BudgetResult>(Samples.BUDGET)
        val route = json.decodeFromString<RouteOut>(Samples.ROUTE)
        assertEquals(2, route.geometry.first().size)
        val login = json.decodeFromString<LoginOut>(Samples.LOGIN)
        assertEquals("verified", login.user.student?.status)
        assertTrue(json.decodeFromString<QrOut>(Samples.QR).code.startsWith("YON"))
    }

    @Test fun tolerantDecoding() {
        // missing fields, nulls for non-null fields, unknown fields
        val c = json.decodeFromString<VenueCard>("""{"id":5,"name":"X","rating":null,"new_field":1}""")
        assertEquals(5, c.id)
        assertEquals(0.0, c.rating, 0.0)
        assertNull(c.open)
    }

    @Test fun encodeOmitsNulls() {
        assertEquals("""{"lang":"ru"}""", json.encodeToString(MePatch.serializer(), MePatch(lang = "ru")))
    }

    @Test fun errorDetail() {
        assertEquals("not_found", parseDetail("""{"detail":"not_found"}""").first)
        assertEquals(ApiErrors.VALIDATION, parseDetail("""{"detail":[{"type":"missing","loc":["body","code"],"msg":"Field required"}]}""").first)
        assertNull(parseDetail("<html>").first)
    }
}
