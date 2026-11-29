package org.tuxssh.core

enum class ViewTab { INTERPRETED, RAW }

/**
 * Règle de bascule automatique entre l'onglet interprété et l'onglet brut.
 *
 * - On démarre sur l'onglet interprété.
 * - Si aucun bloc JSON valide n'arrive (et aucune interaction de l'utilisateur n'a lieu) pendant
 *   [timeoutMs], on passe sur l'onglet brut (0 = jamais).
 * - Dès qu'un bloc JSON valide arrive, on revient sur l'onglet interprété (si [returnOnJson]).
 * - Un choix manuel d'onglet relance le délai.
 */
class AutoSwitch(var timeoutMs: Long, var returnOnJson: Boolean) {
    var tab: ViewTab = ViewTab.INTERPRETED
        private set
    private var baseline = 0L
    private var armed = true

    fun onConnected(now: Long) {
        tab = ViewTab.INTERPRETED
        baseline = now
        armed = true
    }

    /** @return true si l'onglet affiché a changé. */
    fun onValidBlock(now: Long): Boolean {
        baseline = now
        armed = true
        if (tab == ViewTab.RAW && returnOnJson) {
            tab = ViewTab.INTERPRETED
            return true
        }
        return false
    }

    fun onUserActivity(now: Long) {
        baseline = now
        armed = true
    }

    fun onManualSelect(t: ViewTab, now: Long) {
        tab = t
        baseline = now
        armed = true
    }

    /** @return true si l'onglet affiché a changé. */
    fun tick(now: Long): Boolean {
        if (tab == ViewTab.INTERPRETED && armed && timeoutMs > 0 && now - baseline >= timeoutMs) {
            tab = ViewTab.RAW
            armed = false
            return true
        }
        return false
    }
}

/** Ce que l'appelant doit faire après [SessionModel.feed]. */
/** Ordre de sortie envoyé par le serveur (champ `exit` d'un bloc). */
enum class ExitKind {
    /** Ferme la session et revient à la liste des connexions. */
    SESSION,

    /** Ferme la session puis quitte l'application. */
    APP,
}

class FeedResult(
    /** Lignes à renvoyer au serveur (réponse au « ping »). */
    val replies: List<String>,
    /** Écrans dont les valeurs saisies doivent être oubliées. */
    val resetScreens: List<String>,
    /** Ordre de sortie demandé par le serveur, à exécuter par l'interface ; null = aucun. */
    val exit: ExitKind? = null,
)

/** Instantané immuable de l'état à afficher. */
class UiSnapshot(
    val lines: List<TermLine>,
    val screens: List<Screen>,
    val tab: ViewTab,
    /** Incrémenté quand un nouvel écran apparaît (pour le faire défiler dans la vue). */
    val focusSeq: Int,
    val focusId: String?,
    val version: Long,
) {
    companion object {
        val EMPTY = UiSnapshot(emptyList(), emptyList(), ViewTab.INTERPRETED, 0, null, 0)
    }
}

/**
 * État d'une session : tampon de terminal, écrans interprétés et bascule d'onglet.
 * Thread-safe (alimenté par le fil de lecture SSH, lu par l'interface).
 */
class SessionModel(
    timeoutMs: Long,
    returnOnJson: Boolean,
    json5: Boolean = false,
    maxLines: Int = 5000,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val text: CoreText = CoreText(),
) {
    private val lock = Any()
    private val parser = StreamParser()
    private val terminal = TerminalBuffer(maxLines)
    private val screens = LinkedHashMap<String, Screen>()
    private val auto = AutoSwitch(timeoutMs, returnOnJson)
    private var json5Enabled = json5
    private var focusSeq = 0
    private var focusId: String? = null
    private var version = 0L
    private var dirty = true
    private var exitRequest: ExitKind? = null

    fun onConnected() {
        synchronized(lock) { auto.onConnected(clock()); dirty = true }
    }

    fun configure(timeoutMs: Long, returnOnJson: Boolean, json5: Boolean) {
        synchronized(lock) { auto.timeoutMs = timeoutMs; auto.returnOnJson = returnOnJson; json5Enabled = json5 }
    }

    fun selectTab(t: ViewTab) {
        synchronized(lock) { auto.onManualSelect(t, clock()); dirty = true }
    }

    fun userActivity() {
        synchronized(lock) { auto.onUserActivity(clock()) }
    }

    fun tick() {
        synchronized(lock) { if (auto.tick(clock())) dirty = true }
    }

    fun consumeDirty(): Boolean = synchronized(lock) {
        val d = dirty
        dirty = false
        d
    }

    fun snapshot(): UiSnapshot = synchronized(lock) {
        UiSnapshot(terminal.snapshot(), screens.values.toList(), auto.tab, focusSeq, focusId, version)
    }

    fun feed(chars: CharArray, n: Int): FeedResult = synchronized(lock) {
        val replies = ArrayList<String>()
        val resets = ArrayList<String>()
        exitRequest = null
        for (e in parser.feed(String(chars, 0, n))) {
            when (e) {
                is StreamEvent.Text -> terminal.write(e.text)
                is StreamEvent.Block -> handleBlock(e.json, replies, resets)
                is StreamEvent.Overflow ->
                    terminal.write("\r\n[TuxedoSSH] ${text.blockTooLarge(e.size)}\r\n")
            }
        }
        dirty = true
        version++
        FeedResult(replies, resets, exitRequest)
    }

    private fun focus(id: String) {
        focusSeq++
        focusId = id
    }

    private fun handleBlock(json: String, replies: MutableList<String>, resets: MutableList<String>) {
        val root = try {
            Json.parse(json, json5Enabled)
        } catch (e: JsonException) {
            reportInvalid(e.message ?: "invalid JSON", json)
            return
        }
        val obj = root as? Map<*, *>
        if (obj == null) {
            reportInvalid(text.mustBeObject, json)
            return
        }

        // Bloc valide
        if (auto.onValidBlock(clock())) dirty = true
        screens.remove(ERROR_ID)

        if (obj["ping"] == true) replies.add(Responses.hello())

        // « exit » : le serveur demande la fermeture de la session ("session" ou true) ou de l'application ("app").
        // La plus radicale des demandes d'un même lot l'emporte ; une valeur inconnue est ignorée.
        when (val x = obj["exit"]) {
            true, "session" -> if (exitRequest == null) exitRequest = ExitKind.SESSION
            "app" -> exitRequest = ExitKind.APP
            else -> if (x is String) x.lowercase().let { v -> if (v == "app") exitRequest = ExitKind.APP else if (v == "session" && exitRequest == null) exitRequest = ExitKind.SESSION }
        }

        val id = Fields.str(obj, "id", "main").ifEmpty { "main" }
        val mode = Fields.str(obj, "mode", "replace").lowercase()
        if (obj["reset"] == true) resets.add(id)

        if (mode == "clear") {
            if (screens.remove(id) != null) resets.add(id)
            return
        }
        if (!obj.containsKey("widgets") && !obj.containsKey("type")) return // ex. simple « ping »

        val widgets = WidgetParser.widgetsOf(obj)
        val old = screens[id]
        val title = if (obj.containsKey("title")) Fields.display(obj["title"]) else old?.title
        // « icon » absent = on garde celle de la carte ; « icon »:null ou invalide = on la retire
        val icon = if (obj.containsKey("icon")) Icons.parse(obj["icon"]) else old?.icon
        if (mode == "append" && old != null) {
            screens[id] = Screen(id, title, old.widgets + widgets, icon)
        } else {
            screens[id] = Screen(id, title, widgets, icon)
            if (old == null) focus(id)
        }
    }

    private fun reportInvalid(msg: String, json: String) {
        terminal.write("\r\n[TuxedoSSH] ${text.invalidBlockLog(msg)}\r\n")
        val snippet = if (json.length > 300) json.substring(0, 300) + "…" else json
        val isNew = ERROR_ID !in screens
        screens[ERROR_ID] = Screen(
            ERROR_ID,
            text.invalidBlockTitle,
            listOf(TextW(msg, "error"), TextW(snippet, "code")),
        )
        if (isNew) focus(ERROR_ID)
    }

    private companion object {
        const val ERROR_ID = "_erreur"
    }
}
