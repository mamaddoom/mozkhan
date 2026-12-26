package com.mozkhan.shop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.Cheque
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.PayMethod
import com.mozkhan.shop.util.PayMethods

/** How a purchase was paid. [parts] is empty for plain cash / plain cheque; a cheque is existing or new. */
data class ChequeChoice(val existingId: String?, val newCheque: Cheque?, val payment: String = "", val parts: Map<String, Long> = emptyMap())

/** One amount field per method; "rest" puts what is still missing into that field. */
@Composable
fun SplitFields(methods: List<PayMethod>, amounts: MutableMap<String, Long>, total: Long, cur: Currency) {
    val left = total - methods.sumOf { amounts[it.id] ?: 0 }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        methods.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                MoneyField(m.name, amounts[m.id] ?: 0, cur, { amounts[m.id] = it }, Modifier.weight(1f))
                TextButton(enabled = left > 0, onClick = { amounts[m.id] = (amounts[m.id] ?: 0) + left }) { Text("بقیه") }
            }
        }
        Text(
            when { left > 0 -> "مانده: " + Fmt.money(left, cur); left < 0 -> "اضافه: " + Fmt.money(-left, cur); else -> "جمع مبلغ‌ها کامل است ✓" },
            style = MaterialTheme.typography.bodySmall, color = if (left == 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}

class PurchasePayState {
    var method by mutableStateOf(PayMethods.CASH)
    val amounts = mutableStateMapOf<String, Long>()
    var chequeNew by mutableStateOf(true)
    var pickedId by mutableStateOf<String?>(null)
    var number by mutableStateOf("")
    var bank by mutableStateOf("")
    var chequeAmount by mutableStateOf<Long?>(null)
    var due by mutableStateOf(Jalali.startOfDay(System.currentTimeMillis() + 30L * 86_400_000L))

    private fun chequePart(total: Long) = if (method == PayMethods.MIX) amounts[PayMethods.CHEQUE] ?: 0 else if (method == PayMethods.CHEQUE) total else 0

    /** what stays owed to the supplier */
    private fun creditPart(total: Long) = if (method == PayMethods.MIX) amounts[PayMethods.CREDIT] ?: 0 else if (method == PayMethods.CREDIT) total else 0

    fun valid(total: Long, supplier: String): Boolean {
        if (creditPart(total) > 0 && supplier.isBlank()) return false
        if (method == PayMethods.MIX && (amounts.values.sum() != total || amounts.values.any { it < 0 })) return false
        if (chequePart(total) <= 0) return true
        return if (chequeNew) number.isNotBlank() && (method == PayMethods.MIX || (chequeAmount ?: total) > 0) else pickedId != null
    }

    /** null = plain cash */
    fun choice(total: Long, supplier: String): ChequeChoice? {
        val parts = when (method) {
            PayMethods.MIX -> amounts.filterValues { it > 0 }.toMap()
            PayMethods.CASH -> return null
            else -> mapOf(method to total)
        }
        val cheque = chequePart(total) > 0
        val new = if (cheque && chequeNew) Cheque(
            java.util.UUID.randomUUID().toString(), number.trim(), bank.trim(),
            if (method == PayMethods.MIX) chequePart(total) else chequeAmount ?: total, due, supplier.trim(),
        ) else null
        return ChequeChoice(if (cheque && !chequeNew) pickedId else null, new, paymentOfPurchase(parts), parts)
    }
}

@Composable
fun rememberPurchasePay() = remember { PurchasePayState() }

/** Cash, the shop's other methods, cheque or a split of them — the same block in every purchase form. */
@Composable
fun PurchasePaySection(state: PurchasePayState, total: Long, methods: List<PayMethod>, cheques: List<Cheque>, cur: Currency) {
    // here credit means the shop owes the supplier
    val plain = methods.filter { it.enabled && it.id != PayMethods.CREDIT && it.id != PayMethods.MIX } +
        PayMethod(PayMethods.CHEQUE, "چک") + PayMethod(PayMethods.CREDIT, "نسیه (بدهی ما)")

    val open = cheques.filter { it.status == "PENDING" }
    var pickOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("روش پرداخت", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(plain + PayMethod(PayMethods.MIX, "ترکیبی"), key = { it.id }) { m ->
                FilterChip(state.method == m.id, { state.method = m.id }, label = { Text(m.name) })
            }
        }
        if (state.method == PayMethods.CREDIT || (state.method == PayMethods.MIX && (state.amounts[PayMethods.CREDIT] ?: 0) > 0))
            Text("برای نسیه، نام تأمین‌کننده را بالا بنویسید؛ مانده در «تأمین‌کنندگان» دیده می‌شود.", style = MaterialTheme.typography.bodySmall)
        if (state.method == PayMethods.MIX) SplitFields(plain, state.amounts, total, cur)
        val chequeUsed = state.method == PayMethods.CHEQUE || (state.method == PayMethods.MIX && (state.amounts[PayMethods.CHEQUE] ?: 0) > 0)
        if (chequeUsed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(state.chequeNew, { state.chequeNew = true }, label = { Text("تعریف چک جدید") })
                FilterChip(!state.chequeNew, { state.chequeNew = false }, enabled = open.isNotEmpty(), label = { Text("وصل به چک قبلی") })
            }
            if (state.chequeNew) {
                AppField(state.number, { state.number = it }, "شمارهٔ چک (صیادی یا سریال)", Modifier.fillMaxWidth())
                AppField(state.bank, { state.bank = it }, "بانک (اختیاری)", Modifier.fillMaxWidth())
                if (state.method == PayMethods.CHEQUE) MoneyField("مبلغ چک", state.chequeAmount ?: total, cur, { state.chequeAmount = it }, Modifier.fillMaxWidth())
                JalaliDateField("تاریخ سررسید", state.due, { state.due = it })
            } else {
                Box {
                    val sel = open.firstOrNull { it.id == state.pickedId }
                    OutlinedButton(onClick = { pickOpen = true }, modifier = Modifier.fillMaxWidth()) { Text(sel?.let { chequeLabel(it, cur) } ?: "انتخاب چک…") }
                    DropdownMenu(pickOpen, { pickOpen = false }) {
                        open.forEach { c -> DropdownMenuItem(text = { Text(chequeLabel(c, cur)) }, onClick = { state.pickedId = c.id; pickOpen = false }) }
                    }
                }
            }
        }
    }
}
