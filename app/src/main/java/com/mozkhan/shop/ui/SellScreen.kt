package com.mozkhan.shop.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mozkhan.shop.data.CAT_COFFEE
import com.mozkhan.shop.data.CAT_COFFEE_BULK
import com.mozkhan.shop.data.KIND_DRINK
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.ml.CameraView
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SellScreen(vm: MainVm, onDefine: (String) -> Unit, onDefinePreset: (String) -> Unit, onOpenLoose: () -> Unit = {}) {
    val ctx = LocalContext.current
    val cur by vm.currency.collectAsState()
    val cart by vm.cart.collectAsState()
    val pending by vm.pending.collectAsState()
    val visual by vm.visual.collectAsState()
    val products by vm.products.collectAsState()
    val discount by vm.discount.collectAsState()
    val customers by vm.customers.collectAsState()
    val idleSec by vm.prefs.cameraIdle.collectAsState()
    val checkingOut by vm.checkingOut.collectAsState()

    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    LaunchedEffect(Unit) { if (!hasCam) permLauncher.launch(Manifest.permission.CAMERA) }

    var tab by remember { mutableIntStateOf(0) }
    var cameraOn by remember { mutableStateOf(true) }
    var idleOff by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(true) }
    var visualOn by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var showCheckout by remember { mutableStateOf(false) }
    var showVoice by remember { mutableStateOf(false) }
    var showCustom by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    // while the keyboard is open the camera makes room: the list, the search results and the checkout bar stay reachable
    val imeOpen = WindowInsets.isImeVisible
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var shareSale by remember { mutableStateOf<com.mozkhan.shop.data.Sale?>(null) }
    val scope = rememberCoroutineScope()
    val held by vm.held.collectAsState()
    val sellList = androidx.compose.foundation.lazy.rememberLazyListState()
    // recomposes the overlay text when the image model finishes loading (or fails)
    val modelVer by com.mozkhan.shop.ml.ImageFingerprint.changes.collectAsState()

    val subtotal = cart.sumOf { it.total }
    val cost = cart.sumOf { it.cost }
    val total = (subtotal - discount).coerceAtLeast(0)
    val hasPrints = remember(products) { products.any { it.hasPrints } }
    val quick = remember(products) { products.filter { it.favorite && it.sellable } }
    val cameraActive = cameraOn && tab == 0 && hasCam && !imeOpen

    // battery: the camera switches itself off after a quiet period (setting), and while any sheet is open it is paused
    LaunchedEffect(cameraActive, idleSec) {
        if (cameraActive) vm.touch()
        while (cameraActive && idleSec > 0) {
            delay(5_000)
            if (vm.pending.value == null && System.currentTimeMillis() - vm.lastActivity.value > idleSec * 1000L) {
                cameraOn = false; torch = false; idleOff = true
            }
        }
    }

    // the page itself holds focus after a pick; with focus merely cleared, Android handed it back to the search field (and its keyboard)
    // as soon as the confirm sheet closed
    val rootFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    Box(Modifier.fillMaxSize().focusRequester(rootFocus).focusable()) {
        Column(Modifier.fillMaxSize()) {
            // ------------------------------------------------------------- tabs
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(tab == 0, { tab = 0 }, label = { Text("اسکن و فروش") }, leadingIcon = { Icon(Icons.Filled.QrCodeScanner, null, Modifier.size(18.dp)) })
                FilterChip(tab == 1, { tab = 1 }, label = { Text("قهوه") }, leadingIcon = { Icon(Icons.Filled.Coffee, null, Modifier.size(18.dp)) })
                FilterChip(tab == 2, { tab = 2 }, label = { Text("دانه‌ای") }, leadingIcon = { Icon(Icons.Filled.CallSplit, null, Modifier.size(18.dp)) })
            }

            // ------------------------------------------------------------- camera
            if (tab == 0 && !imeOpen) {
                if (cameraOn) {
                    Box(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(190.dp)
                            .clip(RoundedCornerShape(24.dp)).background(Color.Black),
                    ) {
                        // a sheet covers the camera: release it instead of filming behind the sheet
                        if (hasCam && !showCheckout && !showVoice && !showCustom) {
                            CameraView(
                                Modifier.fillMaxSize(),
                                scanBarcodes = pending == null,
                                frameIntervalMs = if (visualOn && hasPrints && pending == null) 1200 else 0,
                                torch = torch,
                                onBarcode = vm::onBarcode,
                                onFrame = vm::onFrame,
                                onTorchAvailable = { hasFlash = it },
                            )
                            ScanFrame(visualOn && hasPrints)
                        } else if (!hasCam) {
                            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("برای اسکن، دسترسی دوربین لازم است", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) { Text("اجازهٔ دوربین") }
                            }
                        }
                        Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (hasFlash) CamBtn(if (torch) Icons.Filled.FlashOn else Icons.Filled.FlashOff, "چراغ", torch) { torch = !torch }
                            CamBtn(Icons.Filled.ImageSearch, "تشخیص تصویری", visualOn) {
                                visualOn = !visualOn
                                if (visualOn && com.mozkhan.shop.ml.ImageFingerprint.failed) com.mozkhan.shop.ml.ImageFingerprint.init(ctx, retry = true)
                            }
                        }
                        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { CamBtn(Icons.Filled.Close, "بستن دوربین", false) { cameraOn = false; torch = false } }
                        Text(
                            when {
                                !visualOn -> "بارکد را جلوی دوربین بگیرید"
                                !hasPrints -> "هنوز عکس مرجعی ثبت نشده (از صفحهٔ کالا)"
                                modelVer >= 0 && !com.mozkhan.shop.ml.ImageFingerprint.modelReady -> com.mozkhan.shop.ml.ImageFingerprint.status()
                                else -> "بارکد یا خود کالا را جلوی دوربین بگیرید"
                            },
                            color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                    // image suggestions sit right under the camera (not inside the scrolling list, where they could be
                    // scrolled out of sight behind the camera)
                    if (visual.isNotEmpty() && pending == null) {
                        Column(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("آیا این کالا است؟", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
                            visual.forEach { m ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)
                                        .clickableRow { vm.pick(m.product, viaImage = true) }.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(m.product.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Pill(Fmt.digits("${(m.score * 100).toInt()}٪"), MaterialTheme.extra.profit)
                                }
                            }
                        }
                    }
                } else {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (idleOff) "دوربین برای صرفه‌جویی باتری خاموش شد" else "دوربین خاموش است",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { cameraOn = true; idleOff = false; vm.touch() }, shape = CircleShape) {
                            Icon(Icons.Filled.QrCodeScanner, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("روشن کردن اسکن")
                        }
                    }
                }
            }

            // ------------------------------------------------------------- list area
            LazyColumn(
                state = sellList, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (tab == 0) {
                    if (visualOn && !hasPrints && cameraOn) item(key = "novis") {
                        Text(
                            "برای شناسایی کالاهای بدون بارکد با دوربین، هنگام تعریف کالا «عکس مرجع» بگیرید.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item(key = "search") {
                        CompactSearch(query, { query = it; vm.touch() }, "جستجوی کالا (نام، بارکد یا تگ)") {
                                if (query.isEmpty()) IconButton({ showVoice = true; vm.touch() }) { Icon(Icons.Filled.Mic, "دستیار صوتی", tint = MaterialTheme.colorScheme.primary) }
                                IconButton({
                                    keyboard?.hide(); focus.clearFocus(); runCatching { rootFocus.requestFocus() }
                                    query = ""; cameraOn = true; idleOff = false; vm.touch()
                                    if (!hasCam) permLauncher.launch(Manifest.permission.CAMERA)
                                    scope.launch { sellList.animateScrollToItem(0) }
                                }) { Icon(Icons.Filled.PhotoCamera, "اسکن با دوربین", tint = MaterialTheme.colorScheme.primary) }
                        }
                    }
                    val q = Fmt.normalize(query).trim()
                    if (q.isNotEmpty()) {
                        // exact code / barcode first, then names that start with the query, then the rest
                        // (tags are searched too: typing a brand finds all its goods)
                        val res = products.asSequence()
                            .filter { it.matches(q) }
                            .sortedBy { if (it.code.equals(q, true) || it.barcode == q || it.boxBarcode == q) 0 else if (it.name.startsWith(q, true)) 1 else 2 }
                            .take(8).toList()
                        if (res.isEmpty()) item(key = "nores") { Text("کالایی پیدا نشد", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        // the keyboard closes when a result is chosen, otherwise it keeps covering the confirm sheet and the invoice
                        items(res, key = { "r" + it.id }) { p -> ProductRow(p, cur) { keyboard?.hide(); focus.clearFocus(); runCatching { rootFocus.requestFocus() }; vm.pick(p); query = "" } }
                    } else {
                        // only starred goods; with an empty invoice they are shown below as cards instead of this row
                        if (quick.isNotEmpty() && cart.isNotEmpty()) item(key = "quick") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("دسترسی سریع", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(quick, key = { it.id }) { p -> FilterChip(selected = false, onClick = { vm.pick(p) }, label = { Text(p.name) }) }
                                }
                            }
                        }
                    }
                } else if (tab == 2) {
                    // loose pieces (single cigarettes, papers…): ordinary goods tagged «دانه‌ای», made by opening a pack
                    coffeeSection(
                        title = "فروش دانه‌ای", hint = "هنوز بسته‌ای دانه‌ای نشده است. بسته را اسکن کنید یا جستجو کنید، تعداد دانه و قیمت هر دانه را بدهید تا اینجا برای فروش بیاید.",
                        list = products.filter { it.isLoose }, cur = cur,
                        onTap = { vm.pick(it) }, onDefine = onOpenLoose, defineLabel = "+ باز کردن بسته",
                    )
                } else {
                    coffeeSection(
                        title = "قهوه فله (کیلویی)", hint = "قهوهٔ فله را بر اساس وزن بفروشید؛ قیمت هر کیلو و موجودی ثبت می‌شود.",
                        list = products.filter { it.category == CAT_COFFEE_BULK }, cur = cur,
                        onTap = { vm.pick(it) }, onDefine = { onDefinePreset("coffee_bulk") }, defineLabel = "+ تعریف قهوه فله",
                    )
                    coffeeSection(
                        title = "قهوه (دانه‌ای)", hint = "فروش تکی با قیمت ثابت و بدون موجودی؛ با یک لمس به فاکتور اضافه می‌شود.",
                        list = products.filter { it.kind == KIND_DRINK || it.category == CAT_COFFEE }, cur = cur,
                        onTap = { vm.addToCart(it, 1.0); vm.touch() }, onDefine = { onDefinePreset("coffee_cup") }, defineLabel = "+ تعریف قهوه",
                    )
                }

                // cart
                item(key = "carthead") {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("فاکتور", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        // a free amount: with goods in the invoice or without any
                        TextButton(onClick = { showCustom = true; vm.touch() }) { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.size(4.dp)); Text("مبلغ دلخواه") }
                        if (cart.isNotEmpty()) TextButton(onClick = { vm.holdCart() }) { Text("معلق") }
                        if (cart.isNotEmpty()) TextButton(onClick = vm::clearCart) { Text("خالی کردن", color = MaterialTheme.colorScheme.error) }
                    }
                }
                if (held.isNotEmpty()) item(key = "held") {
                    HeldRow(held, cur, onResume = { id -> if (vm.resumeCart(id) > 0) scope.launch { snack.showSnackbar("بعضی کالاها دیگر وجود ندارند") } }, onDrop = vm::dropHeld)
                }
                if (cart.isEmpty()) {
                    if (tab == 0 && query.isBlank() && quick.isNotEmpty()) {
                        item(key = "quickhead") { Text("دسترسی سریع", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(quick.chunked(3), key = { row -> "q-" + row.first().id }) { row -> QuickCards(row, cur) { vm.pick(it) } }
                    } else item(key = "empty") {
                        EmptyState(Icons.Filled.AddShoppingCart, "فاکتور خالی است", "بارکد کالا را اسکن کنید یا جستجو کنید. کالاهای ستاره‌دار (در صفحهٔ کالاها) اینجا برای انتخاب سریع می‌آیند.")
                    }
                }
                items(cart, key = { it.key }) { line -> CartRow(line, cur, vm) }
            }

            // ------------------------------------------------------------- bottom checkout bar
            if (cart.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("جمع کل", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Fmt.money(total, cur), style = MaterialTheme.typography.titleLarge)
                    }
                    Button(onClick = { showCheckout = true }, enabled = !checkingOut, shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)) {
                        Icon(Icons.Filled.ShoppingCartCheckout, null, Modifier.size(20.dp)); Spacer(Modifier.size(8.dp)); Text("تسویه")
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
    }

    // ------------------------------------------------------------- confirm / unknown sheet (always visible, camera is paused meanwhile)
    if (showCustom) CustomAmountDialog(cur, onDismiss = { showCustom = false }) { amount, title -> vm.addCustomAmount(amount, title) }
    if (showVoice) VoiceSellSheet(vm, onDismiss = { showVoice = false }) { msg -> scope.launch { snack.showSnackbar(msg) } }
    shareSale?.let { s -> ShareInvoiceDialog(vm, s) { shareSale = null } }
    pending?.let { p ->
        ModalBottomSheet(onDismissRequest = { vm.dismissPending() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            when (p) {
                is Pending.Found -> PendingSheet(p, cur, vm)
                is Pending.Unknown -> Column(Modifier.padding(20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("این بارکد ثبت نشده است", style = MaterialTheme.typography.titleMedium)
                    Text(Fmt.digits(p.code), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onDefine(p.code); vm.dismissPending() }) { Text("تعریف کالای جدید") }
                        OutlinedButton(onClick = { vm.dismissPending() }) { Text("بستن") }
                    }
                }
            }
        }
    }

    if (showCheckout) {
        ModalBottomSheet(onDismissRequest = { showCheckout = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            CheckoutSheet(
                cur = cur, subtotal = subtotal, cost = cost, discount = discount, customers = customers,
                onDiscount = vm::setDiscount,
                onAddCustomer = { n, ph, done -> vm.addCustomer(n, ph, done) },
                busy = checkingOut,
                methods = vm.prefs.payMethods.collectAsState().value,
                onConfirm = { pay, customerId ->
                    showCheckout = false
                    vm.checkout(pay, customerId) { sale ->
                        scope.launch {
                            val r = snack.showSnackbar("فروش ثبت شد  ✓", actionLabel = "اشتراک فاکتور", duration = androidx.compose.material3.SnackbarDuration.Short)
                            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) shareSale = sale
                        }
                    }
                },
            )
        }
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.then(Modifier.clickable(onClick = onClick))

/** One row of the starred goods: three equal cards. */
@Composable
private fun QuickCards(row: List<ProductWithStock>, cur: Currency, onPick: (ProductWithStock) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        row.forEach { p ->
            AppCard(Modifier.weight(1f), onClick = { onPick(p) }) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text(Fmt.money(p.sellPrice, cur, false), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                }
            }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.coffeeSection(
    title: String, hint: String, list: List<ProductWithStock>, cur: Currency,
    onTap: (ProductWithStock) -> Unit, onDefine: () -> Unit, defineLabel: String,
) {
    item(key = "h-$title") {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onDefine) { Text(defineLabel) }
        }
    }
    if (list.isEmpty()) item(key = "e-$title") {
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    items(list.chunked(2), key = { row -> "c-$title-" + row.first().id }) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { p ->
                AppCard(Modifier.weight(1f), onClick = { onTap(p) }) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Fmt.money(p.sellPrice, cur) + if (p.isWeight) " / کیلو" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        if (p.trackStock) Text("موجودی " + Fmt.qty(p.stock, p.isWeight), style = MaterialTheme.typography.labelSmall, color = if (p.low) MaterialTheme.extra.warn else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
