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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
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
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Shopping

/** Purchase checklist: pick from the shortages (or any product) and issue a purchase request. */
@Composable
fun ChecklistScreen(vm: MainVm, onBack: () -> Unit, onOpenList: () -> Unit) {
    val all by vm.allProducts.collectAsState()
    var query by remember { mutableStateOf("") }
    val picked = vm.checklist // product id -> quantity in base units

    val q = Fmt.normalize(query).trim()
    val found = if (q.isEmpty()) emptyList() else all.filter { it.trackStock && it.matches(q) }.take(8)
    val shortages = all.filter { Shopping.isShort(it) && it.listQty <= 0 }
    val extra = all.filter { it.id in picked && it !in shortages }
    val waiting = all.count { it.listQty > 0 }
    val chosen = all.filter { it.id in picked }

    fun pick(p: ProductWithStock) { picked[p.id] = if (p.listQty > 0) p.listQty else Shopping.defaultQty(p, p.id in vm.prefs.altUnits.value) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "head") {
            ScreenHeader("چک‌لیست خرید", onBack)
        }
        if (waiting > 0) item(key = "open") {
            OutlinedButton(onClick = onOpenList, modifier = Modifier.fillMaxWidth()) { Text(Fmt.digits("$waiting") + " کالا در انتظار خرید — ورود خرید") }
        }
        item(key = "search") {
            SearchField(query, { query = it }, "افزودن کالا: نام، بارکد یا تگ", Modifier.fillMaxWidth()) { ScanButton { query = it } }
        }
        items(found, key = { "f" + it.id }) { p -> CheckRow(vm, p, picked[p.id], { on -> if (on) pick(p) else picked.remove(p.id); query = "" }, { picked[p.id] = it }) }

        if (chosen.isNotEmpty()) item(key = "issue") {
            Button(
                onClick = { vm.requestPurchase(chosen.associate { it.id to picked.getValue(it.id) }); picked.clear(); onOpenList() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("صدور درخواست خرید (" + Fmt.digits("${chosen.size}") + " کالا)") }
        }
        if (extra.isNotEmpty()) items(extra, key = { "e" + it.id }) { p -> CheckRow(vm, p, picked[p.id], { on -> if (on) pick(p) else picked.remove(p.id) }, { picked[p.id] = it }) }

        item(key = "shorthead") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("کمبودی‌ها (" + Fmt.digits(shortages.size.toString()) + ")", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (shortages.isNotEmpty()) TextButton(onClick = { shortages.forEach(::pick) }) { Text("انتخاب همه") }
            }
        }
        if (shortages.isEmpty()) item(key = "none") { EmptyState(Icons.Filled.Checklist, "کمبودی نیست", "هر کالای دیگری را با جستجو اضافه کنید.") }
        items(shortages, key = { "s" + it.id }) { p -> CheckRow(vm, p, picked[p.id], { on -> if (on) pick(p) else picked.remove(p.id) }, { picked[p.id] = it }) }
    }
}

@Composable
private fun CheckRow(vm: MainVm, p: ProductWithStock, qty: Double?, onCheck: (Boolean) -> Unit, onQty: (Double) -> Unit) {
    val alt = p.id in vm.prefs.altUnits.collectAsState().value
    AppCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(qty != null, onCheck)
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "موجودی " + Fmt.qtyOf(p.stock, p.unit) + if (p.listQty > 0) " • در لیست خرید است" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (qty != null) {
                    val step = Shopping.unitStep(p, alt) * Shopping.unitFactor(p, alt)
                    QtyStepper(onPlus = { onQty(qty + step) }, onMinus = { if (qty - step > 0) onQty(qty - step) }) {
                        Text(Fmt.digits(Shopping.plain(qty / Shopping.unitFactor(p, alt))) + " " + Shopping.unitName(p, alt), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
            }
            if (qty != null) UnitChips(p, alt, onSize = { n -> onQty(qty / Shopping.boxSize(p) * n); vm.setBoxSize(p.id, n) }) { a ->
                vm.prefs.setAltUnit(p.id, a)
                // the other unit starts from one of it
                onQty(Shopping.defaultQty(p, a))
            }
        }
    }
}
