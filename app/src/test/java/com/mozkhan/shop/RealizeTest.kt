package com.mozkhan.shop

import com.mozkhan.shop.data.CreditPayment
import com.mozkhan.shop.data.ItemRow
import com.mozkhan.shop.data.Sale
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Realize
import com.mozkhan.shop.util.ReportCalc
import org.junit.Assert.assertEquals
import org.junit.Test

private const val DAY = 86_400_000L

class RealizeTest {
    private fun sale(id: String, day: Int, total: Long, payment: String = "CREDIT", note: String = "") =
        Sale(id, ts = day * DAY, subtotal = total, total = total, cost = total / 2, payment = payment, note = note, customerId = "c")

    private fun pay(day: Int, amount: Long) = CreditPayment("p$day-$amount", "c", amount, day * DAY)

    private fun money(sales: List<Sale>, payments: List<CreditPayment>, day: Int) =
        Realize.totals(sales.filter { it.ts / DAY == day.toLong() }, sales, Realize.parts(sales, payments), day * DAY, day * DAY + DAY - 1)

    @Test fun creditCountsOnTheDayItIsPaid() {
        val s = listOf(sale("a", 1, 1000))
        val p = listOf(pay(3, 400), pay(5, 600))
        assertEquals(0L, money(s, p, 1).revenue)
        assertEquals(400L, money(s, p, 3).revenue)
        assertEquals(200L, money(s, p, 3).cost)
        assertEquals(600L, money(s, p, 5).revenue)
    }

    @Test fun oldestInvoiceIsPaidFirstAndTheSplitPartCountsAtOnce() {
        val s = listOf(sale("a", 1, 1000, "MIX:;CASH=300;CREDIT=700"), sale("b", 2, 500))
        val p = listOf(pay(4, 900))
        assertEquals(300L, money(s, p, 1).revenue)
        assertEquals(900L, money(s, p, 4).revenue)
        assertEquals(0L, money(s, p, 2).revenue)
    }

    @Test fun moneyPaidInAdvanceCountsWithTheInvoice() {
        val s = listOf(sale("a", 5, 1000))
        assertEquals(1000L, money(s, listOf(pay(2, 1500)), 5).revenue)
    }

    @Test fun returnedGoodsAreNeverCounted() {
        val s = listOf(sale("a", 1, 1000), sale("r", 2, -400, note = "RET:a"))
        val p = listOf(pay(4, 600))
        assertEquals(0L, money(s, p, 2).revenue)
        assertEquals(600L, money(s, p, 4).revenue)
    }

    @Test fun returnAfterPaymentTakesTheMoneyBackThatDay() {
        val s = listOf(sale("a", 1, 1000), sale("r", 6, -400, note = "RET:a"))
        val p = listOf(pay(3, 1000))
        assertEquals(1000L, money(s, p, 3).revenue)
        assertEquals(-400L, money(s, p, 6).revenue)
    }

    @Test fun linesKeepTheirQuantityOnTheSaleDay() {
        val s = listOf(sale("a", 1, 1000))
        val row = ItemRow("x", "x", "c", "SHOP", 2.0, false, 500.0, 250.0, "a", DAY, 1000, 1000)
        val parts = Realize.parts(s, listOf(pay(3, 1000)))
        val day1 = Realize.rows(listOf(row), listOf(row), parts, DAY, 2 * DAY - 1)
        assertEquals(0L, ReportCalc.totals(day1).revenue)
        assertEquals(1, ReportCalc.totals(day1).count)
        assertEquals(2.0, day1.sumOf { ReportCalc.qtyOf(it) }, 0.0)
        val day3 = Realize.rows(emptyList(), listOf(row), parts, 3 * DAY, 4 * DAY - 1)
        assertEquals(1000L, ReportCalc.totals(day3).revenue)
        assertEquals(0, ReportCalc.totals(day3).count)
        assertEquals(0.0, day3.sumOf { ReportCalc.qtyOf(it) }, 0.0)
    }

    @Test fun caretStaysAfterTheSameDigit() {
        // "1,2|50" typed in the middle of a grouped number
        assertEquals(2, Fmt.digitsBefore("۱,۲۵۰", 3))
        assertEquals(3, Fmt.caretAfter("۱,۲۵۰", 2))
        assertEquals(0, Fmt.caretAfter("۱,۲۵۰", 0))
        assertEquals(5, Fmt.caretAfter("۱,۲۵۰", 9))
    }
}
