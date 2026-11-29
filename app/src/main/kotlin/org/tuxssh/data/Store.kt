package org.tuxssh.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.tuxssh.R
import org.tuxssh.core.Backup
import org.tuxssh.core.ConnView
import org.tuxssh.core.IconStyle
import org.tuxssh.core.Json
import org.tuxssh.i18n.AppLanguage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class Profile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val user: String,
    val useKey: Boolean,
    /** Nom du fichier de clé dans le stockage privé de l'application (pas le nom d'origine). */
    val keyFile: String?,
    /** Nom d'origine du fichier importé, pour l'affichage. */
    val keyLabel: String?,
    /** Commande envoyée au shell juste après la connexion (vide = aucune). */
    val startCommand: String = "",
    /** Caractère ou emoji affiché dans l'icône ; vide = petit terminal « > _ ». */
    val icon: String = "",
    /** Indice dans IconStyle.COLORS ; -1 = couleur automatique (tirée du nom d'hôte). */
    val iconColor: Int = -1,
    /** Préférence JSON5 de cette connexion ; null = suivre le réglage général. */
    val json5: Boolean? = null,
)

data class Settings(
    /** Délai sans JSON avant bascule sur l'onglet brut, en secondes (0 = jamais). */
    val autoSwitchSeconds: Int = 10,
    /** Revenir automatiquement sur l'onglet interprété quand un bloc JSON valide arrive. */
    val returnOnJson: Boolean = true,
    /** Accepter le format JSON5 dans les blocs du serveur (désactivé par défaut). */
    val json5: Boolean = false,
    val fontSizeSp: Int = 13,
    /** Largeur (colonnes) du pseudo-terminal demandé au serveur. */
    val ptyCols: Int = 100,
    /** Présentation de la liste des connexions (liste, détails, mosaïques, icônes). */
    val viewMode: ConnView = ConnView.LIST,
    /** Langue de l'interface : "system" ou l'un des codes de org.tuxssh.i18n.AppLanguage. */
    val language: String = "system",
)

/** Persistance : profils, réglages, clés d'hôte connues et clés privées (stockage privé de l'appli). */
class Store(private val ctx: Context) {

    private val prefs = ctx.getSharedPreferences("tuxssh", Context.MODE_PRIVATE)
    private val keysDir: File get() = File(ctx.filesDir, "keys").apply { mkdirs() }

    // ---------- Profils ----------

    fun loadProfiles(): List<Profile> = try {
        (Json.parse(prefs.getString("profiles", "[]") ?: "[]") as? List<*>).orEmpty().mapNotNull { e ->
            val m = e as? Map<*, *> ?: return@mapNotNull null
            Profile(
                id = m["id"] as? String ?: return@mapNotNull null,
                name = m["name"] as? String ?: "",
                host = m["host"] as? String ?: "",
                port = (m["port"] as? Number)?.toInt() ?: 22,
                user = m["user"] as? String ?: "",
                useKey = m["useKey"] as? Boolean ?: false,
                keyFile = m["keyFile"] as? String,
                keyLabel = m["keyLabel"] as? String,
                startCommand = m["startCommand"] as? String ?: "",
                icon = IconStyle.sanitize(m["icon"] as? String ?: ""),
                iconColor = (m["iconColor"] as? Number)?.toInt() ?: -1,
                json5 = m["json5"] as? Boolean,
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun saveProfiles(list: List<Profile>) {
        val json = Json.write(
            list.map {
                linkedMapOf<String, Any?>(
                    "id" to it.id, "name" to it.name, "host" to it.host, "port" to it.port, "user" to it.user,
                    "useKey" to it.useKey, "keyFile" to it.keyFile, "keyLabel" to it.keyLabel,
                    "startCommand" to it.startCommand, "icon" to it.icon, "iconColor" to it.iconColor,
                    "json5" to it.json5,
                )
            },
        )
        prefs.edit().putString("profiles", json).apply()
    }

    // ---------- Réglages ----------

    fun loadSettings(): Settings {
        val d = Settings()
        return Settings(
            autoSwitchSeconds = prefs.getInt("autoSwitchSeconds", d.autoSwitchSeconds),
            returnOnJson = prefs.getBoolean("returnOnJson", d.returnOnJson),
            json5 = prefs.getBoolean("json5", d.json5),
            fontSizeSp = prefs.getInt("fontSizeSp", d.fontSizeSp),
            ptyCols = prefs.getInt("ptyCols", d.ptyCols),
            viewMode = ConnView.fromId(prefs.getString("viewMode", null)),
            language = AppLanguage.sanitize(prefs.getString("language", null)),
        )
    }

    fun saveSettings(s: Settings) {
        prefs.edit()
            .putInt("autoSwitchSeconds", s.autoSwitchSeconds)
            .putBoolean("returnOnJson", s.returnOnJson)
            .putBoolean("json5", s.json5)
            .putInt("fontSizeSp", s.fontSizeSp)
            .putInt("ptyCols", s.ptyCols)
            .putString("viewMode", s.viewMode.id)
            .putString("language", AppLanguage.sanitize(s.language))
            .apply()
    }

    // ---------- Clés d'hôte connues ----------

    private fun readMap(key: String): Map<String, Any?> = try {
        (Json.parse(prefs.getString(key, "{}") ?: "{}") as? Map<*, *>)
            ?.entries?.associate { it.key.toString() to it.value } ?: emptyMap()
    } catch (e: Exception) {
        emptyMap()
    }

    fun knownHost(hostPort: String): String? = readMap("known_hosts")[hostPort] as? String

    fun saveKnownHost(hostPort: String, value: String) {
        val m = LinkedHashMap(readMap("known_hosts"))
        m[hostPort] = value
        prefs.edit().putString("known_hosts", Json.write(m)).apply()
    }

    // ---------- Clés privées ----------

    /** Copie la clé choisie dans le stockage privé. @return (nom de fichier interne, nom d'origine). */
    fun importKey(uri: Uri): Pair<String, String> {
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException(ctx.getString(R.string.err_cannot_open_file))
        val buf = ByteArrayOutputStream()
        input.use {
            val tmp = ByteArray(4096)
            while (true) {
                val n = it.read(tmp)
                if (n < 0) break
                buf.write(tmp, 0, n)
                if (buf.size() > 65_536) throw IllegalArgumentException(ctx.getString(R.string.err_key_too_big))
            }
        }
        val bytes = buf.toByteArray()
        if (!String(bytes, Charsets.UTF_8).contains("PRIVATE KEY")) {
            throw IllegalArgumentException(ctx.getString(R.string.err_not_a_key))
        }
        val name = UUID.randomUUID().toString()
        File(keysDir, name).writeBytes(bytes)
        val label = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            ?: uri.lastPathSegment ?: ctx.getString(R.string.key_default_label)
        return name to label
    }

    fun readKey(name: String): CharArray {
        require(!name.contains('/') && !name.contains('\\')) { "invalid key name" }
        val f = File(keysDir, name)
        if (!f.isFile) throw IllegalArgumentException(ctx.getString(R.string.err_key_missing))
        return String(f.readBytes(), Charsets.UTF_8).toCharArray()
    }

    fun deleteKey(name: String) {
        if (name.contains('/') || name.contains('\\')) return
        File(keysDir, name).delete()
    }

    /**
     * Copie une clé privée du stockage interne sous un nouveau nom, pour qu'une connexion dupliquée ait SA clé :
     * supprimer l'une des deux connexions ne doit pas priver l'autre de la sienne.
     * @return le nom de la copie, ou null si la clé d'origine est introuvable.
     */
    fun duplicateKey(name: String): String? {
        if (name.contains('/') || name.contains('\\')) return null
        val src = File(keysDir, name)
        if (!src.isFile) return null
        val copy = UUID.randomUUID().toString()
        src.copyTo(File(keysDir, copy))
        return copy
    }

    // ---------- Sauvegarde / restauration ----------

    /**
     * Contenu du fichier de sauvegarde : connexions, empreintes d'hôtes connues et, si [includeKeys], les clés privées
     * importées (EN CLAIR dans le fichier : à protéger comme la clé elle-même).
     */
    fun exportBackup(profiles: List<Profile>, includeKeys: Boolean): String {
        val maps = profiles.map { p ->
            val m = linkedMapOf<String, Any?>(
                "id" to p.id, "name" to p.name, "host" to p.host, "port" to p.port, "user" to p.user,
                "useKey" to p.useKey, "keyLabel" to p.keyLabel, "startCommand" to p.startCommand,
                "icon" to p.icon, "iconColor" to p.iconColor, "json5" to p.json5,
            )
            if (includeKeys && p.keyFile != null) {
                try {
                    m["keyData"] = String(readKey(p.keyFile))
                } catch (e: Exception) {
                    // clé introuvable : la connexion est sauvegardée sans elle
                }
            }
            m
        }
        return Backup.encode(maps, readMap("known_hosts"))
    }

    class ImportResult(val profiles: List<Profile>, val added: Int, val skipped: Int, val keysMissing: Int)

    /**
     * Fusionne une sauvegarde avec les connexions [existing] : une connexion dont l'identifiant existe déjà est
     * ignorée (rien n'est écrasé), les autres sont ajoutées. Les clés sont recréées dans le stockage privé.
     * Les empreintes d'hôtes déjà connues ne sont pas remplacées.
     * @throws IllegalArgumentException si le texte n'est pas une sauvegarde TuxedoSSH.
     */
    fun importBackup(text: String, existing: List<Profile>): ImportResult {
        val d = Backup.decode(text)
        val ids = existing.map { it.id }.toMutableSet()
        val result = existing.toMutableList()
        var added = 0
        var skipped = 0
        var keysMissing = 0
        for (m in d.profiles) {
            val id = m["id"] as? String ?: UUID.randomUUID().toString()
            if (id in ids) { skipped++; continue }
            val keyData = m["keyData"] as? String
            var keyFile: String? = null
            if (keyData != null && keyData.contains("PRIVATE KEY")) {
                keyFile = UUID.randomUUID().toString()
                File(keysDir, keyFile).writeBytes(keyData.toByteArray(Charsets.UTF_8))
            }
            val useKey = m["useKey"] as? Boolean ?: false
            if (useKey && keyFile == null) keysMissing++
            result.add(
                Profile(
                    id = id,
                    name = m["name"] as? String ?: "",
                    host = m["host"] as? String ?: "",
                    port = (m["port"] as? Number)?.toInt() ?: 22,
                    user = m["user"] as? String ?: "",
                    useKey = useKey,
                    keyFile = keyFile,
                    keyLabel = if (keyFile != null) m["keyLabel"] as? String else null,
                    startCommand = m["startCommand"] as? String ?: "",
                    icon = IconStyle.sanitize(m["icon"] as? String ?: ""),
                    iconColor = (m["iconColor"] as? Number)?.toInt() ?: -1,
                    json5 = m["json5"] as? Boolean,
                ),
            )
            ids.add(id)
            added++
        }
        if (d.knownHosts.isNotEmpty()) {
            val known = LinkedHashMap(readMap("known_hosts"))
            for ((k, v) in d.knownHosts) if (k !in known) known[k] = v
            prefs.edit().putString("known_hosts", Json.write(known)).apply()
        }
        saveProfiles(result)
        return ImportResult(result, added, skipped, keysMissing)
    }

    fun readText(uri: Uri): String {
        val input = ctx.contentResolver.openInputStream(uri) ?: throw IllegalArgumentException(ctx.getString(R.string.err_cannot_open_file))
        return input.use {
            val bytes = it.readBytes()
            if (bytes.size > 8_000_000) throw IllegalArgumentException(ctx.getString(R.string.err_file_too_big))
            String(bytes, Charsets.UTF_8)
        }
    }

    fun writeText(uri: Uri, text: String) {
        val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: throw IllegalArgumentException(ctx.getString(R.string.err_cannot_write_file))
        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}
