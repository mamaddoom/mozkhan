package com.mozkhan.shop

import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.PayMethods
import kotlinx.coroutines.flow.first
import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mozkhan.shop.data.AppDb
import com.mozkhan.shop.data.CUSTOM_ID
import com.mozkhan.shop.data.CartLine
import com.mozkhan.shop.data.CartOps
import com.mozkhan.shop.data.DOC_LOOSE
import com.mozkhan.shop.data.Loose
import com.mozkhan.shop.data.Measure
import com.mozkhan.shop.data.Product
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.data.Repo
import com.mozkhan.shop.sync.CloudSync
import com.mozkhan.shop.ui.buildPurchaseRows
import com.mozkhan.shop.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Loose pieces, free amounts, cheque <-> purchase links and the queried invoice list on a real in-memory database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LooseChequeInvoiceTest {
    private lateinit var db: AppDb
    private lateinit var repo: Repo

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDb::class.java).allowMainThreadQueries().build()
        val prefs = Prefs(ctx)
        repo = Repo(db, prefs, CloudSync(ctx, db, CoroutineScope(Dispatchers.Unconfined), prefs))
    }

    @After fun tearDown() = db.close()

    private fun custom(amount: Long, name: String = "مبلغ دلخواه") = ProductWithStock(
        CUSTOM_ID, name, null, "متفرقه", Measure.PIECE, 0, amount, 0.0, false, false, 0.0, trackStock = false,
    )

    // ------------------------------------------------------------------ split payment
    @Test fun splitSaleOwesOnlyItsCreditPartAndSharesTheCash() = runBlocking {
        repo.saveProduct(Product("p", "x", buyPrice = 1_000, sellPrice = 130_000, code = "9"), 10.0)
        val pay = PayMethods.encode(mapOf("CASH" to 60_000L, "CARD" to 30_000L, "CREDIT" to 40_000L))
        repo.checkout(listOf(CartLine(repo.byId("p")!!, 1.0, 130_000)), 0, pay, "c1")
        assertEquals(40_000L, db.credit().observeCreditSums().first().single().credit)
        assertEquals(1, db.sales().observeCreditSales("c1").first().size)
        val day = Jalali.startOfDay(System.currentTimeMillis())
        assertEquals(60_000L, repo.cashDay(day).cashSales)
        for (m in listOf("CARD", "MIX", "CASH")) assertEquals(1, repo.salesPage(0, Long.MAX_VALUE, m, false, "", -1, 10).size)
        assertEquals(0, repo.salesPage(0, Long.MAX_VALUE, "P:x", false, "", -1, 10).size)
    }

    @Test fun batchPaymentIsAllocatedExactlyOverPurchases() {
        val parts = PayMethods.allocate(listOf(100L, 50L), mapOf("CARD" to 30L, "CASH" to 120L))
        assertEquals(mapOf("CARD" to 30L, "CASH" to 70L), parts[0])
        assertEquals(mapOf("CASH" to 50L), parts[1])
        assertEquals("CASH", PayMethods.encode(mapOf("CASH" to 5L, "CARD" to 0L)))
    }

    @Test fun requestPutsItemsOnOneChecklistAndBuyingTakesThemOff() = runBlocking {
        repo.saveProduct(Product("p", "x", buyPrice = 1_000, sellPrice = 2_000, code = "9"), 1.0)
        repo.requestPurchase(mapOf("p" to 5.0))
        assertTrue(repo.byId("p")!!.listTs > 0)
        repo.restock("p", 5.0, 1_000.0, 1_000, null, null, null, "", payment = "CARD")
        assertEquals(0.0, repo.byId("p")!!.listQty, 0.0)
        assertEquals(6.0, repo.byId("p")!!.stock, 0.0)
        assertEquals("CARD", db.stock().allDocs().single { it.kind == "PURCHASE" }.payment)
    }

    // ------------------------------------------------------------------ loose pieces
    @Test fun looseConversionMovesStockButNoMoney() = runBlocking {
        repo.saveProduct(Product("win", "وینستون", buyPrice = 200_000, sellPrice = 230_000, code = "1", tags = "وینستون"), 10.0)

        val loose = repo.makeLoose("win", 1, 20, 12_000)

        assertEquals("وینستون (دانه‌ای)", loose.name)
        assertEquals(9.0, repo.byId("win")!!.stock, 0.0)            // one pack left the stock
        val l = repo.byId(loose.id)!!
        assertEquals(20.0, l.stock, 0.0)                              // 20 pieces appeared
        assertEquals(12_000L, l.sellPrice)
        assertEquals(10_000L, l.buyPrice)                             // 200,000 / 20
        assertTrue(l.isLoose)
        assertTrue(l.tagList.contains("وینستون"))                     // the brand tag is kept
        val doc = db.stock().allDocs().single { it.kind == DOC_LOOSE }
        assertFalse(doc.counted)                                      // never a loss in the reports
        assertEquals(0, db.sales().allSales().size)                   // and never a sale

        // the money is counted when the pieces are sold
        val sale = repo.checkout(listOf(CartLine(l, 5.0, l.sellPrice)), 0, "CASH")
        assertEquals(60_000L, sale.total)
        assertEquals(50_000L, sale.cost)
        assertEquals(15.0, repo.byId(loose.id)!!.stock, 0.0)
    }

    @Test fun secondConversionReusesTheLooseProductAndUpdatesPrice() = runBlocking {
        repo.saveProduct(Product("win", "وینستون", buyPrice = 200_000, code = "1"), 10.0)
        val a = repo.makeLoose("win", 1, 20, 12_000)
        val b = repo.makeLoose("win", 2, 10, 15_000)

        assertEquals(a.id, b.id)
        val l = repo.byId(a.id)!!
        assertEquals(40.0, l.stock, 0.0)
        assertEquals(15_000L, l.sellPrice)
        assertEquals(7.0, repo.byId("win")!!.stock, 0.0)
        assertEquals(1, db.products().allRaw().count { it.name.endsWith("(دانه‌ای)") })
    }

    @Test fun voidingAConversionPutsEverythingBack() = runBlocking {
        repo.saveProduct(Product("win", "وینستون", buyPrice = 200_000, code = "1"), 10.0)
        val loose = repo.makeLoose("win", 1, 20, 12_000)
        val doc = db.stock().allDocs().single { it.kind == DOC_LOOSE }

        repo.voidExit(doc.id)

        assertEquals(10.0, repo.byId("win")!!.stock, 0.0)
        assertEquals(0.0, repo.byId(loose.id)!!.stock, 0.0)
        assertTrue(db.stock().doc(doc.id)!!.voided)
    }

    @Test fun looseConversionRejectsBadInput() = runBlocking {
        repo.saveProduct(Product("kg", "قهوه", unit = Measure.WEIGHT, buyPrice = 100_000, code = "1"), 5000.0)
        repo.saveProduct(Product("win", "وینستون", buyPrice = 200_000, code = "2"), 10.0)
        for (bad in listOf<() -> Unit>(
            { runBlocking { repo.makeLoose("kg", 1, 20, 1000) } },     // only piece goods
            { runBlocking { repo.makeLoose("win", 1, 0, 1000) } },     // no pieces
            { runBlocking { repo.makeLoose("win", 1, 20, 0) } },       // no price
        )) {
            var failed = false
            try { bad() } catch (e: IllegalArgumentException) { failed = true }
            assertTrue(failed)
        }
        assertEquals(10.0, repo.byId("win")!!.stock, 0.0)
    }

    @Test fun loosePlan() {
        val p = Loose.plan(2, 20, 200_000)
        assertEquals(40, p.totalPieces)
        assertEquals(10_000.0, p.costPerPiece, 0.0)
    }

    // ------------------------------------------------------------------ free amount
    @Test fun freeAmountAloneAndNextToGoods() = runBlocking {
        val alone = repo.checkout(listOf(CartLine(custom(75_000), 1.0, 75_000)), 0, "CASH")
        assertEquals(75_000L, alone.total)
        assertEquals(0L, alone.cost)
        assertTrue(db.stock().all().isEmpty())                        // no stock is touched

        repo.saveProduct(Product("p", "فندک", buyPrice = 10_000, sellPrice = 15_000, code = "1"), 5.0)
        val mixed = repo.checkout(listOf(CartLine(repo.byId("p")!!, 2.0, 15_000), CartLine(custom(20_000, "ارسال"), 1.0, 20_000)), 0, "CASH")
        assertEquals(50_000L, mixed.total)
        assertEquals(20_000L, mixed.cost)
        assertEquals(3.0, repo.byId("p")!!.stock, 0.0)                // only the lighter left the stock
        assertEquals(setOf("فندک", "ارسال"), repo.itemsOf(mixed.id).map { it.name }.toSet())
    }

    @Test fun freeAmountLinesWithDifferentTitlesStaySeparate() {
        val a = CartLine(custom(10_000, "الف"), 1.0, 10_000)
        val b = CartLine(custom(10_000, "ب"), 1.0, 10_000)
        assertNotEquals(a.key, b.key)
        assertEquals(2, CartOps.add(CartOps.add(emptyList(), a), b).size)
        assertEquals(1, CartOps.add(CartOps.add(emptyList(), a), a).size)
    }

    // ------------------------------------------------------------------ weight: grams and amount
    @Test fun weighedLineCanBeBuiltFromAnAmount() = runBlocking {
        repo.saveProduct(Product("cof", "قهوه فله", unit = Measure.WEIGHT, buyPrice = 600_000, sellPrice = 1_000_000, code = "1"), 2000.0)
        val p = repo.byId("cof")!!
        val amount = 45_000L
        val grams = amount * 1000.0 / p.sellPrice                    // what the sell sheet computes
        val line = CartLine(p, grams, p.sellPrice)
        assertEquals(45.0, grams, 1e-9)
        assertEquals(amount, line.total)
        val sale = repo.checkout(listOf(line), 0, "CASH")
        assertEquals(amount, sale.total)
        assertEquals(1955.0, repo.byId("cof")!!.stock, 1e-9)
    }

    // ------------------------------------------------------------------ cheque <-> purchases
    @Test fun oneChequeCanPayManyPurchasesAndBackToCash() = runBlocking {
        repo.saveProduct(Product("a", "الف", buyPrice = 1000, code = "1"))
        repo.saveProduct(Product("b", "ب", buyPrice = 2000, code = "2"))
        val d1 = repo.restock("a", 10.0, 1000.0, 1000, null, null, null, "تامین")
        val d2 = repo.restock("b", 5.0, 2000.0, 2000, null, null, null, "تامین")
        val cheque = repo.newCheque("123", "ملی", 20_000, System.currentTimeMillis() + 86_400_000L, "تامین")
        repo.saveCheque(cheque)

        assertEquals(2, repo.linkPurchases(cheque.id, listOf(d1.id, d2.id)))
        assertEquals(cheque.id, db.stock().doc(d1.id)!!.chequeId)
        assertEquals(cheque.id, db.stock().doc(d2.id)!!.chequeId)
        assertEquals(0, repo.linkPurchases(cheque.id, listOf(d1.id)))      // already there: nothing changes

        assertEquals(1, repo.linkPurchases(null, listOf(d1.id)))           // back to cash
        assertNull(db.stock().doc(d1.id)!!.chequeId)
        assertEquals(cheque.id, db.stock().doc(d2.id)!!.chequeId)
    }

    @Test fun cancelledPurchasesAndExitsAreNeverLinked() = runBlocking {
        repo.saveProduct(Product("a", "الف", buyPrice = 1000, code = "1"), 5.0)
        val d = repo.restock("a", 10.0, 1000.0, 1000, null, null, null, "")
        repo.voidPurchase(d.id)
        val exit = repo.createExit("DAMAGE", "", listOf(repo.byId("a")!! to 1.0))
        val cheque = repo.newCheque("1", "", 1000, System.currentTimeMillis(), "")
        repo.saveCheque(cheque)

        assertEquals(0, repo.linkPurchases(cheque.id, listOf(d.id, exit.id)))
    }

    @Test fun purchaseRowsCarryTheirChequeAndSkipVoided() = runBlocking {
        repo.saveProduct(Product("a", "الف", buyPrice = 1000, code = "1"))
        val d1 = repo.restock("a", 10.0, 1000.0, 1000, null, null, null, "تامین")
        val d2 = repo.restock("a", 3.0, 1000.0, 1000, null, null, null, "تامین")
        val cheque = repo.newCheque("9", "", 10_000, System.currentTimeMillis(), "")
        repo.saveCheque(cheque)
        repo.linkPurchases(cheque.id, listOf(d1.id))
        repo.voidPurchase(d2.id)

        val rows = buildPurchaseRows(repo.purchaseMoves(), repo.allDocs().associateBy { it.id }, repo.products.first().associateBy { it.id })
        assertEquals(1, rows.size)
        assertEquals(10_000L, rows[0].cost)
        assertEquals(cheque.id, rows[0].chequeId)
    }

    // ------------------------------------------------------------------ invoices: queried and paged
    @Test fun invoicePagingFiltersAndTotals() = runBlocking {
        repo.saveProduct(Product("a", "کبریت", buyPrice = 500, sellPrice = 1000, code = "1"), 100.0)
        repo.saveProduct(Product("b", "فندک", buyPrice = 5000, sellPrice = 8000, code = "2"), 100.0)
        val pa = repo.byId("a")!!
        val pb = repo.byId("b")!!
        repeat(5) { repo.checkout(listOf(CartLine(pa, 1.0, 1000)), 0, "CASH") }
        val card = repo.checkout(listOf(CartLine(pb, 2.0, 8000)), 0, "CARD")
        val voided = repo.checkout(listOf(CartLine(pb, 1.0, 8000)), 0, "CASH")
        repo.voidSale(voided.id)

        val all = repo.salesPage(0, Long.MAX_VALUE, "", false, "", -1, 100)
        assertEquals(6, all.size)                                              // the cancelled one is hidden
        assertEquals(7, repo.salesPage(0, Long.MAX_VALUE, "", true, "", -1, 100).size)
        assertEquals(3, repo.salesPage(0, Long.MAX_VALUE, "", false, "", -1, 3).size)   // paging by limit
        assertEquals(listOf(card.id), repo.salesPage(0, Long.MAX_VALUE, "CARD", false, "", -1, 10).map { it.id })
        assertEquals(1, repo.salesPage(0, Long.MAX_VALUE, "", false, "فندک", -1, 10).size)   // by goods name
        assertEquals(listOf(card.id), repo.salesPage(0, Long.MAX_VALUE, "", false, "16000", 16_000, 10).map { it.id }) // by amount

        val t = repo.salesPageTotals(0, Long.MAX_VALUE, "", false, "", -1)
        assertEquals(6, t.count)
        assertEquals(5 * 1000L + 16_000L, t.revenue)
        val withVoided = repo.salesPageTotals(0, Long.MAX_VALUE, "", true, "", -1)
        assertEquals(7, withVoided.count)                                      // cancelled invoices are counted...
        assertEquals(t.revenue, withVoided.revenue)                            // ...but never add money
    }
}
