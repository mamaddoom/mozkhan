package com.mozkhan.shop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.mozkhan.shop.data.REC_EVENT
import com.mozkhan.shop.data.REC_RECURRING
import com.mozkhan.shop.data.recurringDue
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali
import java.util.Calendar

data class DueItem(val day: Long, val title: String, val amount: Long, val overdue: Boolean, val eventId: String? = null)

/** Cheques still to be cashed, monthly expenses and the shop's own events, on a Jalali month grid. */
@Composable
fun CalendarScreen(vm: MainVm, onBack: () -> Unit) {
    val cur by vm.currency.collectAsState()
    val cheques by vm.cheques.collectAsState()
    val records by vm.moneyRecords.collectAsState()
    val today = Jalali.startOfDay(System.currentTimeMillis())
    val now = Jalali.of(today)
    var offset by remember { mutableStateOf(0) }
    var picked by remember { mutableStateOf<Int?>(null) }
    var adding by remember { mutableStateOf(false) }
    var drop by remember { mutableStateOf<String?>(null) }
    val months = now.y * 12 + (now.m - 1) + offset
    val y = months / 12
    val m = months % 12 + 1
    val first = Jalali.startOfJalali(y, m, 1)
    val length = Jalali.monthLength(y, m)
    // the Persian week starts on Saturday
    val lead = Calendar.getInstance().apply { timeInMillis = first }.get(Calendar.DAY_OF_WEEK) % 7

    val due = cheques.filter { it.status == "PENDING" }.map {
        val d = Jalali.startOfDay(it.dueDate)
        DueItem(d, "چک " + Fmt.digits(it.number) + if (it.payee.isNotBlank()) " • ${it.payee}" else "", it.amount, d < today)
    } + records.filter { it.type == REC_RECURRING }.mapNotNull { r ->
        val d = recurringDue(r, y, m)
        if (d < Jalali.startOfDay(r.ts)) null else DueItem(d, r.title + " (ماهانه)", r.amount, false)
    } + records.filter { it.type == REC_EVENT }.map { DueItem(Jalali.startOfDay(it.ts), it.title, it.amount, false, it.id) }
    val inMonth = due.filter { val j = Jalali.of(it.day); j.y == y && j.m == m }.sortedBy { it.day }
    val byDay = inMonth.groupBy { Jalali.of(it.day).d }
    val overdue = due.filter { it.overdue && it !in inMonth }.sortedBy { it.day }
    val shown = picked?.let { byDay[it].orEmpty() } ?: inMonth

    if (adding) {
        // the picked day; else today in this month, else the first of the shown month
        val day = Jalali.startOfJalali(y, m, picked ?: if (offset == 0) now.d else 1)
        EventDialog(day, cur, { adding = false }) { title, amount -> vm.addEvent(title, amount, day) }
    }
    drop?.let { id -> ConfirmDelete("رویداد حذف شود؟", { drop = null }) { vm.deleteRecord(id) } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader("تقویم سررسید", onBack) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { offset--; picked = null }) {
                    // in a right-to-left screen "previous" is on the right and points right
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowLeft, null); Text("ماه قبل")
                }
                Text(Jalali.months[m - 1] + " " + Fmt.digits("$y"), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { offset++; picked = null }) {
                    Text("ماه بعد"); androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }
        item {
            AppCard {
                Column(Modifier.fillMaxWidth().padding(8.dp)) {
                    Row { listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) } }
                    (0 until (lead + length + 6) / 7).forEach { week ->
                        Row {
                            (0 until 7).forEach { col ->
                                val day = week * 7 + col - lead + 1
                                Box(Modifier.weight(1f).height(44.dp), contentAlignment = Alignment.Center) {
                                    if (day in 1..length) {
                                        val isToday = offset == 0 && day == now.d
                                        Column(
                                            Modifier.clip(RoundedCornerShape(10.dp))
                                                .background(if (picked == day) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                                                .clickable { picked = if (picked == day) null else day }.padding(horizontal = 10.dp, vertical = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(Fmt.digits("$day"), color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, style = if (isToday) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                                            if (day in byDay) Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.extra.warn)) else Spacer(Modifier.size(6.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (overdue.isNotEmpty()) item { SectionTitle("سررسید گذشته") }
        items(overdue) { DueRow(it, Fmt.money(it.amount, cur)) }
        item { SectionTitle(picked?.let { "روز " + Fmt.digits("$it") } ?: "این ماه") }
        if (shown.isEmpty()) item { Text("سررسیدی نیست.", style = MaterialTheme.typography.bodySmall) }
        items(shown) { d -> DueRow(d, if (d.amount > 0) Fmt.money(d.amount, cur) else "", d.eventId?.let { id -> { drop = id } }) }
        item {
            OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("+ ثبت رویداد") }
        }
    }
}

@Composable
private fun EventDialog(day: Long, cur: com.mozkhan.shop.util.Currency, onDismiss: () -> Unit, onOk: (String, Long) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf(0L) }
    var sent by remember { mutableStateOf(false) }
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("رویداد " + Jalali.date(day)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppField(title, { title = it }, "عنوان رویداد", Modifier.fillMaxWidth())
                MoneyField("مبلغ (اختیاری)", amount, cur, { amount = it }, Modifier.fillMaxWidth())
                Text("برای روز دیگر، اول آن روز را در تقویم انتخاب کنید.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !sent, onClick = { if (!sent) { sent = true; onOk(title, amount); onDismiss() } }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
private fun DueRow(d: DueItem, amount: String, onDelete: (() -> Unit)? = null) {
    AppCard {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(d.title, style = MaterialTheme.typography.titleSmall)
                Text(Jalali.date(d.day), style = MaterialTheme.typography.bodySmall, color = if (d.overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(amount, style = MaterialTheme.typography.titleSmall)
            if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Filled.DeleteOutline, "حذف", tint = MaterialTheme.colorScheme.error) }
        }
    }
}
