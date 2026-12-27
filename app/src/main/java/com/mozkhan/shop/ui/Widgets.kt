package com.mozkhan.shop.ui

import androidx.compose.ui.unit.dp
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** Title row of a screen: back arrow, title, optional explanation and actions at the end. */
@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت") }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

/** Every search box: magnifier, clear button, then whatever the screen adds (camera, voice). */
@Composable
fun SearchField(
    query: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    AppField(
        query, onChange, label, modifier,
        leading = { Icon(Icons.Filled.Search, null) },
        trailing = {
            Row {
                if (query.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Filled.Close, "پاک کردن") }
                actions()
            }
        },
    )
}

/** plus | content | minus, the quantity control of the purchase screens. */
@Composable
fun QtyStepper(onPlus: () -> Unit, onMinus: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onPlus) { Icon(Icons.Filled.Add, "بیشتر") }
        content()
        FilledTonalIconButton(onClick = onMinus) { Icon(Icons.Filled.Remove, "کمتر") }
    }
}

/** box / piece, or kilo / gram: the first one is the default. Nothing for goods with a single unit. */
@Composable
fun UnitChips(p: com.mozkhan.shop.data.ProductWithStock, alt: Boolean, onSize: ((Int) -> Unit)? = null, onAlt: (Boolean) -> Unit) {
    val box = com.mozkhan.shop.util.Shopping.canBox(p)
    if (!box && !p.isWeight) return
    val size = com.mozkhan.shop.util.Shopping.boxSize(p)
    var editing by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(!alt, { if (alt) onAlt(false) }, label = { Text(if (box) "باکس (" + com.mozkhan.shop.util.Fmt.digits("$size") + " عدد)" else "کیلو") })
        FilterChip(alt, { if (!alt) onAlt(true) }, label = { Text(if (box) "عدد" else "گرم") })
        // a box that is also sold has its own prices: its size is changed on the product page
        if (box && !alt && !p.hasBox && onSize != null) androidx.compose.material3.TextButton(onClick = { editing = true }) { Text("تعداد در باکس") }
    }
    if (editing && onSize != null) {
        var text by remember { mutableStateOf(size.toString()) }
        val n = com.mozkhan.shop.util.Fmt.parseDouble(text).toInt()
        ImeAlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("هر باکس چند عدد است؟") },
            text = { NumberField("تعداد در باکس", text, { text = it }, Modifier.fillMaxWidth(), suffix = "عدد", decimal = false) },
            confirmButton = { androidx.compose.material3.TextButton(enabled = n in 2..1000, onClick = { onSize(n); editing = false }) { Text("ثبت") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { editing = false }) { Text("انصراف") } },
        )
    }
}

@Composable
fun MarginWarning(buy: Long, sell: Long, minPercent: Int) {
    com.mozkhan.shop.util.marginWarning(buy, sell, minPercent)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** A lower, smaller-lettered search box for the sale screen, where the invoice needs the room. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CompactSearch(query: String, onChange: (String) -> Unit, placeholder: String, actions: @Composable RowScope.() -> Unit) {
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
    val shape = MaterialTheme.shapes.medium
    androidx.compose.foundation.text.BasicTextField(
        value = query, onValueChange = onChange, singleLine = true, textStyle = style, interactionSource = source,
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().height(44.dp),
    ) { inner ->
        androidx.compose.material3.OutlinedTextFieldDefaults.DecorationBox(
            value = query, innerTextField = inner, enabled = true, singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None, interactionSource = source,
            placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall, maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(20.dp)) },
            trailingIcon = { Row { if (query.isNotEmpty()) IconButton({ onChange("") }, Modifier.size(40.dp)) { Icon(Icons.Filled.Close, "پاک کردن") }; actions() } },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            container = {
                androidx.compose.material3.OutlinedTextFieldDefaults.ContainerBox(true, false, source, androidx.compose.material3.OutlinedTextFieldDefaults.colors(), shape)
            },
        )
    }
}
