package org.tuxssh

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.setValue
import org.tuxssh.data.Profile
import org.tuxssh.data.Store
import org.tuxssh.i18n.AppLanguage
import org.tuxssh.ui.ProfileEditScreen
import org.tuxssh.ui.ProfilesScreen
import org.tuxssh.ui.SecretDialog
import org.tuxssh.ui.SessionScreen
import org.tuxssh.ui.SettingsScreen
import org.tuxssh.ui.TuxedoSSHTheme

class MainActivity : AppCompatActivity() {

    private val vm: SessionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Bord à bord sur TOUTES les versions d'Android (Android 15+ l'impose de toute façon) : les écrans gèrent
        // alors eux-mêmes les barres système et le clavier virtuel (imePadding), de façon identique partout.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Applique la langue enregistrée AVANT la première composition, comme la version PC applique la sienne
        // avant toute fenêtre ou message CLI. AppLanguage évite de relancer l'activité si rien ne change.
        AppLanguage.apply(Store(this).loadSettings().language)
        // Lancement par un raccourci d'écran d'accueil (pas de retraitement après une rotation d'écran).
        if (savedInstanceState == null) handleShortcut(intent)
        setContent {
            TuxedoSSHTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Root(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcut(intent)
    }

    private fun handleShortcut(intent: Intent?) {
        if (intent?.action != Shortcuts.ACTION) return
        intent.getStringExtra(Shortcuts.EXTRA_PROFILE)?.let { id ->
            try {
                ShortcutManagerCompat.reportShortcutUsed(this, Shortcuts.idOf(id))
            } catch (e: Exception) {
                // Raccourci supprimé ou lanceur sans historique : la connexion est tout de même lancée.
            }
            vm.launchRequest = id
        }
    }
}

@Composable
private fun Root(vm: SessionViewModel) {
    // route : "list", "settings", "edit" (editId = null pour une nouvelle connexion)
    var route by rememberSaveable { mutableStateOf("list") }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var shortcutAsk by remember { mutableStateOf<Profile?>(null) }
    val context = LocalContext.current

    // Le serveur a demandé de quitter l'application (bloc « exit »: "app") : on ferme toutes les activités.
    LaunchedEffect(vm.exitApp) {
        if (vm.exitApp) {
            vm.exitApp = false
            (context as? Activity)?.finishAffinity()
        }
    }

    // Raccourci d'écran d'accueil : on repart de la liste, on ferme une éventuelle session en cours, puis on se connecte
    // (en demandant d'abord le mot de passe / la phrase secrète si nécessaire).
    LaunchedEffect(vm.launchRequest) {
        val id = vm.launchRequest ?: return@LaunchedEffect
        vm.launchRequest = null
        val p = vm.profiles.firstOrNull { it.id == id } ?: return@LaunchedEffect
        if (vm.conn !is ConnState.Idle) vm.disconnect()
        route = "list"
        if (vm.needsSecret(p)) shortcutAsk = p else vm.connect(p, "")
    }
    shortcutAsk?.let { p ->
        SecretDialog(
            title = p.name.ifEmpty { p.host },
            label = stringResource(if (p.useKey) R.string.secret_key_passphrase else R.string.secret_password),
            initial = "",
            confirmText = stringResource(R.string.action_connect),
            onConfirm = { shortcutAsk = null; vm.connect(p, it) },
            onDismiss = { shortcutAsk = null },
        )
    }

    if (vm.conn !is ConnState.Idle) {
        SessionScreen(vm)
    } else {
        when (route) {
            "settings" -> SettingsScreen(vm) { route = "list" }
            "edit" -> {
                BackHandler { route = "list" }
                val initial = remember(editId) { vm.profiles.firstOrNull { it.id == editId } }
                ProfileEditScreen(vm, initial) { route = "list" }
            }
            else -> ProfilesScreen(
                vm,
                onAdd = { editId = null; route = "edit" },
                onEdit = { editId = it.id; route = "edit" },
                onSettings = { route = "settings" },
            )
        }
    }

    vm.hostPrompt?.let { hp ->
        AlertDialog(
            onDismissRequest = { vm.answerHostPrompt(false) },
            title = { Text(stringResource(if (hp.changed) R.string.hostkey_title_changed else R.string.hostkey_title_new)) },
            text = {
                Text(
                    stringResource(
                        if (hp.changed) R.string.hostkey_msg_changed else R.string.hostkey_msg_first,
                        hp.hostPort,
                    ) + stringResource(R.string.hostkey_details, hp.algorithm, hp.fingerprint),
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.answerHostPrompt(true) }) {
                    Text(stringResource(if (hp.changed) R.string.hostkey_accept_new else R.string.hostkey_trust))
                }
            },
            dismissButton = { TextButton(onClick = { vm.answerHostPrompt(false) }) { Text(stringResource(R.string.hostkey_refuse)) } },
        )
    }
}
