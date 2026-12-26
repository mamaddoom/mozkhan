package com.mozkhan.shop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.FROM_TILL
import com.mozkhan.shop.data.REC_SUPPLIER
import com.mozkhan.shop.data.REC_SUPPLIER_DEBT
import com.mozkhan.shop.data.REC_SUPPLIER_PAY
import com.mozkhan.shop.data.Rec
import com.mozkhan.shop.data.SupplierAccount
import com.mozkhan.shop.data.supplierAccounts
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.PayMethods

@Composable
fun SuppliersScreen(vm: MainVm, onBack: () -> Unit) {
    val cur by vm.currency.collectAsState()
    val docs by vm.purchaseDocs.collectAsState()
    val records by vm.supplierRecords.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val accounts = remember(docs, records) { supplierAccounts(docs, records) }

    if (adding) NewSupplierDialog(accounts.map { it.name }, { adding = false }) { name, phone -> vm.addRecord(REC_SUPPLIER, phone, name, 0) }

    val selected = accounts.firstOrNull { it.name == open }
    if (selected != null) {
        androidx.activity.compose.BackHandler { open = null }
        SupplierDetail(vm, selected, docs.filter { !it.voided && it.note.trim() == selected.name }, records.filter { it.party.trim() == selected.name }, cur) { open = null }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader("تأمین‌کنندگان", onBack, subtitle = "جمع بدهی ما: " + Fmt.money(accounts.sumOf { maxOf(0L, it.debt) }, cur)) }
        item { Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("+ ثبت تأمین‌کننده") } }
        if (accounts.isEmpty()) item {
            EmptyState(Icons.Filled.LocalShipping, "هنوز تأمین‌کننده‌ای نیست", "تأمین‌کننده را ثبت کنید، یا هنگام خرید نام فروشنده را بنویسید.")
        }
        items(accounts, key = { it.name }) { a ->
            AppCard(onClick = { open = a.name }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = MaterialTheme.typography.titleSmall)
                        Text("جمع خرید: " + Fmt.moneyShort(a.bought, cur), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        if (a.debt > 0) "بدهی " + Fmt.money(a.debt, cur) else "تسویه",
                        color = if (a.debt > 0) MaterialTheme.extra.warn else MaterialTheme.extra.profit, style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun NewSupplierDialog(existing: List<String>, onDismiss: () -> Unit, onOk: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    val taken = name.trim() in existing
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تأمین‌کنندهٔ جدید") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppField(name, { name = it }, "نام", Modifier.fillMaxWidth())
                AppField(phone, { phone = it }, "تلفن (اختیاری)", Modifier.fillMaxWidth(), keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
                if (taken) Text("این نام قبلاً ثبت شده است.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !taken && !sent, onClick = { if (!sent) { sent = true; onOk(name, Fmt.normalize(phone)); onDismiss() } }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

/** The seller field of a purchase, with the known suppliers one tap away. */
@Composable
fun SupplierField(vm: MainVm, value: String, onChange: (String) -> Unit) {
    val docs by vm.purchaseDocs.collectAsState()
    val records by vm.supplierRecords.collectAsState()
    val names = remember(docs, records) { supplierAccounts(docs, records).map { it.name } }
    Column {
        AppField(value, onChange, "تأمین‌کننده / فروشنده (اختیاری)", Modifier.fillMaxWidth())
        val typed = value.trim()
        val shown = if (typed in names) names else names.filter { it.contains(typed) }
        if (shown.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it }) { n -> androidx.compose.material3.FilterChip(typed == n, { onChange(n) }, label = { Text(n) }) }
        }
    }
}

@Composable
private fun SupplierDetail(
    vm: MainVm, a: SupplierAccount, docs: List<com.mozkhan.shop.data.StockDoc>, records: List<Rec>, cur: Currency, onBack: () -> Unit,
) {
    var paying by remember { mutableStateOf(false) }
    var owing by remember { mutableStateOf(false) }
    var drop by remember { mutableStateOf<Rec?>(null) }
    val card = records.firstOrNull { it.type == REC_SUPPLIER }
    val rows = (docs.map { it.ts to (null to it) } + records.filter { it.type != REC_SUPPLIER }.map { it.ts to (it to null) }).sortedByDescending { it.first }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader(a.name, onBack, subtitle = (if (a.debt >= 0) "بدهی ما: " else "طلب ما: ") + Fmt.money(kotlin.math.abs(a.debt), cur) + (card?.title?.takeIf { it.isNotBlank() }?.let { " • " + Fmt.digits(it) } ?: "")) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { paying = true }, modifier = Modifier.fillMaxWidth()) { Text("ثبت پرداخت به تأمین‌کننده") }
                OutlinedButton(onClick = { owing = true }, modifier = Modifier.fillMaxWidth()) { Text("ثبت بدهی قبلی") }
                if (card != null && rows.isEmpty()) TextButton(onClick = { drop = card }) { Text("حذف تأمین‌کننده", color = MaterialTheme.colorScheme.error) }
            }
        }
        items(rows, key = { (_, p) -> p.first?.id ?: p.second!!.id }) { (ts, p) ->
            val rec = p.first
            val doc = p.second
            AppCard {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                doc != null -> "خرید" + if (doc.payment.isNotBlank()) " • " + PayMethods.label(doc.payment) else if (doc.chequeId != null) " • چک" else " • نقد"
                                rec!!.type == REC_SUPPLIER_PAY -> "پرداخت" + (if (rec.extra == FROM_TILL) " از صندوق" else "") + if (rec.title.isNotBlank()) " — ${rec.title}" else ""
                                else -> "بدهی قبلی" + if (rec.title.isNotBlank()) " — ${rec.title}" else ""
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(Jalali.dateTime(ts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(Fmt.money(doc?.cost ?: rec!!.amount, cur), style = MaterialTheme.typography.titleSmall)
                    if (rec != null) IconButton(onClick = { drop = rec }) { Icon(Icons.Filled.DeleteOutline, "حذف", tint = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    if (paying) AmountDialog("پرداخت به " + a.name, cur, askTill = true, initial = maxOf(0L, a.debt), onDismiss = { paying = false }) { amount, note, till ->
        vm.addRecord(REC_SUPPLIER_PAY, note, a.name, amount, if (till) FROM_TILL else "")
    }
    if (owing) AmountDialog("بدهی قبلی به " + a.name, cur, onDismiss = { owing = false }) { amount, note, _ -> vm.addRecord(REC_SUPPLIER_DEBT, note, a.name, amount) }
    drop?.let { r -> ConfirmDelete("این ردیف حذف شود؟", { drop = null }) { vm.deleteRecord(r.id) } }
}

/** An amount and a note; [askTill] adds "was it taken from the cash drawer?". */
@Composable
fun AmountDialog(
    title: String, cur: Currency, askTill: Boolean = false, initial: Long = 0,
    onDismiss: () -> Unit, onOk: (amount: Long, note: String, fromTill: Boolean) -> Unit,
) {
    var amount by remember { mutableStateOf(initial) }
    var note by remember { mutableStateOf("") }
    var till by remember { mutableStateOf(true) }
    var sent by remember { mutableStateOf(false) }
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MoneyField("مبلغ", amount, cur, { amount = it }, Modifier.fillMaxWidth())
                AppField(note, { note = it }, "توضیح (اختیاری)", Modifier.fillMaxWidth())
                if (askTill) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(till, { till = it })
                    Text("از صندوق مغازه پرداخت شد")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = amount > 0 && !sent, onClick = { if (!sent) { sent = true; onOk(amount, note, askTill && till); onDismiss() } }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
fun ConfirmDelete(question: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(question) },
        confirmButton = { TextButton(onClick = { onDelete(); onDismiss() }) { Text("حذف", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}
