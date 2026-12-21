package com.nauka.yonimda.data

import com.nauka.yonimda.data.api.createJson
import com.nauka.yonimda.data.api.model.BudgetResult
import com.nauka.yonimda.data.api.model.FavoritesOut
import com.nauka.yonimda.data.api.model.HomeOut
import com.nauka.yonimda.data.api.model.MenuOut
import com.nauka.yonimda.data.api.model.ScanOut
import com.nauka.yonimda.data.api.model.SearchOut
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.data.api.model.VenueDetail
import com.nauka.yonimda.data.api.model.VenueListOut
import com.nauka.yonimda.data.api.parseDetail
import com.nauka.yonimda.ui.components.toUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `is_demo` / `price_stale` fields: new responses decode them, old responses default to false. */
class DemoStaleDecodingTest {
    private val json = createJson()

    // ---- old responses (no new fields) ----

    @Test fun oldResponsesDefaultToFalse() {
        val home = json.decodeFromString<HomeOut>(Samples.HOME)
        assertTrue(home.nearby.none { it.isDemo })
        assertTrue(json.decodeFromString<VenueListOut>(Samples.VENUES).items.none { it.isDemo })
        val detail = json.decodeFromString<VenueDetail>(Samples.DETAIL)
        assertFalse(detail.isDemo)
        assertFalse(detail.toCard().isDemo)
        val menu = json.decodeFromString<MenuOut>(Samples.MENU)
        assertTrue(menu.sections.flatMap { it.items }.none { it.priceStale })
        val budget = json.decodeFromString<BudgetResult>(Samples.BUDGET)
        assertTrue(budget.items.none { it.priceStale || it.venue.isDemo })
    }

    // ---- new responses ----

    @Test fun venueCardIsDemo() {
        val card = json.decodeFromString<VenueCard>(CARD_DEMO)
        assertTrue(card.isDemo)
        assertEquals("Choy bepul", card.badge)
        val ui = card.toUi()
        assertTrue(ui.isDemo)
        assertEquals("Choy bepul", ui.badge)
        assertTrue(json.decodeFromString<VenueListOut>("""{"items": [$CARD_DEMO], "total": 1}""").items.single().isDemo)
        assertTrue(json.decodeFromString<SearchOut>("""{"venues": [$CARD_DEMO], "total_venues": 1}""").venues.single().isDemo)
        assertTrue(json.decodeFromString<FavoritesOut>("""{"items": [$CARD_DEMO], "total": 1}""").items.single().isDemo)
        assertTrue(json.decodeFromString<List<VenueCard>>("""[$CARD_DEMO]""").single().isDemo)
    }

    @Test fun venueDetailIsDemo() {
        val d = json.decodeFromString<VenueDetail>(
            """{"id": 5, "name": "Choyxona", "is_demo": true, "tabs": ["overview", "menu", "reviews"]}"""
        )
        assertTrue(d.isDemo)
        assertTrue(d.toCard().isDemo)
    }

    @Test fun menuItemPriceStale() {
        val menu = json.decodeFromString<MenuOut>(
            """{"currency_text": "soʻm", "sections": [{"id": 1, "name": "Taomlar", "items": [
                {"id": 1, "name": "Osh", "price": 18000, "price_text": "18 000", "price_stale": true},
                {"id": 2, "name": "Lavash", "price": 20000, "price_text": "20 000", "price_stale": false},
                {"id": 3, "name": "Somsa", "price": 8000, "price_text": "8 000"}
            ]}]}"""
        )
        assertEquals(listOf(true, false, false), menu.sections.single().items.map { it.priceStale })
    }

    @Test fun budgetItemPriceStaleAndDemoVenue() {
        val b = json.decodeFromString<BudgetResult>(
            """{"items": [{"venue": $CARD_DEMO, "item_id": 1, "item_name": "Osh", "price": 18000,
                "price_text": "18 000", "price_updated_text": "Narx: 20 kun oldin", "price_stale": true}], "total": 1}"""
        )
        val item = b.items.single()
        assertTrue(item.priceStale)
        assertTrue(item.venue.isDemo)
    }

    @Test fun offerOnlyVenueDetail() {
        val d = json.decodeFromString<VenueDetail>(
            """{"id": 7, "name": "Choyxona", "discount_percent": null, "badge": "Choy bepul",
                "student_offer": "Choy bepul",
                "discount": {"percent": null, "note": "Choy bepul", "hours": "11:00-16:00", "offer": "Choy bepul"}}"""
        )
        val disc = d.discount!!
        assertNull(disc.percent)
        assertEquals("Choy bepul", disc.note)
        assertEquals("Choy bepul", disc.offer)
        assertNull(d.discountPercent)
        assertEquals("Choy bepul", d.badge)
        // Old detail with a percent discount still decodes.
        assertEquals(10, json.decodeFromString<VenueDetail>(Samples.DETAIL).discount?.percent)
        val card = json.decodeFromString<VenueCard>("""{"id": 7, "badge": "Choy bepul", "student_offer": "Choy bepul"}""")
        assertEquals("Choy bepul", card.studentOffer)
        assertNull(json.decodeFromString<VenueCard>(CARD_DEMO).studentOffer)
    }

    @Test fun offerOnlyScanResult() {
        val offer = json.decodeFromString<ScanOut>(
            """{"valid": true, "student": {"full_name": "Dilnoza R.", "university": "UrDU", "course_year": 1},
                "discount_percent": null, "discount_note": "Choy bepul", "discount_hours": null,
                "student_offer": "Choy bepul"}"""
        )
        assertTrue(offer.valid)
        assertNull(offer.percentOrNull)
        assertEquals("Choy bepul", offer.offerText)
        // Only student_offer present.
        assertEquals("Kombo 22 000", json.decodeFromString<ScanOut>("""{"valid": true, "student_offer": "Kombo 22 000"}""").offerText)
        // Percent discount (old shape): no offer fields.
        val pct = json.decodeFromString<ScanOut>(
            """{"valid": true, "discount_percent": 10, "discount_note": "tushlik menyusiga", "discount_hours": "11:00-16:00"}"""
        )
        assertEquals(10, pct.percentOrNull)
        assertNull(pct.studentOffer)
        assertNull(json.decodeFromString<ScanOut>("""{"valid": true, "discount_percent": 0}""").percentOrNull)
    }

    @Test fun tokenUsedCode() {
        assertEquals("token_used", parseDetail("""{"detail": "token_used"}""").first)
    }

    private companion object {
        const val CARD_DEMO = """{"id": 5, "name": "Choyxona", "category": {"id": 2, "slug": "kafe", "name": "Kafe",
            "icon": "local_cafe", "kind": "food"}, "rating": 4.2, "rating_count": 12, "badge": "Choy bepul",
            "is_verified": false, "is_favorite": false, "is_demo": true}"""
    }
}
