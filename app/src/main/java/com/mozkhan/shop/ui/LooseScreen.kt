package com.mozkhan.shop.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mozkhan.shop.data.CUSTOM_ID
import com.mozkhan.shop.data.KIND_GOODS
import com.mozkhan.shop.data.Loose
import com.mozkhan.shop.data.Measure
import com.mozkhan.shop.data.ProductWithStock
import com.mozkhan.shop.ml.CameraView
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt
import com.mozkhan.shop.util.ScanDebouncer
import kotlinx.coroutines.launch

/**
 * Loose sale ("فروش دانه‌ای"): scan or search a pack (cigarettes, papers…), say how many pieces are inside and the price of ONE
 * piece. The pack leaves the stock without any money in the reports, and that many loose pieces appear in the sell screen
 * (tab «دانه‌ای»); their money is counted when they are sold.
 */
@Composable
fun LooseScreen(vm: MainVm, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cur by vm.currency.collectAsState()
    val products by vm.products.collectAsState()
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<ProductWithStock?>(null) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    // after the confirm dialog closes Android hands focus back to the search field and its keyboard: put both away
    androidx.compose.runtime.LaunchedEffect(picked) {
        if (picked == null) { kotlinx.coroutines.delay(200); keyboard?.hide(); focus.clearFocus() }
    }
    var cameraOn by remember { mutableStateOf(false) }
    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it; if (it) cameraOn = true }
    val scans = remember { ScanDebouncer(1500) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun eligible(p: ProductWithStock) = p.unit == Measure.PIECE && p.trackStock && p.kind == KIND_GOODS && !p.isLoose && p.id != CUSTOM_ID
    val q = Fmt.normalize(query).trim()
    val results = if (q.isEmpty()) emptyList() else products.filter { eligible(it) && it.matches(q) }.take(10)
    val looseList = products.filter { it.isLoose }.sortedBy { it.name }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت") }
                    Column {
                        Text("فروش دانه‌ای", style = MaterialTheme.typography.headlineSmall)
                        Text("بستهٔ سیگار، پیپر و … را باز کنید و تکی بفروشید", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                AppCard(container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)) {
                    Text(
                        "۱) بسته را اسکن یا جستجو کنید\n۲) تعداد دانه و قیمت هر دانه را بدهید\n۳) یک بسته از موجودی کم می‌شود (بدون مبلغ در گزارش‌ها)؛ مبلغ هنگام فروش دانه‌ها حساب می‌شود.",
                        Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                AppField(
                    query, { query = it }, "جستجوی بسته: نام، بارکد یا تگ", Modifier.fillMaxWidth(),
                    leading = { Icon(Icons.Filled.Search, null) },
                    trailing = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Close, "پاک کردن") }
                        else IconButton({ if (hasCam) cameraOn = !cameraOn else permLauncher.launch(Manifest.permission.CAMERA) }) {
                            Icon(Icons.Filled.QrCodeScanner, "اسکن بارکد", tint = if (cameraOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                )
            }
            if (cameraOn && hasCam && picked == null) item {
                Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
                    CameraView(
                        Modifier.fillMaxSize(), scanBarcodes = true, frameIntervalMs = 0,
                        onBarcode = { code ->
                            if (picked == null && scans.accept(code, System.currentTimeMillis())) scope.launch {
                                val p = vm.repo.byBarcode(code)
                                when {
                                    p == null -> snack.showSnackbar("این بارکد ثبت نشده است")
                                    !eligible(p) -> snack.showSnackbar("این کالا را نمی‌شود دانه‌ای کرد (فقط کالای عددی با موجودی)")
                                    else -> { picked = p; cameraOn = false }
                                }
                            }
                        },
                    )
                    Text(
                        "بارکد بسته را جلوی دوربین بگیرید", color = Color.White, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                    )
                }
            }
            if (q.isNotEmpty() && results.isEmpty()) item { Text("کالایی پیدا نشد", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(results, key = { "r" + it.id }) { p -> ProductRow(p, cur) { picked = p; query = "" } }

            item { SectionTitle("دانه‌ای‌های آمادهٔ فروش") }
            if (looseList.isEmpty()) item {
                EmptyState(Icons.Filled.CallSplit, "هنوز دانه‌ای ندارید", "یک بسته را اسکن یا جستجو کنید تا تعداد دانه و قیمت هر دانه را بدهید.")
            }
            items(looseList, key = { "l" + it.id }) { p ->
                AppCard {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(
                                "موجودی " + Fmt.qty(p.stock, false) + " • هر دانه " + Fmt.money(p.sellPrice, cur) + " (خرید " + Fmt.money(p.buyPrice, cur, false) + ")",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.stock <= 0) MaterialTheme.extra.warn else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp))
    }

    picked?.let { src ->
        val existing = products.firstOrNull { it.isLoose && it.name.trim().equals(Loose.nameOf(src.name), true) }
        ConvertDialog(src, existing, cur, onDismiss = { picked = null }) { packs, pieces, price ->
            vm.makeLoose(src.id, packs, pieces, price) { loose ->
                scope.launch { snack.showSnackbar(Fmt.digits("${packs * pieces} عدد «${loose.name}» به فروش دانه‌ای اضافه شد ✓")) }
            }
        }
    }
}

@Composable
private fun ConvertDialog(src: ProductWithStock, existing: ProductWithStock?, cur: Currency, onDismiss: () -> Unit, onOk: (Int, Int, Long) -> Unit) {
    var packs by remember { mutableStateOf(1.0) }
    var piecesText by remember { mutableStateOf("20") }
    var price by remember { mutableStateOf(existing?.sellPrice ?: 0L) }
    var sent by remember { mutableStateOf(false) } // a double tap must not open two packs
    val perPack = Fmt.parseDouble(piecesText).toInt()
    val plan = Loose.plan(packs.toInt(), perPack, src.buyPrice)
    val ok = packs >= 1 && perPack >= 1 && price > 0 && !sent
    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("باز کردن بسته") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(src.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "موجودی بسته: " + Fmt.qty(src.stock, false) + " • قیمت خرید هر بسته: " + Fmt.money(src.buyPrice, cur),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("تعداد بستهٔ بازشده", Modifier.weight(1f))
                    QtyStepper(packs, { packs = it.coerceAtLeast(1.0) })
                }
                NumberField("تعداد دانه در هر بسته", piecesText, { piecesText = it }, Modifier.fillMaxWidth(), suffix = "عدد", decimal = false)
                MoneyField("قیمت فروش هر دانه", price, cur, { price = it }, Modifier.fillMaxWidth())
                if (plan.totalPieces > 0) Text(
                    "افزوده می‌شود: " + Fmt.digits("${plan.totalPieces}") + " عدد  •  قیمت خرید هر دانه: " + Fmt.money(Math.round(plan.costPerPiece), cur) +
                        (if (price > 0) "  •  سود هر دانه: " + Fmt.money(price - Math.round(plan.costPerPiece), cur) else ""),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                )
                if (price > 0 && plan.totalPieces > 0 && price < Math.round(plan.costPerPiece)) Text(
                    "قیمت فروش هر دانه کمتر از قیمت خرید آن است؛ با هر فروش ضرر می‌کنید.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
                if (src.stock < packs) Text(
                    "موجودی ثبت‌شدهٔ این بسته (" + Fmt.qty(src.stock, false) + ") کمتر از تعداد بازشده است؛ بعد از ثبت، موجودی را بررسی کنید.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.warn,
                )
                if (existing != null) Text(
                    "«" + existing.name + "» از قبل هست (موجودی " + Fmt.qty(existing.stock, false) + "): دانه‌ها به همان اضافه می‌شود و قیمتش به‌روز می‌شود.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { if (!sent) { sent = true; onOk(packs.toInt(), perPack, price); onDismiss() } }) { Text("افزودن به فروش دانه‌ای") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}
