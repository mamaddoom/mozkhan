package com.mozkhan.shop.util

import com.mozkhan.shop.data.MOVE_LOOSE_OUT
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.data.StockMove

private const val DAY = 86_400_000L

/** why a product has to be bought, the most pressing first */
enum class Urgency(val fa: String) {
    OUT("تمام شده"), URGENT("تا چند روز تمام می‌شود"), SOON("رو به اتمام"), MIN("زیر حداقل موجودی")
}

/** One product to buy. [qty] = suggested amount in base units, rounded up to whole boxes / half kilos. */
data class BuyTip(
    val p: ProductWithStock,
    val urgency: Urgency,
    val qty: Double,
    /** sold or used per day, base units */
    val daily: Double,
    /** days the current stock lasts; null = no sales to judge by */
    val coverDays: Double?,
    /** +1 selling faster this week than this month, -1 slower, 0 steady */
    val trend: Int,
    val sold30: Double,
    val supplier: String = "",
) {
    val cost: Long get() = BuyAdvisor.cost(p, qty)
    /** profit a day without it would lose */
    val dailyProfit: Long get() = if (p.baseSell > p.baseCost) Math.round(daily * (p.baseSell - p.baseCost)) else 0
}

/** Money sitting on the shelf. [idleDays] = days without a sale (null = sells, but there is far too much of it). */
data class SlowTip(val p: ProductWithStock, val idleDays: Int?, val coverDays: Double?, val frozen: Long)

data class BuyAdvice(val more: List<BuyTip> = emptyList(), val less: List<SlowTip> = emptyList(), val coverDays: Int = 14)

/**
 * Buying advice (pure, unit tested), worked out from the stock movements so that cafe ingredients and packs opened into
 * loose pieces are counted too, not only invoice lines.
 * - speed of sale: 40% last week, 40% last month, 20% last three months. Days the shelf was empty do not count (nothing
 *   could be sold), and a new product is judged only by the days it has existed.
 * - buy when the stock (plus what is already on the shopping list) lasts less than [advise]'s coverDays or is under the
 *   minimum; enough for coverDays plus the days the goods take to arrive.
 */
object BuyAdvisor {
    const val HISTORY_DAYS = 90
    private const val LEAD_DAYS = 3

    fun advise(
        products: List<ProductWithStock>, moves: List<StockMove>, firstSeen: Map<String, Long>,
        now: Long = System.currentTimeMillis(), coverDays: Int = 14, suppliers: Map<String, String> = emptyMap(),
    ): BuyAdvice {
        val today = Jalali.startOfDay(now)
        val byProduct = moves.groupBy { it.productId }
        val more = ArrayList<BuyTip>()
        val less = ArrayList<SlowTip>()
        for (p in products) {
            if (!p.trackStock || p.isLoose) continue // loose pieces are made from packs, not bought
            val mine = byProduct[p.id].orEmpty()
            val first = firstSeen[p.id] ?: mine.minOfOrNull { it.ts } ?: now
            // whole days the product has existed, today included
            val age = (((today - Jalali.startOfDay(first) + DAY / 2) / DAY).toInt() + 1).coerceIn(1, HISTORY_DAYS)

            // day 0 = today, going back
            val demand = DoubleArray(HISTORY_DAYS)
            val delta = DoubleArray(HISTORY_DAYS)
            for (m in mine) {
                val d = ((today - Jalali.startOfDay(m.ts) + DAY / 2) / DAY).toInt()
                if (d >= HISTORY_DAYS) continue
                val i = d.coerceAtLeast(0)
                delta[i] += m.qty
                if (m.reason == "SALE" || m.reason == "CONSUME" || m.reason == "RETURN" || m.reason == MOVE_LOOSE_OUT) demand[i] -= m.qty
            }
            // empty[i]: the shelf was empty all of that day (walked back from today's stock)
            val empty = BooleanArray(HISTORY_DAYS)
            var end = p.stock
            for (i in 0 until HISTORY_DAYS) {
                val start = end - delta[i]
                empty[i] = start <= 0 && end <= 0 && demand[i] <= 0
                end = start
            }

            fun sold(window: Int) = (0 until minOf(window, age)).sumOf { demand[it] }.coerceAtLeast(0.0)
            fun rate(window: Int): Double {
                val span = minOf(window, age)
                val open = (0 until span).count { !empty[it] }
                // at least a week: the sales of one or two days are not a daily rate yet
                return sold(window) / maxOf(open, 7)
            }
            val week = rate(7)
            val month = rate(30)
            val daily = 0.4 * week + 0.4 * month + 0.2 * rate(HISTORY_DAYS)
            val stock = p.stock.coerceAtLeast(0.0)
            val cover = if (daily > 0) stock / daily else null

            // ---- buy
            val position = stock + p.listQty
            val underMin = p.minStock > 0 && position <= p.minStock
            // a piece or two in three months is not worth restocking while there is still some
            val rare = !p.isMeasured && sold(HISTORY_DAYS) < 2 && stock > 0 && p.minStock <= 0
            val runsOut = daily > 0 && !rare && position / daily < coverDays
            if (underMin || runsOut) {
                val need = maxOf(daily * (coverDays + LEAD_DAYS), p.minStock * 2) - position
                if (need > 0) {
                    val urgency = when {
                        stock <= 0 -> Urgency.OUT
                        cover != null && cover <= LEAD_DAYS -> Urgency.URGENT
                        runsOut -> Urgency.SOON
                        else -> Urgency.MIN
                    }
                    val trend = if (age < 14) 0 else if (week > month * 1.3) 1 else if (week < month * 0.7) -1 else 0
                    more += BuyTip(p, urgency, roundUp(p, need), daily, cover, trend, sold(30), suppliers[p.id].orEmpty())
                }
                continue
            }

            // ---- do not buy
            if (stock <= 0) continue
            if (age >= 30 && sold(30) <= 0) {
                val lastSale = (0 until HISTORY_DAYS).firstOrNull { demand[it] > 0 }
                less += SlowTip(p, lastSale ?: age, cover, p.stockValue)
            } else if (age >= 14 && cover != null && cover > maxOf(60, coverDays * 3)) {
                val extra = stock - daily * coverDays
                less += SlowTip(p, null, cover, Math.round(extra * p.baseCost))
            }
        }
        return BuyAdvice(
            more = more.sortedWith(compareBy<BuyTip> { it.urgency }.thenByDescending { it.dailyProfit }.thenBy { it.coverDays ?: 0.0 }),
            less = less.sortedByDescending { it.frozen },
            coverDays = coverDays,
        )
    }

    /** one buying step in base units: a box, half a kilo / litre, a piece */
    fun step(p: ProductWithStock): Double =
        if (p.isMeasured) 500.0 else Shopping.boxSize(p).takeIf { it > 0 }?.toDouble() ?: 1.0

    fun roundUp(p: ProductWithStock, need: Double): Double = Math.ceil(need / step(p) - 1e-9).coerceAtLeast(1.0) * step(p)

    fun cost(p: ProductWithStock, qty: Double): Long {
        val box = Shopping.boxSize(p)
        return if (box > 0 && p.boxBuyPrice > 0) Math.round(qty / box * p.boxBuyPrice) else Math.round(qty * p.baseCost)
    }
}
