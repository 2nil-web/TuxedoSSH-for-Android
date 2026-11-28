package org.sshmask.core

/**
 * Détecte, sans la déchiffrer, si une clé privée est protégée par une phrase secrète.
 * Sert à ne poser la question de la phrase secrète que lorsqu'elle est utile.
 *
 * Formats reconnus :
 *  - OpenSSH (« BEGIN OPENSSH PRIVATE KEY ») : le nom du chiffrement est lu dans l'en-tête binaire ;
 *    « none » = clé non protégée ;
 *  - PEM classique (« BEGIN RSA/EC/DSA PRIVATE KEY ») : protégée si l'en-tête « Proc-Type: 4,ENCRYPTED » existe ;
 *  - PKCS#8 : « BEGIN ENCRYPTED PRIVATE KEY » = protégée ; « BEGIN PRIVATE KEY » = non protégée.
 *
 * En cas de doute (format illisible), renvoie true : mieux vaut poser une question de trop que laisser
 * échouer l'authentification sans explication.
 */
object KeyFormat {

    private const val OPENSSH_BEGIN = "-----BEGIN OPENSSH PRIVATE KEY-----"
    private const val OPENSSH_END = "-----END OPENSSH PRIVATE KEY-----"
    private const val MAGIC = "openssh-key-v1"
    private val PROC_TYPE = Regex("""(?im)^\s*Proc-Type:\s*4\s*,\s*ENCRYPTED""")

    fun isEncrypted(pem: String): Boolean {
        if (pem.contains("-----BEGIN ENCRYPTED PRIVATE KEY-----")) return true
        if (PROC_TYPE.containsMatchIn(pem)) return true
        if (pem.contains(OPENSSH_BEGIN)) return openSshIsEncrypted(pem)
        // PEM / PKCS#8 en clair
        return !pem.contains("PRIVATE KEY-----")
    }

    private fun openSshIsEncrypted(pem: String): Boolean {
        val start = pem.indexOf(OPENSSH_BEGIN) + OPENSSH_BEGIN.length
        val end = pem.indexOf(OPENSSH_END, start).let { if (it < 0) pem.length else it }
        val body = pem.substring(start, end).filter { !it.isWhitespace() }
        val b = decodeBase64Prefix(body, 96) // 72 octets : largement assez pour « magie + nom du chiffrement »

        // « openssh-key-v1 » + octet nul
        if (b.size < MAGIC.length + 1 + 4) return true
        for (i in MAGIC.indices) if (b[i].toInt() != MAGIC[i].code) return true
        if (b[MAGIC.length].toInt() != 0) return true

        // chaîne SSH : longueur (4 octets, grand-boutiste) puis octets
        var p = MAGIC.length + 1
        val len = ((b[p].toInt() and 0xFF) shl 24) or ((b[p + 1].toInt() and 0xFF) shl 16) or
            ((b[p + 2].toInt() and 0xFF) shl 8) or (b[p + 3].toInt() and 0xFF)
        p += 4
        if (len < 0 || len > 64 || p + len > b.size) return true
        val cipher = String(b, p, len, Charsets.US_ASCII)
        return cipher != "none"
    }

    /** Décodage Base64 standard des [maxChars] premiers caractères (arrondis à un multiple de 4). */
    private fun decodeBase64Prefix(s: String, maxChars: Int): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val text = s.take(maxChars - maxChars % 4)
        val out = java.io.ByteArrayOutputStream()
        var acc = 0
        var bits = 0
        for (c in text) {
            if (c == '=') break
            val v = alphabet.indexOf(c)
            if (v < 0) break
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((acc shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}
