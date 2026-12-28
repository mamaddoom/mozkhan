package com.mozkhan.shop

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.mozkhan.shop.data.Product
import com.mozkhan.shop.ui.AppRoot
import com.mozkhan.shop.ui.MainVm
import com.mozkhan.shop.ui.ShopTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real app shell with a real database: every screen opens, and the main purchase flow works end to end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ShopApp::class, qualifiers = "w411dp-h2000dp")
class UiSmokeTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun start(): MainVm {
        val app = ui.activity.application as ShopApp
        runBlocking {
            app.repo.saveProduct(Product("a", "کالای تست", buyPrice = 1_000, sellPrice = 2_000, code = "1", barcode = "111", minStock = 5.0), 1.0)
            app.repo.saveProduct(Product("b", "کالای دوم", buyPrice = 3_000, sellPrice = 4_000, code = "2"), 20.0)
        }
        val vm = MainVm(app)
        ui.setContent { ShopTheme(dark = false) { AppRoot(vm, ui.activity) } }
        ui.waitUntil(30_000) { vm.allProducts.value.size >= 2 }
        closeKeyboard()
        ui.waitForIdle()
        return vm
    }

    /** Robolectric reports the keyboard as visible (which hides the bottom bar): tell the view it is closed. */
    private fun closeKeyboard() {
        ui.runOnUiThread {
            val insets = WindowInsetsCompat.Builder().setVisible(WindowInsetsCompat.Type.ime(), false).build()
            fun send(v: View) {
                ViewCompat.dispatchApplyWindowInsets(v, insets)
                if (v is ViewGroup) for (i in 0 until v.childCount) send(v.getChildAt(i))
            }
            send(ui.activity.window.decorView)
        }
        ui.waitForIdle()
    }

    /** Database writes come back through the main looper: keep it running while waiting. */
    private fun await(cond: () -> Boolean) {
        val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        val until = System.currentTimeMillis() + 10_000
        while (!cond()) {
            check(System.currentTimeMillis() < until) { "timed out" }
            main.idle()
            ui.waitForIdle()
            Thread.sleep(20)
        }
    }

    private fun shown(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun click(text: String): SemanticsNodeInteraction {
        if (!shown(text)) ui.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text, substring = true))
        val n = ui.onAllNodesWithText(text, substring = true).onFirst()
        n.performClick()
        ui.waitForIdle()
        return n
    }

    private fun tab(label: String) {
        ui.onNode(hasText(label) and isSelectable()).performClick()
        ui.waitForIdle()
    }

    private fun back() {
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
    }

    @Test fun everyTabAndEveryMoreScreenOpens() {
        start()
        for (t in listOf("فروش", "کالاها", "فاکتورها", "خانه", "بیشتر")) tab(t)
        val items = listOf(
            "گزارش‌ها", "چک‌لیست خرید", "لیست خرید", "کافه", "نسیه و مشتریان", "بستن صندوق", "فروش دانه‌ای",
            "تأمین‌کنندگان", "تقویم سررسید", "هزینه‌ها و برداشت", "گزارش انبار", "خروج از انبار", "چک‌ها", "پیشنهاد خرید", "تنظیمات",
        )
        for (item in items) {
            tab("بیشتر")
            click(item)
            ui.waitForIdle()
            if (item != "گزارش‌ها") back()
        }
    }

    @Test fun shortageBecomesARequestAndTheRequestBecomesStock() {
        val vm = start()
        tab("بیشتر")
        click("چک‌لیست خرید")
        click("انتخاب همه")
        click("صدور درخواست خرید")
        ui.waitUntil(10_000) { vm.allProducts.value.first { it.id == "a" }.listQty > 0 }
        ui.waitUntil(10_000) { shown("همه خریده شد") }
        val asked = vm.allProducts.value.first { it.id == "a" }.listQty
        click("همه خریده شد")
        check(vm.shopDrafts["a"]?.bought == true) { "not ticked: " + vm.shopDrafts.toMap() }
        click("ثبت خرید")
        check(shown("به‌روز شود")) { "no confirm dialog: " + vm.shopDrafts.toMap() }
        ui.onAllNodesWithText("ثبت").onLast().performClick()
        await { vm.allProducts.value.first { it.id == "a" }.listQty == 0.0 }
        assertEquals(1.0 + asked, vm.allProducts.value.first { it.id == "a" }.stock, 0.0)
    }

    @Test fun searchingOnProductsFiltersTheList() {
        start()
        tab("کالاها")
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextInput("دوم")
        ui.waitForIdle()
        assert(shown("کالای دوم"))
        assert(!shown("کالای تست"))
    }

    @Test fun splitSaleFromTheCartKeepsTheCreditPartOnTheCustomer() {
        val vm = start()
        ui.runOnUiThread { vm.addToCart(vm.allProducts.value.first { it.id == "b" }, 1.0) }
        tab("فروش")
        click("تسویه")
        // inside a bottom sheet: invoke the click itself, touch coordinates of a sheet are unreliable on the JVM
        ui.onNode(hasText("ترکیبی") and isSelectable()).performSemanticsAction(SemanticsActions.OnClick)
        ui.waitForIdle()
        check(shown("بقیه")) { "split missing: cart=" + vm.cart.value.size + " sheet=" + shown("تسویه فاکتور") + " chip=" + shown("ترکیبی") }
    }

    @Test fun cartIsPutAsideAndBroughtBack() {
        val vm = start()
        ui.runOnUiThread { vm.addToCart(vm.allProducts.value.first { it.id == "b" }, 2.0) }
        tab("فروش")
        click("معلق")
        check(vm.cart.value.isEmpty() && vm.held.value.size == 1)
        ui.onNode(hasText("•", substring = true) and isSelectable()).performSemanticsAction(SemanticsActions.OnClick) // the held chip
        ui.waitForIdle()
        assertEquals(2.0, vm.cart.value.single().qty, 0.0)
        check(vm.held.value.isEmpty())
    }

    @Test fun reportTabsForBusyHoursAndEventsOpen() {
        start()
        tab("بیشتر")
        click("گزارش‌ها")
        click("شلوغی")
        click("رویدادها")
        check(shown("رویداد"))
    }

    @Test fun anInvoiceIsReturnedFromTheInvoicesTab() {
        val vm = start()
        ui.runOnUiThread { vm.addToCart(vm.allProducts.value.first { it.id == "b" }, 2.0); vm.checkout("CASH", null) {} }
        await { vm.allProducts.value.first { it.id == "b" }.stock == 18.0 }
        tab("فاکتورها")
        await { shown("+") }
        ui.onAllNodesWithText("+", substring = true).onFirst().performClick()
        ui.waitForIdle()
        ui.onNodeWithText("مرجوعی کالا").performClick()
        await { shown("حداکثر") }
        ui.onAllNodesWithText("همه").onLast().performSemanticsAction(SemanticsActions.OnClick) // the one in the dialog
        ui.onNodeWithText("ثبت مرجوعی").performClick()
        await { vm.allProducts.value.first { it.id == "b" }.stock == 20.0 }
    }

    // Dialogs holding a text field never go idle under Robolectric, so entries are made through the view model here
    @Test fun moneyCalendarAndSupplierScreensShowWhatWasRecorded() {
        val vm = start()
        ui.runOnUiThread {
            vm.addRecurring("اجاره", 5_000, 28)
            vm.addRecord("SUPPLIER_DEBT", "", "پخش نمونه", 700)
        }
        tab("بیشتر")
        click("هزینه‌ها و برداشت")
        await { shown("اجاره") }
        back()
        tab("بیشتر")
        click("تقویم سررسید")
        check(shown("این ماه"))
        back()
        tab("بیشتر")
        click("تأمین‌کنندگان")
        await { shown("پخش نمونه") }
        click("پخش نمونه")
        check(shown("بدهی ما"))
    }

    @Test fun creditSaleCountsWhenItIsPaidNotWhenItIsSold() {
        val vm = start()
        var id = ""
        ui.runOnUiThread { vm.addCustomer("علی", "") { id = it.id } }
        await { id.isNotEmpty() }
        ui.runOnUiThread { vm.addToCart(vm.allProducts.value.first { it.id == "b" }, 1.0); vm.checkout("CREDIT", id) {} }
        await { vm.allProducts.value.first { it.id == "b" }.stock == 19.0 }
        val app = ui.activity.application as ShopApp
        fun today() = runBlocking {
            val day = com.mozkhan.shop.util.Jalali.startOfDay(System.currentTimeMillis())
            app.repo.moneyTotals(day, day + 86_400_000L - 1).first() to app.repo.moneyRows(day, day + 86_400_000L - 1).first()
        }
        assertEquals(0L, today().first.revenue)
        assertEquals(1, today().first.count)
        runBlocking { app.repo.addPayment(id, 3_000, "") }
        assertEquals(3_000L, today().first.revenue)
        assertEquals(3_000L, com.mozkhan.shop.util.ReportCalc.totals(today().second).revenue)
    }

    @Test fun buyingAdviceGoesOntoTheShoppingList() {
        val vm = start()
        tab("بیشتر")
        click("پیشنهاد خرید")
        await { shown("به لیست خرید") }
        click("به لیست خرید")
        await { vm.allProducts.value.first { it.id == "a" }.listQty > 0 }
    }

    @Test fun starredGoodsShowAsCardsOnAnEmptyInvoice() {
        val vm = start()
        ui.runOnUiThread { vm.favorite("b", true) }
        await { vm.allProducts.value.first { it.id == "b" }.favorite }
        tab("فروش")
        await { shown("دسترسی سریع") }
        click("کالای دوم")
        await { vm.pending.value != null }
    }
}
