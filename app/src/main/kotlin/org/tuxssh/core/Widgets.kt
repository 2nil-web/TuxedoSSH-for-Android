package org.tuxssh.core

/** Modèle des éléments d'interface décrits par les blocs JSON (voir PROTOCOL.md). */
sealed class Widget {
    abstract val meta: WidgetMeta
}

/**
 * Champs communs à tous les widgets : identifiant (pour ceux qui n'en ont pas de propre), disposition responsive et
 * gestionnaires d'événements déclarés sur le widget.
 */
data class WidgetMeta(
    val id: String? = null,
    val span: Any? = null,
    val order: Any? = null,
    val show: String? = null,
    val hide: String? = null,
    val grow: Boolean = false,
    val cssClass: String? = null,
    val on: Map<String, List<Handler>> = emptyMap(),
)

data class TextW(val text: String, val style: String, override val meta: WidgetMeta = WidgetMeta()) : Widget()
data class DividerW(override val meta: WidgetMeta = WidgetMeta()) : Widget()
data class TableW(
    val columns: List<String>,
    val rows: List<List<String>>,
    val dense: Boolean = false,
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget()
data class KvW(val items: List<Pair<String, String>>, override val meta: WidgetMeta = WidgetMeta()) : Widget()
data class ButtonW(
    val id: String,
    val label: String,
    /** Texte à envoyer tel quel ; null = envoyer la réponse JSON « click ». */
    val send: String?,
    val newline: Boolean,
    val style: String,
    /** Message de confirmation à afficher avant l'action ; null = pas de confirmation. */
    val confirm: String?,
    /** Icône affichée avant le libellé (PNG ou SVG envoyé par le serveur) ; null = aucune. */
    val icon: IconRef? = null,
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget()
data class InputW(
    val id: String,
    val label: String,
    val placeholder: String,
    val default: String,
    val secret: Boolean,
    val numeric: Boolean,
    /** `text`, `password`, `number`, `email` ou `search` (les alias secret/numeric sont résolus). */
    val kind: String = "text",
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget()
data class Option(val label: String, val value: String)
data class SelectW(
    val id: String,
    val label: String,
    val options: List<Option>,
    val default: String,
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget() {
    fun effectiveDefault(): String = default.ifEmpty { options.firstOrNull()?.value ?: "" }
}
data class CheckboxW(
    val id: String,
    val label: String,
    val default: Boolean,
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget()
/** [fraction] = null → progression indéterminée. */
data class ProgressW(
    val label: String,
    val fraction: Float?,
    val text: String,
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget()
/** Image fournie par le serveur ; seules les URI `data:` sont acceptées par défaut. */
data class ImageW(
    val src: String,
    val alt: String,
    val width: Int?,
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget()
/** Conteneur `row`, `column`, `grid` ou `tabs`. Les enfants sont aplatis au rendu. */
data class ContainerW(
    val kind: String,
    val children: List<Widget>,
    val columns: Any? = null,
    val label: String? = null,
    override val meta: WidgetMeta = WidgetMeta(),
) : Widget()
data class UnknownW(val type: String, override val meta: WidgetMeta = WidgetMeta()) : Widget()

/** Un « écran » (carte) de l'onglet interprété. */
data class Screen(
    val id: String,
    val title: String?,
    val widgets: List<Widget>,
    val icon: IconRef? = null,
    /** Documents JSON d'origine des widgets, pour `ctx.render` et les patches `mode:"update"`. */
    val docs: List<Map<String, Any?>> = emptyList(),
    val layout: LayoutSpec = LayoutSpec(),
    val theme: Theme = Theme(),
    val state: Map<String, Any?> = emptyMap(),
    val on: Map<String, List<Handler>> = emptyMap(),
    val scripts: Map<String, Any?> = emptyMap(),
)

object Fields {
    fun display(v: Any?): String? = when (v) {
        null -> null
        is String -> v
        is Boolean -> v.toString()
        is Double -> if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString()
        is Number -> v.toString()
        else -> Json.write(v)
    }

    fun str(m: Map<*, *>, key: String, def: String = ""): String = display(m[key]) ?: def
    fun strOrNull(m: Map<*, *>, key: String): String? = display(m[key])?.takeIf { it.isNotEmpty() }
    fun bool(m: Map<*, *>, key: String, def: Boolean = false): Boolean = (m[key] as? Boolean) ?: def
    fun num(m: Map<*, *>, key: String): Double? = (m[key] as? Number)?.toDouble()
}

object WidgetParser {

    /** Identifiant explicite d'un document widget (pour `mode:"update"` et `setWidget`). */
    fun docId(m: Map<*, *>): String? = (m["id"] as? String)?.takeIf { it.isNotEmpty() }

    /** Documents JSON d'un bloc : tableau `widgets`, ou le bloc lui-même s'il porte un `type`. */
    fun docsOf(block: Map<*, *>): List<Map<String, Any?>> {
        val list = block["widgets"] as? List<*>
        if (list == null) {
            return if (block.containsKey("type")) listOf(block.mapKeys { it.key.toString() }) else emptyList()
        }
        return list.mapNotNull { w ->
            (w as? Map<*, *>)?.mapKeys { it.key.toString() }
        }
    }

    fun parseAll(docs: List<Map<String, Any?>>): List<Widget> = docs.map { parse(it) }

    fun parse(m: Map<*, *>): Widget {
        val type = Fields.str(m, "type").lowercase()
        val ownsId = type !in setOf("button", "input", "select", "checkbox")
        val meta = WidgetMeta(
            id = if (ownsId) docId(m) else null,
            span = m["span"],
            order = m["order"],
            show = Fields.strOrNull(m, "show"),
            hide = Fields.strOrNull(m, "hide"),
            grow = Fields.bool(m, "grow"),
            cssClass = Fields.strOrNull(m, "class"),
            on = Handlers.parseOn(m["on"]),
        )
        return when (type) {
            "text" -> TextW(Fields.str(m, "text"), Fields.str(m, "style", "normal").lowercase(), meta)
            "divider" -> DividerW(meta)
            "table" -> {
                val cols = (m["columns"] as? List<*>)?.map { Fields.display(it) ?: "" } ?: emptyList()
                val rows = (m["rows"] as? List<*>)?.map { r ->
                    (r as? List<*>)?.map { Fields.display(it) ?: "" } ?: listOf(Fields.display(r) ?: "")
                } ?: emptyList()
                TableW(cols, rows, Fields.bool(m, "dense"), meta)
            }
            "kv" -> KvW(parseKv(m["items"]), meta)
            "button" -> {
                val label = Fields.str(m, "label")
                val id = Fields.str(m, "id", label)
                val confirmRaw = m["confirm"]
                val confirm = when (confirmRaw) {
                    null, false -> null
                    true -> "" // message par défaut : fourni par l'interface, dans la langue de l'utilisateur
                    else -> Fields.display(confirmRaw)
                }
                ButtonW(
                    id = id,
                    label = label.ifEmpty { id },
                    send = if (m.containsKey("send")) Fields.str(m, "send") else null,
                    newline = Fields.bool(m, "newline", true),
                    style = Fields.str(m, "style", "primary").lowercase(),
                    confirm = confirm,
                    icon = Icons.parse(m["icon"]),
                    meta = meta,
                )
            }
            "input" -> {
                val kind = resolveInputKind(m)
                InputW(
                    id = Fields.str(m, "id"),
                    label = Fields.str(m, "label"),
                    placeholder = Fields.str(m, "placeholder"),
                    default = Fields.str(m, "default"),
                    secret = kind == "password",
                    numeric = kind == "number",
                    kind = kind,
                    meta = meta,
                )
            }
            "select" -> SelectW(
                id = Fields.str(m, "id"),
                label = Fields.str(m, "label"),
                options = (m["options"] as? List<*>)?.mapNotNull { parseOption(it) } ?: emptyList(),
                default = Fields.str(m, "default"),
                meta = meta,
            )
            "checkbox" -> CheckboxW(Fields.str(m, "id"), Fields.str(m, "label"), Fields.bool(m, "default"), meta)
            "progress" -> {
                val f = Fields.num(m, "value") ?: Fields.num(m, "percent")?.div(100.0)
                ProgressW(
                    label = Fields.str(m, "label"),
                    fraction = f?.coerceIn(0.0, 1.0)?.toFloat(),
                    text = Fields.str(m, "text"),
                    meta = meta,
                )
            }
            "image" -> ImageW(
                src = Fields.str(m, "src"),
                alt = Fields.str(m, "alt"),
                width = Fields.num(m, "width")?.toInt()?.takeIf { it > 0 },
                meta = meta,
            )
            "row", "column", "grid", "tabs" -> ContainerW(
                kind = type,
                children = (m["children"] as? List<*>)?.mapNotNull { w ->
                    (w as? Map<*, *>)?.let { parse(it) }
                } ?: emptyList(),
                columns = m["columns"],
                label = Fields.strOrNull(m, "label"),
                meta = meta,
            )
            else -> UnknownW(type, meta)
        }
    }

    private fun resolveInputKind(m: Map<*, *>): String {
        val kind = Fields.str(m, "kind").lowercase()
        if (kind in setOf("text", "password", "number", "email", "search")) return kind
        return when {
            Fields.bool(m, "secret") -> "password"
            Fields.bool(m, "numeric") -> "number"
            else -> "text"
        }
    }

    /**
     * Applique des patches `mode:"update"` : mêmes `id` = fusion sans réordonner, ids inconnus ajoutés à la fin.
     * Une icône invalide ne remplace pas l'icône précédente.
     */
    fun updateDocs(old: List<Map<String, Any?>>, patches: List<Map<String, Any?>>): List<Map<String, Any?>> {
        val result = old.map { LinkedHashMap(it) }.toMutableList()
        val index = HashMap<String, Int>()
        old.forEachIndexed { i, d -> docId(d)?.let { index[it] = i } }
        for (patch in patches) {
            val id = docId(patch)
            val at = id?.let { index[it] }
            if (at != null) {
                val merged = LinkedHashMap(result[at])
                for ((k, v) in patch) {
                    if (k == "icon" && v != null && Icons.parse(v) == null) continue
                    merged[k] = v
                }
                result[at] = merged
            } else {
                result.add(LinkedHashMap(patch))
                if (id != null) index[id] = result.size - 1
            }
        }
        return result
    }

    /** Métadonnées d'un widget par id, conteneurs compris. */
    fun findMeta(widgets: List<Widget>, id: String): WidgetMeta? =
        Layout.all(widgets).firstOrNull { widgetId(it) == id }?.meta

    /** Widget par id, conteneurs compris. */
    fun find(widgets: List<Widget>, id: String): Widget? =
        Layout.all(widgets).firstOrNull { widgetId(it) == id }

    private fun parseOption(o: Any?): Option? = when (o) {
        null -> null
        is Map<*, *> -> {
            val value = Fields.str(o, "value", Fields.str(o, "label"))
            Option(Fields.str(o, "label", value), value)
        }
        else -> Fields.display(o)?.let { Option(it, it) }
    }

    private fun parseKv(items: Any?): List<Pair<String, String>> = when (items) {
        is Map<*, *> -> items.entries.map { (k, v) -> Pair(k.toString(), Fields.display(v) ?: "") }
        is List<*> -> items.mapNotNull { e ->
            when (e) {
                is Map<*, *> -> Pair(Fields.str(e, "k"), Fields.str(e, "v"))
                is List<*> -> Pair(Fields.display(e.getOrNull(0)) ?: "", Fields.display(e.getOrNull(1)) ?: "")
                else -> null
            }
        }
        else -> emptyList()
    }
}

/** Type du widget, tel qu'il apparaît dans le document (pour les sélecteurs de handlers). */
fun widgetType(w: Widget?): String = when (w) {
    is TextW -> "text"
    is DividerW -> "divider"
    is TableW -> "table"
    is KvW -> "kv"
    is ButtonW -> "button"
    is InputW -> "input"
    is SelectW -> "select"
    is CheckboxW -> "checkbox"
    is ProgressW -> "progress"
    is ImageW -> "image"
    is ContainerW -> w.kind
    is UnknownW -> w.type
    null -> ""
}

/** Identifiant effectif d'un widget (propre aux champs, sinon champ commun `id`). */
fun widgetId(w: Widget): String? = when (w) {
    is ButtonW -> w.id.takeIf { it.isNotEmpty() }
    is InputW -> w.id.takeIf { it.isNotEmpty() }
    is SelectW -> w.id.takeIf { it.isNotEmpty() }
    is CheckboxW -> w.id.takeIf { it.isNotEmpty() }
    else -> w.meta.id
}

/** Messages envoyés par l'application au serveur (une ligne JSON terminée par « \n »). */
object Responses {
    const val PROTOCOL = 1
    const val SPEC = "tuxedo-ui/1"
    const val ENGINE = "TuxedoSSH/2.0.0"

    fun viewportMap(v: Viewport): Map<String, Any?> = linkedMapOf(
        "width" to v.width,
        "height" to v.height,
        "breakpoint" to v.breakpoint,
    )

    fun hello(viewport: Viewport = Viewport.EMPTY): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "hello",
                "app" to "TuxedoSSH",
                "protocol" to PROTOCOL,
                "spec" to SPEC,
                "engine" to ENGINE,
                "replyFormat" to "json",
                "languages" to listOf("tuxjson"),
                "viewport" to viewportMap(viewport),
            ),
        ) + "\n"

    fun click(
        screenId: String,
        buttonId: String,
        values: Map<String, Any?>,
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
        widget: String = buttonId,
    ): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "click",
                "screen" to screenId,
                "button" to buttonId,
                "widget" to widget,
                "values" to values,
                "viewport" to viewportMap(viewport),
                "t" to time,
            ),
        ) + "\n"

    fun change(
        screenId: String,
        widgetId: String,
        value: Any?,
        values: Map<String, Any?>,
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
    ): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "change",
                "screen" to screenId,
                "widget" to widgetId,
                "value" to value,
                "values" to values,
                "viewport" to viewportMap(viewport),
                "t" to time,
            ),
        ) + "\n"

    fun custom(
        screenId: String,
        widgetId: String?,
        name: String,
        data: Any?,
        values: Map<String, Any?>,
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
    ): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "custom",
                "screen" to screenId,
                "widget" to (widgetId ?: "*"),
                "name" to name,
                "data" to data,
                "values" to values,
                "viewport" to viewportMap(viewport),
                "t" to time,
            ),
        ) + "\n"

    fun mount(
        screenId: String,
        values: Map<String, Any?> = emptyMap(),
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
    ): String = event("mount", screenId, values, viewport, time)

    fun unmount(
        screenId: String,
        values: Map<String, Any?> = emptyMap(),
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
    ): String = event("unmount", screenId, values, viewport, time)

    fun resize(
        screenId: String,
        breakpoint: String,
        values: Map<String, Any?> = emptyMap(),
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
    ): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "resize",
                "screen" to screenId,
                "value" to breakpoint,
                "values" to values,
                "viewport" to viewportMap(viewport),
                "t" to time,
            ),
        ) + "\n"

    fun error(
        screenId: String,
        message: String,
        values: Map<String, Any?> = emptyMap(),
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
    ): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "error",
                "screen" to screenId,
                "message" to message,
                "values" to values,
                "viewport" to viewportMap(viewport),
                "t" to time,
            ),
        ) + "\n"

    fun script(
        screenId: String,
        data: String,
        viewport: Viewport = Viewport.EMPTY,
        time: String = iso(),
    ): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "script",
                "screen" to screenId,
                "data" to data,
                "viewport" to viewportMap(viewport),
                "t" to time,
            ),
        ) + "\n"

    private fun event(
        name: String,
        screenId: String,
        values: Map<String, Any?>,
        viewport: Viewport,
        time: String,
    ): String = Json.write(
        linkedMapOf<String, Any?>(
            "event" to name,
            "screen" to screenId,
            "values" to values,
            "viewport" to viewportMap(viewport),
            "t" to time,
        ),
    ) + "\n"

    /** Horodatage ISO-8601 UTC, sans dépendance à `java.time` (minSdk 24). */
    fun iso(millis: Long = System.currentTimeMillis()): String {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
        f.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return f.format(java.util.Date(millis))
    }

    fun valueKey(screenId: String, widgetId: String) = "$screenId/$widgetId"

    /**
     * Valeurs courantes des champs d'un écran, conteneurs compris.
     * [stored] est la table des valeurs saisies, indexée par [valueKey] (« idEcran/idChamp »).
     */
    fun collectValues(screen: Screen, stored: Map<String, String>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (w in Layout.all(screen.widgets)) {
            when (w) {
                is InputW -> if (w.id.isNotEmpty()) out[w.id] = stored[valueKey(screen.id, w.id)] ?: w.default
                is SelectW -> if (w.id.isNotEmpty()) out[w.id] = stored[valueKey(screen.id, w.id)] ?: w.effectiveDefault()
                is CheckboxW -> if (w.id.isNotEmpty()) {
                    out[w.id] = (stored[valueKey(screen.id, w.id)] ?: w.default.toString()) == "true"
                }
                else -> {}
            }
        }
        return out
    }
}
