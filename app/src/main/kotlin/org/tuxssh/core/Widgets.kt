package org.tuxssh.core

/** Modèle des éléments d'interface décrits par les blocs JSON (voir PROTOCOL.md). */
sealed class Widget

data class TextW(val text: String, val style: String) : Widget()
data object DividerW : Widget()
data class TableW(val columns: List<String>, val rows: List<List<String>>) : Widget()
data class KvW(val items: List<Pair<String, String>>) : Widget()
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
) : Widget()
data class InputW(
    val id: String,
    val label: String,
    val placeholder: String,
    val default: String,
    val secret: Boolean,
    val numeric: Boolean,
) : Widget()
data class Option(val label: String, val value: String)
data class SelectW(val id: String, val label: String, val options: List<Option>, val default: String) : Widget() {
    fun effectiveDefault(): String = default.ifEmpty { options.firstOrNull()?.value ?: "" }
}
data class CheckboxW(val id: String, val label: String, val default: Boolean) : Widget()
/** [fraction] = null → progression indéterminée. */
data class ProgressW(val label: String, val fraction: Float?, val text: String) : Widget()
data class UnknownW(val type: String) : Widget()

/** Un « écran » (carte) de l'onglet interprété. */
data class Screen(val id: String, val title: String?, val widgets: List<Widget>, val icon: IconRef? = null)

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
    fun bool(m: Map<*, *>, key: String, def: Boolean = false): Boolean = (m[key] as? Boolean) ?: def
    fun num(m: Map<*, *>, key: String): Double? = (m[key] as? Number)?.toDouble()
}

object WidgetParser {

    /** Widgets d'un bloc : tableau « widgets », ou le bloc lui-même s'il porte un « type ». */
    fun widgetsOf(block: Map<*, *>): List<Widget> {
        val list = block["widgets"] as? List<*>
        if (list == null) {
            return if (block.containsKey("type")) listOf(parse(block)) else emptyList()
        }
        return list.map { w -> (w as? Map<*, *>)?.let { parse(it) } ?: UnknownW("?") }
    }

    fun parse(m: Map<*, *>): Widget {
        val type = Fields.str(m, "type").lowercase()
        return when (type) {
            "text" -> TextW(Fields.str(m, "text"), Fields.str(m, "style", "normal").lowercase())
            "divider" -> DividerW
            "table" -> {
                val cols = (m["columns"] as? List<*>)?.map { Fields.display(it) ?: "" } ?: emptyList()
                val rows = (m["rows"] as? List<*>)?.map { r ->
                    (r as? List<*>)?.map { Fields.display(it) ?: "" } ?: listOf(Fields.display(r) ?: "")
                } ?: emptyList()
                TableW(cols, rows)
            }
            "kv" -> KvW(parseKv(m["items"]))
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
                )
            }
            "input" -> InputW(
                id = Fields.str(m, "id"),
                label = Fields.str(m, "label"),
                placeholder = Fields.str(m, "placeholder"),
                default = Fields.str(m, "default"),
                secret = Fields.bool(m, "secret"),
                numeric = Fields.bool(m, "numeric"),
            )
            "select" -> SelectW(
                id = Fields.str(m, "id"),
                label = Fields.str(m, "label"),
                options = (m["options"] as? List<*>)?.mapNotNull { parseOption(it) } ?: emptyList(),
                default = Fields.str(m, "default"),
            )
            "checkbox" -> CheckboxW(Fields.str(m, "id"), Fields.str(m, "label"), Fields.bool(m, "default"))
            "progress" -> {
                val f = Fields.num(m, "value") ?: Fields.num(m, "percent")?.div(100.0)
                ProgressW(
                    label = Fields.str(m, "label"),
                    fraction = f?.coerceIn(0.0, 1.0)?.toFloat(),
                    text = Fields.str(m, "text"),
                )
            }
            else -> UnknownW(type)
        }
    }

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

/** Messages envoyés par l'application au serveur (une ligne JSON terminée par « \n »). */
object Responses {
    const val PROTOCOL = 1

    fun hello(): String =
        Json.write(linkedMapOf<String, Any?>("event" to "hello", "app" to "TuxedoSSH", "protocol" to PROTOCOL)) + "\n"

    fun click(screenId: String, buttonId: String, values: Map<String, Any?>): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "event" to "click",
                "screen" to screenId,
                "button" to buttonId,
                "values" to values,
            ),
        ) + "\n"

    fun valueKey(screenId: String, widgetId: String) = "$screenId/$widgetId"

    /**
     * Valeurs courantes des champs d'un écran.
     *
     * [stored] est la table des valeurs saisies, indexée par [valueKey] (« idEcran/idChamp »), exactement
     * telle que l'interface la remplit : la clé est composée ICI et nulle part ailleurs à la lecture
     * (une première version laissait l'appelant la recomposer, ce qui ne retrouvait jamais la saisie).
     * Un champ absent de la table prend sa valeur par défaut.
     */
    fun collectValues(screen: Screen, stored: Map<String, String>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (w in screen.widgets) {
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
