package org.sshmask.core

enum class IconKind { PNG, SVG }

/**
 * Icône envoyée par le serveur (champ `icon` d'un bouton ou d'un écran). [data] est soit du base64 ([base64] = true),
 * soit le texte SVG brut. Le décodage de l'image elle-même est fait par l'interface (Android).
 */
data class IconRef(val kind: IconKind, val base64: Boolean, val data: String)

object Icons {
    /** Taille maximale d'une icône, en caractères (base64 compris) ; un bloc entier est limité à 1 Mo. */
    const val MAX_CHARS = 200_000

    private const val PNG_PREFIX = "data:image/png;base64,"
    private const val SVG_B64_PREFIX = "data:image/svg+xml;base64,"

    /**
     * Formes acceptées : `data:image/png;base64,…`, `data:image/svg+xml;base64,…`, ou le texte SVG brut (`<svg …>`).
     * Toute autre valeur (ou une icône trop grosse, vide, de type inconnu) donne null : l'élément reste affiché, sans icône.
     */
    fun parse(v: Any?): IconRef? {
        val s = (v as? String)?.trim() ?: return null
        if (s.isEmpty() || s.length > MAX_CHARS) return null
        return when {
            s.startsWith(PNG_PREFIX, ignoreCase = true) -> b64(IconKind.PNG, s.substring(PNG_PREFIX.length))
            s.startsWith(SVG_B64_PREFIX, ignoreCase = true) -> b64(IconKind.SVG, s.substring(SVG_B64_PREFIX.length))
            s.startsWith("<") && s.contains("<svg", ignoreCase = true) -> IconRef(IconKind.SVG, false, s)
            else -> null
        }
    }

    private fun b64(kind: IconKind, payload: String): IconRef? {
        val p = payload.filterNot { it.isWhitespace() }
        if (p.isEmpty() || !p.all { it.isLetterOrDigit() && it.code < 128 || it == '+' || it == '/' || it == '=' || it == '-' || it == '_' }) {
            return null
        }
        return IconRef(kind, true, p)
    }
}
