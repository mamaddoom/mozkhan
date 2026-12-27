package com.mozkhan.shop.util

import com.mozkhan.shop.data.Measure
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.ui.ShopDraft

/** Rules of the shopping list (pure, unit tested). */
object Shopping {
    data class Line(
        val qtyBase: Double, val unitCost: Double, val price: Long,
        val newBuy: Long, val newSell: Long?, val newBoxBuy: Long?, val newBoxSell: Long? = null,
    ) {
        val total: Long get() = Math.round(qtyBase * unitCost)
        val valid: Boolean get() = qtyBase > 0 && price > 0
    }

    fun isShort(p: ProductWithStock) = p.trackStock && (p.low || p.stock <= 0)

    /** base units in one counted unit: a box, a kilo / litre, or a piece */
    fun factor(p: ProductWithStock, byBox: Boolean, grams: Boolean = false): Double = when {
        byBox && canBox(p) -> boxSize(p).toDouble()
        grams && p.isWeight -> 1.0
        p.isMeasured -> 1000.0
        else -> 1.0
    }

    /** packs of cigarettes per box when the product does not say */
    const val SMOKE_BOX = 10

    /** cigarettes and tobacco are always bought by the box, defined or not */
    private fun isSmoke(p: ProductWithStock) = !p.isLoose && (
        (p.tagList + p.category).any { it.contains("سیگار") || it.contains("تنباکو") } ||
            p.name.startsWith("سیگار ") || p.name.startsWith("تنباکو ")
        )

    /** pieces in one purchase box; 0 = not bought by the box */
    fun boxSize(p: ProductWithStock): Int = when {
        p.unit != Measure.PIECE -> 0
        p.boxSize > 1 -> p.boxSize
        isSmoke(p) -> SMOKE_BOX
        else -> 0
    }

    /** goods counted by the box are bought by the box unless "piece" was chosen for them */
    fun canBox(p: ProductWithStock) = boxSize(p) > 0

    /** [alt] = the other unit was chosen: pieces instead of boxes, grams instead of kilos */
    fun boxMode(p: ProductWithStock, alt: Boolean) = canBox(p) && !alt
    fun gramMode(p: ProductWithStock, alt: Boolean) = p.isWeight && alt

    fun unitName(p: ProductWithStock, alt: Boolean): String = when {
        boxMode(p, alt) -> "باکس"
        gramMode(p, alt) -> "گرم"
        p.isWeight -> "کیلو"
        p.isVolume -> "لیتر"
        else -> "عدد"
    }

    fun unitFactor(p: ProductWithStock, alt: Boolean) = factor(p, boxMode(p, alt), gramMode(p, alt))

    /** how much one press of + / - changes, in the chosen unit */
    fun unitStep(p: ProductWithStock, alt: Boolean): Double = if (gramMode(p, alt)) 100.0 else 1.0

    /** "۲ باکس (۲۴ عدد)", "۵۰۰ گرم" */
    fun qtyText(p: ProductWithStock, qtyBase: Double, alt: Boolean): String {
        val n = Fmt.digits(plain(qtyBase / unitFactor(p, alt))) + " " + unitName(p, alt)
        return if (boxMode(p, alt)) n + " (" + Fmt.digits(plain(qtyBase)) + " عدد)" else n
    }

    /** what adding a product puts on the list: the quantity defined for it, else one box / kilo / piece */
    fun defaultQty(p: ProductWithStock, alt: Boolean = false): Double =
        if (p.buyQty > 0) p.buyQty else if (p.isMeasured) 1000.0 else if (boxMode(p, alt)) boxSize(p).toDouble() else 1.0

    fun line(p: ProductWithStock, d: ShopDraft): Line {
        val boxed = d.byBox && canBox(p)
        val size = boxSize(p)
        val price = d.price ?: if (!boxed) p.buyPrice else if (p.boxBuyPrice > 0) p.boxBuyPrice else p.buyPrice * size
        val unitCost = if (boxed) price.toDouble() / size else if (p.isMeasured) price / 1000.0 else price.toDouble()
        return Line(
            p.listQty, unitCost, price,
            newBuy = if (boxed) Math.round(price.toDouble() / size) else price,
            newSell = if (p.sellable) d.sell ?: p.sellPrice else null,
            newBoxBuy = if (boxed) price else null,
            newBoxSell = if (p.hasBox && p.sellable) d.boxSell ?: p.boxSellPrice else null,
        )
    }

    /** "2" or "1.5" for an input field */
    fun plain(v: Double): String = java.math.BigDecimal(v).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}

/** What is wrong with selling at [sell] something bought at [buy] (both for the same unit); null = fine. */
fun marginWarning(buy: Long, sell: Long, minPercent: Int): String? = when {
    buy <= 0 || sell <= 0 -> null
    sell < buy -> "قیمت فروش کمتر از قیمت خرید است؛ با هر فروش ضرر می‌کنید."
    (sell - buy) * 100 < buy * minPercent -> "سود این کالا کمتر از " + Fmt.digits("$minPercent") + "٪ است."
    else -> null
}
