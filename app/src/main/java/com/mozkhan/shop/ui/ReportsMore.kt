package com.mozkhan.shop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.Rec
import com.mozkhan.shop.data.Sale
import com.mozkhan.shop.data.isReturn
import com.mozkhan.shop.util.Busy
import com.mozkhan.shop.util.BusySlot
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali

private val weekdays = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه")

/** When the shop is busy, for the period chosen above. */
fun LazyListScope.busySection(sales: List<Sale>, cur: Currency) {
    val live = sales.filter { !it.voided && !it.isReturn }.map { it.ts to it.total }
    if (live.isEmpty()) {
        item { Text("در این بازه فروشی نیست.", style = MaterialTheme.typography.bodyMedium) }
        return
    }
    item { SlotCard("ساعت‌های شلوغ", Busy.byHour(live), cur) { Fmt.digits("ساعت $it تا ${it + 1}") } }
    item { SlotCard("روزهای شلوغ", Busy.byWeekday(live), cur) { weekdays[it] } }
}

@Composable
private fun SlotCard(title: String, slots: List<BusySlot>, cur: Currency, label: (Int) -> String) {
    val top = slots.maxOf { it.count }
    AppCard {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            slots.forEach { s ->
                Column {
                    Row {
                        Text(label(s.index), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(Fmt.digits("${s.count} فاکتور") + " • " + Fmt.moneyShort(s.revenue, cur), style = MaterialTheme.typography.bodySmall)
                    }
                    LinearProgressIndicator(progress = { s.count.toFloat() / top }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** The audit log: who changed, cancelled or removed what. */
fun LazyListScope.eventsSection(events: List<Rec>) {
    if (events.isEmpty()) item { Text("هنوز رویدادی ثبت نشده است.", style = MaterialTheme.typography.bodyMedium) }
    items(events, key = { it.id }) { e ->
        AppCard {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall)
                Text(Fmt.digits(e.extra), style = MaterialTheme.typography.bodySmall)
                Text(
                    Jalali.dateTime(e.ts) + if (e.party.isNotBlank()) " • " + e.party else "",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
