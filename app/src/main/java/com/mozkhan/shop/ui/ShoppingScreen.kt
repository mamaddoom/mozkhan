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
import androidx.compose.material.icons.filled.Share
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
import com.mozkhan.shop.util.Jalali
import com.mozkhan.shop.util.Shopping

/** Edits of one list row that are not recorded yet. Prices are per box when [byBox], else per piece / kilo / litre. */
data class ShopDraft(
    val bought: Boolean = false,
    val byBox: Boolean = false,
    val price: Long? = null,
    val sell: Long? = null,
    val boxSell: Long? = null,
)

/** Purchases are entered from the issued requests; ticked rows are recorded (stock and prices are updated). */
@Composable
fun ShoppingScreen(vm: MainVm, onBack: () -> Unit, onNewRequest: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cur by vm.currency.collectAsState()
    val all by vm.allProducts.collectAsState()
    val methods by vm.prefs.payMethods.collectAsState()
    val cheques by vm.cheques.collectAsState()
    val pay = rememberPurchasePay()
    var supplier by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }

    val list = all.filter { it.listQty > 0 && it.trackStock }
    val requests = list.groupBy { it.listTs }.toSortedMap(reverseOrder())
    val bought = list.filter { vm.shopDrafts[it.id]?.bought == true }
    fun lines() = bought.map { it.id to Shopping.line(it, vm.shopDrafts[it.id] ?: ShopDraft()) }
    val boughtTotal = lines().sumOf { it.second.total }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "head") {
            ScreenHeader("لیست خرید", onBack) {
                if (list.isNotEmpty()) IconButton(onClick = { shareText(context, shoppingText(list)) }) { Icon(Icons.Filled.Share, "ارسال لیست") }
                TextButton(onClick = onNewRequest) { Text("+ درخواست جدید") }
            }
        }
        if (list.isEmpty()) item(key = "empty") {
            EmptyState(Icons.Filled.Checklist, "درخواست خرید بازی نیست", "از «چک‌لیست خرید» درخواست خرید صادر کنید.")
        }
        requests.forEach { (ts, rows) ->
            item(key = "h$ts") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "درخواست " + (if (ts > 0) Jalali.dateTime(ts) else "") + " • " + Fmt.digits("${rows.size}") + " کالا",
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { shareText(context, shoppingText(rows)) }) { Icon(Icons.Filled.Share, "ارسال این درخواست") }
                    TextButton(onClick = { rows.forEach { vm.shopDrafts[it.id] = (vm.shopDrafts[it.id] ?: ShopDraft()).copy(bought = true) } }) { Text("همه خریده شد") }
                }
            }
            items(rows, key = { "l" + it.id }) { p -> ListRow(vm, p, cur) }
        }

        if (bought.isNotEmpty()) item(key = "submit") {
            AppCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("جمع خرید: " + Fmt.money(boughtTotal, cur), style = MaterialTheme.typography.titleMedium)
                    AppField(supplier, { supplier = it }, "تأمین‌کننده / فروشنده (اختیاری)", Modifier.fillMaxWidth())
                    PurchasePaySection(pay, boughtTotal, methods, cheques, cur)
                    Button(
                        onClick = { confirm = true },
                        enabled = lines().all { it.second.valid } && pay.valid(boughtTotal, supplier),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("ثبت خرید " + Fmt.digits(bought.size.toString()) + " کالا") }
                }
            }
        }
    }

    if (confirm) ImeAlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("ثبت خرید") },
        text = { Text("موجودی و قیمت " + Fmt.digits(bought.size.toString()) + " کالا به‌روز شود؟\nمبلغ کل: " + Fmt.money(boughtTotal, cur)) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                val recorded = lines().filter { vm.shopDrafts.remove(it.first) != null } // empty on a double tap
                if (recorded.isNotEmpty()) vm.recordPurchases(recorded, supplier, pay.choice(boughtTotal, supplier))
            }) { Text("ثبت") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("انصراف") } },
    )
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
            QtyStepper(onPlus = { set(shown + step) }, onMinus = { if (shown - step > 0.0005) set(shown - step) }) {
                NumberField(
                    "مقدار", typed, { t -> typed = t; val v = Fmt.parseDouble(t); if (v > 0) vm.setListQty(p.id, v * factor) },
                    Modifier.weight(1f).padding(horizontal = 8.dp), suffix = unitName,
                )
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
                    if (p.hasBox) MoneyField("قیمت فروش باکس", d.boxSell ?: p.boxSellPrice, cur, { v -> edit { it.copy(boxSell = v) } }, Modifier.fillMaxWidth())
                    MarginWarning(line.newBuy, d.sell ?: p.sellPrice, vm.prefs.minMargin.collectAsState().value)
                }
                Text("مبلغ: " + Fmt.money(line.total, cur), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** The list as a plain message for the supplier: names and quantities only, never prices. */
fun shoppingText(list: List<ProductWithStock>): String =
    "لیست خرید\n" + list.joinToString("\n") { "• " + it.name + " — " + Fmt.qtyOf(it.listQty, it.unit) }
