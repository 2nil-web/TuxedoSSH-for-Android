@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package org.tuxssh.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.tuxssh.R
import org.tuxssh.SessionViewModel
import org.tuxssh.core.ButtonW
import org.tuxssh.core.CheckboxW
import org.tuxssh.core.ContainerW
import org.tuxssh.core.DividerW
import org.tuxssh.core.ImageW
import org.tuxssh.core.InputW
import org.tuxssh.core.KvW
import org.tuxssh.core.Layout
import org.tuxssh.core.ProgressW
import org.tuxssh.core.Responses
import org.tuxssh.core.Screen
import org.tuxssh.core.SelectW
import org.tuxssh.core.TableW
import org.tuxssh.core.TextW
import org.tuxssh.core.UnknownW
import org.tuxssh.core.Viewport
import org.tuxssh.core.Widget

/** Les boutons consécutifs sont regroupés sur une même ligne (qui passe à la ligne si nécessaire). */
private sealed interface Item {
    data class One(val widget: Widget) : Item
    data class Buttons(val list: List<ButtonW>) : Item
}

private fun group(widgets: List<Widget>): List<Item> {
    val out = ArrayList<Item>()
    val pending = ArrayList<ButtonW>()
    fun flush() {
        if (pending.isNotEmpty()) {
            out.add(Item.Buttons(pending.toList()))
            pending.clear()
        }
    }
    for (w in widgets) {
        if (w is ButtonW) {
            pending.add(w)
        } else {
            flush()
            out.add(Item.One(w))
        }
    }
    flush()
    return out
}

@Composable
fun ScreenCard(screen: Screen, vm: SessionViewModel, viewport: Viewport = Viewport.EMPTY) {
    var confirm by remember { mutableStateOf<ButtonW?>(null) }
    // Ordre, visibilité et onglets sont résolus par le cœur selon le point de rupture courant.
    val items = remember(screen, viewport.breakpoint) { group(Layout.flatten(screen.widgets, viewport.breakpoint)) }
    val columns = screen.layout.columnsAt(viewport.breakpoint).coerceIn(1, 4)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val title = screen.title?.takeIf { it.isNotEmpty() }
            val screenIcon = screen.icon
            if (title != null || screenIcon != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (screenIcon != null) RemoteIcon(screenIcon, 32.dp)
                    if (title != null) Text(title, style = MaterialTheme.typography.titleLarge)
                }
            }
            for (item in items) {
                when (item) {
                    is Item.One -> WidgetView(item.widget, screen, vm)
                    is Item.Buttons -> FlowRow(
                        maxItemsInEachRow = if (screen.layout.type == "grid") columns else Int.MAX_VALUE,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (b in item.list) {
                            ButtonView(b) {
                                if (b.confirm != null) confirm = b else vm.onButton(screen, b)
                            }
                        }
                    }
                }
            }
        }
    }

    confirm?.let { b ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            icon = b.icon?.let { ic -> @Composable { RemoteIcon(ic, 32.dp) } },
            title = { Text(b.label) },
            text = { Text((b.confirm ?: "").ifEmpty { stringResource(R.string.widget_confirm_default) }) }, // vide = « confirm »: true
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    vm.onButton(screen, b)
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun WidgetView(w: Widget, screen: Screen, vm: SessionViewModel) {
    when (w) {
        is TextW -> TextView(w)
        is DividerW -> HorizontalDivider()
        is TableW -> TableView(w)
        is KvW -> KvView(w)
        is ButtonW -> ButtonView(w) { vm.onButton(screen, w) } // ne se produit pas : regroupé par ScreenCard
        is InputW -> InputView(w, screen, vm)
        is SelectW -> SelectView(w, screen, vm)
        is CheckboxW -> CheckboxView(w, screen, vm)
        is ProgressW -> ProgressView(w)
        is ImageW -> RemoteImage(w.src, w.width ?: 48, w.alt)
        is ContainerW -> ContainerView(w, screen, vm)
        is UnknownW -> Text(
            stringResource(R.string.widget_unknown, w.type.ifEmpty { stringResource(R.string.widget_no_type) }),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TextView(w: TextW) {
    val cs = MaterialTheme.colorScheme
    when (w.style) {
        "title" -> Text(w.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        "subtitle" -> Text(w.text, style = MaterialTheme.typography.titleMedium)
        "muted" -> Text(w.text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        "error" -> Text(w.text, color = cs.error)
        "success" -> Text(w.text, color = Semantic.success())
        "warning" -> Text(w.text, color = Semantic.warning())
        "code" -> Text(
            w.text,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            modifier = Modifier
                .fillMaxWidth()
                .background(cs.surfaceVariant, RoundedCornerShape(6.dp))
                .padding(8.dp),
        )
        else -> Text(w.text)
    }
}

@Composable
private fun ButtonView(b: ButtonW, onClick: () -> Unit) {
    when (b.style) {
        "danger" -> Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) { ButtonContent(b) }
        "secondary" -> FilledTonalButton(onClick = onClick) { ButtonContent(b) }
        "outline" -> OutlinedButton(onClick = onClick) { ButtonContent(b) }
        else -> Button(onClick = onClick, colors = Semantic.buttonColors()) { ButtonContent(b) }
    }
}

/** Libellé d'un bouton, précédé de son icône (PNG ou SVG du serveur) s'il en a une. */
@Composable
private fun ButtonContent(b: ButtonW) {
    val icon = b.icon
    if (icon != null) {
        RemoteIcon(icon, 20.dp)
        Spacer(Modifier.width(8.dp))
    }
    Text(b.label)
}

@Composable
private fun TableView(w: TableW) {
    val ncols = maxOf(w.columns.size, w.rows.maxOfOrNull { it.size } ?: 0)
    if (ncols == 0) return
    val widths = remember(w) {
        (0 until ncols).map { c ->
            val longest = maxOf(
                w.columns.getOrNull(c)?.length ?: 0,
                w.rows.maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 0,
            )
            (longest.coerceIn(3, 30) * 8 + 16).dp
        }
    }
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        if (w.columns.isNotEmpty()) {
            Row {
                for (c in 0 until ncols) {
                    Text(
                        w.columns.getOrNull(c) ?: "",
                        modifier = Modifier.width(widths[c]).padding(end = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
        for (row in w.rows) {
            Row {
                for (c in 0 until ncols) {
                    Text(
                        row.getOrNull(c) ?: "",
                        modifier = Modifier.width(widths[c]).padding(end = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun KvView(w: KvW) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((k, v) in w.items) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    k,
                    modifier = Modifier.weight(0.4f).padding(end = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(v, modifier = Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ProgressView(w: ProgressW) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (w.label.isNotEmpty() || w.text.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(w.label, style = MaterialTheme.typography.bodyMedium)
                Text(w.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        val f = w.fraction
        if (f == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun InputView(w: InputW, screen: Screen, vm: SessionViewModel) {
    val key = Responses.valueKey(screen.id, w.id)
    OutlinedTextField(
        value = vm.values[key] ?: w.default,
        onValueChange = { vm.setValue(screen.id, w.id, it) },
        label = if (w.label.isNotEmpty()) ({ Text(w.label) }) else null,
        placeholder = if (w.placeholder.isNotEmpty()) ({ Text(w.placeholder) }) else null,
        singleLine = true,
        visualTransformation = if (w.secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                w.secret -> KeyboardType.Password
                w.numeric -> KeyboardType.Number
                else -> KeyboardType.Text
            },
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { vm.commitValue(screen.id, w.id, vm.values[key] ?: w.default) }),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { vm.focusEvent(screen.id, w.id, it.isFocused) },
    )
}

@Composable
private fun SelectView(w: SelectW, screen: Screen, vm: SessionViewModel) {
    val key = Responses.valueKey(screen.id, w.id)
    val current = vm.values[key] ?: w.effectiveDefault()
    var open by remember { mutableStateOf(false) }
    val currentLabel = w.options.firstOrNull { it.value == current }?.label ?: current

    Column {
        if (w.label.isNotEmpty()) {
            Text(
                w.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            OutlinedButton(onClick = { open = true }) { Text(currentLabel.ifEmpty { stringResource(R.string.widget_choose) }) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for (o in w.options) {
                    DropdownMenuItem(
                        text = { Text(o.label) },
                        onClick = {
                            vm.commitValue(screen.id, w.id, o.value)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckboxView(w: CheckboxW, screen: Screen, vm: SessionViewModel) {
    val key = Responses.valueKey(screen.id, w.id)
    val checked = (vm.values[key] ?: w.default.toString()) == "true"
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { vm.commitValue(screen.id, w.id, (!checked).toString()) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { vm.commitValue(screen.id, w.id, it.toString()) })
        Text(w.label)
    }
}

@Composable
private fun ContainerView(w: ContainerW, screen: Screen, vm: SessionViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        w.label?.takeIf { it.isNotEmpty() }?.let {
            Text(it, style = MaterialTheme.typography.titleMedium)
        }
        for (child in w.children) {
            WidgetView(child, screen, vm)
        }
    }
}
