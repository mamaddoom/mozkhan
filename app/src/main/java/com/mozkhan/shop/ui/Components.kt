package com.mozkhan.shop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.TextButton
import com.mozkhan.shop.util.Currency
import com.mozkhan.shop.util.Fmt

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = container)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, border = border) { content() }
    else Card(modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, border = border) { content() }
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = color.copy(alpha = 0.14f)) {
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Int = 44) {
    Box(modifier.size(size.dp).background(tint.copy(alpha = 0.14f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size((size * 0.5).dp))
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, hint: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        IconBadge(icon, MaterialTheme.colorScheme.primary, size = 72)
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

/**
 * The unit of a field ("گرم", "تومان"…) as a tiny note in the bottom corner of the box. It used to be a full-size suffix
 * inside the box, which squeezed the number out of narrow fields (recipe amounts, stock counts).
 */
@Composable
private fun UnitCorner(unit: String?, modifier: Modifier, endPad: Int = 12, field: @Composable (Modifier) -> Unit) {
    Box(modifier) {
        field(Modifier.fillMaxWidth())
        if (!unit.isNullOrBlank()) Text(
            unit, Modifier.align(Alignment.BottomEnd).padding(end = endPad.dp, bottom = 3.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        )
    }
}

/** Text field that formats a TOMAN value in the chosen currency with thousand separators while typing. */
@Composable
fun MoneyField(
    label: String,
    toman: Long,
    currency: Currency,
    onChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    suffix: Boolean = true,
) {
    // what the user typed is kept (see Fmt.moneyInput): in RIAL mode the last digit would otherwise vanish
    var typed by remember { mutableStateOf("") }
    val shown = Fmt.moneyInput(typed, toman, currency)
    var tfv by remember { mutableStateOf(TextFieldValue(shown, TextRange(shown.length))) }
    if (tfv.text != shown) tfv = TextFieldValue(shown, TextRange(shown.length))
    // entering the field selects the whole number (typing replaces it); after that the caret goes wherever it is put
    var focused by remember { mutableStateOf(false) }
    SelectAllOnFocus(focused) { tfv = tfv.copy(selection = TextRange(0, tfv.text.length)) }
    UnitCorner(if (suffix) currency.fa else null, modifier) { m ->
        OutlinedTextField(
            value = tfv,
            onValueChange = {
                if (it.text == tfv.text) { tfv = it; return@OutlinedTextField } // only the caret moved
                typed = Fmt.normalize(it.text).filter { c -> c.isDigit() }.take(Fmt.MONEY_DIGITS)
                onChange(Fmt.parseMoney(typed, currency))
                val t = Fmt.moneyInput(typed, Fmt.parseMoney(typed, currency).takeIf { typed.isNotEmpty() } ?: toman, currency)
                // the separators are re-placed, the caret stays after the same digit
                tfv = TextFieldValue(t, TextRange(Fmt.caretAfter(t, Fmt.digitsBefore(it.text, it.selection.end))))
            },
            label = { Text(label, maxLines = 1) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = numberStyle(),
            shape = MaterialTheme.shapes.medium,
            modifier = m.onFocusChanged { focused = it.isFocused },
        )
    }
}

/** A number reads left to right even on a right-to-left screen, so the caret moves the way the digits run. */
@Composable
private fun numberStyle() = androidx.compose.material3.LocalTextStyle.current.copy(
    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr, textAlign = TextAlign.Right,
)

/** The tap that focuses a field also places the caret, so the selection is made a moment after it. */
@Composable
private fun SelectAllOnFocus(focused: Boolean, select: () -> Unit) {
    val run by androidx.compose.runtime.rememberUpdatedState(select)
    androidx.compose.runtime.LaunchedEffect(focused) {
        if (focused) { kotlinx.coroutines.delay(60); run() }
    }
}

/** Shows 0-9 as Persian digits while the stored text stays plain digits (same look as the money fields; no effect on the numbers). */
private val PersianDigits = androidx.compose.ui.text.input.VisualTransformation { t ->
    androidx.compose.ui.text.input.TransformedText(androidx.compose.ui.text.AnnotatedString(Fmt.digits(t.text)), androidx.compose.ui.text.input.OffsetMapping.Identity)
}

/**
 * Number entry. [suffix] (the unit) is drawn as a tiny corner note. With [allowNegative] the field accepts a leading minus
 * and shows a "−/+" button, because many number keyboards have no minus key (stock corrections: negative = take away).
 */
@Composable
fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    decimal: Boolean = true,
    allowNegative: Boolean = false,
) {
    var tfv by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (tfv.text != value) tfv = TextFieldValue(value, TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    SelectAllOnFocus(focused) { tfv = tfv.copy(selection = TextRange(0, tfv.text.length)) }
    UnitCorner(suffix, modifier, endPad = if (allowNegative) 60 else 12) { m ->
        OutlinedTextField(
            value = tfv,
            onValueChange = { raw ->
                if (raw.text == tfv.text) { tfv = raw; return@OutlinedTextField }
                fun clean(s: String): String {
                    val n = Fmt.normalize(s)
                    val neg = allowNegative && n.trimStart().let { it.startsWith("-") || it.startsWith("−") || it.startsWith("–") }
                    return (if (neg) "-" else "") + n.filter { c -> c.isDigit() || (decimal && c == '.') }
                }
                val t = clean(raw.text)
                tfv = TextFieldValue(t, TextRange(clean(raw.text.take(raw.selection.end)).length.coerceAtMost(t.length)))
                onChange(t)
            },
            label = { Text(label, maxLines = 1) },
            singleLine = true,
            visualTransformation = PersianDigits,
            trailingIcon = if (allowNegative) ({
                TextButton(onClick = { onChange(if (value.startsWith("-")) value.removePrefix("-") else "-$value") }) {
                    Text(if (value.startsWith("-")) "−" else "±", style = MaterialTheme.typography.titleMedium)
                }
            }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
            textStyle = numberStyle(),
            shape = MaterialTheme.shapes.medium,
            modifier = m.onFocusChanged { focused = it.isFocused },
        )
    }
}

@Composable
fun AppField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailing: @Composable (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    placeholder: String? = null,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        trailingIcon = trailing, leadingIcon = leading,
        shape = MaterialTheme.shapes.medium,
        colors = TextFieldDefaults.colors(),
        visualTransformation = VisualTransformation.None,
        modifier = modifier,
    )
}

@Composable
fun QtyStepper(qty: Double, onChange: (Double) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(qty + 1) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Add, "افزودن", modifier = Modifier.size(18.dp)) }
        Text(Fmt.qty(qty, false), modifier = Modifier.width(40.dp), maxLines = 1, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
        IconButton(onClick = { onChange(qty - 1) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Remove, "کم کردن", modifier = Modifier.size(18.dp)) }
    }
}

@Composable
fun ClickableRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

/**
 * Runs [block] now and then every [periodMs] — but ONLY while the app is on screen (lifecycle STARTED). A plain
 * `while (true) { delay() }` keeps waking the CPU for days after the shop put the phone down (battery).
 */
@Composable
fun EveryWhileVisible(periodMs: Long, block: () -> Unit) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val current by androidx.compose.runtime.rememberUpdatedState(block)
    androidx.compose.runtime.LaunchedEffect(owner, periodMs) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                current()
                kotlinx.coroutines.delay(periodMs)
            }
        }
    }
}

/** AlertDialog that rises above the keyboard so its fields and buttons stay reachable. */
@Composable
fun ImeAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: androidx.compose.ui.window.DialogProperties =
        androidx.compose.ui.window.DialogProperties(decorFitsSystemWindows = false),
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.imePadding(),
        dismissButton = dismissButton,
        title = title,
        text = text,
        properties = properties,
    )
}
