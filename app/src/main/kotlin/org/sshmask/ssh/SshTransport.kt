package org.sshmask.ssh

import com.trilead.ssh2.Connection
import com.trilead.ssh2.InteractiveCallback
import com.trilead.ssh2.ServerHostKeyVerifier
import com.trilead.ssh2.Session
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream

/** Échec d'authentification ; [kind] est traduit en message par l'application (le transport n'a pas accès aux ressources). */
class AuthException(val kind: Kind) : Exception(kind.name) {
    enum class Kind { HOST_KEY_REJECTED, SERVER_REFUSED, NO_KEY }
}

/**
 * Seul fichier qui dépend de la bibliothèque SSH (ConnectBot sshlib, org.connectbot:sshlib).
 * Toutes les opérations sont bloquantes : à appeler hors du fil principal.
 */
class SshTransport(
    private val host: String,
    private val port: Int,
    private val user: String,
    /** Clé privée au format PEM/OpenSSH ; null = authentification par mot de passe. */
    private val keyPem: CharArray?,
    /** Mot de passe, ou phrase secrète de la clé (peut être vide). */
    private val secret: String,
    private val cols: Int,
    private val rows: Int,
    /** Appelé pour valider la clé d'hôte ; doit renvoyer true pour continuer. Peut bloquer. */
    private val verifyHostKey: (host: String, port: Int, algorithm: String, key: ByteArray) -> Boolean,
) {
    @Volatile private var conn: Connection? = null
    @Volatile private var session: Session? = null
    private var reader: InputStreamReader? = null
    private var out: OutputStream? = null
    private val writeLock = Any()

    fun open() {
        val c = Connection(host, port)
        conn = c
        var rejected = false
        try {
            c.connect(
                ServerHostKeyVerifier { h, p, algorithm, key ->
                    val ok = verifyHostKey(h, p, algorithm, key)
                    if (!ok) rejected = true
                    ok
                },
                15_000, // délai de connexion TCP (ms)
                20_000, // délai de l'échange de clés (ms)
            )
        } catch (e: IOException) {
            if (rejected) throw AuthException(AuthException.Kind.HOST_KEY_REJECTED)
            throw e
        }

        val authenticated = if (keyPem != null) {
            c.authenticateWithPublicKey(user, keyPem, secret.ifEmpty { null })
        } else {
            authenticateWithPassword(c)
        }
        if (!authenticated) throw AuthException(AuthException.Kind.SERVER_REFUSED)

        val s = c.openSession()
        session = s
        s.requestPTY("xterm-256color", cols, rows, 0, 0, null)
        s.startShell()
        out = s.stdin
        reader = InputStreamReader(s.stdout, Charsets.UTF_8)
    }

    private fun authenticateWithPassword(c: Connection): Boolean {
        if (c.isAuthMethodAvailable(user, "password") && c.authenticateWithPassword(user, secret)) return true
        if (c.isAuthMethodAvailable(user, "keyboard-interactive")) {
            return c.authenticateWithKeyboardInteractive(
                user,
                object : InteractiveCallback {
                    override fun replyToChallenge(
                        name: String?,
                        instruction: String?,
                        numPrompts: Int,
                        prompt: Array<out String>?,
                        echo: BooleanArray?,
                    ): Array<String> = Array(numPrompts) { secret }
                },
            )
        }
        return false
    }

    /** Lit des caractères (UTF-8) ; renvoie -1 à la fin de la session. */
    fun read(buf: CharArray): Int = reader?.read(buf) ?: -1

    fun write(text: String) {
        val o = out ?: return
        synchronized(writeLock) {
            o.write(text.toByteArray(Charsets.UTF_8))
            o.flush()
        }
    }

    /** Message « ignore » SSH pour que les routeurs/NAT ne coupent pas une session inactive. */
    fun keepAlive() {
        val c = conn ?: return
        try {
            c.javaClass.getMethod("sendIgnorePacket").invoke(c)
        } catch (e: Throwable) {
            // sans importance : la méthode peut ne pas exister dans cette version de la bibliothèque
        }
    }

    fun close() {
        try { session?.close() } catch (e: Throwable) { /* ignoré */ }
        try { conn?.close() } catch (e: Throwable) { /* ignoré */ }
    }
}
