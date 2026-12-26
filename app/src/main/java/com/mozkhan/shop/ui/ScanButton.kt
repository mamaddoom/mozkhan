package com.mozkhan.shop.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mozkhan.shop.ml.CameraView
import kotlinx.coroutines.launch

/** Small camera next to a product search: opens the barcode camera and hands back the first code it reads. */
@Composable
fun ScanButton(onCode: (String) -> Unit) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    var open by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { open = it }
    IconButton(onClick = {
        focus.clearFocus()
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open = true
        else permission.launch(Manifest.permission.CAMERA)
    }) { Icon(Icons.Filled.PhotoCamera, "اسکن با دوربین", tint = MaterialTheme.colorScheme.primary) }

    if (open) {
        // the camera reports the same code on every frame: only the first one counts
        var done by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(45_000); open = false } // a forgotten camera drains the battery
        ImeAlertDialog(
            onDismissRequest = { open = false },
            title = { Text("بارکد را جلوی دوربین بگیرید") },
            text = {
                Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
                    CameraView(
                        Modifier.fillMaxSize(), scanBarcodes = true, frameIntervalMs = 0,
                        onBarcode = { code -> if (!done) { done = true; open = false; onCode(code) } },
                    )
                    ScanFrame(false)
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("بستن") } },
        )
    }
}

/** For searches that match names (invoices, purchases): the scanned barcode becomes the product's name. */
@Composable
fun ScanNameButton(vm: MainVm, onText: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    ScanButton { code -> scope.launch { onText(vm.repo.byBarcode(code)?.name ?: code) } }
}
