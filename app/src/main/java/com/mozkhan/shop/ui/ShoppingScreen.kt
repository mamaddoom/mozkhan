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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.data.Measure
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Shopping

/** Edits of one list row that are not recorded yet. Prices are per box when [byBox], else per piece / kilo / litre. */
data class ShopDraft(
    val bought: Boolean = false,
    val byBox: Boolean = false,
    val price: Long? = null,
    val sell: Long? = null,
)

/** Own shopping list plus the shortages; ticked rows are recorded as purchases (stock and prices are updated). */
@Composable
fun ShoppingScreen(vm: MainVm, onBack: () -> Unit) {
    val cur by vm.currency.collectAsState()
    val all by vm.allProducts.collectAsState()
    var query by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }

    val list = all.filter { it.listQty > 0 && it.trackStock }
    val shortages = all.filter { Shopping.isShort(it) && it.listQty <= 0 }
    val q = Fmt.normalize(query).trim()
    val found = if (q.isEmpty()) emptyList() else all.filter { it.trackStock && it.listQty <= 0 && it.matches(q) }.take(8)
    val bought = list.filter { vm.shopDrafts[it.id]?.bought == true }
    val boughtTotal = bought.sumOf { Shopping.line(it, vm.shopDrafts[it.id] ?: ShopDraft()).total }

    fun add(p: ProductWithStock) = vm.setListQty(p.id, Shopping.defaultQty(p))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت") }
                Text("لیست خرید", style = MaterialTheme.typography.headlineSmall)
            }
        }
        item(key = "search") { AppField(query, { query = it }, "افزودن کالا: نام، بارکد یا تگ", Modifier.fillMaxWidth()) }
        items(found, key = { "f" + it.id }) { p -> AddRow(p) { add(p); query = "" } }

        if (list.isEmpty()) item(key = "empty") {
            EmptyState(Icons.Filled.Checklist, "لیست خرید خالی است", "از کمبودی‌ها یا با جستجو کالا اضافه کنید.")
        }
        items(list, key = { "l" + it.id }) { p -> ListRow(vm, p, cur) }

        if (bought.isNotEmpty()) item(key = "submit") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppField(supplier, { supplier = it }, "تأمین‌کننده / فروشنده (اختیاری)", Modifier.fillMaxWidth())
                Button(
                    onClick = { confirm = true },
                    enabled = bought.all { Shopping.line(it, vm.shopDrafts[it.id] ?: ShopDraft()).valid },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("ثبت خرید " + Fmt.digits(bought.size.toString()) + " کالا • " + Fmt.money(boughtTotal, cur)) }
            }
        }

        if (shortages.isNotEmpty()) {
            item(key = "shorthead") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("کمبودی‌ها (" + Fmt.digits(shortages.size.toString()) + ")", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { shortages.forEach(::add) }) { Text("افزودن همه") }
                }
            }
            items(shortages, key = { "s" + it.id }) { p -> AddRow(p) { add(p) } }
        }
    }

    if (confirm) ImeAlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("ثبت خرید") },
        text = { Text("موجودی و قیمت " + Fmt.digits(bought.size.toString()) + " کالا به‌روز شود؟\nمبلغ کل: " + Fmt.money(boughtTotal, cur) + " (نقدی)") },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                bought.forEach { p ->
                    val d = vm.shopDrafts.remove(p.id) ?: return@forEach // already recorded (double tap)
                    val l = Shopping.line(p, d)
                    vm.restock(p.id, l.qtyBase, l.unitCost, l.newBuy, l.newSell, l.newBoxBuy, null, supplier)
                }
            }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("انصراف") } },
    )
}

@Composable
private fun AddRow(p: ProductWithStock, onAdd: () -> Unit) {
    AppCard {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("موجودی " + Fmt.qtyOf(p.stock, p.unit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onAdd) { Text("افزودن") }
        }
    }
}

@Composable
private fun ListRow(vm: MainVm, p: ProductWithStock, cur: Currency) {
    val d = vm.shopDrafts[p.id] ?: ShopDraft()
    fun edit(change: (ShopDraft) -> ShopDraft) { vm.shopDrafts[p.id] = change(vm.shopDrafts[p.id] ?: ShopDraft()) }
    val step = Shopping.step(p, d.byBox)
    val factor = Shopping.factor(p, d.byBox)
    val shown = p.listQty / factor
    // keeps what is being typed ("1." or empty) until the stored quantity really differs from it
    var typed by remember(p.id, d.byBox) { mutableStateOf(Shopping.plain(shown)) }
    if (Fmt.parseDouble(typed) > 0 && kotlin.math.abs(Fmt.parseDouble(typed) - shown) > 0.0005) typed = Shopping.plain(shown)
    val unitName = when { d.byBox -> "باکس"; p.unit == Measure.WEIGHT -> "کیلوگرم"; p.unit == Measure.VOLUME -> "لیتر"; else -> "عدد" }
    val line = Shopping.line(p, d)

    fun set(v: Double) {
        typed = Shopping.plain(v)
        vm.setListQty(p.id, v * factor)
    }

    AppCard {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(d.bought, { c -> edit { it.copy(bought = c) } })
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("موجودی " + Fmt.qtyOf(p.stock, p.unit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { vm.shopDrafts.remove(p.id); vm.setListQty(p.id, 0.0) }) { Icon(Icons.Filled.Close, "حذف از لیست") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = { set(shown + step) }) { Icon(Icons.Filled.Add, "بیشتر") }
                NumberField(
                    "مقدار", typed, { t -> typed = t; val v = Fmt.parseDouble(t); if (v > 0) vm.setListQty(p.id, v * factor) },
                    Modifier.weight(1f), suffix = unitName,
                )
                FilledTonalIconButton(onClick = { if (shown - step > 0.0005) set(shown - step) }) { Icon(Icons.Filled.Remove, "کمتر") }
            }
            if (p.hasBox && p.unit == Measure.PIECE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!d.byBox, { edit { it.copy(byBox = false, price = null) } }, label = { Text("عدد") })
                FilterChip(d.byBox, { edit { it.copy(byBox = true, price = null) } }, label = { Text("باکس (" + Fmt.digits(p.boxSize.toString()) + " عدد)") })
            }
            if (d.bought) {
                val per = when { d.byBox -> "هر باکس"; p.unit == Measure.WEIGHT -> "هر کیلو"; p.unit == Measure.VOLUME -> "هر لیتر"; else -> "هر عدد" }
                MoneyField("قیمت خرید ($per)", line.price, cur, { v -> edit { it.copy(price = v) } }, Modifier.fillMaxWidth())
                // a material that is not sold on its own has no sell price
                if (p.sellable) {
                    val sellPer = if (d.byBox) "هر عدد" else per
                    MoneyField("قیمت فروش ($sellPer)", d.sell ?: p.sellPrice, cur, { v -> edit { it.copy(sell = v) } }, Modifier.fillMaxWidth())
                    if ((d.sell ?: p.sellPrice) in 1 until line.newBuy) Text(
                        "قیمت فروش کمتر از قیمت خرید است.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
                Text("مبلغ: " + Fmt.money(line.total, cur), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
