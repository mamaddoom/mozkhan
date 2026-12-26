package com.mozkhan.shop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.Cheque
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.PayMethods

/**
 * The purchase report of the chosen period: the total at the top, then every purchase with how it was paid (cash, or which
 * cheque). A purchase can be pointed at a cheque (or back to cash) right here; one cheque may pay many purchases.
 */
internal fun LazyListScope.purchaseSection(
    vm: MainVm, r: ReportData, cur: Currency, cheques: List<Cheque>,
    query: String, onQuery: (String) -> Unit,
    onVoid: (PurchaseRow) -> Unit, onLink: (PurchaseRow) -> Unit,
) {
    val q = Fmt.normalize(query).trim()
    val rows = r.purchaseRows.filter { q.isEmpty() || it.productName.contains(q, true) || it.supplier.contains(q, true) }
    val byCheque = cheques.associateBy { it.id }
    val total = rows.sumOf { it.cost }
    // a split row is shared out by its parts (scaled to the row cost)
    fun part(x: PurchaseRow, m: String): Long = when {
        !PayMethods.isMix(x.payment) -> if ((x.payment.ifEmpty { if (x.chequeId != null) PayMethods.CHEQUE else PayMethods.CASH }) == m) x.cost else 0
        else -> PayMethods.parts(x.payment, x.cost).let { p -> Math.round(x.cost.toDouble() * (p[m] ?: 0) / p.values.sum().coerceAtLeast(1)) }
    }
    val byChequeSum = rows.sumOf { part(it, PayMethods.CHEQUE) }
    val cashSum = rows.sumOf { part(it, PayMethods.CASH) }
    val otherSum = total - byChequeSum - cashSum

    item(key = "ptotal") {
        AppCard(container = MaterialTheme.extra.warn.copy(alpha = 0.10f)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text(if (q.isEmpty()) "مبلغ کل خرید این بازه" else "مبلغ کل خرید (طبق جستجو)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.extra.warn)
                Text(Fmt.money(total, cur), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.extra.warn)
                Text(
                    Fmt.digits("${rows.size} خرید") + if (r.purchasesEstimated && rows.any { it.estimated }) " • بعضی مبلغ‌ها تخمینی‌اند (قیمت خرید قدیمی ثبت نشده بود)" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    item(key = "pkpi") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Kpi("نقدی", Fmt.money(cashSum, cur), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            Kpi("با چک", Fmt.money(byChequeSum, cur), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            if (otherSum > 0) Kpi("کارت و سایر", Fmt.money(otherSum, cur), MaterialTheme.extra.profit, Modifier.weight(1f))
        }
    }
    item(key = "psearch") {
        SearchField(query, onQuery, "جستجو در خریدها (کالا یا فروشنده)", Modifier.fillMaxWidth()) { ScanNameButton(vm, onQuery) }
    }
    if (rows.isEmpty()) item(key = "pempty") {
        EmptyState(Icons.Filled.ShoppingCart, "خریدی ثبت نشده", "از «خرید جدید» در صفحهٔ کالا یا انبار کافه استفاده کنید.")
    }
    items(rows, key = { "p" + it.docId + it.ts + it.productName }) { pr ->
        AppCard {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(pr.productName + " × " + Fmt.qtyOf(pr.qty, pr.unit), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(
                            Jalali.dateTime(pr.ts) + (if (pr.supplier.isNotBlank()) " • ${pr.supplier}" else "") + (if (pr.estimated) " • تخمینی" else ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(Fmt.money(pr.cost, cur), color = MaterialTheme.extra.warn, style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { onVoid(pr) }) { Icon(Icons.Filled.DeleteOutline, "ابطال خرید", tint = MaterialTheme.colorScheme.error) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val c = pr.chequeId?.let { byCheque[it] }
                    when {
                        pr.chequeId == null -> Pill(if (pr.payment.isEmpty()) "نقدی" else PayMethods.label(pr.payment), MaterialTheme.colorScheme.primary)
                        c == null -> Pill("چک حذف‌شده", MaterialTheme.colorScheme.error)
                        else -> Pill("چک " + Fmt.digits(c.number) + " • " + Jalali.date(c.dueDate) + " • " + chequeStatusFa(c.status), MaterialTheme.colorScheme.secondary)
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = { onLink(pr) }) {
                        Icon(Icons.Filled.Link, null, Modifier.padding(end = 4.dp))
                        Text(if (pr.chequeId == null) "اتصال به چک" else "تغییر چک")
                    }
                }
            }
        }
    }
}
