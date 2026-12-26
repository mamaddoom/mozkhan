package com.mozkhan.shop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.util.Fmt

@Composable
fun MoreScreen(vm: MainVm, onGo: (String) -> Unit) {
    val cur by vm.currency.collectAsState()
    val debtors by vm.debtors.collectAsState()
    val debt = debtors.sumOf { it.debt.coerceAtLeast(0) }
    val cheques by vm.cheques.collectAsState()
    val dueSoon = cheques.filter { it.status == "PENDING" && chequeDaysLeft(it) <= 7 }
    val advice by vm.buyAdvice.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("بیشتر", style = MaterialTheme.typography.headlineSmall)
        Item("گزارش‌ها", "سود و زیان، فروش، خریدها و هزینه‌ها", Icons.Filled.QueryStats, MaterialTheme.colorScheme.primary) { onGo("reports") }
        Item("چک‌لیست خرید", "صدور درخواست خرید از کمبودی‌ها", Icons.Filled.Checklist, MaterialTheme.extra.warn) { onGo("checklist") }
        Item("لیست خرید", "ورود خریدهای درخواست‌شده: قیمت، موجودی، نقد، چک و ترکیبی", Icons.Filled.ShoppingCart, MaterialTheme.extra.profit) { onGo("shopping") }
        Item("تأمین‌کنندگان", "خرید، پرداخت و بدهی به هر فروشنده", Icons.Filled.LocalShipping, MaterialTheme.extra.warn) { onGo("suppliers") }
        Item("تقویم سررسید", "چک‌ها و هزینه‌های ماهانه", Icons.Filled.CalendarMonth, MaterialTheme.colorScheme.primary) { onGo("calendar") }
        Item("هزینهٔ ماهانه و برداشت", "اجاره و حقوق خودکار، برداشت و واریز صاحب مغازه", Icons.Filled.Savings, MaterialTheme.extra.profit) { onGo("money") }
        Item("کافه", "انبار مواد، دستور ساخت و قیمت تمام‌شدهٔ نوشیدنی‌ها", Icons.Filled.Coffee, MaterialTheme.extra.profit) { onGo("cafe") }
        Item("نسیه و مشتریان", if (debt > 0) "جمع بدهی: " + Fmt.money(debt, cur) else "ثبت بدهی و دریافتی مشتریان", Icons.Filled.Group, MaterialTheme.extra.warn) { onGo("credit") }
        val closes by vm.closes.collectAsState()
        val closedToday = closes.any { it.day == com.mozkhan.shop.util.Jalali.startOfDay(System.currentTimeMillis()) }
        Item("بستن صندوق", if (closedToday) "صندوق امروز بسته شده ✓" else "شمارش پول آخر روز و ثبت کسری یا اضافه", Icons.Filled.PointOfSale, MaterialTheme.extra.profit) { onGo("cash") }
        Item("فروش دانه‌ای", "باز کردن بستهٔ سیگار، پیپر و … و فروش تکی؛ مبلغ هنگام فروش دانه‌ها حساب می‌شود", Icons.Filled.CallSplit, MaterialTheme.colorScheme.secondary) { onGo("loose") }
        Item("گزارش انبار", "ارزش موجودی، ورود و خروج، کمبود و راکد", Icons.Filled.Inventory, MaterialTheme.colorScheme.primary) { onGo("inventory") }
        Item("خروج از انبار", "ضایعات، مصرف شخصی، هدیه — بدون فروش", Icons.Filled.Outbox, MaterialTheme.colorScheme.secondary) { onGo("exits") }
        Item("چک‌ها", if (dueSoon.isNotEmpty()) Fmt.digits("${dueSoon.size} چک تا ۷ روز آینده سررسید دارد") else "چک‌های خرید و تاریخ سررسید", Icons.Filled.Payments, if (dueSoon.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.extra.warn) { onGo("cheques") }
        Item("پیشنهاد خرید", if (advice.more.isNotEmpty()) Fmt.digits("${advice.more.size} کالا را بیشتر بخرید، ${advice.less.size} کالا را کمتر") else "چه چیزی بیشتر و چه چیزی کمتر بخرید", Icons.Filled.ShoppingCart, MaterialTheme.extra.profit) { onGo("buy") }
        Item("تنظیمات", "واحد پول، تم، صدا، Google و پشتیبان", Icons.Filled.Settings, MaterialTheme.colorScheme.onSurfaceVariant) { onGo("settings") }
    }
}

@Composable
private fun Item(title: String, sub: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconBadge(icon, tint, size = 48)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
