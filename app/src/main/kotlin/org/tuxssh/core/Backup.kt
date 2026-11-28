package org.tuxssh.core

/**
 * Format du fichier de sauvegarde des connexions (JSON), sans dépendance Android donc testable hors téléphone :
 * `{"app":"TuxedoSSH","format":1,"profiles":[{…,"keyData":"-----BEGIN…"}],"knownHosts":{"hôte:port":"…"}}`.
 * Les anciennes sauvegardes `SshMask` restent importables.
 * `keyData` (clé privée en clair) n'est présent que si l'utilisateur a choisi d'inclure les clés.
 */
object Backup {
    const val FORMAT = 1

    class Decoded(val profiles: List<Map<String, Any?>>, val knownHosts: Map<String, String>)

    fun encode(profiles: List<Map<String, Any?>>, knownHosts: Map<String, Any?>): String =
        Json.write(
            linkedMapOf<String, Any?>(
                "app" to "TuxedoSSH",
                "format" to FORMAT,
                "profiles" to profiles,
                "knownHosts" to knownHosts,
            ),
        )

    /** @throws IllegalArgumentException si le texte n'est pas une sauvegarde TuxedoSSH lisible. */
    fun decode(text: String): Decoded {
        val root = try {
            Json.parse(text) as? Map<*, *>
        } catch (e: JsonException) {
            null
        } ?: throw IllegalArgumentException("Ce fichier n'est pas une sauvegarde TuxedoSSH")
        if (root["app"] != "TuxedoSSH" && root["app"] != "SshMask")
            throw IllegalArgumentException("Ce fichier n'est pas une sauvegarde TuxedoSSH")
        val format = (root["format"] as? Number)?.toInt() ?: 0
        if (format < 1 || format > FORMAT) {
            throw IllegalArgumentException("Format de sauvegarde non pris en charge (version $format) : mettez l'application à jour")
        }
        val profiles = (root["profiles"] as? List<*>).orEmpty().mapNotNull { e ->
            (e as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value }
        }
        val hosts = (root["knownHosts"] as? Map<*, *>).orEmpty().entries
            .mapNotNull { (k, v) -> if (v is String) k.toString() to v else null }.toMap()
        return Decoded(profiles, hosts)
    }
}
