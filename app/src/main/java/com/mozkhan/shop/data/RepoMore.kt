package com.mozkhan.shop.data

import androidx.room.withTransaction
import com.mozkhan.shop.sync.CloudSync
import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.PayMethods
import java.util.UUID

/** A sale whose note starts with this is a return of the invoice named after it. */
/** Amounts in the audit log, grouped by thousands. */
internal fun logMoney(toman: Long) = com.mozkhan.shop.util.Fmt.money(toman, com.mozkhan.shop.util.Currency.TOMAN)

const val RETURN_PREFIX = "RET:"

val Sale.isReturn get() = note.startsWith(RETURN_PREFIX)
val Sale.returnOf get() = if (isReturn) note.removePrefix(RETURN_PREFIX) else null

/** Lines of an invoice that are the same goods at the same price, and how much of them can still come back. */
data class Returnable(val key: String, val item: SaleItem, val sold: Double, val returned: Double) {
    val left get() = (sold - returned).coerceAtLeast(0.0)
}

private fun SaleItem.returnKey() = "$productId|$name|$unitPrice"

// ------------------------------------------------------------------ audit log
/** Writes one audit line; call it inside the transaction of the change it describes. */
suspend fun Repo.log(action: String, detail: String) {
    val now = System.currentTimeMillis()
    val r = Rec(UUID.randomUUID().toString(), REC_LOG, action, prefs.deviceName, 0, now, detail, false, now)
    db.records().upsert(r)
    sync.enqueue(CloudSync.RECORDS, r.id)
}

// ------------------------------------------------------------------ small ledgers
suspend fun Repo.saveRecord(r: Rec) {
    val now = maxOf(System.currentTimeMillis(), (db.records().get(r.id)?.updatedAt ?: 0L) + 1)
    db.withTransaction { db.records().upsert(r.copy(updatedAt = now)); sync.enqueue(CloudSync.RECORDS, r.id) }
}

suspend fun Repo.deleteRecord(id: String) {
    val r = db.records().get(id) ?: return
    if (r.deleted) return
    db.withTransaction {
        saveRecord(r.copy(deleted = true))
        if (r.type != REC_LOG) log("حذف " + recordName(r.type), listOf(r.title, r.party).filter { it.isNotBlank() }.joinToString(" ") + " " + logMoney(kotlin.math.abs(r.amount)))
    }
}

private fun recordName(type: String) = when (type) {
    REC_SUPPLIER_PAY -> "پرداخت به تأمین‌کننده"
    REC_SUPPLIER_DEBT -> "بدهی تأمین‌کننده"
    REC_OWNER -> "برداشت/واریز"
    REC_RECURRING -> "هزینهٔ تکراری"
    REC_EVENT -> "رویداد تقویم"
    REC_SUPPLIER -> "تأمین‌کننده"
    else -> "ردیف"
}

/**
 * Books the monthly expenses that have come due. The id holds the month, so running it again — here or on the other
 * phone — never books one twice, and a deleted one is not brought back. Returns how many were booked.
 */
suspend fun Repo.runRecurring(now: Long = System.currentTimeMillis()): Int {
    var booked = 0
    val j = Jalali.of(now)
    for (r in db.records().list(listOf(REC_RECURRING))) {
        val due = recurringDue(r, j.y, j.m)
        if (now < due || due < Jalali.startOfDay(r.ts)) continue
        val id = "rec-${r.id}-${j.y}-${j.m}"
        if (db.expenses().byId(id) != null) continue
        db.withTransaction { db.expenses().upsert(Expense(id, r.title, r.amount, due, false, now)); sync.enqueue(CloudSync.EXPENSES, id) }
        booked++
    }
    return booked
}

/** The day a monthly expense falls on in Jalali month [m] (the 31st of a short month is its last day). */
fun recurringDue(r: Rec, y: Int, m: Int): Long =
    Jalali.startOfJalali(y, m, (r.extra.toIntOrNull() ?: 1).coerceIn(1, Jalali.monthLength(y, m)))

// ------------------------------------------------------------------ returns
suspend fun Repo.returnable(saleId: String): List<Returnable> {
    val sold = itemsOf(saleId).filter { it.qty > 0 }
    val back = db.sales().returnsOf(RETURN_PREFIX + saleId).filter { !it.voided }.flatMap { itemsOf(it.id) }.groupBy { it.returnKey() }
    return sold.groupBy { it.returnKey() }.map { (k, l) ->
        Returnable(k, l.first(), l.sumOf { it.qty }, -(back[k]?.sumOf { it.qty } ?: 0.0))
    }
}

/**
 * Takes goods of an invoice back. The return is an invoice of its own with negative quantities and money, so every
 * report, the cash drawer and the customer's account follow by themselves. [refund] = how the money is given back.
 */
suspend fun Repo.returnItems(saleId: String, qtys: Map<String, Double>, refund: String): Sale {
    val orig = db.sales().sale(saleId) ?: error("فاکتور پیدا نشد")
    require(!orig.voided && !orig.isReturn) { "از این فاکتور نمی‌شود مرجوعی گرفت" }
    require(refund != PayMethods.CREDIT || orig.customerId != null) { "این فاکتور مشتری ندارد" }
    val groups = returnable(saleId)
    val picked = groups.mapNotNull { g -> qtys[g.key]?.takeIf { it > 0 }?.let { g to it } }
    require(picked.isNotEmpty()) { "کالایی انتخاب نشده" }
    require(picked.all { (g, q) -> q <= g.left + 0.0001 }) { "بیشتر از مقدار فروخته‌شده نمی‌شود برگرداند" }

    val now = System.currentTimeMillis()
    val id = UUID.randomUUID().toString()
    val items = picked.map { (g, q) -> g.item.copy(id = UUID.randomUUID().toString(), saleId = id, qty = -q) }
    val subtotal = items.sumOf { it.lineTotal }
    // the invoice discount comes back in proportion; the last return takes exactly what is left (no rounding drift)
    val everything = groups.all { g -> g.left - (qtys[g.key] ?: 0.0) < 0.0001 }
    val refunded = db.sales().returnsOf(RETURN_PREFIX + saleId).filter { !it.voided }.sumOf { it.total }
    val total = if (everything) -(orig.total + refunded)
    else if (orig.subtotal > 0) Math.round(subtotal * (orig.total.toDouble() / orig.subtotal)) else subtotal
    val sale = Sale(
        id, now, subtotal, subtotal - total, total, items.sumOf { it.lineCost }, refund, RETURN_PREFIX + saleId,
        false, now, if (refund == PayMethods.CREDIT) orig.customerId else null, prefs.deviceName,
    )
    // only goods that left the stock with the sale come back (a made drink does not return its ingredients)
    val stocked = db.stock().movesOf(saleId).filter { it.reason == "SALE" }.map { it.productId }.toSet()
    val moves = items.filter { it.productId in stocked }.map { StockMove(UUID.randomUUID().toString(), it.productId, -it.qty, "RETURN", id, now, it.unitCost) }
    db.withTransaction {
        db.sales().insertSale(sale)
        db.sales().insertItems(items)
        db.stock().insertAll(moves)
        sync.enqueue(CloudSync.SALES, id); sync.enqueue(CloudSync.ITEMS, items.map { it.id }); sync.enqueue(CloudSync.MOVES, moves.map { it.id })
        log("مرجوعی کالا", items.joinToString("، ") { it.name } + " — مبلغ " + logMoney(-total))
    }
    return sale
}

/** Corrects how a recorded invoice was paid. */
suspend fun Repo.changeSalePayment(saleId: String, payment: String, customerId: String?) {
    val s = db.sales().sale(saleId) ?: return
    if (s.voided) return
    val credit = PayMethods.amount(payment, 1, PayMethods.CREDIT) > 0
    require(!credit || customerId != null) { "برای نسیه مشتری را انتخاب کنید" }
    val now = maxOf(System.currentTimeMillis(), s.updatedAt + 1)
    db.withTransaction {
        db.sales().insertSale(s.copy(payment = payment, customerId = if (credit) customerId else null, updatedAt = now))
        sync.enqueue(CloudSync.SALES, saleId)
        log("تغییر روش پرداخت", "فاکتور " + logMoney(s.total) + ": " + PayMethods.label(s.payment) + " ← " + PayMethods.label(payment))
    }
}

// ------------------------------------------------------------------ suppliers
data class SupplierAccount(val name: String, val bought: Long, val onCredit: Long, val paid: Long, val last: Long) {
    val debt get() = onCredit - paid
}

/** Every supplier named on a purchase or payment. Only the "on credit" part of a purchase is owed. */
fun supplierAccounts(docs: List<StockDoc>, records: List<Rec>): List<SupplierAccount> {
    val buys = docs.filter { it.kind == "PURCHASE" && !it.voided && it.note.isNotBlank() }.groupBy { it.note.trim() }
    val money = records.filter { !it.deleted && it.party.isNotBlank() && (it.type == REC_SUPPLIER_PAY || it.type == REC_SUPPLIER_DEBT || it.type == REC_SUPPLIER) }.groupBy { it.party.trim() }
    return (buys.keys + money.keys).map { name ->
        val d = buys[name].orEmpty()
        val r = money[name].orEmpty()
        SupplierAccount(
            name, d.sumOf { it.cost },
            d.sumOf { PayMethods.amount(it.payment, it.cost, PayMethods.CREDIT) } + r.filter { it.type == REC_SUPPLIER_DEBT }.sumOf { it.amount },
            r.filter { it.type == REC_SUPPLIER_PAY }.sumOf { it.amount },
            maxOf(d.maxOfOrNull { it.ts } ?: 0, r.maxOfOrNull { it.ts } ?: 0),
        )
    }.sortedWith(compareByDescending<SupplierAccount> { it.debt > 0 }.thenByDescending { it.debt }.thenByDescending { it.last })
}
