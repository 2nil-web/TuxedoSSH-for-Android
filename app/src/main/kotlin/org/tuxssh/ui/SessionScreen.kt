@file:OptIn(ExperimentalMaterial3Api::class)

package org.tuxssh.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import org.tuxssh.R
import org.tuxssh.ConnState
import org.tuxssh.SessionViewModel
import org.tuxssh.core.ViewTab

@Composable
fun SessionScreen(vm: SessionViewModel) {
    val ui = vm.ui
    val conn = vm.conn
    var askSecret by remember { mutableStateOf(false) }
    var askRestart by remember { mutableStateOf(false) }
    BackHandler { vm.disconnect() }

    // Tirer l'écran vers le bas sur une session OUVERTE avec une interface JSON active la fermerait (les programmes qui
    // s'y exécutent seraient interrompus) : on demande confirmation. Session fermée ou sans bloc JSON reçu : pas de question.
    if (askRestart) {
        AlertDialog(
            onDismissRequest = { askRestart = false },
            title = { Text(stringResource(R.string.restart_title)) },
            text = {
                Text(stringResource(R.string.restart_message))
            },
            confirmButton = {
                TextButton(onClick = {
                    askRestart = false
                    vm.restart()
                }) { Text(stringResource(R.string.restart_button)) }
            },
            dismissButton = { TextButton(onClick = { askRestart = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (askSecret) {
        var secret by remember { mutableStateOf(vm.rememberedSecret()) }
        val usesKey = vm.activeProfile?.useKey == true
        AlertDialog(
            onDismissRequest = { askSecret = false },
            title = { Text(stringResource(R.string.secret_reconnect_title)) },
            text = {
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    singleLine = true,
                    label = { Text(stringResource(if (usesKey) R.string.secret_key_passphrase else R.string.secret_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askSecret = false
                    vm.reconnect(secret)
                }) { Text(stringResource(R.string.secret_reconnect_title)) }
            },
            dismissButton = { TextButton(onClick = { askSecret = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(vm.activeProfile?.name?.ifEmpty { vm.activeProfile?.host } ?: stringResource(R.string.session_default_title), maxLines = 1)
                        Text(
                            buildString {
                                append(
                                    when (conn) {
                                        is ConnState.Connecting -> stringResource(R.string.state_connecting)
                                        is ConnState.Connected -> stringResource(R.string.state_connected)
                                        is ConnState.Closed -> stringResource(R.string.state_closed)
                                        else -> ""
                                    },
                                )
                                if (ui.tab == ViewTab.RAW && conn !is ConnState.Idle) {
                                    if (isNotEmpty()) append(" · ")
                                    append(stringResource(R.string.debug_mode))
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                },
                actions = {
                    if (conn is ConnState.Connected) {
                        // Équivalent du clic droit/F12 du PC : bascule entre la vue interprétée et le flux brut.
                        TextButton(onClick = { vm.toggleDebugMode() }) {
                            Text(stringResource(if (ui.tab == ViewTab.RAW) R.string.action_normal_mode else R.string.action_debug_mode))
                        }
                        TextButton(onClick = { vm.sendRaw("\u0003") }) { Text("Ctrl+C") }
                    }
                    TextButton(onClick = { vm.disconnect() }) { Text(stringResource(R.string.action_close)) }
                },
            )
        },
    ) { pad ->
        // consumeWindowInsets : « pad » compte déjà les barres système, imePadding n'ajoute alors que la part du clavier.
        Column(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize().imePadding()) {
            TabRow(selectedTabIndex = if (ui.tab == ViewTab.INTERPRETED) 0 else 1) {
                Tab(
                    selected = ui.tab == ViewTab.INTERPRETED,
                    onClick = { vm.selectTab(ViewTab.INTERPRETED) },
                    text = { Text(stringResource(R.string.tab_interpreted)) },
                )
                Tab(
                    selected = ui.tab == ViewTab.RAW,
                    onClick = { vm.selectTab(ViewTab.RAW) },
                    text = { Text(stringResource(R.string.tab_raw)) },
                )
            }

            if (conn is ConnState.Closed) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            conn.reason,
                            Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(onClick = {
                            if (vm.reconnectNeedsSecret()) askSecret = true else vm.reconnect()
                        }) { Text(stringResource(R.string.reconnect_button)) }
                        TextButton(onClick = { vm.disconnect() }) { Text(stringResource(R.string.action_back)) }
                    }
                }
            }

            // Tirer vers le bas = relancer la connexion depuis le début, qu'elle soit ouverte, fermée ou en cours.
            PullToRefreshBox(
                isRefreshing = conn is ConnState.Connecting,
                onRefresh = {
                    when {
                        // confirmation seulement si une interface JSON est active ; sinon (aucun bloc reçu) on relance sans question
                        conn is ConnState.Connected && ui.screens.isNotEmpty() -> askRestart = true
                        conn is ConnState.Closed && vm.reconnectNeedsSecret() -> askSecret = true
                        else -> vm.restart()
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (conn is ConnState.Connecting) {
                    // défilable (même vide) : sinon le geste « tirer vers le bas » n'a rien à quoi s'accrocher
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        Text(stringResource(R.string.connecting_body))
                    }
                } else if (ui.tab == ViewTab.INTERPRETED) {
                    InterpretedTab(vm)
                } else {
                    RawTab(vm)
                }
            }

            if (ui.tab == ViewTab.RAW && conn is ConnState.Connected) {
                InputBar(vm)
            }
        }
    }
}

@Composable
private fun InterpretedTab(vm: SessionViewModel) {
    val ui = vm.ui
    val listState = rememberLazyListState()

    LaunchedEffect(ui.focusSeq) {
        val id = ui.focusId ?: return@LaunchedEffect
        val idx = ui.screens.indexOfFirst { it.id == id }
        if (idx >= 0) listState.animateScrollToItem(idx)
    }

    if (ui.screens.isEmpty()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Text(stringResource(R.string.waiting_json), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(ui.screens, key = { it.id }) { screen -> ScreenCard(screen, vm) }
    }
}

@Composable
private fun RawTab(vm: SessionViewModel) {
    val ui = vm.ui
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    val fontSize = vm.settings.fontSizeSp.sp

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.drop(1).collect { scrolling ->
            if (!scrolling) follow = !listState.canScrollForward
        }
    }
    LaunchedEffect(ui.version, ui.lines.size) {
        if (follow && ui.lines.isNotEmpty()) listState.scrollToItem(ui.lines.size - 1)
    }

    Column(Modifier.fillMaxSize()) {
        // La sélection à la souris / au doigt reste native (appui long) ; ce bouton reprend « Copier tout » du PC.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            TextButton(onClick = {
                val text = ui.lines.joinToString("\n") { it.plain }
                if (text.isBlank()) {
                    Toast.makeText(context, R.string.nothing_to_copy, Toast.LENGTH_SHORT).show()
                } else {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
                    Toast.makeText(context, R.string.copied_raw, Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.copy_all)) }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(TermColors.bg)
                .horizontalScroll(rememberScrollState()),
        ) {
            LazyColumn(state = listState, contentPadding = PaddingValues(8.dp)) {
                items(ui.lines.size) { i -> TermLineText(ui.lines[i], fontSize) }
            }
        }
    }
}

@Composable
private fun InputBar(vm: SessionViewModel) {
    var text by remember { mutableStateOf("") }
    fun submit() {
        vm.sendLine(text)
        text = ""
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { vm.sendRaw("\t") }) { Text("Tab") }
            TextButton(onClick = { vm.sendRaw("\u001b") }) { Text(stringResource(R.string.key_esc)) }
            TextButton(onClick = { vm.sendRaw("\u001b[A") }) { Text("↑") }
            TextButton(onClick = { vm.sendRaw("\u001b[B") }) { Text("↓") }
            TextButton(onClick = { vm.sendRaw("\u0004") }) { Text("Ctrl+D") }
            TextButton(onClick = { vm.sendRaw("\u000c") }) { Text("Ctrl+L") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.command_placeholder)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
            )
            Button(onClick = { submit() }, colors = Semantic.buttonColors()) { Text(stringResource(R.string.send_button)) }
        }
    }
}
