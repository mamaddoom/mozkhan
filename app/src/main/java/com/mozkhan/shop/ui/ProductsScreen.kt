package com.mozkhan.shop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.Tags

@Composable
fun ProductsScreen(vm: MainVm, onEdit: (String) -> Unit, onNew: () -> Unit, canManage: Boolean = true) {
    val cur by vm.currency.collectAsState()
    val products by vm.products.collectAsState()
    val cats by vm.categories.collectAsState()
    val allTags by vm.allTags.collectAsState()
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    var tag by remember { mutableStateOf<String?>(null) }
    var onlyLow by remember { mutableStateOf(false) }
    var onlyWeight by remember { mutableStateOf(false) }
    var onlyUntagged by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var editMenu by remember { mutableStateOf(false) }
    var priceDialog by remember { mutableStateOf(false) }
    var tagDialog by remember { mutableStateOf(false) }
    var catDialog by remember { mutableStateOf(false) }
    var autoTag by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var note by remember { mutableStateOf<String?>(null) }

    val q = Fmt.normalize(query).trim()
    val list = products.filter {
        (cat == null || it.category == cat) && (tag == null || Tags.has(it.tagList, tag!!)) &&
            (!onlyLow || it.low) && (!onlyWeight || it.isWeight) && (!onlyUntagged || it.tagList.isEmpty()) &&
            (q.isEmpty() || it.name.contains(q, true) || it.barcode?.contains(q) == true || it.boxBarcode?.contains(q) == true ||
                it.code.contains(q, true) || it.tagList.any { t -> t.contains(q, true) })
    }
    val usedCats = products.map { it.category }.distinct()
    fun done(msg: String) { note = msg; selecting = false; selected = emptySet() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting) {
                Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selecting = false; selected = emptySet() }) { Icon(Icons.Filled.Close, "لغو") }
                    Text(Fmt.digits("${selected.size} کالا انتخاب شد"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { selected = if (selected.size == list.size) emptySet() else list.map { it.id }.toSet() }) {
                        Text(if (selected.size == list.size && list.isNotEmpty()) "هیچ" else "همه")
                    }
                    Box {
                        TextButton(enabled = selected.isNotEmpty(), onClick = { editMenu = true }) { Icon(Icons.Filled.Edit, null); Text(" ویرایش") }
                        DropdownMenu(editMenu, { editMenu = false }) {
                            DropdownMenuItem(text = { Text("تغییر قیمت") }, onClick = { editMenu = false; priceDialog = true })
                            DropdownMenuItem(text = { Text("افزودن / حذف تگ") }, onClick = { editMenu = false; tagDialog = true })
                            DropdownMenuItem(text = { Text("تغییر دسته") }, onClick = { editMenu = false; catDialog = true })
                        }
                    }
                }
            } else {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("کالاها", style = MaterialTheme.typography.headlineSmall)
                        Text(Fmt.digits("${products.size} کالا"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (canManage) TextButton(onClick = { autoTag = true }) { Text("# تگ‌گذاری") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "بیشتر") }
                        DropdownMenu(menu, { menu = false }) {
                            if (canManage) DropdownMenuItem(text = { Text("انتخاب چند کالا و ویرایش گروهی") }, onClick = { menu = false; selecting = true })
                            if (canManage) DropdownMenuItem(text = { Text("تگ‌گذاری خودکار از روی اسم کالا") }, onClick = { menu = false; autoTag = true })
                            if (canManage) DropdownMenuItem(text = { Text("تغییر قیمت گروهی (همه / دسته / تگ)") }, onClick = { menu = false; selected = emptySet(); priceDialog = true })
                            DropdownMenuItem(text = { Text(if (onlyUntagged) "نمایش همه" else "فقط کالاهای بدون تگ") }, onClick = { menu = false; onlyUntagged = !onlyUntagged })
                            DropdownMenuItem(text = { Text(if (onlyLow) "نمایش همه" else "فقط کمبود موجودی") }, onClick = { menu = false; onlyLow = !onlyLow })
                        }
                    }
                }
            }
            note?.let {
                AppCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), onClick = { note = null }, container = MaterialTheme.colorScheme.primaryContainer) {
                    Text(it, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            AppField(query, { query = it }, "جستجو (اسم، بارکد، کد، تگ)", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                leading = { Icon(Icons.Filled.Search, null) },
                trailing = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "پاک کردن") } })
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(cat == null && !onlyWeight, { cat = null; onlyWeight = false }, label = { Text("همه") }) }
                item { FilterChip(onlyWeight, { onlyWeight = !onlyWeight }, label = { Text("وزنی") }) }
                items(cats.filter { it in usedCats }) { c -> FilterChip(cat == c, { cat = if (cat == c) null else c }, label = { Text(c) }) }
            }
            if (allTags.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(allTags) { t ->
                    FilterChip(tag != null && Tags.key(tag!!) == Tags.key(t), { tag = if (tag != null && Tags.key(tag!!) == Tags.key(t)) null else t }, label = { Text("# $t") })
                }
            }
            if (tag != null && canManage && !selecting) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.digits("${list.size} کالا با تگ «$tag»"), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = { selecting = true; selected = list.map { it.id }.toSet() }) { Text("ویرایش گروهی همه") }
            }
            if (list.isEmpty()) {
                EmptyState(
                    Icons.Filled.Inventory2,
                    if (products.isEmpty()) "هنوز کالایی تعریف نکرده‌اید" else "نتیجه‌ای پیدا نشد",
                    "با اسکن بارکد یا عکس کالا، خیلی سریع کالای جدید اضافه کنید.",
                    Modifier.weight(1f),
                )
            } else LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(list, key = { it.id }) { p ->
                    AppCard(onClick = { if (selecting) selected = if (p.id in selected) selected - p.id else selected + p.id else onEdit(p.id) }) {
                        Row(Modifier.fillMaxWidth().padding(start = if (selecting) 4.dp else 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (selecting) Checkbox(p.id in selected, { selected = if (it) selected + p.id else selected - p.id })
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    p.category + (p.barcode?.let { " • " + Fmt.digits(it) } ?: " • بدون بارکد") + if (p.hasBox) " • باکس" else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                )
                                if (p.tagList.isNotEmpty()) Text(
                                    p.tagList.joinToString("  ") { "#$it" },
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (p.trackStock) Pill(
                                        "موجودی " + Fmt.qty(p.stock, p.isWeight),
                                        if (p.low || p.stock <= 0) MaterialTheme.extra.warn else MaterialTheme.colorScheme.primary,
                                    ) else Pill("بدون موجودی", MaterialTheme.colorScheme.outline)
                                    if (p.sellPrice > 0 && p.buyPrice > 0) {
                                        val m = (p.sellPrice - p.buyPrice) * 100.0 / p.buyPrice
                                        Pill("سود " + Fmt.percent(m), if (m >= 0) MaterialTheme.extra.profit else MaterialTheme.extra.loss)
                                    }
                                }
                                if (p.isWeight) Text(
                                    "خرید " + Fmt.money(p.buyPrice, cur, false) + " • فروش " + Fmt.money(p.sellPrice, cur, false) + " (هر کیلو)",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Fmt.money(p.sellPrice, cur, false), style = MaterialTheme.typography.titleSmall)
                                Text(cur.fa + if (p.isWeight) " /کیلو" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!selecting) IconButton(onClick = { vm.favorite(p.id, !p.favorite) }) {
                                Icon(
                                    if (p.favorite) Icons.Filled.Star else Icons.Filled.StarBorder, "علاقه‌مندی",
                                    tint = if (p.favorite) MaterialTheme.extra.warn else MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (!selecting && canManage) ExtendedFloatingActionButton(
            onClick = onNew,
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("کالای جدید") },
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
        )
    }

    if (priceDialog) PriceChangeDialog(
        cats = usedCats, tags = allTags, cur = cur, selectedCount = selected.size,
        targets = { c, t -> products.filter { if (selected.isNotEmpty()) it.id in selected else (c == null || it.category == c) && (t == null || Tags.has(it.tagList, t)) } },
        onDismiss = { priceDialog = false },
    ) { category, t, percent, amount, field ->
        val sel = selected.isNotEmpty()
        vm.bulkChange(if (sel) selected else null, if (!sel) category else null, percent, amount, field, if (!sel) t else null)
        selecting = false; selected = emptySet()
    }

    if (tagDialog) GroupTagDialog(
        chosen = products.filter { it.id in selected }, allTags = allTags,
        onDismiss = { tagDialog = false },
        onAdd = { t -> vm.addTag(selected, t) { n -> done(Fmt.digits("تگ «$t» به $n کالا اضافه شد")) }; tagDialog = false },
        onRemove = { t -> vm.removeTag(selected, t) { n -> done(Fmt.digits("تگ «$t» از $n کالا برداشته شد")) }; tagDialog = false },
    )

    if (catDialog) ImeAlertDialog(
        onDismissRequest = { catDialog = false },
        title = { Text(Fmt.digits("انتقال ${selected.size} کالا به دستهٔ…")) },
        text = {
            Column(Modifier.heightIn(max = 360.dp)) {
                LazyColumn { items(cats) { c -> Text(c, Modifier.fillMaxWidth().clickable {
                    vm.setCategory(selected, c); catDialog = false; done(Fmt.digits("${selected.size} کالا به دستهٔ «$c» رفت"))
                }.padding(vertical = 12.dp)) } }
            }
        },
        confirmButton = { TextButton(onClick = { catDialog = false }) { Text("انصراف") } },
    )

    if (autoTag) AutoTagDialog(
        products = products, cats = usedCats,
        onDismiss = { autoTag = false },
    ) { plan ->
        autoTag = false
        vm.applyTags(plan) { n -> note = Fmt.digits("${plan.size} تگ روی $n کالا زده شد. روی تگ‌ها در بالای لیست بزنید تا گروهی ویرایش کنید.") }
    }
}

/** Add a tag to (or remove one from) the selected products. */
@Composable
private fun GroupTagDialog(chosen: List<ProductWithStock>, allTags: List<String>, onDismiss: () -> Unit, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val onThem = chosen.flatMap { it.tagList }.distinctBy { Tags.key(it) }
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Fmt.digits("تگ برای ${chosen.size} کالا")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppField(text, { text = it }, "تگ جدید (مثلاً وینستون)", Modifier.fillMaxWidth())
                if (allTags.isNotEmpty()) {
                    Text("یا یکی از تگ‌های موجود:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(allTags) { t -> FilterChip(false, { onAdd(t) }, label = { Text("+ $t") }) } }
                }
                if (onThem.isNotEmpty()) {
                    Text("حذف تگ از این کالاها:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(onThem) { t -> FilterChip(false, { onRemove(t) }, label = { Text("✕ $t") }) } }
                }
            }
        },
        confirmButton = { TextButton(enabled = Tags.clean(text).isNotEmpty(), onClick = { onAdd(Tags.clean(text)) }) { Text("افزودن") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

/**
 * Auto tagging: shows the words / phrases that several product names share (optionally inside one category),
 * each with how many products it would tag. Checked ones are applied at once. A custom word can be added too.
 */
@Composable
private fun AutoTagDialog(products: List<ProductWithStock>, cats: List<String>, onDismiss: () -> Unit, onApply: (List<Pair<String, List<String>>>) -> Unit) {
    var cat by remember { mutableStateOf<String?>(null) }
    var custom by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf(listOf<String>()) }
    val checked = remember { mutableStateMapOf<String, Boolean>() }
    val names = remember { mutableStateMapOf<String, String>() }
    var renaming by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<String?>(null) }

    val scope = products.filter { cat == null || it.category == cat }
    val items = remember(scope) { scope.map { Tags.Item(it.id, it.name, it.tagList) } }
    val found = remember(items) { Tags.suggest(items) }
    val manual = extra.mapNotNull { w ->
        val ids = scope.filter { Tags.nameHas(it.name, w) }.map { it.id }
        if (ids.isEmpty()) null else Tags.Suggestion(w, ids, scope.count { it.id in ids && !Tags.has(it.tagList, w) })
    }
    val all = (manual + found.filter { f -> manual.none { Tags.key(it.tag) == Tags.key(f.tag) } })
    val byId = products.associateBy { it.id }
    val plan = all.filter { checked[Tags.key(it.tag)] == true }.map { (names[Tags.key(it.tag)] ?: it.tag) to it.ids }

    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تگ‌گذاری خودکار") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "کلمه‌هایی که در اسم چند کالا تکرار شده‌اند. تیک بزنید تا روی همهٔ آن کالاها تگ بخورد. روی اسم تگ بزنید تا تغییرش دهید.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(cat == null, { cat = null }, label = { Text("همه دسته‌ها") }) }
                    items(cats) { c -> FilterChip(cat == c, { cat = c }, label = { Text(c) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppField(custom, { custom = it }, "کلمهٔ دلخواه در اسم (مثلاً کنت)", Modifier.weight(1f))
                    TextButton(enabled = Tags.clean(custom).isNotEmpty(), onClick = {
                        val w = Tags.clean(custom); extra = listOf(w) + extra.filter { Tags.key(it) != Tags.key(w) }
                        checked[Tags.key(w)] = true; custom = ""
                    }) { Text("افزودن") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.digits("${all.size} پیشنهاد"), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { all.filter { it.missing > 0 }.forEach { checked[Tags.key(it.tag)] = true } }) { Text("انتخاب همه") }
                    TextButton(onClick = { checked.clear() }) { Text("هیچ") }
                }
                if (all.isEmpty()) Text("کلمهٔ مشترکی پیدا نشد.", style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(all, key = { Tags.key(it.tag) }) { s ->
                        val k = Tags.key(s.tag)
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked[k] == true, { checked[k] = it }, enabled = s.missing > 0)
                                Column(Modifier.weight(1f).clickable { open = if (open == k) null else k }) {
                                    Text("# " + (names[k] ?: s.tag), style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        Fmt.digits(if (s.missing == 0) "${s.ids.size} کالا، همه تگ دارند" else "${s.ids.size} کالا" + if (s.missing < s.ids.size) " (${s.missing} بدون این تگ)" else ""),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { renaming = k }) { Icon(Icons.Filled.Edit, "تغییر اسم تگ") }
                            }
                            if (open == k) s.ids.take(8).forEach { id ->
                                Text("• " + (byId[id]?.name ?: ""), Modifier.padding(start = 48.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (open == k && s.ids.size > 8) Text(Fmt.digits("و ${s.ids.size - 8} کالای دیگر…"), Modifier.padding(start = 48.dp), style = MaterialTheme.typography.bodySmall)
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = plan.isNotEmpty(), onClick = { onApply(plan) }) { Text(Fmt.digits(if (plan.isEmpty()) "اعمال" else "اعمال ${plan.size} تگ")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("بستن") } },
    )

    renaming?.let { k ->
        var t by remember(k) { mutableStateOf(names[k] ?: all.firstOrNull { Tags.key(it.tag) == k }?.tag.orEmpty()) }
        ImeAlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("اسم تگ") },
            text = { AppField(t, { t = it }, "مثلاً بنگ بنگ", Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(enabled = Tags.clean(t).isNotEmpty(), onClick = { names[k] = Tags.clean(t); checked[k] = true; renaming = null }) { Text("تأیید") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("انصراف") } },
        )
    }
}

/** Raise / lower prices by a percentage or a fixed amount for the selected products (or a whole category / tag / everything). */
@Composable
private fun PriceChangeDialog(
    cats: List<String>, tags: List<String>, cur: Currency, selectedCount: Int,
    targets: (String?, String?) -> List<ProductWithStock>,
    onDismiss: () -> Unit, onApply: (String?, String?, Double?, Long?, String) -> Unit,
) {
    var byPercent by remember { mutableStateOf(true) }
    var neg by remember { mutableStateOf(false) }
    var pct by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf(0L) }
    var cat by remember { mutableStateOf<String?>(null) }
    var tag by remember { mutableStateOf<String?>(null) }
    var field by remember { mutableStateOf("sell") }
    val valid = if (byPercent) Fmt.parseDouble(pct) > 0 else amount > 0
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (selectedCount > 0) "تغییر قیمت ${Fmt.digits(selectedCount.toString())} کالای انتخابی" else "تغییر قیمت گروهی") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(field == "sell", { field = "sell" }, label = { Text("قیمت فروش") })
                    FilterChip(field == "buy", { field = "buy" }, label = { Text("قیمت خرید") })
                    FilterChip(field == "both", { field = "both" }, label = { Text("هر دو") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(byPercent, { byPercent = true }, label = { Text("درصدی") })
                    FilterChip(!byPercent, { byPercent = false }, label = { Text("مبلغ ثابت") })
                    FilterChip(!neg, { neg = false }, label = { Text("افزایش") })
                    FilterChip(neg, { neg = true }, label = { Text("کاهش") })
                }
                if (byPercent) NumberField("درصد تغییر", pct, { pct = it }, Modifier.fillMaxWidth(), suffix = "٪")
                else MoneyField("مبلغ تغییر (هر واحد؛ برای وزنی هر کیلو)", amount, cur, { amount = it }, Modifier.fillMaxWidth())
                if (selectedCount == 0) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { FilterChip(cat == null, { cat = null }, label = { Text("همه دسته‌ها") }) }
                        items(cats) { c -> FilterChip(cat == c, { cat = c }, label = { Text(c) }) }
                    }
                    if (tags.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { FilterChip(tag == null, { tag = null }, label = { Text("همه تگ‌ها") }) }
                        items(tags) { t -> FilterChip(tag == t, { tag = t }, label = { Text("# $t") }) }
                    }
                }
                // preview: how many goods change, and a few of them before -> after
                val sign = if (neg) -1 else 1
                val pctV = if (byPercent) sign * Fmt.parseDouble(pct) else null
                val amtV = if (!byPercent) sign * amount else null
                val affected = targets(cat, tag)
                if (valid) {
                    val shownField = if (field == "buy") "خرید" else "فروش"
                    Text(
                        Fmt.digits("${affected.size} کالا تغییر می‌کند") + " (نمونه، قیمت $shownField):",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    )
                    affected.take(5).forEach { p ->
                        val old = if (field == "buy") p.buyPrice else p.sellPrice
                        val new = com.mozkhan.shop.util.Prices.change(old, pctV, amtV)
                        Text(
                            p.name + ": " + Fmt.money(old, cur, false) + " ← " + Fmt.money(new, cur),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (affected.size > 5) Text(Fmt.digits("و ${affected.size - 5} کالای دیگر…"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    if (byPercent) "قیمت‌های بالای ۱۰ هزار تومان به نزدیک‌ترین صد، و قیمت‌های کمتر به نزدیک‌ترین ده یا یک گرد می‌شوند. قیمت باکس هم همین تغییر را می‌گیرد."
                    else "برای قیمت باکس، مبلغ در تعداد داخل باکس ضرب می‌شود.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val sign = if (neg) -1 else 1
                if (byPercent) onApply(cat, tag, sign * Fmt.parseDouble(pct), null, field) else onApply(cat, tag, null, sign * amount, field)
                onDismiss()
            }) { Text("اعمال") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}
