package org.tuxssh.core

import java.io.File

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

/** Ordre de sortie envoyé par le serveur (champ `exit` d'un bloc). */
enum class ExitKind {
    /** Ferme la session et revient à la liste des connexions. */
    SESSION,

    /** Ferme la session puis quitte l'application. */
    APP,
}

class FeedResult(
    /** Lignes à renvoyer au serveur (réponse au « ping », « hello », événements, erreurs). */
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
    val viewport: Viewport = Viewport.EMPTY,
) {
    companion object {
        val EMPTY = UiSnapshot(emptyList(), emptyList(), ViewTab.INTERPRETED, 0, null, 0)
    }
}

private data class DispatchResult(
    val replies: List<String>,
    val prevented: Boolean = false,
    val values: Map<String, Any?> = emptyMap(),
)

/**
 * État d'une session : tampon de terminal, écrans interprétés, valeurs, état de script et bascule d'onglet.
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
    private var viewport = Viewport.EMPTY
    private var focusSeq = 0
    private var focusId: String? = null
    private var version = 0L
    private var dirty = true
    private var exitRequest: ExitKind? = null

    /** Valeurs saisies, indexées par « idEcran/idChamp ». Le ViewModel en garde une copie pour Compose. */
    private val values = LinkedHashMap<String, String>()

    fun onConnected() {
        synchronized(lock) { auto.onConnected(clock()); dirty = true }
    }

    /**
     * Annonce la zone disponible. Renvoie les réponses à envoyer au serveur : un franchissement de point de rupture
     * déclenche l'événement `resize` sur tous les écrans.
     */
    fun setViewport(width: Int, height: Int): List<String> = synchronized(lock) {
        val w = width.coerceAtLeast(0)
        val h = height.coerceAtLeast(0)
        val bp = breakpointOf(w)
        val oldBp = viewport.breakpoint
        val changed = viewport.width != w || viewport.height != h || oldBp != bp
        viewport = Viewport(w, h, bp)
        if (!changed) return@synchronized emptyList()
        dirty = true
        val replies = ArrayList<String>()
        if (oldBp != bp) {
            for (screen in screens.values.toList()) {
                val d = dispatchEvent(screen, "resize", null, bp, replies)
                replies.add(Responses.resize(screen.id, bp, d.values, viewport))
            }
        }
        replies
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

    /** Instantané pour l'interface, avec interpolation des textes selon l'état et les valeurs courants. */
    fun snapshot(): UiSnapshot = synchronized(lock) {
        UiSnapshot(terminal.snapshot(), screens.values.map { renderScreen(it) }, auto.tab, focusSeq, focusId, version, viewport)
    }

    fun currentViewport(): Viewport = synchronized(lock) { viewport }

    fun feed(chars: CharArray, n: Int): FeedResult = synchronized(lock) {
        val replies = ArrayList<String>()
        val resets = ArrayList<String>()
        exitRequest = null
        for (e in parser.feed(String(chars, 0, n))) {
            when (e) {
                is StreamEvent.Text -> terminal.write(e.text)
                is StreamEvent.Block -> {
                    if (exitRequest != null) continue // un exit a été vu dans ce lot : ignorer les blocs suivants
                    handleBlock(e.json, replies, resets)
                }
                is StreamEvent.Overflow ->
                    terminal.write("\r\n[TuxedoSSH] ${text.blockTooLarge(e.size)}\r\n")
                is StreamEvent.Invalid ->
                    terminal.write("\r\n[TuxedoSSH] ${e.reason}\r\n")
            }
        }
        dirty = true
        version++
        FeedResult(replies, resets, exitRequest)
    }

    // ------------------------------------------------------------------ valeurs et événements d'interface

    /** Remplace la copie des valeurs d'un écran (appelée quand l'interface recharge ses champs). */
    fun syncValues(screenId: String, newValues: Map<String, Any?>) = synchronized(lock) {
        val prefix = "$screenId/"
        values.keys.filter { it.startsWith(prefix) }.forEach { values.remove(it) }
        for ((k, v) in newValues) values["$prefix$k"] = Interpolation.display(v)
    }

    fun currentValues(): Map<String, String> = synchronized(lock) { values.toMap() }

    /** Saisie en cours : met à jour la valeur et exécute les handlers `input`. */
    fun setValue(screenId: String, widgetId: String, value: String): List<String> = synchronized(lock) {
        values[Responses.valueKey(screenId, widgetId)] = value
        dirty = true
        dispatch(screenId, "input", widgetId, value).replies
    }

    /** Valeur validée (Fin/Entrée, sélection, case) : exécute les handlers `change` et émet `change`. */
    fun commitValue(screenId: String, widgetId: String, value: String): List<String> = synchronized(lock) {
        values[Responses.valueKey(screenId, widgetId)] = value
        dirty = true
        val d = dispatch(screenId, "change", widgetId, value)
        if (d.prevented) d.replies else d.replies + Responses.change(screenId, widgetId, value, d.values, viewport)
    }

    fun focusEvent(screenId: String, widgetId: String, focused: Boolean): List<String> = synchronized(lock) {
        dispatch(screenId, if (focused) "focus" else "blur", widgetId, null).replies
    }

    fun submit(screenId: String): List<String> = synchronized(lock) {
        val d = dispatch(screenId, "submit", null, null)
        d.replies
    }

    /** Clic sur un bouton : les handlers peuvent annuler l'action par défaut (`send` ou message `click`). */
    fun onButton(screenId: String, widgetId: String): List<String> = synchronized(lock) {
        val screen = screens[screenId] ?: return@synchronized emptyList()
        val button = Layout.all(screen.widgets).firstOrNull { it is ButtonW && it.id == widgetId } as? ButtonW
            ?: return@synchronized emptyList()
        val d = dispatch(screenId, "click", widgetId, widgetId)
        val replies = ArrayList(d.replies)
        if (!d.prevented) {
            if (button.send != null) {
                replies.add(button.send + if (button.newline) "\n" else "")
            } else {
                replies.add(Responses.click(screenId, widgetId, d.values, viewport))
            }
        }
        replies
    }

    // ------------------------------------------------------------------ mode fichier

    /** Charge un document directement (pas d'OSC). Comportement = `replace` + `mount`. */
    fun loadDocument(content: String, dialect: String = "json"): FeedResult = synchronized(lock) {
        val replies = ArrayList<String>()
        val resets = ArrayList<String>()
        exitRequest = null
        val lower = dialect.lowercase()
        when {
            lower == "hjson" -> reportInvalid("HJSON non pris en charge", content, replies)
            lower != "json" && lower != "json5" -> reportInvalid("format inconnu : $dialect", content, replies)
            else -> handleBlock(content, replies, resets, forceJson5 = lower == "json5")
        }
        dirty = true
        version++
        FeedResult(replies, resets, exitRequest)
    }

    /** Charge un fichier `.tuxedo.json`, `.tuxedo.json5` ou `.tuxedo.hjson`. */
    fun loadFile(path: String): FeedResult = try {
        val content = File(path).readText(Charsets.UTF_8)
        val dialect = when {
            path.endsWith(".tuxedo.json5", ignoreCase = true) -> "json5"
            path.endsWith(".tuxedo.hjson", ignoreCase = true) -> "hjson"
            else -> "json"
        }
        loadDocument(content, dialect)
    } catch (e: Exception) {
        synchronized(lock) {
            val replies = ArrayList<String>()
            reportInvalid(e.message ?: "lecture impossible", path, replies)
            dirty = true
            version++
            FeedResult(replies, emptyList(), null)
        }
    }

    // ------------------------------------------------------------------ réception d'un bloc

    private fun handleBlock(
        json: String,
        replies: MutableList<String>,
        resets: MutableList<String>,
        forceJson5: Boolean = false,
    ) {
        val root = try {
            Json.parse(json, json5Enabled || forceJson5)
        } catch (e: JsonException) {
            reportInvalid(e.message ?: "invalid JSON", json, replies)
            return
        }
        val obj = root as? Map<*, *>
        if (obj == null) {
            reportInvalid(text.mustBeObject, json, replies)
            return
        }

        if (auto.onValidBlock(clock())) dirty = true
        screens.remove(ERROR_ID)

        if (obj["ping"] == true) replies.add(Responses.hello(viewport))

        when (val x = obj["exit"]) {
            true, "session" -> if (exitRequest == null) exitRequest = ExitKind.SESSION
            "app" -> exitRequest = ExitKind.APP
            else -> if (x is String) x.lowercase().let { v ->
                if (v == "app") exitRequest = ExitKind.APP else if (v == "session" && exitRequest == null) exitRequest = ExitKind.SESSION
            }
        }
        if (exitRequest != null) return // « exit » est envoyé en dernier ; rien d'autre n'est appliqué.

        val id = Fields.str(obj, "id", "main").ifEmpty { "main" }
        val mode = Fields.str(obj, "mode", "replace").lowercase()
        if (obj["reset"] == true) {
            resets.add(id)
            clearValues(id)
        }

        if (mode == "clear") {
            val old = screens[id]
            if (old != null) {
                val d = dispatchEvent(old, "unmount", null, null, replies)
                screens.remove(id)
                clearValues(id)
                replies.add(Responses.unmount(id, d.values, viewport))
            }
            return
        }
        if (!obj.containsKey("widgets") && !obj.containsKey("type")) return

        applyUpdate(id, obj, replies, mode)
        val screen = screens[id] ?: return
        if (obj["reset"] != true) syncDefaults(id, screen)
        dispatchEvent(screen, "mount", null, null, replies)
        replies.add(Responses.mount(id, screenValues(screen), viewport))
        focus(id)
    }

    /** Applique un patch de document (bloc reçu ou action `ctx.update`). */
    private fun applyUpdate(id: String, patch: Map<*, *>, replies: MutableList<String>, mode: String? = null) {
        val old = screens[id]
        val docs = WidgetParser.docsOf(patch)
        val newDocs = when (mode?.lowercase() ?: Fields.str(patch, "mode", "replace").lowercase()) {
            "append" -> if (old != null) old.docs + docs else docs
            "update" -> if (old != null) WidgetParser.updateDocs(old.docs, docs) else docs
            else -> docs
        }
        val title = when {
            !patch.containsKey("title") -> old?.title
            patch["title"] == null -> null
            else -> Fields.display(patch["title"])
        }
        val icon = if (patch.containsKey("icon")) {
            val iv = patch["icon"]
            when {
                iv == null -> null
                Icons.parse(iv) != null -> Icons.parse(iv)
                else -> old?.icon // icône invalide : ne pas retirer l'icône précédente
            }
        } else old?.icon
        val mergedState = LinkedHashMap<String, Any?>(old?.state ?: emptyMap())
        (patch["state"] as? Map<*, *>)?.forEach { (k, v) -> mergedState[k.toString()] = v }
        val screen = Screen(
            id = id,
            title = title,
            widgets = WidgetParser.parseAll(newDocs),
            icon = icon,
            docs = newDocs,
            layout = if (patch.containsKey("layout")) parseLayout(patch["layout"]) else old?.layout ?: LayoutSpec(),
            theme = if (patch.containsKey("theme")) parseTheme(patch["theme"]) else old?.theme ?: Theme(),
            state = mergedState,
            on = if (patch.containsKey("on")) Handlers.parseOn(patch["on"]) else old?.on ?: emptyMap(),
            scripts = if (patch.containsKey("scripts")) {
                (patch["scripts"] as? Map<*, *>)?.mapKeys { it.key.toString() } ?: emptyMap()
            } else old?.scripts ?: emptyMap(),
        )
        screens[id] = screen
    }

    private fun syncDefaults(id: String, screen: Screen) {
        val stored = screenValues(screen)
        for (w in WidgetParser.parseAll(screen.docs)) {
            val wid = widgetId(w) ?: continue
            val default = when (w) {
                is InputW -> w.default
                is SelectW -> w.effectiveDefault()
                is CheckboxW -> w.default.toString()
                else -> continue
            }
            val key = Responses.valueKey(id, wid)
            if (!values.containsKey(key)) values[key] = stored[wid]?.let { Interpolation.display(it) } ?: default
        }
    }

    private fun clearValues(screenId: String) {
        val prefix = "$screenId/"
        values.keys.filter { it.startsWith(prefix) }.forEach { values.remove(it) }
    }

    private fun screenValues(screen: Screen): Map<String, Any?> = Responses.collectValues(screen, values)

    private fun reportInvalid(msg: String, json: String, replies: MutableList<String>) {
        terminal.write("\r\n[TuxedoSSH] ${text.invalidBlockLog(msg)}\r\n")
        val snippet = if (json.length > 300) json.substring(0, 300) + "…" else json
        val isNew = ERROR_ID !in screens
        screens[ERROR_ID] = Screen(
            ERROR_ID,
            text.invalidBlockTitle,
            listOf(TextW(msg, "error"), TextW(snippet, "code")),
        )
        if (isNew) focus(ERROR_ID)
        replies.add(Responses.error(ERROR_ID, msg, emptyMap(), viewport))
    }

    private fun focus(id: String) {
        focusSeq++
        focusId = id
    }

    // ------------------------------------------------------------------ handlers et langage tuxjson

    private fun dispatch(
        screenId: String,
        type: String,
        widgetId: String?,
        value: Any?,
    ): DispatchResult {
        val screen = screens[screenId] ?: return DispatchResult(emptyList())
        val replies = ArrayList<String>()
        return dispatchEvent(screen, type, widgetId, value, replies)
    }

    private fun dispatchEvent(
        screen: Screen,
        type: String,
        widgetId: String?,
        value: Any?,
        replies: MutableList<String>,
    ): DispatchResult {
        val current = screens[screen.id] ?: screen
        val screenValues = screenValues(current)
        val now = clock()
        val event = LinkedHashMap<String, Any?>().apply {
            put("type", type)
            put("screen", current.id)
            put("widget", widgetId)
            put("value", value)
            put("values", screenValues)
            put("breakpoint", viewport.breakpoint)
            put("time", Responses.iso(now))
        }
        val mutableState = LinkedHashMap(current.state)
        var prevented = false
        var stopped = false
        val widget = widgetId?.let { id -> Layout.all(current.widgets).firstOrNull { widgetId(it) == id } }

        val levels = ArrayList<List<Handler>>()
        val mine = if (widgetId == null) emptyList() else widget?.meta?.on?.get(type) ?: emptyList()
        levels.add(mine)
        levels.add(current.on[type] ?: emptyList())

        for (levelIndex in levels.indices) {
            for (handler in levels[levelIndex]) {
                if (!matches(handler.match, widget, current)) continue
                if (handler.lang != "tuxjson") {
                    replies.add(
                        Responses.error(
                            current.id,
                            "langage non pris en charge : ${handler.lang}",
                            screenValues,
                            viewport,
                            Responses.iso(now),
                        ),
                    )
                    continue
                }
                val code = if (handler.call != null) {
                    TuxJson.call(current.scripts, handler.call!!, json5Enabled).also {
                        if (it == null) {
                            replies.add(
                                Responses.error(
                                    current.id,
                                    "script inconnu : ${handler.call}",
                                    screenValues,
                                    viewport,
                                    Responses.iso(now),
                                ),
                            )
                        }
                    }
                } else handler.code
                if (code == null) continue
                val host = EventHost(current, mutableState, screenValues, event, replies, now)
                val outcome = TuxJson.run(code, host)
                prevented = prevented || outcome.prevented
                stopped = stopped || outcome.stopped
                if (stopped) break
            }
            if (stopped) break
        }

        screens[current.id] = screens[current.id]?.copy(state = mutableState) ?: current.copy(state = mutableState)
        dirty = true
        return DispatchResult(replies, prevented, screenValues(current))
    }

    private fun matches(selector: String, widget: Widget?, screen: Screen): Boolean {
        val s = selector.trim()
        if (s.isEmpty() || s == "*") return true
        if (s.startsWith("#")) return s.substring(1) == (widget?.let { widgetId(it) } ?: screen.id)
        if (s.startsWith(".")) {
            val token = s.substring(1)
            return widget?.meta?.cssClass?.split(Regex("\\s+"))?.contains(token) == true
        }
        return widgetType(widget) == s.lowercase() || s == screen.id
    }

    /** Hôte sûr du langage `tuxjson` : seules les actions déclarées sont exécutées. */
    private inner class EventHost(
        private val screen: Screen,
        override val state: MutableMap<String, Any?>,
        override val values: Map<String, Any?>,
        override val event: Map<String, Any?>,
        private val replies: MutableList<String>,
        private val now: Long,
    ) : ScriptHost {
        override val scripts: Map<String, Any?> get() = screens[screen.id]?.scripts ?: screen.scripts
        override val json5: Boolean get() = json5Enabled

        override fun screenId(): String = screen.id
        override fun widgetId(): String? = event["widget"] as? String

        override fun setWidget(id: String, patch: Map<String, Any?>) {
            val current = screens[screen.id] ?: return
            val doc = current.docs.firstOrNull { WidgetParser.docId(it) == id } ?: mapOf("id" to id)
            val merged = LinkedHashMap(doc)
            merged.putAll(patch)
            applyUpdate(screen.id, mapOf("mode" to "update", "widgets" to listOf(merged)), replies)
        }

        override fun update(screenId: String, patch: Map<String, Any?>) {
            applyUpdate(screenId, patch, replies)
            if (screens.containsKey(screenId)) syncDefaults(screenId, screens[screenId]!!)
        }

        override fun render(ids: List<String>) {
            val targets = ids.ifEmpty { listOf(screen.id) }
            for (id in targets) {
                val current = screens[id] ?: continue
                screens[id] = current.copy(widgets = WidgetParser.parseAll(current.docs))
                dirty = true
            }
        }

        override fun emit(name: String, data: Any?) {
            replies.add(Responses.custom(screen.id, event["widget"] as? String, name, data, values, viewport, Responses.iso(now)))
        }

        override fun send(text: String, newline: Boolean) {
            replies.add(text + if (newline) "\n" else "")
        }

        override fun log(level: String, message: String) {
            terminal.write("\r\n[tuxjson/$level] $message\r\n")
        }

        override fun error(message: String) {
            replies.add(Responses.error(screen.id, message, values, viewport, Responses.iso(now)))
        }

        override fun script(data: String) {
            replies.add(Responses.script(screen.id, data, viewport, Responses.iso(now)))
        }

        override fun applyReturn(value: Any?) {
            if (value is Map<*, *>) applyUpdate(screen.id, value, replies)
        }
    }

    // ------------------------------------------------------------------ rendu (interpolation des textes)

    private fun renderScreen(screen: Screen): Screen {
        val state = screen.state
        val values = screenValues(screen)
        fun sub(s: String): String = Interpolation.substitute(s, state, values)
        fun mapWidget(w: Widget): Widget = when (w) {
            is TextW -> w.copy(text = sub(w.text))
            is ButtonW -> w.copy(label = sub(w.label))
            is InputW -> w.copy(label = sub(w.label), placeholder = sub(w.placeholder), default = sub(w.default))
            is SelectW -> w.copy(label = sub(w.label))
            is CheckboxW -> w.copy(label = sub(w.label))
            is ProgressW -> w.copy(label = sub(w.label), text = sub(w.text))
            is ImageW -> w.copy(alt = sub(w.alt))
            is ContainerW -> w.copy(label = w.label?.let(::sub), children = w.children.map(::mapWidget))
            else -> w
        }
        return screen.copy(widgets = screen.widgets.map(::mapWidget), title = screen.title?.let(::sub))
    }

    private companion object {
        const val ERROR_ID = "_erreur"
    }
}
