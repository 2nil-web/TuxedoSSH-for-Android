package org.tuxssh

import android.app.Application
import androidx.annotation.StringRes
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.tuxssh.core.ButtonW
import org.tuxssh.core.KeyFormat
import org.tuxssh.core.CoreText
import org.tuxssh.core.ExitKind
import org.tuxssh.core.Naming
import org.tuxssh.core.Responses
import org.tuxssh.core.Screen
import org.tuxssh.core.SessionModel
import org.tuxssh.core.UiSnapshot
import org.tuxssh.core.ViewTab
import org.tuxssh.data.Profile
import org.tuxssh.data.Settings
import org.tuxssh.data.Store
import org.tuxssh.ssh.AuthException
import org.tuxssh.ssh.SshTransport
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CompletableFuture

sealed interface ConnState {
    data object Idle : ConnState
    data object Connecting : ConnState
    data object Connected : ConnState
    /**
     * Session terminée. [wasConnected] = la session avait été établie avant de se fermer (coupure, fin du
     * script, serveur arrêté) ; faux si la connexion a échoué avant (hôte injoignable, mauvais mot de passe…).
     */
    data class Closed(val reason: String, val wasConnected: Boolean = false) : ConnState
}

/** Demande de confirmation d'une clé d'hôte (première connexion ou clé modifiée). */
class HostPrompt(
    val hostPort: String,
    val algorithm: String,
    val fingerprint: String,
    val changed: Boolean,
    val answer: CompletableFuture<Boolean>,
)

class SessionViewModel(app: Application) : AndroidViewModel(app) {

    private val store = Store(app)

    var profiles by mutableStateOf(store.loadProfiles())
        private set
    var settings by mutableStateOf(store.loadSettings())
        private set
    var conn by mutableStateOf<ConnState>(ConnState.Idle)
        private set
    var ui by mutableStateOf(UiSnapshot.EMPTY)
        private set
    var hostPrompt by mutableStateOf<HostPrompt?>(null)
        private set
    var activeProfile by mutableStateOf<Profile?>(null)
        private set
    var notice by mutableStateOf<String?>(null)

    /** Identifiant d'une connexion à lancer, demandé par un raccourci d'écran d'accueil ; consommé par l'écran racine. */
    var launchRequest by mutableStateOf<String?>(null)

    /** Passe à true quand le serveur demande de quitter l'application ; consommé par l'activité. */
    var exitApp by mutableStateOf(false)

    /** Valeurs saisies dans les champs de l'onglet interprété, clés « idEcran/idChamp ». */
    val values = mutableStateMapOf<String, String>()

    private var model: SessionModel? = null
    private var transport: SshTransport? = null
    private var outbox: Channel<String>? = null
    private var job: Job? = null

    /** Dernière zone connue, conservée pour l'annoncer dans `hello` dès la création du modèle. */
    private var viewportWidth = 0
    private var viewportHeight = 0

    /**
     * Dernier mot de passe / phrase secrète saisi, gardé EN MÉMOIRE SEULEMENT, le temps que la page de
     * session reste ouverte, pour pouvoir se reconnecter sans le redemander. Effacé par [disconnect].
     */
    private var lastSecret: String = ""

    init {
        publishShortcuts()
    }

    // ------------------------------------------------------------------ connexion

    fun connect(profile: Profile, secret: String) {
        if (conn is ConnState.Connecting || conn is ConnState.Connected) return
        startConnection(profile, secret)
    }

    /**
     * Relance la connexion DEPUIS LE DÉBUT, qu'elle soit ouverte, en cours d'établissement ou fermée : la session en
     * cours (s'il y en a une) est fermée, puis une nouvelle démarre, commande de démarrage comprise.
     * [secret] = nouveau mot de passe / phrase secrète ; null = réutiliser celui déjà saisi (en mémoire).
     */
    fun restart(secret: String? = null) {
        val p = activeProfile ?: return
        if (conn is ConnState.Idle) return
        startConnection(p, secret ?: lastSecret)
    }

    private fun startConnection(profile: Profile, secret: String) {
        cleanup()

        lastSecret = secret
        activeProfile = profile
        values.clear()
        ui = UiSnapshot.EMPTY
        conn = ConnState.Connecting

        val s = settings
        val m = SessionModel(
            timeoutMs = s.autoSwitchSeconds * 1000L,
            returnOnJson = s.returnOnJson,
            json5 = profile.json5 ?: s.json5,
            text = CoreText(
                blockTooLarge = { n -> str(R.string.core_block_too_large, n) },
                invalidBlockLog = { d -> str(R.string.core_invalid_log, d) },
                invalidBlockTitle = str(R.string.core_invalid_title),
                mustBeObject = str(R.string.core_must_be_object),
            ),
        )
        if (viewportWidth > 0 || viewportHeight > 0) m.setViewport(viewportWidth, viewportHeight)
        val box = Channel<String>(Channel.UNLIMITED)
        model = m
        outbox = box

        job = viewModelScope.launch(Dispatchers.IO) {
            var t: SshTransport? = null
            var established = false
            try {
                val pem = if (profile.useKey) {
                    store.readKey(profile.keyFile ?: throw AuthException(AuthException.Kind.NO_KEY))
                } else {
                    null
                }
                val tr = SshTransport(
                    host = profile.host,
                    port = profile.port,
                    user = profile.user,
                    keyPem = pem,
                    secret = secret,
                    cols = s.ptyCols,
                    rows = 30,
                    verifyHostKey = this@SessionViewModel::verifyHostKey,
                )
                t = tr
                // Une relance a pu survenir entre-temps : une ancienne tentative ne doit pas écraser l'état de la nouvelle.
                ensureActive()
                transport = tr
                tr.open()
                ensureActive()
                established = true
                m.onConnected()
                conn = ConnState.Connected
                ui = m.snapshot()

                val writer = launch {
                    try {
                        for (msg in box) tr.write(msg)
                    } catch (e: Exception) {
                        // connexion coupée : la boucle de lecture le détectera et fermera la session
                    }
                }
                // Commande de démarrage configurée dans la connexion : tapée dans le shell, comme au clavier.
                // Courte attente pour laisser le shell distant finir son initialisation (.bashrc, etc.).
                val start = profile.startCommand.trim()
                if (start.isNotEmpty()) {
                    launch {
                        delay(300)
                        box.trySend(start + "\n")
                    }
                }
                val ticker = launch {
                    var ticks = 0
                    while (isActive) {
                        delay(80)
                        m.tick()
                        if (m.consumeDirty()) ui = m.snapshot()
                        ticks++
                        if (ticks % 375 == 0) launch { tr.keepAlive() }
                    }
                }
                try {
                    val buf = CharArray(8192)
                    while (true) {
                        val n = tr.read(buf)
                        if (n < 0 || !isActive) break
                        val r = m.feed(buf, n)
                        r.resetScreens.forEach { clearValues(it) }
                        refreshValuesFromModel()
                        r.replies.forEach { box.trySend(it) }
                        r.exit?.let { k -> viewModelScope.launch { onServerExit(m, k) } }
                    }
                } finally {
                    writer.cancel()
                    ticker.cancel()
                }
                if (isActive) {
                    ui = m.snapshot()
                    conn = ConnState.Closed(str(R.string.err_session_ended), wasConnected = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (isActive) {
                    model?.let { ui = it.snapshot() }
                    conn = ConnState.Closed(describe(e, profile), wasConnected = established)
                }
            } finally {
                t?.close()
            }
        }
    }

    /**
     * Relance la connexion qui vient de se fermer, avec le même profil.
     * [secret] = nouveau mot de passe / phrase secrète ; null = réutiliser celui déjà saisi (en mémoire).
     */
    fun reconnect(secret: String? = null) {
        val p = activeProfile ?: return
        if (conn !is ConnState.Closed) return
        connect(p, secret ?: lastSecret)
    }

    /**
     * Faut-il redemander le secret avant de se reconnecter ? Non si la session avait été établie
     * (le secret saisi était bon). Oui si la connexion a échoué avant d'aboutir et que ce profil en
     * demande un : mauvais mot de passe ou mauvaise phrase secrète possibles.
     */
    fun reconnectNeedsSecret(): Boolean {
        val c = conn as? ConnState.Closed ?: return false
        val p = activeProfile ?: return false
        return !c.wasConnected && needsSecret(p)
    }

    /** Secret déjà saisi, pour préremplir la boîte de dialogue de reconnexion. */
    fun rememberedSecret(): String = lastSecret

    /** Ferme la session (ou la page de session fermée) et revient à la liste des connexions. */
    /** Le serveur a demandé la sortie (bloc `exit`) : on ferme la session, et l'application si c'est ce qu'il demande. */
    private fun onServerExit(m: SessionModel, kind: ExitKind) {
        if (model !== m) return // la session a déjà changé : l'ordre est périmé
        disconnect()
        if (kind == ExitKind.APP) exitApp = true
    }

    fun disconnect() {
        cleanup()
        lastSecret = ""
        conn = ConnState.Idle
        activeProfile = null
        ui = UiSnapshot.EMPTY
        values.clear()
    }

    private fun cleanup() {
        hostPrompt?.answer?.complete(false)
        hostPrompt = null
        val t = transport
        transport = null
        model = null
        job?.cancel()
        job = null
        outbox?.close()
        outbox = null
        if (t != null) viewModelScope.launch(Dispatchers.IO) { t.close() }
    }

    override fun onCleared() {
        val t = transport
        job?.cancel()
        if (t != null) Thread { t.close() }.start()
    }

    /** Texte traduit dans la langue courante de l'application. */
    private fun str(@StringRes id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private fun describe(e: Throwable, p: Profile): String = when {
        e is AuthException -> when (e.kind) {
            AuthException.Kind.HOST_KEY_REJECTED -> str(R.string.err_hostkey_rejected)
            AuthException.Kind.SERVER_REFUSED -> str(R.string.err_server_refused_auth)
            AuthException.Kind.NO_KEY -> str(R.string.err_no_key)
        }
        e is UnknownHostException || e.cause is UnknownHostException -> str(R.string.err_host_not_found, p.host)
        e is ConnectException || e.cause is ConnectException -> str(R.string.err_cannot_connect, p.host, p.port)
        e is NoRouteToHostException || e.cause is NoRouteToHostException -> str(R.string.err_no_route, p.host)
        e is SocketTimeoutException || e.cause is SocketTimeoutException -> str(R.string.err_timeout, p.host, p.port)
        else -> generateSequence(e) { it.cause }.mapNotNull { it.message }.lastOrNull()
            ?: e.javaClass.simpleName
    }

    // ------------------------------------------------------------------ clés d'hôte

    private fun verifyHostKey(host: String, port: Int, algorithm: String, key: ByteArray): Boolean {
        val id = "$host:$port"
        val encoded = algorithm + " " + Base64.encodeToString(key, Base64.NO_WRAP)
        val known = store.knownHost(id)
        if (known == encoded) return true

        val digest = MessageDigest.getInstance("SHA-256").digest(key)
        val fingerprint = "SHA256:" + Base64.encodeToString(digest, Base64.NO_WRAP or Base64.NO_PADDING)
        val answer = CompletableFuture<Boolean>()
        hostPrompt = HostPrompt(id, algorithm, fingerprint, changed = known != null, answer = answer)
        val accepted = try {
            answer.get()
        } catch (e: Exception) {
            false
        }
        hostPrompt = null
        if (accepted) store.saveKnownHost(id, encoded)
        return accepted
    }

    fun answerHostPrompt(accept: Boolean) {
        hostPrompt?.answer?.complete(accept)
    }

    // ------------------------------------------------------------------ envoi

    fun sendRaw(text: String) {
        model?.userActivity()
        outbox?.trySend(text)
    }

    fun sendLine(text: String) = sendRaw(text + "\n")

    /** Clic sur un bouton : le cœur applique les handlers avant l'action par défaut. */
    fun onButton(screen: Screen, b: ButtonW) {
        val m = model ?: return
        m.userActivity()
        sendReplies(m.onButton(screen.id, b.id))
    }

    /** Saisie en cours : met à jour la valeur et exécute les handlers `input`. */
    fun setValue(screenId: String, widgetId: String, value: String) {
        values[Responses.valueKey(screenId, widgetId)] = value
        val m = model ?: return
        m.userActivity()
        sendReplies(m.setValue(screenId, widgetId, value))
    }

    /** Valeur validée (Entrée, sélection, case) : exécute les handlers `change` et émet `change`. */
    fun commitValue(screenId: String, widgetId: String, value: String) {
        values[Responses.valueKey(screenId, widgetId)] = value
        val m = model ?: return
        m.userActivity()
        sendReplies(m.commitValue(screenId, widgetId, value))
    }

    fun focusEvent(screenId: String, widgetId: String, focused: Boolean) {
        sendReplies(model?.focusEvent(screenId, widgetId, focused) ?: return)
    }

    fun submit(screenId: String) {
        sendReplies(model?.submit(screenId) ?: return)
    }

    /** Zone disponible annoncée dans `hello` et dans les événements ; génère `resize` si le breakpoint change. */
    fun updateViewport(width: Int, height: Int) {
        viewportWidth = width
        viewportHeight = height
        val m = model ?: return
        sendReplies(m.setViewport(width, height))
        ui = m.snapshot()
    }

    private fun sendReplies(replies: List<String>) {
        if (replies.isEmpty()) return
        replies.forEach { outbox?.trySend(it) }
        refreshValuesFromModel()
        model?.let { ui = it.snapshot() }
    }

    /** Recopie les valeurs du cœur (où les handlers peuvent les avoir modifiées) vers la carte Compose. */
    private fun refreshValuesFromModel() {
        val stored = model?.currentValues() ?: return
        values.keys.filter { it !in stored }.forEach { values.remove(it) }
        for ((k, v) in stored) values[k] = v
    }

    private fun clearValues(screenId: String) {
        val prefix = "$screenId/"
        values.keys.filter { it.startsWith(prefix) }.forEach { values.remove(it) }
    }

    fun selectTab(tab: ViewTab) {
        val m = model ?: return
        m.selectTab(tab)
        ui = m.snapshot()
    }

    /** Équivalent mobile du « Mode debug / Mode normal » du PC : alterne les deux onglets. */
    fun toggleDebugMode() {
        selectTab(if (ui.tab == ViewTab.RAW) ViewTab.INTERPRETED else ViewTab.RAW)
    }

    // ------------------------------------------------------------------ profils et réglages

    fun saveProfile(p: Profile, previousKeyFile: String?) {
        val list = profiles.toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        if (i >= 0) list[i] = p else list.add(p)
        profiles = list
        store.saveProfiles(list)
        Shortcuts.refresh(getApplication(), p)
        publishShortcuts()
        if (previousKeyFile != null && previousKeyFile != p.keyFile) store.deleteKey(previousKeyFile)
    }

    fun deleteProfile(p: Profile) {
        val list = profiles.filter { it.id != p.id }
        profiles = list
        store.saveProfiles(list)
        p.keyFile?.let { store.deleteKey(it) }
        Shortcuts.disable(getApplication(), p)
        publishShortcuts()
    }

    /**
     * Épingle un raccourci de cette connexion sur l'écran d'accueil.
     * @return false si le lanceur refuse la demande ; true signifie seulement que la demande a été transmise.
     */
    fun pinShortcut(p: Profile): Boolean = Shortcuts.pin(getApplication(), p)

    /** Met à jour les raccourcis proposés au long-appui sur l'icône de l'application. */
    private fun publishShortcuts() {
        val list = profiles
        viewModelScope.launch(Dispatchers.Default) { Shortcuts.publish(getApplication(), list) }
    }

    /** Écrit la sauvegarde des connexions dans le fichier choisi. @return un message pour l'utilisateur. */
    fun exportBackup(uri: Uri, includeKeys: Boolean): String = try {
        store.writeText(uri, store.exportBackup(profiles, includeKeys))
        str(if (includeKeys) R.string.backup_saved_keys else R.string.backup_saved, profiles.size)
    } catch (e: Exception) {
        str(R.string.backup_failed, e.message ?: e.javaClass.simpleName)
    }

    /** Ajoute les connexions d'un fichier de sauvegarde (celles déjà présentes sont ignorées). @return un message. */
    fun importBackup(uri: Uri): String = try {
        val r = store.importBackup(store.readText(uri), profiles)
        profiles = r.profiles
        publishShortcuts()
        buildString {
            append(str(R.string.import_added, r.added))
            if (r.skipped > 0) append(' ').append(str(R.string.import_skipped, r.skipped))
            if (r.keysMissing > 0) append(' ').append(str(R.string.import_keys_missing, r.keysMissing))
        }
    } catch (e: Exception) {
        str(R.string.import_error, e.message ?: e.javaClass.simpleName)
    }

    /**
     * Duplique une connexion : nom « X (copie) » (ou « X (copie 2) »…), même réglages, et une COPIE de la clé privée
     * importée, pour que supprimer l'une des deux connexions ne prive pas l'autre de sa clé. La copie est placée
     * juste après l'original.
     */
    fun duplicateProfile(p: Profile) {
        val existing = profiles.map { q -> q.name.ifEmpty { q.host } }
        val newKey = p.keyFile?.let { store.duplicateKey(it) }
        val copy = p.copy(
            id = newProfileId(),
            name = Naming.copyName(p.name.ifEmpty { p.host }, existing, str(R.string.copy_word)),
            keyFile = newKey,
            keyLabel = if (newKey != null) p.keyLabel else null,
        )
        val list = profiles.toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        list.add(if (i >= 0) i + 1 else list.size, copy)
        profiles = list
        store.saveProfiles(list)
        publishShortcuts()
    }

    fun newProfileId(): String = UUID.randomUUID().toString()

    fun importKey(uri: Uri): Result<Pair<String, String>> = runCatching { store.importKey(uri) }

    fun discardKey(file: String) = store.deleteKey(file)

    /**
     * Faut-il demander un secret avant de se connecter ?
     * Mot de passe : toujours. Clé privée : seulement si elle est protégée par une phrase secrète
     * (lecture de l'en-tête de la clé ; en cas de doute, on demande).
     */
    fun needsSecret(p: Profile): Boolean {
        if (!p.useKey) return true
        val file = p.keyFile ?: return true
        return try {
            KeyFormat.isEncrypted(String(store.readKey(file)))
        } catch (e: Exception) {
            true
        }
    }

    fun updateSettings(s: Settings) {
        settings = s
        store.saveSettings(s)
        model?.configure(s.autoSwitchSeconds * 1000L, s.returnOnJson, activeProfile?.json5 ?: s.json5)
    }
}
