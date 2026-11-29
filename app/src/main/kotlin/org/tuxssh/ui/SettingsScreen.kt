@file:OptIn(ExperimentalMaterial3Api::class)

package org.tuxssh.ui

import androidx.activity.compose.BackHandler
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.tuxssh.R
import org.tuxssh.SessionViewModel
import org.tuxssh.core.ConnView
import org.tuxssh.i18n.AppLanguage

@Composable
fun SettingsScreen(vm: SessionViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val s = vm.settings
    var delay by remember { mutableStateOf(s.autoSwitchSeconds.toString()) }
    var font by remember { mutableStateOf(s.fontSizeSp.toString()) }
    var cols by remember { mutableStateOf(s.ptyCols.toString()) }
    val context = LocalContext.current
    var askExport by remember { mutableStateOf(false) }
    var includeKeys by remember { mutableStateOf(true) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) Toast.makeText(context, vm.exportBackup(uri, includeKeys), Toast.LENGTH_LONG).show()
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) Toast.makeText(context, vm.importBackup(uri), Toast.LENGTH_LONG).show()
    }

    if (askExport) {
        AlertDialog(
            onDismissRequest = { askExport = false },
            title = { Text(stringResource(R.string.backup_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { includeKeys = !includeKeys }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeKeys, onCheckedChange = { includeKeys = it })
                        Text(stringResource(R.string.backup_include_keys))
                    }
                    Text(
                        stringResource(R.string.backup_keys_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    askExport = false
                    exportLauncher.launch("tuxssh-connections.json")
                }) { Text(stringResource(R.string.backup_choose_file)) }
            },
            dismissButton = { TextButton(onClick = { askExport = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
    ) { pad ->
        // consumeWindowInsets + imePadding : le clavier virtuel ne recouvre pas les champs ; le contenu défile au-dessus.
        Column(
            Modifier.padding(pad).consumeWindowInsets(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.language_section), style = MaterialTheme.typography.titleMedium)
            Column {
                for (code in AppLanguage.codes) {
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            vm.updateSettings(vm.settings.copy(language = code))
                            AppLanguage.apply(code)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = s.language == code,
                            onClick = {
                                vm.updateSettings(vm.settings.copy(language = code))
                                AppLanguage.apply(code)
                            },
                        )
                        Text(AppLanguage.label(code, context), Modifier.padding(start = 4.dp))
                    }
                }
            }
            Text(
                stringResource(R.string.language_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(R.string.display_section), style = MaterialTheme.typography.titleMedium)
            Column {
                for (mode in ConnView.entries) {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.updateSettings(vm.settings.copy(viewMode = mode)) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = s.viewMode == mode,
                            onClick = { vm.updateSettings(vm.settings.copy(viewMode = mode)) },
                        )
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(stringResource(mode.labelRes))
                            Text(
                                stringResource(mode.hintRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Text(stringResource(R.string.autoswitch_section), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = delay,
                onValueChange = {
                    delay = it.filter(Char::isDigit).take(5)
                    delay.toIntOrNull()?.let { v -> vm.updateSettings(vm.settings.copy(autoSwitchSeconds = v)) }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.autoswitch_delay_label)) },
                supportingText = { Text(stringResource(R.string.autoswitch_delay_support, s.autoSwitchSeconds)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.return_on_json))
                    Text(
                        stringResource(R.string.return_on_json_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.returnOnJson, onCheckedChange = { vm.updateSettings(vm.settings.copy(returnOnJson = it)) })
            }
            Text(stringResource(R.string.json5_section), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.json5))
                    Text(
                        stringResource(R.string.json5_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.json5, onCheckedChange = { vm.updateSettings(vm.settings.copy(json5 = it)) })
            }

            Text(stringResource(R.string.terminal_section), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = font,
                onValueChange = {
                    font = it.filter(Char::isDigit).take(2)
                    font.toIntOrNull()?.let { v -> vm.updateSettings(vm.settings.copy(fontSizeSp = v.coerceIn(8, 30))) }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.font_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(
                value = cols,
                onValueChange = {
                    cols = it.filter(Char::isDigit).take(3)
                    cols.toIntOrNull()?.let { v -> vm.updateSettings(vm.settings.copy(ptyCols = v.coerceIn(40, 250))) }
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.cols_label)) },
                supportingText = { Text(stringResource(R.string.cols_support)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )

            Text(stringResource(R.string.backup_section), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.backup_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { askExport = true }) { Text(stringResource(R.string.backup_export)) }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.backup_import)) }
            }
        }
    }
}
