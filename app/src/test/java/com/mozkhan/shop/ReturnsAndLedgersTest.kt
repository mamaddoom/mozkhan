package com.mozkhan.shop

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mozkhan.shop.data.*
import com.mozkhan.shop.sync.CloudSync
import com.mozkhan.shop.util.Busy
import com.mozkhan.shop.util.Daily
import com.mozkhan.shop.util.Shopping
import com.mozkhan.shop.util.HeldCart
import com.mozkhan.shop.util.HeldCarts
import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.PayMethods
import com.mozkhan.shop.util.Prefs
import com.mozkhan.shop.util.marginWarning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Returns, payment corrections, supplier accounts, monthly expenses, the audit log and held carts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReturnsAndLedgersTest {
    private lateinit var db: AppDb
    private lateinit var repo: Repo

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).allowMainThreadQueries().build()
        val prefs = Prefs(ctx)
        repo = Repo(db, prefs, CloudSync(ctx, db, CoroutineScope(Dispatchers.Unconfined), prefs))
    }

    @After fun tearDown() = db.close()

    private suspend fun stock(id: String) = repo.byId(id)!!.stock
    private val today get() = Jalali.startOfDay(System.currentTimeMillis())

    private suspend fun sell(qty: Double, discount: Long, payment: String = "CASH", customer: String? = null): Sale {
        if (db.products().raw("p") == null) repo.saveProduct(Product("p", "کالا", buyPrice = 600, sellPrice = 1_000, code = "1"), 10.0)
        return repo.checkout(listOf(CartLine(repo.byId("p")!!, qty, 1_000)), discount, payment, customer)
    }

    @Test fun partialReturnsGiveBackTheDiscountedMoneyAndTheGoodsExactly() = runBlocking {
        val sale = sell(3.0, 100) // 2,900 paid for three
        val key = repo.returnable(sale.id).single().key

        val first = repo.returnItems(sale.id, mapOf(key to 1.0), "CASH")
        assertEquals(-967L, first.total)
        assertEquals(8.0, stock("p"), 0.0)
        assertEquals(2.0, repo.returnable(sale.id).single().left, 0.0)
        assertEquals(1_933L, repo.cashDay(today).cashSales)

        val rest = repo.returnItems(sale.id, mapOf(key to 2.0), "CASH")
        assertEquals(-1_933L, rest.total) // nothing lost to rounding
        assertEquals(10.0, stock("p"), 0.0)
        assertEquals(0L, repo.cashDay(today).cashSales)
        val totals = db.sales().observeTotals(0, Long.MAX_VALUE).first()
        assertEquals(1, totals.count) // returns are not invoices
        assertEquals(0L, totals.revenue)
        assertEquals(0L, totals.cost)
        assertTrue(repo.top(0, Long.MAX_VALUE, 5).first().isEmpty())
        assertTrue(runCatching { repo.returnItems(sale.id, mapOf(key to 1.0), "CASH") }.isFailure)
    }

    @Test fun anInvoiceWithAReturnIsCancelledOnlyAfterTheReturn() = runBlocking {
        val sale = sell(2.0, 0)
        val back = repo.returnItems(sale.id, mapOf(repo.returnable(sale.id).single().key to 1.0), "CASH")
        assertTrue(runCatching { repo.voidSale(sale.id) }.isFailure)
        repo.voidSale(back.id)
        assertEquals(8.0, stock("p"), 0.0) // as if nothing had come back
        repo.voidSale(sale.id)
        assertEquals(10.0, stock("p"), 0.0)
    }

    @Test fun returnOnCreditLowersTheDebtAndPaymentCanBeCorrected() = runBlocking {
        val c = repo.addCustomer("علی", "")
        val sale = sell(2.0, 0)
        repo.changeSalePayment(sale.id, PayMethods.CREDIT, c.id)
        assertEquals(2_000L, db.credit().observeCreditSums().first().single().credit)
        assertEquals(0L, repo.cashDay(today).cashSales)
        repo.returnItems(sale.id, mapOf(repo.returnable(sale.id).single().key to 1.0), PayMethods.CREDIT)
        assertEquals(1_000L, db.credit().observeCreditSums().first().single().credit)
        assertTrue(runCatching { repo.changeSalePayment(sale.id, PayMethods.CREDIT, null) }.isFailure)
    }

    @Test fun supplierDebtIsTheCreditPartMinusPayments() = runBlocking {
        repo.saveProduct(Product("p", "کالا", buyPrice = 600, sellPrice = 1_000, code = "1"), 0.0)
        repo.restock("p", 10.0, 600.0, 600, null, null, null, "پخش مرکزی", payment = "CREDIT")
        repo.restock("p", 5.0, 600.0, 600, null, null, null, "پخش مرکزی")
        repo.saveRecord(Rec("pay", REC_SUPPLIER_PAY, party = "پخش مرکزی", amount = 2_000, extra = FROM_TILL))
        repo.saveRecord(Rec("old", REC_SUPPLIER_DEBT, party = "پخش مرکزی", amount = 500))
        val a = supplierAccounts(db.stock().allDocs(), db.records().all()).single()
        assertEquals(9_000L, a.bought)
        assertEquals(4_500L, a.debt)
        assertEquals(-2_000L, repo.cashDay(today).other)
        repo.deleteRecord("pay")
        assertEquals(6_500L, supplierAccounts(db.stock().allDocs(), db.records().all()).single().debt)
    }

    @Test fun monthlyExpensesAreBookedOnceAndStayDeleted() = runBlocking {
        val j = Jalali.of(System.currentTimeMillis())
        val now = Jalali.startOfJalali(j.y, j.m, 20) + 1
        repo.saveRecord(Rec("r", REC_RECURRING, "اجاره", amount = 5_000, ts = Jalali.startOfJalali(j.y, j.m, 1), extra = "10"))
        repo.saveRecord(Rec("later", REC_RECURRING, "حقوق", amount = 7_000, ts = Jalali.startOfJalali(j.y, j.m, 1), extra = "25"))
        assertEquals(1, repo.runRecurring(now))
        assertEquals(0, repo.runRecurring(now))
        val e = db.expenses().all().single()
        assertEquals("اجاره", e.title)
        repo.deleteExpense(e)
        assertEquals(0, repo.runRecurring(now))
    }

    @Test fun changesAreWrittenToTheAuditLog() = runBlocking {
        val sale = sell(1.0, 0)
        repo.saveProduct(db.products().raw("p")!!.copy(sellPrice = 1_200))
        repo.voidSale(sale.id)
        val titles = db.records().observeLog(10).first().map { it.title }
        assertTrue(titles.containsAll(listOf("تغییر قیمت", "ابطال فاکتور")))
    }

    @Test fun backupCarriesTheLedgers() = runBlocking {
        repo.saveRecord(Rec("o", REC_OWNER, "خانه", amount = -300))
        val parsed = BackupParser.parse(repo.exportJson())
        assertEquals(-300L, parsed.records.single { it.id == "o" }.amount)
    }

    @Test fun heldCartsSurviveStorageAndPriceTheWeighedLine() = runBlocking {
        repo.saveProduct(Product("w", "آجیل", unit = Measure.WEIGHT, sellPrice = 200_000, code = "2"), 1_000.0)
        val line = CartLine(repo.byId("w")!!, 250.0, 200_000)
        val held = HeldCart("h", 1, "", 1_000, listOf(HeldCarts.of(line)))
        val back = HeldCarts.fromJson(HeldCarts.toJson(listOf(held))).single()
        assertEquals(49_000L, back.total)
        assertNotNull(HeldCarts.restore(back.lines.single(), mapOf("w" to repo.byId("w")!!)))
        assertNull(HeldCarts.restore(back.lines.single(), emptyMap()))
        assertTrue(HeldCarts.fromJson("broken").isEmpty())
    }

    @Test fun busyHoursAndMarginWarnings() {
        val ten = today + 10 * 3_600_000L
        assertEquals(listOf(2), Busy.byHour(listOf(ten to 5L, ten + 60_000 to 6L)).map { it.count })
        assertEquals(1, Busy.byWeekday(listOf(ten to 5L)).size)
        assertNotNull(marginWarning(100, 90, 0))
        assertNotNull(marginWarning(100, 104, 5))
        assertNull(marginWarning(100, 105, 5))
        assertNull(marginWarning(0, 10, 5))
    }

    @Test fun purchaseUnitsDefaultToBoxAndKiloAndShowInTheSharedText() = runBlocking {
        repo.saveProduct(Product("c", "سیگار", buyPrice = 100, sellPrice = 150, code = "7", boxSize = 10, boxSellPrice = 1_400), 0.0)
        repo.saveProduct(Product("w", "آجیل", unit = Measure.WEIGHT, sellPrice = 200_000, code = "8"), 0.0)
        val box = repo.byId("c")!!
        val nuts = repo.byId("w")!!
        assertEquals("۲ باکس (۲۰ عدد)", Shopping.qtyText(box, 20.0, alt = false))
        assertEquals("۲۰ عدد", Shopping.qtyText(box, 20.0, alt = true))
        assertEquals(1.0, Shopping.unitStep(box, true), 0.0)
        assertEquals("۱.۵ کیلو", Shopping.qtyText(nuts, 1500.0, alt = false))
        assertEquals("۱۵۰۰ گرم", Shopping.qtyText(nuts, 1500.0, alt = true))
        assertEquals(100.0, Shopping.unitStep(nuts, true), 0.0)
    }

    @Test fun remindersCoverEventsAndTheNextMonthlyExpense() {
        val j = Jalali.of(System.currentTimeMillis())
        val now = Jalali.startOfJalali(j.y, j.m, 10) + 1
        val records = listOf(
            Rec("e", REC_EVENT, "تحویل بار", ts = Jalali.startOfJalali(j.y, j.m, 11)),
            Rec("far", REC_EVENT, "دور", ts = Jalali.startOfJalali(j.y, j.m, 25)),
            Rec("past", REC_EVENT, "گذشته", ts = Jalali.startOfJalali(j.y, j.m, 9)),
            Rec("r", REC_RECURRING, "اجاره", extra = "12"),
        )
        assertEquals(listOf("e" to 1, "r" to 2), Daily.dueEvents(records, 3, now).map { it.first.id to it.second })
        // a day already gone this month belongs to the next one
        assertEquals(1, Daily.dueEvents(listOf(Rec("n", REC_RECURRING, "حقوق", extra = "1")), 31, now).size)
    }

    @Test fun aRegisteredSupplierIsListedBeforeAnyPurchase() = runBlocking {
        repo.saveRecord(Rec("s", REC_SUPPLIER, "0912", "پخش نو"))
        val a = supplierAccounts(db.stock().allDocs(), db.records().all()).single()
        assertEquals("پخش نو", a.name)
        assertEquals(0L, a.debt)
    }
}
