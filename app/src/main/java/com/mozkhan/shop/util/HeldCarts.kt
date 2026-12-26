package com.mozkhan.shop.util

import com.mozkhan.shop.data.CUSTOM_ID
import com.mozkhan.shop.data.CartLine
import com.mozkhan.shop.data.Measure
import com.mozkhan.shop.data.ProductWithStock
import org.json.JSONArray
import org.json.JSONObject

/** A cart put aside while another customer is served. Kept on this phone only. */
data class HeldCart(val id: String, val ts: Long, val name: String, val discount: Long, val lines: List<HeldLine>) {
    val total get() = HeldCarts.total(this)
}

/** [price] is what the cart line held: per piece / carton, or per kilogram for weighed goods. */
data class HeldLine(val productId: String, val name: String, val qty: Double, val price: Long, val box: Boolean, val cost: Double?, val weighed: Boolean)

object HeldCarts {
    fun of(line: CartLine) = HeldLine(line.product.id, line.product.name, line.qty, line.price, line.box, line.costOverride, line.product.isWeight)

    /** The cart line again with today's product data but the price the customer was told; null = the product is gone. */
    fun restore(l: HeldLine, byId: Map<String, ProductWithStock>): CartLine? {
        val p = if (l.productId == CUSTOM_ID) ProductWithStock(
            CUSTOM_ID, l.name, null, "متفرقه", Measure.PIECE, 0, l.price, 0.0, false, false, 0.0, trackStock = false,
        ) else byId[l.productId] ?: return null
        return CartLine(p, l.qty, l.price, l.box, l.cost)
    }

    /** weighed lines are priced per kilogram and counted in grams */
    fun lineTotal(l: HeldLine): Long = Math.round(l.qty * (if (l.weighed) l.price / 1000.0 else l.price.toDouble()))

    fun total(h: HeldCart): Long = (h.lines.sumOf { lineTotal(it) } - h.discount).coerceAtLeast(0)

    fun toJson(list: List<HeldCart>): String = JSONArray().apply {
        list.forEach { h ->
            put(JSONObject().put("id", h.id).put("ts", h.ts).put("name", h.name).put("discount", h.discount).put("lines", JSONArray().apply {
                h.lines.forEach { l ->
                    put(JSONObject().put("p", l.productId).put("n", l.name).put("q", l.qty).put("pr", l.price).put("b", l.box).put("w", l.weighed)
                        .apply { l.cost?.let { put("c", it) } })
                }
            }))
        }
    }.toString()

    fun fromJson(text: String): List<HeldCart> = runCatching {
        val a = JSONArray(text)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val ls = o.getJSONArray("lines")
            HeldCart(o.getString("id"), o.getLong("ts"), o.optString("name"), o.optLong("discount"), (0 until ls.length()).map { j ->
                val l = ls.getJSONObject(j)
                HeldLine(l.getString("p"), l.optString("n"), l.getDouble("q"), l.getLong("pr"), l.optBoolean("b"), if (l.has("c")) l.getDouble("c") else null, l.optBoolean("w"))
            })
        }
    }.getOrDefault(emptyList())
}
