package org.tuxssh.core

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
            s.startsWith("<") && s.contains("<svg", ignoreCase = true) -> rawSvg(s)
            else -> null
        }
    }

    private fun b64(kind: IconKind, payload: String): IconRef? {
        val p = payload.filterNot { it.isWhitespace() }
        if (p.isEmpty() || !p.all { it.isLetterOrDigit() && it.code < 128 || it == '+' || it == '/' || it == '=' || it == '-' || it == '_' }) {
            return null
        }
        if (kind == IconKind.PNG && !pngAllowed(p)) return null
        if (kind == IconKind.SVG && !svgPayloadAllowed(p, true)) return null
        return IconRef(kind, true, p)
    }

    private fun rawSvg(s: String): IconRef? = if (svgPayloadAllowed(s, false)) IconRef(IconKind.SVG, false, s) else null

    private fun decodeB64(payload: String): ByteArray? = try {
        val p = payload.filterNot { it.isWhitespace() }
        val s = p.replace('-', '+').replace('_', '/')
        val padded = when (s.length % 4) { 2 -> "$s=="; 3 -> "$s="; 0 -> s; else -> return null }
        val out = ArrayList<Byte>(padded.length * 3 / 4)
        var i = 0
        while (i < padded.length) {
            val c0 = b64Val(padded[i++]) ?: return null
            val c1 = b64Val(padded[i++]) ?: return null
            val c2c = padded[i++]
            val c3c = padded[i++]
            val c2 = if (c2c == '=') -1 else b64Val(c2c) ?: return null
            val c3 = if (c3c == '=') -1 else b64Val(c3c) ?: return null
            out.add(((c0 shl 2) or (c1 shr 4)).toByte())
            if (c2 >= 0) out.add((((c1 and 0x0f) shl 4) or (c2 shr 2)).toByte())
            if (c3 >= 0) out.add((((c2 and 0x03) shl 6) or c3).toByte())
        }
        out.toByteArray()
    } catch (_: Exception) { null }

    private fun b64Val(c: Char): Int? = when (c) {
        in 'A'..'Z' -> c - 'A'
        in 'a'..'z' -> c - 'a' + 26
        in '0'..'9' -> c - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> null
    }

    /** Refuse les PNG > 4 mégapixels (IHDR). */
    private fun pngAllowed(payload: String): Boolean {
        val bytes = decodeB64(payload) ?: return false
        if (bytes.size < 24) return false
        // PNG signature + IHDR chunk: width at 16..19, height at 20..23 (big-endian).
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        if (!bytes.copyOfRange(0, 8).contentEquals(sig)) return false
        val w = ((bytes[16].toInt() and 0xff) shl 24) or ((bytes[17].toInt() and 0xff) shl 16) or
            ((bytes[18].toInt() and 0xff) shl 8) or (bytes[19].toInt() and 0xff)
        val h = ((bytes[20].toInt() and 0xff) shl 24) or ((bytes[21].toInt() and 0xff) shl 16) or
            ((bytes[22].toInt() and 0xff) shl 8) or (bytes[23].toInt() and 0xff)
        if (w <= 0 || h <= 0) return false
        return w.toLong() * h.toLong() <= 4_000_000L
    }

    /** Validation SVG minimale : viewBox ou width/height, pas de script/ressources externes. */
    private fun svgPayloadAllowed(payload: String, base64: Boolean): Boolean {
        val text = if (base64) (decodeB64(payload)?.toString(Charsets.UTF_8) ?: return false) else payload
        val lower = text.lowercase()
        if (!lower.contains("<svg")) return false
        val hasSize = Regex("""\bviewbox\s*=""").containsMatchIn(lower) ||
            (Regex("""\bwidth\s*=""").containsMatchIn(lower) && Regex("""\bheight\s*=""").containsMatchIn(lower))
        if (!hasSize) return false
        val forbidden = listOf("<script", "javascript:", "onload=", "onerror=", "onclick=", "<foreignobject", "xlink:href=\"http", "href=\"http")
        if (forbidden.any { lower.contains(it) }) return false
        return true
    }
}
