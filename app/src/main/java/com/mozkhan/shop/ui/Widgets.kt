package com.mozkhan.shop.ui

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

@Composable
fun MarginWarning(buy: Long, sell: Long, minPercent: Int) {
    com.mozkhan.shop.util.marginWarning(buy, sell, minPercent)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}
