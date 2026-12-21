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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.Sale
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Jalali
import kotlinx.coroutines.delay

private val ranges = listOf(0 to "امروز", 1 to "۷ روز اخیر", 2 to "این ماه", 3 to "همه")

/**
 * Sales invoices. They are asked from the database with a query (period, payment method, text) and loaded page by page while
 * the list is scrolled, so even a very large history opens at once and every invoice can still be reached.
 */
@Composable
fun InvoicesScreen(vm: MainVm) {
    val cur by vm.currency.collectAsState()
    val f by vm.invFilter.collectAsState()
    val list by vm.invoices.collectAsState()
    val methods by vm.prefs.payMethods.collectAsState()
    var detail by remember { mutableStateOf<Sale?>(null) }
    var text by remember { mutableStateOf(f.query) }
    // the query is sent a moment after typing stops
    LaunchedEffect(text) {
        delay(350)
        vm.setInvoiceFilter(vm.invFilter.value.copy(query = text))
    }

    val state = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(nearEnd, list.sales.size, list.hasMore) { if (nearEnd && list.hasMore) vm.loadMoreInvoices() }

    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column {
                Text("فاکتورها", style = MaterialTheme.typography.headlineSmall)
                Text("فاکتورهای فروش؛ با جستجو و فیلتر پیدا کنید", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ranges) { (k, label) -> FilterChip(f.range == k, { vm.setInvoiceFilter(f.copy(range = k)) }, label = { Text(label) }) }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(f.pay == "", { vm.setInvoiceFilter(f.copy(pay = "")) }, label = { Text("همهٔ روش‌ها") }) }
                items(methods, key = { it.id }) { m -> FilterChip(f.pay == m.id, { vm.setInvoiceFilter(f.copy(pay = m.id)) }, label = { Text(m.name) }) }
                item { FilterChip(f.withVoided, { vm.setInvoiceFilter(f.copy(withVoided = !f.withVoided)) }, label = { Text("با باطل‌شده‌ها") }) }
            }
        }
        item {
            AppField(
                text, { text = it }, "جستجو: کالا، مبلغ، فروشنده", Modifier.fillMaxWidth(),
                leading = { Icon(Icons.Filled.Search, null) },
                trailing = { if (text.isNotEmpty()) IconButton({ text = "" }) { Icon(Icons.Filled.Close, "پاک کردن") } },
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Kpi("تعداد فاکتور", Fmt.digits(list.total.toString()), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                Kpi("جمع فروش", Fmt.money(list.revenue, cur), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                Kpi("سود", Fmt.money(list.revenue - list.cost, cur), MaterialTheme.extra.profit, Modifier.weight(1f))
            }
        }
        if (list.sales.isEmpty() && !list.loading) item {
            EmptyState(Icons.Filled.ReceiptLong, "فاکتوری پیدا نشد", "بازه یا فیلترها را عوض کنید.")
        }
        items(list.sales, key = { "s" + it.id }) { s ->
            AppCard(onClick = { detail = s }) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.money(s.total, cur), style = MaterialTheme.typography.titleSmall)
                        Text(
                            Jalali.dateTime(s.ts) + " • " + PayLabel.of(s.payment, methods) + (if (s.deviceName.isNotBlank()) " • " + s.deviceName else ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (s.voided) Pill("ابطال‌شده", MaterialTheme.colorScheme.error) else Pill("+" + Fmt.moneyShort(s.total - s.cost, cur), MaterialTheme.extra.profit)
                }
            }
        }
        item {
            Text(
                if (list.hasMore) "در حال بارگذاری فاکتورهای بیشتر…"
                else if (list.sales.isNotEmpty()) Fmt.digits("همهٔ ${list.total} فاکتور بارگذاری شد") else "",
                Modifier.fillMaxWidth().padding(vertical = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    detail?.let { s -> SaleDetailDialog(vm, s, cur) { detail = null } }
}

private object PayLabel {
    fun of(id: String, methods: List<com.mozkhan.shop.util.PayMethod>) = com.mozkhan.shop.util.PayMethods.label(id, methods)
}
