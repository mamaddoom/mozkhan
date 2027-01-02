package com.mozkhan.shop.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mozkhan.shop.util.Jalali
import kotlinx.coroutines.launch

/** Sync through the shop's own hosting (see server/README.md). [onChange] tells Settings whether a server is set up. */
@Composable
fun HostSettings(vm: MainVm, onChange: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = vm.prefs
    val st by vm.sync.state.collectAsState()
    val cloud by prefs.cloudSync.collectAsState()
    var linked by remember { mutableStateOf(prefs.hostUrl.isNotBlank()) }
    var url by remember { mutableStateOf(prefs.hostUrl) }
    var key by remember { mutableStateOf(prefs.hostKey) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()
    val hint = MaterialTheme.typography.bodySmall
    val dim = MaterialTheme.colorScheme.onSurfaceVariant

    if (!linked) {
        Text(
            "اگر هاست خودتان را آماده کرده‌اید، آدرس و کلید آن را وارد کنید. اول گوشی‌ای را وصل کنید که اطلاعات کامل دارد.",
            style = hint, color = dim,
        )
        AppField(url, { url = it.trim() }, "آدرس سرور (مثلاً example.com/mozkhan)", Modifier.fillMaxWidth())
        AppField(key, { key = it.trim() }, "کلید فروشگاه (همان کلید config.php)", Modifier.fillMaxWidth())
        Button(
            enabled = !busy && url.isNotBlank() && key.isNotBlank(),
            onClick = {
                runCatching { vm.sync.useHost(url, key) }
                    .onFailure { toast(it.message ?: "نامعتبر") }
                    .onSuccess {
                        busy = true; msg = "در حال آزمایش اتصال…"
                        scope.launch {
                            val r = vm.sync.testConnection()
                            busy = false
                            r.onSuccess {
                                msg = it; linked = true; url = prefs.hostUrl
                                prefs.setCloudSync(true); vm.sync.start(); onChange(true)
                            }.onFailure {
                                // nothing half-connected: keep the typed values so they can be corrected
                                msg = it.message
                                vm.sync.leaveHost()
                            }
                        }
                    }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("اتصال به سرور خودم") }
    } else {
        Text(prefs.hostUrl, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(
            when {
                !st.running -> "همگام‌سازی خاموش است"
                st.online == false -> "اتصال به سرور قطع است؛ خودکار دوباره تلاش می‌شود"
                st.lastSync > 0 -> "متصل • آخرین همگام‌سازی " + Jalali.time(st.lastSync)
                else -> "در حال اتصال…"
            },
            style = hint, color = dim,
        )
        SwitchRow("همگام‌سازی خودکار", cloud) { on ->
            prefs.setCloudSync(on)
            if (on) vm.sync.start() else vm.sync.stop()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = {
                busy = true; msg = "در حال آزمایش اتصال…"
                scope.launch {
                    val r = vm.sync.testConnection()
                    busy = false
                    msg = r.getOrElse { it.message ?: "ناموفق" }
                }
            }, modifier = Modifier.weight(1f)) { Text("آزمایش اتصال") }
            OutlinedButton(onClick = {
                prefs.setCloudSync(false); vm.sync.leaveHost(); linked = false; msg = null; onChange(false)
            }, modifier = Modifier.weight(1f)) { Text("قطع اتصال") }
        }
        OutlinedButton(enabled = cloud, onClick = { vm.sync.fullResync(); toast("همگام‌سازی کامل شروع شد") }, modifier = Modifier.fillMaxWidth()) {
            Text("همگام‌سازی کامل (مقایسهٔ همهٔ اطلاعات با سرور)")
        }
        if (st.pending > 0) Text("${st.pending} تغییر هنوز به سرور نرسیده است.", style = hint, color = dim)
        st.error?.let { Text(it, style = hint, color = MaterialTheme.colorScheme.error) }
    }
    msg?.let { Text(it, style = hint) }
}
