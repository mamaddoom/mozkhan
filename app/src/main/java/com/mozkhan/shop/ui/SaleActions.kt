package com.mozkhan.shop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.Returnable
import com.mozkhan.shop.data.Sale
import com.mozkhan.shop.data.isReturn
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.PayMethods

/** Plain payment methods for an existing invoice: a split cannot be typed here, "credit" needs a customer. */
@Composable
private fun MethodChips(vm: MainVm, selected: String, withCredit: Boolean, onSelect: (String) -> Unit) {
    val methods by vm.prefs.payMethods.collectAsState()
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(methods.filter { it.enabled && it.id != PayMethods.MIX && (withCredit || it.id != PayMethods.CREDIT) }, key = { it.id }) { m ->
            FilterChip(selected == m.id, { onSelect(m.id) }, label = { Text(m.name) })
        }
    }
}

/** Pick what comes back and how the money is returned. */
@Composable
fun ReturnDialog(vm: MainVm, s: Sale, cur: Currency, onDismiss: () -> Unit, onDone: () -> Unit) {
    var lines by remember { mutableStateOf<List<Returnable>?>(null) }
    LaunchedEffect(s.id) { lines = vm.returnable(s.id) }
    val qty = remember { mutableStateMapOf<String, Double>() }
    var refund by remember { mutableStateOf(if (s.customerId != null && s.payment == PayMethods.CREDIT) PayMethods.CREDIT else PayMethods.CASH) }
    var sent by remember { mutableStateOf(false) }
    val factor = if (s.subtotal > 0) s.total.toDouble() / s.subtotal else 1.0
    val back = Math.round(lines.orEmpty().sumOf { (qty[it.key] ?: 0.0) * it.item.unitPrice } * factor)
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مرجوعی کالا") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val list = lines
                if (list != null && list.none { it.left > 0 }) Text("همهٔ کالاهای این فاکتور قبلاً برگشته‌اند.")
                list.orEmpty().filter { it.left > 0 }.forEach { r ->
                    val q = qty[r.key] ?: 0.0
                    val step = if (r.item.isWeight) 100.0 else 1.0
                    Column {
                        Text(r.item.name + " — حداکثر " + Fmt.qty(r.left, r.item.isWeight), style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            QtyStepper(onPlus = { qty[r.key] = minOf(r.left, q + step) }, onMinus = { qty[r.key] = maxOf(0.0, q - step) }) {
                                Text("  " + Fmt.qty(q, r.item.isWeight) + "  ", style = MaterialTheme.typography.titleSmall)
                            }
                            TextButton(onClick = { qty[r.key] = r.left }) { Text("همه") }
                        }
                    }
                }
                Text("پول چطور برگردد؟", style = MaterialTheme.typography.labelLarge)
                MethodChips(vm, refund, s.customerId != null) { refund = it }
                SumRow("مبلغ برگشتی", Fmt.money(back, cur), MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !sent && qty.values.any { it > 0 }, onClick = {
                if (!sent) { sent = true; vm.returnItems(s.id, qty.toMap(), refund, onDone) }
            }) { Text("ثبت مرجوعی") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
fun ChangePaymentDialog(vm: MainVm, s: Sale, onDismiss: () -> Unit, onDone: () -> Unit) {
    val debts by vm.debtors.collectAsState()
    var pay by remember { mutableStateOf(if (PayMethods.isMix(s.payment)) PayMethods.CASH else s.payment) }
    var customer by remember { mutableStateOf(s.customerId) }
    val methods by vm.prefs.payMethods.collectAsState()
    var split by remember { mutableStateOf(PayMethods.isMix(s.payment)) }
    val amounts = remember { mutableStateMapOf<String, Long>().apply { if (PayMethods.isMix(s.payment)) putAll(PayMethods.parts(s.payment, s.total)) } }
    val parts = methods.filter { (it.enabled || it.id in amounts) && it.id != PayMethods.MIX }
    val next = if (split) PayMethods.encode(amounts.toMap()) else pay
    val credit = if (split) (amounts[PayMethods.CREDIT] ?: 0) > 0 else pay == PayMethods.CREDIT
    val complete = !split || (amounts.values.sum() == s.total && amounts.values.all { it >= 0 })
    val changed = next != s.payment || (credit && customer != s.customerId)
    val cur by vm.currency.collectAsState()
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تغییر روش پرداخت") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الان: " + payFa(s.payment), style = MaterialTheme.typography.bodySmall)
                MethodChips(vm, if (split) "" else pay, true) { pay = it; split = false }
                // a return gives money back one way only
                if (!s.isReturn) FilterChip(split, { split = !split }, label = { Text("ترکیبی") })
                if (split) SplitFields(parts, amounts, s.total, cur)
                if (credit) {
                    Text("مشتری (بدهکار):", style = MaterialTheme.typography.labelLarge)
                    if (debts.isEmpty()) Text("اول در «نسیه و مشتریان» مشتری بسازید.", style = MaterialTheme.typography.bodySmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(debts, key = { it.customer.id }) { d -> FilterChip(customer == d.customer.id, { customer = d.customer.id }, label = { Text(d.customer.name) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = changed && complete && (!credit || customer != null), onClick = { vm.changePayment(s.id, next, customer); onDone() }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

/** The carts put aside: tap to bring one back, the cross throws it away. */
@Composable
fun HeldRow(held: List<com.mozkhan.shop.util.HeldCart>, cur: Currency, onResume: (String) -> Unit, onDrop: (String) -> Unit) {
    var drop by remember { mutableStateOf<String?>(null) }
    Column {
        Text("فاکتورهای معلق", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(held, key = { it.id }) { h ->
                InputChip(
                    false, { onResume(h.id) },
                    label = { Text(Jalali.time(h.ts) + " • " + Fmt.moneyShort(h.total, cur)) },
                    trailingIcon = { Icon(Icons.Filled.Close, "حذف فاکتور معلق", Modifier.clickable { drop = h.id }) },
                )
            }
        }
    }
    drop?.let { id ->
        ImeAlertDialog(
            onDismissRequest = { drop = null },
            title = { Text("حذف فاکتور معلق؟") },
            text = { Text("اقلام آن دور ریخته می‌شود.") },
            confirmButton = { TextButton(onClick = { onDrop(id); drop = null }) { Text("حذف", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { drop = null }) { Text("انصراف") } },
        )
    }
}
