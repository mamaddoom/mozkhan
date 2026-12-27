package com.mozkhan.shop.util

import com.mozkhan.shop.data.CreditPayment
import com.mozkhan.shop.data.ItemRow
import com.mozkhan.shop.data.Sale
import com.mozkhan.shop.data.Totals

/**
 * Money of a sale counts on the day it is received (pure, unit tested): the part paid at the register on the day of the
 * invoice, the credit ("نسیه") part on the day the customer settles it. A settlement pays the customer's oldest open
 * invoice first; revenue and cost follow in the same proportion.
 */
object Realize {
    /** [share] of a sale's revenue and cost that belongs to time [ts] */
    data class Part(val ts: Long, val share: Double)

    private class Open(val sale: Sale, var left: Long)

    /** [sales] = live invoices and returns that have a credit part. Returns the parts of each, its own day first. */
    fun parts(sales: List<Sale>, payments: List<CreditPayment>): Map<String, List<Part>> {
        val out = HashMap<String, MutableList<Part>>()
        fun add(s: Sale, ts: Long, amount: Long) {
            if (amount == 0L || s.total == 0L) return
            out.getOrPut(s.id) { mutableListOf() }.add(Part(ts, amount.toDouble() / s.total))
        }
        val credit = sales.filter { it.customerId != null && PayMethods.amount(it.payment, it.total, PayMethods.CREDIT) != 0L }
        credit.forEach { out[it.id] = mutableListOf() }
        val paid = payments.filter { !it.deleted }.groupBy { it.customerId }

        for ((customer, mine) in credit.groupBy { it.customerId!! }) {
            val open = LinkedHashMap<String, Open>()
            var advance = 0L // money of this customer not yet used by an invoice
            // (time, sale or payment); at the same moment an invoice comes before the money for it
            val events: List<Triple<Long, Sale?, Long>> =
                (mine.map { Triple(it.ts, it, 0L) } + paid[customer].orEmpty().map { Triple(it.ts, null as Sale?, it.amount) })
                    .sortedWith(compareBy({ it.first }, { if (it.second != null) 0 else 1 }))
            for ((ts, sale, money) in events) {
                if (sale == null) {
                    var rest = money
                    for (o in open.values) {
                        val take = minOf(rest, o.left)
                        if (take <= 0) continue
                        add(o.sale, ts, take); o.left -= take; rest -= take
                    }
                    advance += rest
                    continue
                }
                val owed = PayMethods.amount(sale.payment, sale.total, PayMethods.CREDIT)
                add(sale, sale.ts, sale.total - owed)
                if (owed > 0) {
                    val used = minOf(advance, owed)
                    add(sale, ts, used); advance -= used
                    open[sale.id] = Open(sale, owed - used)
                } else {
                    // goods came back against the debt: first the invoice they came from, then the oldest ones
                    var back = -owed
                    val order = listOfNotNull(open[sale.note.removePrefix("RET:")]) + open.values
                    for (o in order) {
                        val take = minOf(back, o.left)
                        o.left -= take; back -= take
                    }
                    // what was already paid for goes out again today
                    add(sale, ts, -back); advance += back
                }
            }
        }
        // credit without a customer cannot ever be settled: it stays on its own day
        return out
    }

    /**
     * The sold lines as money for [from]..[to]. [inRange] = lines of the invoices dated in the range, [creditRows] = lines
     * of every invoice named in [parts]. A line dated in the range stays (with what was received then, maybe nothing)
     * so quantities and invoice counts do not change; money received later comes in as extra lines marked [ItemRow.later].
     */
    fun rows(inRange: List<ItemRow>, creditRows: List<ItemRow>, parts: Map<String, List<Part>>, from: Long, to: Long): List<ItemRow> {
        val out = inRange.filterTo(ArrayList()) { it.saleId !in parts }
        for (r in creditRows) {
            val p = parts[r.saleId] ?: continue
            if (r.ts in from..to) out.add(r.copy(share = p.filter { it.ts == r.ts }.sumOf { it.share }))
            p.filter { it.ts != r.ts && it.ts in from..to }.forEach { out.add(r.copy(ts = it.ts, share = it.share, later = true)) }
        }
        return out
    }

    /** revenue / cost / number of invoices of [sales] (the ones dated in the range) and [credit] ones, by money received */
    fun totals(sales: List<Sale>, credit: List<Sale>, parts: Map<String, List<Part>>, from: Long, to: Long): Totals {
        var revenue = 0.0; var cost = 0.0
        sales.filter { !it.voided && it.id !in parts }.forEach { revenue += it.total; cost += it.cost }
        for (s in credit) {
            val share = parts[s.id]?.filter { it.ts in from..to }?.sumOf { it.share } ?: continue
            revenue += s.total * share; cost += s.cost * share
        }
        return Totals(Math.round(revenue), Math.round(cost), sales.count { !it.voided })
    }
}
