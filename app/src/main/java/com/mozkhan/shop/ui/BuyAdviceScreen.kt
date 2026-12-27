package com.mozkhan.shop.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.util.BuyAdvisor
import com.mozkhan.shop.util.BuyTip
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Shopping
import com.mozkhan.shop.util.SlowTip
import com.mozkhan.shop.util.Urgency

/** What to buy now (sorted by how pressing it is) and where money is sitting on the shelf. */
@Composable
fun BuyAdviceScreen(vm: MainVm, onBack: () -> Unit, onOpenList: () -> Unit, onBuy: (productId: String) -> Unit) {
    val cur by vm.currency.collectAsState()
    val a by vm.buyAdvice.collectAsState()
    val cover by vm.adviceDays.collectAsState()
    var tab by remember { mutableStateOf(0) }
    val off = remember { mutableStateMapOf<String, Boolean>() } // unticked
    val changed = remember { mutableStateMapOf<String, Double>() } // quantities edited here

    val chosen = a.more.filter { off[it.p.id] != true }
    fun qty(t: BuyTip) = changed[t.p.id] ?: t.qty
    val total = chosen.sumOf { BuyAdvisor.cost(it.p, qty(it)) }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "head") { ScreenHeader("پیشنهاد خرید", onBack, subtitle = "بر اساس سرعت فروش و مصرف ۹۰ روز اخیر") }
            item(key = "cover") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("خرید برای", style = MaterialTheme.typography.labelLarge)
                    listOf(7 to "۱ هفته", 14 to "۲ هفته", 30 to "۱ ماه").forEach { (d, label) ->
                        FilterChip(cover == d, { vm.adviceDays.value = d; changed.clear() }, label = { Text(label) })
                    }
                }
            }
            item(key = "kpi") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Kpi("باید خرید", Fmt.digits("${a.more.size}") + " کالا", MaterialTheme.extra.profit, Modifier.weight(1f))
                    Kpi("پول خوابیده", Fmt.moneyShort(a.less.sumOf { it.frozen }, cur), MaterialTheme.extra.warn, Modifier.weight(1f))
                }
            }
            item(key = "tabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(tab == 0, { tab = 0 }, label = { Text("بخرید") })
                    FilterChip(tab == 1, { tab = 1 }, label = { Text("نخرید (" + Fmt.digits("${a.less.size}") + ")") })
                }
            }
            if (tab == 0) {
                if (a.more.isEmpty()) item(key = "none") { EmptyState(Icons.Filled.ShoppingCart, "فعلاً خریدی لازم نیست", "کالاهایی که زود تمام می‌شوند اینجا می‌آیند.") }
                else item(key = "all") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("به ترتیب فوریت و سود", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { if (chosen.isEmpty()) off.clear() else a.more.forEach { off[it.p.id] = true } }) { Text(if (chosen.isEmpty()) "انتخاب همه" else "هیچ‌کدام") }
                    }
                }
                Urgency.values().forEach { u ->
                    val group = a.more.filter { it.urgency == u }
                    if (group.isEmpty()) return@forEach
                    item(key = "u${u.name}") {
                        Text(u.fa + " (" + Fmt.digits("${group.size}") + ")", style = MaterialTheme.typography.titleMedium, color = urgencyColor(u))
                    }
                    items(group, key = { "m" + it.p.id }) { t ->
                        TipRow(t, cur, qty(t), checked = off[t.p.id] != true, onCheck = { off[t.p.id] = !it }, onQty = { changed[t.p.id] = it }) { onBuy(t.p.id) }
                    }
                }
            } else {
                if (a.less.isEmpty()) item(key = "nodead") { EmptyState(Icons.Filled.ShoppingCart, "کالای راکدی نیست", "کالاهایی که فروش ندارند یا خیلی زیادند اینجا می‌آیند.") }
                items(a.less, key = { "d" + it.p.id }) { t -> SlowRow(t, cur) { onBuy(t.p.id) } }
            }
        }
        if (tab == 0 && chosen.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Button(
                onClick = {
                    vm.requestPurchase(chosen.associate { it.p.id to it.p.listQty + qty(it) })
                    changed.clear(); onOpenList()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("افزودن " + Fmt.digits("${chosen.size}") + " کالا به لیست خرید • حدود " + Fmt.money(total, cur)) }
        }
    }
}

@Composable
private fun urgencyColor(u: Urgency) = when (u) {
    Urgency.OUT, Urgency.URGENT -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.extra.warn
}

/** "۲ باکس (۲۰ عدد)", "۱.۵ کیلو" */
private fun amount(p: ProductWithStock, base: Double) = Shopping.qtyText(p, base, alt = false)

@Composable
private fun TipRow(t: BuyTip, cur: Currency, qty: Double, checked: Boolean, onCheck: (Boolean) -> Unit, onQty: (Double) -> Unit, onOpen: () -> Unit) {
    val p = t.p
    val step = BuyAdvisor.step(p)
    AppCard(onClick = onOpen) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked, onCheck)
                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.trend != 0) Pill(if (t.trend > 0) "فروش رو به رشد" else "فروش رو به کاهش", if (t.trend > 0) MaterialTheme.extra.profit else MaterialTheme.extra.warn)
            }
            Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "موجودی " + Fmt.qtyOf(p.stock, p.unit) +
                        (t.coverDays?.let { if (p.stock > 0) " • کافی برای " + Fmt.digits("${maxOf(1, it.toInt())}") + " روز" else "" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "فروش ۳۰ روز: " + Fmt.qtyOf(t.sold30, p.unit) + (if (t.supplier.isNotBlank()) " • آخرین خرید از " + t.supplier else ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (p.listQty > 0) Text("الان در لیست خرید: " + amount(p, p.listQty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QtyStepper(onPlus = { onQty(qty + step) }, onMinus = { if (qty - step > 0) onQty(qty - step) }) {
                        Text(amount(p, qty), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 8.dp))
                    }
                }
                Text("هزینهٔ تقریبی " + Fmt.money(BuyAdvisor.cost(p, qty), cur), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SlowRow(t: SlowTip, cur: Currency, onOpen: () -> Unit) {
    AppCard(onClick = onOpen) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Pill(Fmt.moneyShort(t.frozen, cur), MaterialTheme.extra.warn)
            }
            Text(
                if (t.idleDays != null) Fmt.digits("${t.idleDays}") + " روز است فروش نداشته؛ فعلاً نخرید"
                else "موجودی برای حدود " + Fmt.digits("${t.coverDays?.toInt() ?: 0}") + " روز کافی است؛ کمتر بخرید",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("موجودی " + Fmt.qtyOf(t.p.stock, t.p.unit), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
