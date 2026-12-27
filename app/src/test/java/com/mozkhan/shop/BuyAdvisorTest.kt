package com.mozkhan.shop

import com.mozkhan.shop.data.Measure
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.data.StockMove
import com.mozkhan.shop.util.BuyAdvisor
import com.mozkhan.shop.util.Urgency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = 86_400_000L

class BuyAdvisorTest {
    private val now = System.currentTimeMillis()

    private fun p(id: String, stock: Double, min: Double = 0.0, unit: Measure = Measure.PIECE, category: String = "x", box: Int = 0, listQty: Double = 0.0) =
        ProductWithStock(id, id, null, category, unit, 1000, 1200, min, false, false, stock, boxSize = box, listQty = listQty)

    /** [perDay] gone on each of the last [days] days */
    private fun sales(id: String, perDay: Double, days: Int, reason: String = "SALE", from: Int = 0) =
        (from until from + days).map { StockMove("$id$reason$it", id, -perDay, reason, null, now - it * DAY) }

    private fun advise(products: List<ProductWithStock>, moves: List<StockMove>, age: Int = 90, cover: Int = 14) =
        BuyAdvisor.advise(products, moves, products.associate { it.id to now - (age - 1) * DAY }, now, cover)

    @Test fun steadySellerRunningOutGetsEnoughForTheChosenDays() {
        // 2 a day, 4 left = 2 days -> (14 + 3) x 2 - 4 = 30
        val a = advise(listOf(p("a", 4.0)), sales("a", 2.0, 90))
        val t = a.more.single()
        assertEquals(30.0, t.qty, 0.0)
        assertEquals(Urgency.URGENT, t.urgency)
        assertEquals(2.0, t.daily, 0.001)
    }

    @Test fun whatIsAlreadyOnTheListIsNotSuggestedAgain() {
        assertTrue(advise(listOf(p("a", 4.0, listQty = 40.0)), sales("a", 2.0, 90)).more.isEmpty())
        assertEquals(10.0, advise(listOf(p("a", 4.0, listQty = 20.0)), sales("a", 2.0, 90)).more.single().qty, 0.0)
    }

    @Test fun cigarettesAreSuggestedInWholeBoxes() {
        val t = advise(listOf(p("c", 4.0, category = "سیگار")), sales("c", 2.0, 90)).more.single()
        assertEquals(30.0, t.qty, 0.0)
        assertEquals(40.0, advise(listOf(p("c", 1.0, category = "سیگار")), sales("c", 2.0, 90)).more.single().qty, 0.0)
    }

    @Test fun aNewProductIsJudgedByItsOwnDays() {
        // 10 days old, 2 a day: not 20 / 90
        val t = advise(listOf(p("n", 2.0)), sales("n", 2.0, 10), age = 10).more.single()
        assertEquals(2.0, t.daily, 0.001)
    }

    @Test fun oneDayOfSalesIsNotADailyRate() {
        val t = advise(listOf(p("o", 0.0, category = "سیگار")), sales("o", 3.0, 1), age = 1).more.single()
        assertEquals(10.0, t.qty, 0.0)
    }

    @Test fun daysWithAnEmptyShelfDoNotLowerTheSpeed() {
        // sold 2 a day until 20 days ago, then nothing because there was none left
        val t = advise(listOf(p("e", 0.0)), sales("e", 2.0, 70, from = 20)).more.single()
        assertEquals(Urgency.OUT, t.urgency)
        assertTrue("daily ${t.daily}", t.daily > 0.75)
    }

    @Test fun ingredientsUsedByDrinksCount() {
        val a = advise(listOf(p("milk", 500.0, unit = Measure.VOLUME)), sales("milk", 200.0, 30, "CONSUME"), age = 30)
        assertEquals(3000.0, a.more.single().qty, 0.0) // 200 x 17 - 500 = 2900 -> whole half litres
    }

    @Test fun notSellingAndFarTooMuchGoToTheOtherList() {
        val a = advise(listOf(p("b", 40.0), p("c", 500.0), p("d", 30.0)), sales("c", 1.0, 90) + sales("d", 1.0, 90))
        assertTrue(a.more.isEmpty())
        assertEquals(listOf("c", "b"), a.less.map { it.p.id })
        assertEquals(90, a.less.first { it.p.id == "b" }.idleDays)
    }

    @Test fun underMinimumWithoutSales() {
        assertEquals(9.0, advise(listOf(p("e", 1.0, min = 5.0)), emptyList()).more.single().qty, 0.0)
    }

    @Test fun aVoidedSaleIsNotDemand() {
        val moves = sales("v", 50.0, 1) + StockMove("back", "v", 50.0, "RETURN", null, now)
        assertTrue(advise(listOf(p("v", 5.0)), moves).more.isEmpty())
    }
}
