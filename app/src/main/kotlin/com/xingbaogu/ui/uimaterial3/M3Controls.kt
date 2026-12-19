package com.xingbaogu.ui.uimaterial3

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xingbaogu.core.model.Asset

@Composable
internal fun M3AmountText(
    text: String,
    income: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    Text(
        text = text,
        modifier = modifier,
        style = style.copy(fontFeatureSettings = "tnum"),
        color = if (income) M3MoneyColors.income else M3MoneyColors.expense,
    )
}

@Composable
internal fun M3DetailLine(label: String, value: String, edit: Boolean = false, click: () -> Unit = {}) {
    val source = rememberM3OriginClick()
    val interaction = if (edit) source.modifier.clickable { source.invoke(click) } else Modifier
    Row(Modifier.fillMaxWidth().then(interaction).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(88.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (edit) Text("›", color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun M3ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
) {
    val label: @Composable RowScope.() -> Unit = {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
    val sized = modifier.heightIn(min = 48.dp)
    if (outlined) {
        OutlinedButton(onClick, sized, enabled = enabled, contentPadding = contentPadding, content = label)
    } else {
        Button(onClick, sized, enabled = enabled, contentPadding = contentPadding, content = label)
    }
}

@Composable
internal fun M3FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    supportingText: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        textStyle = MaterialTheme.typography.bodyLarge,
        singleLine = singleLine,
        isError = isError,
        keyboardOptions = keyboardOptions,
        supportingText = supportingText,
        trailingIcon = trailingIcon,
        shape = MaterialTheme.shapes.medium,
    )
}

@Composable
internal fun M3SettingsRow(
    title: String,
    checked: Boolean,
    detail: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    M3ControlRow(title, detail) {
        Switch(checked, onCheckedChange, Modifier.semantics { contentDescription = title })
    }
}

@Composable
internal fun M3ControlRow(
    title: String,
    detail: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing()
    }
}

@Composable
internal fun M3ListCard(
    title: String,
    detail: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    M3Card { M3ControlRow(title, detail, trailing = trailing) }
}

/** 流水磁贴的强调状态：退款后用第三色容器和描边突出显示。 */
internal enum class M3TileEmphasis { NONE, PART_REFUND, REFUNDED, REFUND_IN }

/** Shared M3 tile shell for ledger entries and asset accounts. */
@Composable
internal fun M3FlowTile(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    emphasis: M3TileEmphasis = M3TileEmphasis.NONE,
    refundFraction: Float = 1f,
    leading: @Composable () -> Unit,
    title: @Composable ColumnScope.() -> Unit,
    trailing: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val scheme = MaterialTheme.colorScheme
    val dark = m3IsDarkTheme()
    val containerColor = when {
        selected -> scheme.secondaryContainer
        emphasis == M3TileEmphasis.REFUNDED -> scheme.tertiaryContainer
        dark -> scheme.surfaceContainerHigh
        else -> scheme.surfaceContainerLow
    }
    val border = if (selected || emphasis != M3TileEmphasis.NONE) null else BorderStroke(1.dp, scheme.outlineVariant)
    val source = rememberM3OriginClick(containerColor = containerColor, shape = shape)
    val tileModifier = modifier.fillMaxWidth()
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().refundTrail(emphasis, refundFraction, shape).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { leading() }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), content = title)
            Box(Modifier.widthIn(max = 144.dp), contentAlignment = Alignment.CenterEnd) { trailing() }
        }
    }
    if (onClick != null) {
        Card(onClick = { source.invoke(onClick) }, modifier = tileModifier.then(source.modifier), shape = shape, border = border, colors = CardDefaults.cardColors(containerColor = containerColor)) { content() }
    } else {
        Surface(modifier = tileModifier, shape = shape, color = containerColor, border = border, content = { content() })
    }
}

/** 记账与详情共用双列账户选择器。组合支付的输入框单独占满所属行下方。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun M3AccountPickerSheet(
    assets: List<Asset>,
    selectedId: Long?,
    onDismiss: () -> Unit,
    title: String = "选择账户",
    splitIds: Set<Long>? = null,
    header: @Composable () -> Unit = {},
    amountField: @Composable (Asset) -> Unit = {},
    footer: @Composable () -> Unit = {},
    onPick: (Long) -> Unit,
) {
    val visible = assets.filter { !it.hide && (splitIds == null || it.name != "无账户") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.5f).padding(horizontal = 18.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            header()
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (visible.isEmpty()) {
                    Text("暂无可用账户", Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    visible.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { asset ->
                                androidx.compose.runtime.key(asset.id) {
                                    M3AccountPickerTile(
                                        name = asset.name,
                                        iconUrl = asset.iconUrl.orEmpty(),
                                        balance = asset.balance,
                                        selected = splitIds?.contains(asset.id) ?: (selectedId == asset.id),
                                        split = splitIds != null,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    ) {
                                        onPick(asset.id)
                                        if (splitIds == null) onDismiss()
                                    }
                                }
                            }
                            if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        }
                        if (splitIds != null) pair.forEach { asset ->
                            if (asset.id in splitIds) androidx.compose.runtime.key(asset.id) { amountField(asset) }
                        }
                    }
                }
            }
            footer()
        }
    }
}

@Composable
internal fun M3AccountPickerTile(
    name: String,
    iconUrl: String,
    balance: Double,
    selected: Boolean,
    split: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val action = if (split) Modifier.toggleable(selected, role = Role.Checkbox) { onClick() }
        else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
    Surface(
        modifier = modifier.clip(shape).then(action),
        shape = shape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = if (selected) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                M3ProfileIcon(iconUrl, name, 32.dp)
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(
                money(balance, signed = true), style = MaterialTheme.typography.bodyMedium,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun M3TextInputDialog(
    title: String,
    label: String,
    onDismiss: () -> Unit,
    initial: String = "",
    allowBlank: Boolean = false,
    onSave: (String) -> Unit,
) {
    var value by remember(title, initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { M3FormField(value, { value = it }, label) },
        confirmButton = { M3ActionButton("保存", { onSave(value) }, enabled = allowBlank || value.isNotBlank()) },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
