package com.mozkhan.shop

import com.mozkhan.shop.data.Measure
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.ui.ShopDraft
import com.mozkhan.shop.util.Shopping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingTest {
    private fun p(unit: Measure = Measure.PIECE, buy: Long = 1_000, min: Double = 0.0, stock: Double = 0.0, box: Int = 0, buyQty: Double = 0.0, listQty: Double = 0.0, kind: String = "GOODS", category: String = "x") =
        ProductWithStock("a", "a", null, category, unit, buy, 1_500, min, false, false, stock, boxSize = box, boxSellPrice = if (box > 0) 9_000 else 0, kind = kind, buyQty = buyQty, listQty = listQty)

    @Test fun defaultQuantity() {
        assertEquals(7.0, Shopping.defaultQty(p(buyQty = 7.0, min = 20.0)), 0.0)
        assertEquals(1.0, Shopping.defaultQty(p(min = 10.0, stock = 3.0)), 0.0)
        assertEquals(10.0, Shopping.defaultQty(p(min = 8.0, stock = 1.0, box = 10)), 0.0)
        assertEquals(10.0, Shopping.defaultQty(p(category = "سیگار")), 0.0)
        assertEquals(1.0, Shopping.defaultQty(p(category = "سیگار"), alt = true), 0.0)
        assertEquals(1000.0, Shopping.defaultQty(p(unit = Measure.WEIGHT)), 0.0)
    }

    @Test fun weighedLineIsPricedPerKilo() {
        val l = Shopping.line(p(unit = Measure.WEIGHT, buy = 800_000, listQty = 1_500.0), ShopDraft())
        assertEquals(1_200_000L, l.total)
        assertEquals(800_000L, l.newBuy)
    }

    @Test fun boxLine() {
        val l = Shopping.line(p(box = 10, listQty = 20.0), ShopDraft(byBox = true, price = 9_000))
        assertEquals(18_000L, l.total)
        assertEquals(900L, l.newBuy)
        assertEquals(9_000L, l.newBoxBuy)
    }

    @Test fun materialHasNoSellPriceUnlessSoldInBulk() {
        assertNull(Shopping.line(p(kind = "INGREDIENT", listQty = 1.0), ShopDraft()).newSell)
        assertTrue(p(kind = "INGREDIENT", category = "قهوه فله").sellable)
    }
}
