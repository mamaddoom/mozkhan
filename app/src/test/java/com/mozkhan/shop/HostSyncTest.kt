package com.mozkhan.shop

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mozkhan.shop.data.AppDb
import com.mozkhan.shop.data.CartLine
import com.mozkhan.shop.data.Product
import com.mozkhan.shop.data.Repo
import com.mozkhan.shop.sync.CloudSync
import com.mozkhan.shop.sync.HostClient
import com.mozkhan.shop.sync.HostDoc
import com.mozkhan.shop.sync.HostException
import com.mozkhan.shop.sync.toMap
import com.mozkhan.shop.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Sync through the shop's own server. The two-phone tests need a running `server/mozkhan-api` with an EMPTY database:
 * set MOZKHAN_TEST_HOST (http://localhost:PORT/api.php) and MOZKHAN_TEST_KEY; without them they are skipped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HostSyncTest {
    private val host = System.getenv("MOZKHAN_TEST_HOST").orEmpty()
    private val key = System.getenv("MOZKHAN_TEST_KEY").orEmpty()

    /** one phone: its own database and its own preferences */
    private class Phone(name: String) {
        private val app = ApplicationProvider.getApplicationContext<Application>()
        private val ctx: Context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(n: String, mode: Int) = app.getSharedPreferences("$name-$n", mode)
        }
        val db = Room.inMemoryDatabaseBuilder(app, AppDb::class.java).allowMainThreadQueries().build()
        val prefs = Prefs(ctx)
        val sync = CloudSync(ctx, db, CoroutineScope(Dispatchers.Unconfined), prefs)
        val repo = Repo(db, prefs, sync)
        suspend fun round() = sync.hostRound()
        suspend fun stock(id: String) = db.stock().all().filter { it.productId == id }.sumOf { it.qty }
    }

    @Test fun addressIsNormalisedAndMustBeEncrypted() {
        assertEquals("https://example.com/mozkhan/api.php", CloudSync.normalizeHostUrl(" example.com/mozkhan/ "))
        assertEquals("https://a.ir/api.php", CloudSync.normalizeHostUrl("https://a.ir/api.php"))
        assertThrows(IllegalArgumentException::class.java) { CloudSync.normalizeHostUrl("http://example.com") }
    }

    @Test fun largeUploadsAreSplitAndNullsAreSent() {
        val docs = (1..10).map { HostDoc("products", "p$it", mapOf("name" to "x".repeat(300), "barcode" to null)) }
        val parts = HostClient.chunks(docs, 1_000)
        assertTrue(parts.size > 1)
        assertEquals(docs, parts.flatten())
        assertTrue(HostClient.encode(docs[0]).toString().contains("\"barcode\":null"))
    }

    @Test fun twoPhonesAgreeThroughTheServer() = runBlocking {
        assumeTrue("no test server", host.isNotEmpty())
        val a = Phone("a")
        val b = Phone("b")

        // data that existed before the server was set up
        a.repo.saveProduct(Product("p", "بهمن", barcode = "626", buyPrice = 90_000, sellPrice = 100_000, code = "10"), 20.0)
        val first = a.repo.checkout(listOf(CartLine(a.repo.byId("p")!!, 2.0, 100_000)), 0, "CASH")

        assertThrows(HostException::class.java) { HostClient(host, "w".repeat(30), CloudSync.SCHEMA).ping() }

        a.sync.useHost(host, key)
        a.sync.testConnection().getOrThrow()
        a.round()
        b.sync.useHost(host, key)
        b.round()
        assertEquals("بهمن", b.db.products().raw("p")!!.name)
        assertEquals(100_000L * 2, b.db.sales().sale(first.id)!!.total)
        assertEquals(18.0, b.stock("p"), 0.001)

        // both sell while "offline": nothing is lost, stock adds up
        a.repo.checkout(listOf(CartLine(a.repo.byId("p")!!, 1.0, 100_000)), 0, "CASH")
        b.repo.checkout(listOf(CartLine(b.repo.byId("p")!!, 3.0, 100_000)), 0, "CASH")
        a.prefs.hostUrl = "http://localhost:1/api.php" // unreachable
        assertTrue(runCatching { a.round() }.isFailure)
        assertTrue(a.db.outbox().count() > 0)
        a.prefs.hostUrl = host
        a.round(); b.round(); a.round()
        assertEquals(14.0, a.stock("p"), 0.001)
        assertEquals(14.0, b.stock("p"), 0.001)
        assertEquals(3, a.db.sales().allSales().size)
        assertEquals(3, b.db.sales().allSales().size)
        assertEquals(0, a.db.outbox().count())

        // the answer got lost and the phone sends the same rows again: nothing is doubled
        val client = HostClient(host, key, CloudSync.SCHEMA)
        var since = 0L
        while (true) { val p = client.pull(since); since = p.next; if (!p.more) break }
        val again = a.db.sales().allSales().map { HostDoc(CloudSync.SALES, it.id, it.toMap()) } +
            a.db.stock().all().map { HostDoc(CloudSync.MOVES, it.id, it.toMap()) }
        client.push(again)
        assertTrue(client.pull(since).docs.isEmpty())

        // a cancelled invoice never comes back to life, not even from a phone with an older copy
        val stale = a.db.sales().sale(first.id)!!
        Thread.sleep(5)
        b.repo.voidSale(first.id)
        b.round()
        client.push(listOf(HostDoc(CloudSync.SALES, stale.id, stale.copy(updatedAt = System.currentTimeMillis() + 60_000).toMap())))
        a.round()
        assertTrue(a.db.sales().sale(first.id)!!.voided)
        assertEquals(16.0, a.stock("p"), 0.001)

        // a removed value is removed on the other phone too
        Thread.sleep(5)
        a.db.products().upsert(a.db.products().raw("p")!!.copy(barcode = null, updatedAt = System.currentTimeMillis()))
        a.sync.enqueue(CloudSync.PRODUCTS, "p")
        a.round(); b.round()
        assertNull(b.db.products().raw("p")!!.barcode)

        // more rows than one page
        client.push((1..1_300).map { HostDoc(CloudSync.EXPENSES, "e$it", mapOf("id" to "e$it", "title" to "t", "amount" to 1, "ts" to 1, "deleted" to false, "updatedAt" to 1)) })
        b.round()
        assertEquals(1_300, b.db.expenses().all().size)
    }
}
