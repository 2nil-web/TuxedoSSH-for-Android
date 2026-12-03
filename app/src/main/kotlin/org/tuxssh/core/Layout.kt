package org.tuxssh.core

/** Points de rupture du protocole, du plus étroit au plus large. */
val BREAKPOINTS = listOf("xs", "sm", "md", "lg", "xl")

/** Point de rupture correspondant à une largeur en dp (ou pixels CSS). */
fun breakpointOf(width: Int): String = when {
    width < 480 -> "xs"
    width < 768 -> "sm"
    width < 1024 -> "md"
    width < 1280 -> "lg"
    else -> "xl"
}

/** Indice d'un point de rupture ; un nom inconnu vaut « xs ». */
fun breakpointIndex(name: String?): Int {
    val i = BREAKPOINTS.indexOf(name?.lowercase() ?: "xs")
    return if (i < 0) 0 else i
}

/**
 * Zone disponible annoncée dans `hello` et dans les événements. [breakpoint] est dérivé de [width] mais reste
 * stocké pour que le moteur puisse détecter un franchissement (événement `resize`).
 */
data class Viewport(
    val width: Int = 0,
    val height: Int = 0,
    val breakpoint: String = breakpointOf(width),
) {
    companion object {
        val EMPTY = Viewport()
    }
}

/**
 * Description de disposition d'un écran (champ `layout`). Les valeurs numériques ou textuelles peuvent être une
 * carte par point de rupture, par exemple `{"xs":1,"md":2}` ; [Layout] résout la valeur courante.
 */
data class LayoutSpec(
    val type: String = "flow",
    val columns: Any? = null,
    val gap: Any? = "sm",
    val align: String? = null,
    val density: String? = null,
    val scroll: String? = "auto",
) {
    fun columnsAt(bp: String): Int = Layout.number(columns, bp)?.toInt()?.coerceIn(1, 64) ?: 1
    fun gapAt(bp: String): String = Layout.token(gap, bp, "sm")
}

/** Jetons de thème stockés par le cœur ; l'interface en applique ce qu'elle peut. */
data class Theme(
    val accent: String? = null,
    val radius: String? = null,
    val spacing: Any? = null,
    val density: String? = null,
)

fun parseLayout(value: Any?): LayoutSpec {
    val m = value as? Map<*, *> ?: return LayoutSpec()
    return LayoutSpec(
        type = Fields.str(m, "type", "flow").lowercase(),
        columns = m["columns"],
        gap = m["gap"] ?: "sm",
        align = Fields.strOrNull(m, "align"),
        density = Fields.strOrNull(m, "density"),
        scroll = Fields.strOrNull(m, "scroll") ?: "auto",
    )
}

fun parseTheme(value: Any?): Theme {
    val m = value as? Map<*, *> ?: return Theme()
    return Theme(
        accent = Fields.strOrNull(m, "accent"),
        radius = Fields.strOrNull(m, "radius"),
        spacing = m["spacing"],
        density = Fields.strOrNull(m, "density"),
    )
}

/**
 * Résolution des valeurs responsives, ordre et visibilité des widgets, aplatissement des conteneurs.
 *
 * Aucune dépendance Android : cette partie est testable avec `tools/CoreSelfTest.kt`.
 */
object Layout {

    /** Valeur numérique résolue pour [bp] (nombre, chaîne numérique ou carte par point de rupture). */
    fun number(value: Any?, bp: String): Double? = when (value) {
        null -> null
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        is Map<*, *> -> {
            val chosen = choose(value, bp)
            when (chosen) {
                null -> null
                is Number -> chosen.toDouble()
                is String -> chosen.trim().toDoubleOrNull()
                else -> null
            }
        }
        else -> null
    }

    /** Valeur textuelle résolue pour [bp] (par exemple `gap: "md"`). */
    fun token(value: Any?, bp: String, def: String): String {
        val chosen = if (value is Map<*, *>) choose(value, bp) else value
        return Fields.display(chosen)?.takeIf { it.isNotEmpty() } ?: def
    }

    /**
     * Choisit la valeur d'une carte par point de rupture : le point courant s'il existe, sinon le plus proche en
     * dessous, puis le plus petit au-dessus. Les clés inconnues sont ignorées.
     */
    fun choose(map: Map<*, *>, bp: String): Any? {
        val wanted = breakpointIndex(bp)
        for (i in wanted downTo 0) if (map.containsKey(BREAKPOINTS[i])) return map[BREAKPOINTS[i]]
        for (i in wanted + 1 until BREAKPOINTS.size) if (map.containsKey(BREAKPOINTS[i])) return map[BREAKPOINTS[i]]
        return null
    }

    /** `show` = point minimum, `hide` = point maximum. */
    fun visible(meta: WidgetMeta, bp: String): Boolean {
        val here = breakpointIndex(bp)
        val show = meta.show?.takeIf { it.isNotEmpty() }?.let { breakpointIndex(it) }
        val hide = meta.hide?.takeIf { it.isNotEmpty() }?.let { breakpointIndex(it) }
        if (show != null && here < show) return false
        if (hide != null && here > hide) return false
        return true
    }

    fun order(meta: WidgetMeta, bp: String): Double = number(meta.order, bp) ?: 0.0

    fun span(meta: WidgetMeta, bp: String): Int = (number(meta.span, bp)?.toInt() ?: 1).coerceAtLeast(1)

    /**
     * Aplatit récursivement les conteneurs, filtre `show`/`hide` et trie par `order` à chaque niveau.
     * `tabs` ne conserve que le premier enfant visible (l'indice d'onglet est géré par l'interface).
     */
    fun flatten(widgets: List<Widget>, bp: String): List<Widget> {
        val sorted = widgets
            .filter { visible(it.meta, bp) }
            .sortedBy { order(it.meta, bp) }
        val out = ArrayList<Widget>()
        for (w in sorted) {
            if (w is ContainerW) {
                val children = flatten(w.children, bp)
                when (w.kind) {
                    "tabs" -> children.firstOrNull()?.let { out.add(it) }
                    else -> out.addAll(children)
                }
            } else {
                out.add(w)
            }
        }
        return out
    }

    /** Tous les widgets, conteneurs compris, sans filtrage ni tri (valeurs, handlers). */
    fun all(widgets: List<Widget>): List<Widget> {
        val out = ArrayList<Widget>()
        for (w in widgets) {
            out.add(w)
            if (w is ContainerW) out.addAll(all(w.children))
        }
        return out
    }
}
