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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.REC_OWNER
import com.mozkhan.shop.data.REC_RECURRING
import com.mozkhan.shop.data.Rec
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali

/** Monthly expenses (booked by themselves on their day) and the owner's own money. */
@Composable
fun MoneyScreen(vm: MainVm, onBack: () -> Unit) {
    val cur by vm.currency.collectAsState()
    val records by vm.moneyRecords.collectAsState()
    val recurring = records.filter { it.type == REC_RECURRING }
    val owner = records.filter { it.type == REC_OWNER }
    var adding by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(0) } // -1 = take out, 1 = put in
    var drop by remember { mutableStateOf<Rec?>(null) }
    val expenses by vm.allExpenses.collectAsState()
    val salesOnly by vm.prefs.salesOnly.collectAsState()
    var addExpense by remember { mutableStateOf(false) }
    var expenseDrop by remember { mutableStateOf<com.mozkhan.shop.data.Expense?>(null) }
    var shownExpenses by remember { mutableStateOf(10) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader("هزینه‌ها و برداشت", onBack) }
        item { SectionTitle("هزینه‌ها") { TextButton(onClick = { addExpense = true }) { Text("+ ثبت هزینه") } } }
        if (expenses.isEmpty()) item { Text("قبض، چای، تعمیر و هر خرج دیگر را اینجا ثبت کنید.", style = MaterialTheme.typography.bodySmall) }
        items(expenses.take(shownExpenses), key = { "e" + it.id }) { e -> MoneyRow(e.title, Jalali.dateTime(e.ts), Fmt.money(e.amount, cur)) { expenseDrop = e } }
        if (expenses.size > shownExpenses) item { TextButton(onClick = { shownExpenses += 20 }) { Text("هزینه‌های قدیمی‌تر") } }
        // the rest is the owner's business: not on a sales-only phone
        if (!salesOnly) {
        item { SectionTitle("هزینه‌های تکراری") { TextButton(onClick = { adding = true }) { Text("+ جدید") } } }
        if (recurring.isEmpty()) item { Text("مثل اجاره یا حقوق؛ در روز مقرر خودش در هزینه‌ها ثبت می‌شود.", style = MaterialTheme.typography.bodySmall) }
        items(recurring, key = { it.id }) { r -> MoneyRow(r.title, "هر ماه، روز " + Fmt.digits(r.extra), Fmt.money(r.amount, cur)) { drop = r } }

        item { SectionTitle("پول صاحب مغازه") }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { move = -1 }, modifier = Modifier.fillMaxWidth()) { Text("برداشت از صندوق") }
                OutlinedButton(onClick = { move = 1 }, modifier = Modifier.fillMaxWidth()) { Text("واریز به صندوق") }
                Text("در سود و زیان حساب نمی‌شود؛ فقط در «بستن صندوق» اثر دارد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(owner, key = { it.id }) { r ->
            MoneyRow(
                (if (r.amount < 0) "برداشت" else "واریز") + if (r.title.isNotBlank()) " — ${r.title}" else "",
                Jalali.dateTime(r.ts), Fmt.money(kotlin.math.abs(r.amount), cur),
            ) { drop = r }
        }
        }
    }

    if (addExpense) ExpenseDialog(cur, { addExpense = false }) { title, amount -> vm.addExpense(title, amount) }
    expenseDrop?.let { e -> ConfirmDelete("هزینهٔ «${e.title}» حذف شود؟", { expenseDrop = null }) { vm.deleteExpense(e) } }

    if (adding) RecurringDialog(cur, { adding = false }) { title, amount, day -> vm.addRecurring(title, amount, day) }
    if (move != 0) {
        val sign = move
        AmountDialog(if (sign < 0) "برداشت از صندوق" else "واریز به صندوق", cur, onDismiss = { move = 0 }) { amount, note, _ ->
            vm.addRecord(REC_OWNER, note, "", sign * amount)
        }
    }
    drop?.let { r -> ConfirmDelete("حذف شود؟", { drop = null }) { vm.deleteRecord(r.id) } }
}

@Composable
private fun MoneyRow(title: String, sub: String, amount: String, onDelete: () -> Unit) {
    AppCard {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(amount, style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = onDelete) { Icon(Icons.Filled.DeleteOutline, "حذف", tint = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun RecurringDialog(cur: Currency, onDismiss: () -> Unit, onOk: (String, Long, Int) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf(0L) }
    var day by remember { mutableStateOf("1") }
    var sent by remember { mutableStateOf(false) }
    val d = Fmt.parseDouble(day).toInt()
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("هزینهٔ تکراری") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppField(title, { title = it }, "عنوان (اجاره، حقوق، …)", Modifier.fillMaxWidth())
                MoneyField("مبلغ هر ماه", amount, cur, { amount = it }, Modifier.fillMaxWidth())
                AppField(Fmt.digits(day), { day = Fmt.normalize(it).filter { c -> c.isDigit() }.take(2) }, "روز ماه (۱ تا ۳۱)", Modifier.fillMaxWidth(), keyboardType = KeyboardType.Number)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && amount > 0 && d in 1..31 && !sent, onClick = { if (!sent) { sent = true; onOk(title, amount, d); onDismiss() } }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
private fun ExpenseDialog(cur: Currency, onDismiss: () -> Unit, onOk: (String, Long) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf(0L) }
    var sent by remember { mutableStateOf(false) }
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ثبت هزینه") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppField(title, { title = it }, "عنوان (اجاره، قبض، چای…)", Modifier.fillMaxWidth())
                MoneyField("مبلغ", amount, cur, { amount = it }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank() && amount > 0 && !sent, onClick = { if (!sent) { sent = true; onOk(title, amount); onDismiss() } }) { Text("ثبت") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}
