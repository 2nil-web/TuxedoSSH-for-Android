@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package org.tuxssh.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.tuxssh.R
import org.tuxssh.SessionViewModel
import org.tuxssh.core.ConnView
import org.tuxssh.core.IconStyle
import org.tuxssh.data.Profile

// ---------------------------------------------------------------------------------------------------------------------
// Liste des connexions
// ---------------------------------------------------------------------------------------------------------------------

/** Ce qu'on peut faire d'une connexion de la liste ; partagé par tous les modes d'affichage. */
private class ProfileActions(
    val connect: (Profile) -> Unit,
    val edit: (Profile) -> Unit,
    val duplicate: (Profile) -> Unit,
    val delete: (Profile) -> Unit,
    val shortcut: (Profile) -> Unit,
)

private fun Profile.displayName(): String = name.ifEmpty { host }
private fun Profile.address(): String = "$user@$host:$port"
@Composable
private fun Profile.authLabel(): String = stringResource(if (useKey) R.string.auth_key else R.string.auth_password)

/** Marge basse des listes : le bouton « + » flottant ne doit pas masquer la dernière connexion. */
private val LIST_PADDING = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 88.dp)

@Composable
fun ProfilesScreen(
    vm: SessionViewModel,
    onAdd: () -> Unit,
    onEdit: (Profile) -> Unit,
    onSettings: () -> Unit,
) {
    var asking by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val actions = ProfileActions(
        // Pas de question inutile : clé non protégée => connexion directe.
        connect = { p -> if (vm.needsSecret(p)) asking = p else vm.connect(p, "") },
        edit = onEdit,
        duplicate = { p -> vm.duplicateProfile(p) },
        delete = { p -> deleting = p },
        shortcut = { p ->
            // requestPinShortcut() renvoie true dès que la demande est transmise au lanceur. Sur Xiaomi/HyperOS
            // celle-ci peut être ignorée si l'autorisation « Raccourcis écran d'accueil » est désactivée : on
            // affiche donc toujours un message avec un accès direct aux paramètres de l'application.
            val accepted = vm.pinShortcut(p)
            val message = context.getString(if (accepted) R.string.shortcut_requested else R.string.shortcut_failed)
            scope.launch {
                val result = snackbar.showSnackbar(
                    message = message,
                    actionLabel = context.getString(R.string.shortcut_open_settings),
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    val settings = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    )
                    try {
                        context.startActivity(settings)
                    } catch (e: Exception) {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                }
            }
        },
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name))
                        Text(
                            stringResource(R.string.slogan),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = { TextButton(onClick = onSettings) { Text(stringResource(R.string.action_settings)) } },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd,
                containerColor = Semantic.buttonContainer(),
                contentColor = Semantic.buttonContent(),
            ) { Text("+", style = MaterialTheme.typography.headlineMedium) }
        },
    ) { pad ->
        if (vm.profiles.isEmpty()) {
            Column(Modifier.padding(pad).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.profiles_empty_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.profiles_empty_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val modifier = Modifier.padding(pad)
            when (vm.settings.viewMode) {
                ConnView.LIST -> ListMode(vm.profiles, actions, modifier)
                ConnView.DETAILS -> DetailsMode(vm.profiles, actions, modifier)
                ConnView.TILES -> GridMode(vm.profiles, actions, modifier, minSize = 260.dp, style = GridStyle.TILE)
                ConnView.ICONS -> GridMode(vm.profiles, actions, modifier, minSize = 112.dp, style = GridStyle.LARGE)
                ConnView.SMALL_ICONS -> GridMode(vm.profiles, actions, modifier, minSize = 84.dp, style = GridStyle.SMALL)
            }
        }
    }

    asking?.let { p ->
        SecretDialog(
            title = p.displayName(),
            label = stringResource(if (p.useKey) R.string.secret_key_passphrase else R.string.secret_password),
            initial = "",
            confirmText = stringResource(R.string.action_connect),
            onConfirm = { asking = null; vm.connect(p, it) },
            onDismiss = { asking = null },
        )
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_conn_title)) },
            text = {
                Text(stringResource(R.string.delete_conn_message, p.displayName()))
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    vm.deleteProfile(p)
                }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Boîte de saisie d'un mot de passe ou d'une phrase secrète (jamais enregistré). */
@Composable
fun SecretDialog(
    title: String,
    label: String,
    initial: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var secret by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                singleLine = true,
                label = { Text(label) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(secret) }) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Menu d'une connexion : Se connecter, Modifier, Dupliquer, Raccourci, Supprimer. */
@Composable
private fun ProfileMenu(expanded: Boolean, onDismiss: () -> Unit, p: Profile, a: ProfileActions) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text(stringResource(R.string.action_connect)) }, onClick = { onDismiss(); a.connect(p) })
        DropdownMenuItem(text = { Text(stringResource(R.string.action_edit)) }, onClick = { onDismiss(); a.edit(p) })
        DropdownMenuItem(text = { Text(stringResource(R.string.action_duplicate)) }, onClick = { onDismiss(); a.duplicate(p) })
        DropdownMenuItem(text = { Text(stringResource(R.string.action_create_shortcut)) }, onClick = { onDismiss(); a.shortcut(p) })
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_delete_ellipsis), color = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); a.delete(p) },
        )
    }
}

/**
 * Enveloppe commune des modes d'affichage : un appui connecte, un appui long ouvre le menu.
 * [content] reçoit le modificateur de clic à appliquer à la surface de l'élément, et l'ouverture du menu
 * (pour les boutons « ⋮ »).
 */
@Composable
private fun ProfileItem(
    p: Profile,
    a: ProfileActions,
    modifier: Modifier = Modifier,
    content: @Composable (click: Modifier, openMenu: () -> Unit) -> Unit,
) {
    var menu by remember(p.id) { mutableStateOf(false) }
    Box(modifier) {
        content(
            Modifier.combinedClickable(onClick = { a.connect(p) }, onLongClick = { menu = true }),
            { menu = true },
        )
        ProfileMenu(menu, { menu = false }, p, a)
    }
}

// ---- Mode « Liste » : une carte par connexion (affichage historique) ----

@Composable
private fun ListMode(profiles: List<Profile>, a: ProfileActions, modifier: Modifier) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = LIST_PADDING,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(profiles, key = { it.id }) { p ->
            ProfileItem(p, a, Modifier.fillMaxWidth()) { click, openMenu ->
                Card(Modifier.fillMaxWidth().then(click)) {
                    Row(
                        Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ConnIcon(p.icon, p.iconColor, p.host, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(p.displayName(), style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${p.address()} · ${p.authLabel()}" +
                                    (if (p.startCommand.isNotEmpty()) "\n▶ ${p.startCommand}" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = openMenu) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                    }
                }
            }
        }
    }
}

// ---- Mode « Détails » : tableau (défile horizontalement si l'écran est étroit) ----

private val DETAIL_WIDTHS = listOf(150.dp, 190.dp, 64.dp, 120.dp, 130.dp, 220.dp)
private val DETAIL_MENU_WIDTH = 48.dp
private val DETAIL_ICON_WIDTH = 40.dp

@Composable
private fun DetailCells(values: List<String>, header: Boolean) {
    values.forEachIndexed { i, v ->
        Text(
            v,
            modifier = Modifier.width(DETAIL_WIDTHS[i]).padding(end = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (header) FontWeight.Bold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailsMode(profiles: List<Profile>, a: ProfileActions, modifier: Modifier) {
    val total = DETAIL_WIDTHS.fold(DETAIL_MENU_WIDTH + DETAIL_ICON_WIDTH) { acc, w -> acc + w }
    Box(modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(total).fillMaxHeight()) {
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(DETAIL_MENU_WIDTH + DETAIL_ICON_WIDTH))
                DetailCells(
                    listOf(
                        stringResource(R.string.col_name), stringResource(R.string.col_host), stringResource(R.string.col_port),
                        stringResource(R.string.col_user), stringResource(R.string.col_auth), stringResource(R.string.col_command),
                    ),
                    header = true,
                )
            }
            HorizontalDivider()
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(profiles, key = { it.id }) { p ->
                    ProfileItem(p, a, Modifier.fillMaxWidth()) { click, openMenu ->
                        Column {
                            Row(
                                Modifier.fillMaxWidth().then(click).heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.width(DETAIL_MENU_WIDTH), contentAlignment = Alignment.Center) {
                                    IconButton(onClick = openMenu) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                                }
                                Box(Modifier.width(DETAIL_ICON_WIDTH), contentAlignment = Alignment.CenterStart) {
                                    ConnIcon(p.icon, p.iconColor, p.host, 28.dp)
                                }
                                DetailCells(
                                    listOf(
                                        p.displayName(), p.host, p.port.toString(), p.user, p.authLabel(), p.startCommand,
                                    ),
                                    header = false,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

// ---- Modes « Mosaïques », « Grandes icônes » et « Petites icônes » : grille ----

private enum class GridStyle(val iconSize: Dp) {
    TILE(48.dp),
    LARGE(64.dp),
    SMALL(40.dp),
}

@Composable
private fun GridMode(profiles: List<Profile>, a: ProfileActions, modifier: Modifier, minSize: Dp, style: GridStyle) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize),
        modifier = modifier.fillMaxSize(),
        contentPadding = LIST_PADDING,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        gridItems(profiles, key = { it.id }) { p ->
            ProfileItem(p, a, Modifier.fillMaxWidth()) { click, openMenu ->
                if (style == GridStyle.TILE) TileCard(p, click, openMenu) else IconCell(p, style, click)
            }
        }
    }
}

@Composable
private fun TileCard(p: Profile, click: Modifier, openMenu: () -> Unit) {
    Card(Modifier.fillMaxWidth().then(click)) {
        Row(
            Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ConnIcon(p.icon, p.iconColor, p.host, GridStyle.TILE.iconSize)
            Column(Modifier.weight(1f)) {
                Text(p.displayName(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    p.address(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    p.authLabel(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = openMenu) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
        }
    }
}

@Composable
private fun IconCell(p: Profile, style: GridStyle, click: Modifier) {
    Column(
        Modifier.fillMaxWidth().then(click).padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ConnIcon(p.icon, p.iconColor, p.host, style.iconSize)
        Text(
            p.displayName(),
            style = if (style == GridStyle.SMALL) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Icône d'une connexion : pastille colorée portant le caractère / l'emoji choisi, ou un petit terminal « >_ » par défaut.
 * Couleur automatique ([colorIndex] = -1) : tirée du nom d'hôte, donc identique pour deux connexions vers le même hôte.
 */
@Composable
internal fun ConnIcon(icon: String, colorIndex: Int, host: String, iconSize: Dp) {
    val bg = Color(IconStyle.color(host, colorIndex).toInt())
    val shape = RoundedCornerShape(iconSize * 0.22f)
    Box(Modifier.size(iconSize).background(bg, shape), contentAlignment = Alignment.Center) {
        if (icon.isNotEmpty()) {
            val sp = with(LocalDensity.current) { (iconSize * 0.52f).toSp() }
            Text(icon, fontSize = sp, maxLines = 1, softWrap = false, color = Color.White)
        } else {
            Text(
                ">_",
                fontSize = with(LocalDensity.current) { (iconSize * 0.4f).toSp() },
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Création / modification d'une connexion
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun ProfileEditScreen(vm: SessionViewModel, initial: Profile?, onDone: () -> Unit) {
    val id = remember { initial?.id ?: vm.newProfileId() }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var port by remember { mutableStateOf((initial?.port ?: 22).toString()) }
    var user by remember { mutableStateOf(initial?.user ?: "") }
    var useKey by remember { mutableStateOf(initial?.useKey ?: false) }
    var keyFile by remember { mutableStateOf(initial?.keyFile) }
    var keyLabel by remember { mutableStateOf(initial?.keyLabel) }
    var startCommand by remember { mutableStateOf(initial?.startCommand ?: "") }
    var icon by remember { mutableStateOf(initial?.icon ?: "") }
    var iconColor by remember { mutableStateOf(initial?.iconColor ?: -1) }
    var json5 by remember { mutableStateOf(initial?.json5) } // null = réglage général
    var importedNow by remember { mutableStateOf<String?>(null) } // clé importée pendant cette édition
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val importFailedText = stringResource(R.string.import_failed)
    val errHost = stringResource(R.string.err_host_required)
    val errUser = stringResource(R.string.err_user_required)
    val errPort = stringResource(R.string.err_port_invalid)
    val errKey = stringResource(R.string.err_key_required)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importKey(uri).fold(
                onSuccess = { (file, label) ->
                    importedNow?.let { vm.discardKey(it) }
                    importedNow = file
                    keyFile = file
                    keyLabel = label
                    error = null
                },
                onFailure = { error = it.message ?: importFailedText },
            )
        }
    }

    fun leave(saved: Boolean) {
        // Une clé importée puis abandonnée ne doit pas rester dans le stockage privé.
        if (!saved) importedNow?.let { vm.discardKey(it) }
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (initial == null) R.string.edit_title_new else R.string.edit_title_edit)) },
                navigationIcon = { TextButton(onClick = { leave(false) }) { Text(stringResource(R.string.action_cancel)) } },
            )
        },
    ) { pad ->
        // consumeWindowInsets + imePadding : le clavier virtuel ne recouvre plus les champs. Le formulaire est défilable
        // et la zone visible se réduit à ce que le clavier laisse libre ; le champ qui a le focus reste visible.
        Column(
            Modifier.padding(pad).consumeWindowInsets(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.field_name)) })
            OutlinedTextField(
                host, { host = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.field_host)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            OutlinedTextField(
                port, { port = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.field_port)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(user, { user = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.field_user)) })

            Text(stringResource(R.string.auth_section), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth().clickable { useKey = false }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = !useKey, onClick = { useKey = false })
                Text(stringResource(R.string.auth_password_option))
            }
            Row(Modifier.fillMaxWidth().clickable { useKey = true }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = useKey, onClick = { useKey = true })
                Text(stringResource(R.string.auth_key_option))
            }
            if (useKey) {
                Text(
                    keyLabel?.let { stringResource(R.string.key_imported, it) } ?: stringResource(R.string.key_none),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.key_import_button)) }
                Text(
                    stringResource(R.string.key_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(stringResource(R.string.icon_section), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ConnIcon(icon, iconColor, host, 56.dp)
                OutlinedTextField(
                    icon, { icon = IconStyle.sanitize(it) }, Modifier.weight(1f), singleLine = true,
                    label = { Text(stringResource(R.string.icon_field)) },
                    supportingText = { Text(stringResource(R.string.icon_hint)) },
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (e in IconStyle.PRESETS) {
                    TextButton(onClick = { icon = e }) { Text(e, style = MaterialTheme.typography.titleLarge) }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // -1 = couleur automatique (selon l'hôte), puis les couleurs proposées
                for (idx in listOf(-1) + IconStyle.COLORS.indices) {
                    val c = Color(IconStyle.color(host, idx).toInt())
                    Box(
                        Modifier
                            .size(36.dp)
                            .background(c, CircleShape)
                            .border(
                                if (iconColor == idx) 3.dp else 1.dp,
                                if (iconColor == idx) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            )
                            .clickable { iconColor = idx },
                        contentAlignment = Alignment.Center,
                    ) { if (idx == -1) Text("A", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }

            Text(stringResource(R.string.json5_section), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth().clickable { json5 = null }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = json5 == null, onClick = { json5 = null })
                Text(stringResource(R.string.json5_inherit))
            }
            Row(Modifier.fillMaxWidth().clickable { json5 = true }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = json5 == true, onClick = { json5 = true })
                Text(stringResource(R.string.json5_enable))
            }
            Row(Modifier.fillMaxWidth().clickable { json5 = false }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = json5 == false, onClick = { json5 = false })
                Text(stringResource(R.string.json5_disable))
            }

            Text(stringResource(R.string.after_connect), style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                startCommand, { startCommand = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.start_command_label)) },
                placeholder = { Text(stringResource(R.string.start_command_placeholder)) },
                supportingText = {
                    Text(stringResource(R.string.start_command_help))
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Button(
                onClick = {
                    val portNum = port.toIntOrNull()
                    error = when {
                        host.isEmpty() -> errHost
                        user.isEmpty() -> errUser
                        portNum == null || portNum !in 1..65535 -> errPort
                        useKey && keyFile == null -> errKey
                        else -> null
                    }
                    if (error == null) {
                        vm.saveProfile(
                            Profile(
                                id, name.trim(), host, portNum!!, user, useKey,
                                if (useKey) keyFile else null, if (useKey) keyLabel else null,
                                startCommand = startCommand.trim(),
                                icon = icon, iconColor = iconColor, json5 = json5,
                            ),
                            previousKeyFile = initial?.keyFile,
                        )
                        // une clé importée mais plus utilisée (bascule vers mot de passe) est supprimée
                        if (!useKey) importedNow?.let { vm.discardKey(it) }
                        leave(true)
                    }
                },
                colors = Semantic.buttonColors(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.action_save)) }

            if (initial != null) {
                OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.delete_this_connection), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmDelete && initial != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_message, initial.name.ifEmpty { initial.host })) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    importedNow?.let { vm.discardKey(it) }
                    vm.deleteProfile(initial)
                    onDone()
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
