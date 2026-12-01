package org.tuxssh.core

/** Événement produit par [StreamParser]. */
sealed class StreamEvent {
    /** Texte de terminal ordinaire (avec d'éventuelles séquences ANSI). */
    data class Text(val text: String) : StreamEvent()

    /** Contenu d'un bloc JSON (non encore analysé). */
    data class Block(val json: String) : StreamEvent()

    /** Bloc abandonné car dépassant la taille maximale ([size] en octets UTF-8). */
    data class Overflow(val size: Int) : StreamEvent()

    /** Bloc invalide (par exemple ESC brut dans la charge utile OSC). */
    data class Invalid(val reason: String) : StreamEvent()
}

/**
 * Sépare le flux de sortie d'une session SSH en texte de terminal et en blocs JSON.
 *
 * Un bloc JSON est encadré par une séquence OSC dédiée :
 *
 *     ESC ] 7770 ; <json> BEL            (terminateur BEL, 0x07)
 *     ESC ] 7770 ; <json> ESC \          (terminateur ST)
 *
 * Tout le reste (y compris les autres séquences OSC, comme le titre de fenêtre) est rendu tel quel
 * en [StreamEvent.Text]. L'analyseur tolère un découpage quelconque du flux en morceaux.
 */
class StreamParser(private val maxPayload: Int = 1 shl 20) {

    private enum class St { NORMAL, HEAD, PAYLOAD, PAYLOAD_ESC }

    private val prefix = "\u001b]7770;"
    private var state = St.NORMAL
    private val head = StringBuilder()
    private val payload = StringBuilder()
    private val text = StringBuilder()
    /** Taille courante de la charge utile, en octets UTF-8 (le budget protocole est de 1 MiB). */
    private var payloadBytes = 0
    private var overflow = false

    fun feed(chunk: String): List<StreamEvent> {
        val out = ArrayList<StreamEvent>()
        for (c in chunk) step(c, out)
        flushText(out)
        return out
    }

    private fun step(c: Char, out: MutableList<StreamEvent>) {
        when (state) {
            St.NORMAL ->
                if (c == ESC) {
                    head.setLength(0)
                    head.append(c)
                    state = St.HEAD
                } else {
                    text.append(c)
                }

            St.HEAD -> {
                val idx = head.length
                if (idx < prefix.length && c == prefix[idx]) {
                    head.append(c)
                    if (head.length == prefix.length) {
                        head.setLength(0)
                        flushText(out)
                        payload.setLength(0)
                        payloadBytes = 0
                        overflow = false
                        state = St.PAYLOAD
                    }
                } else {
                    // Ce n'est pas notre séquence : on la restitue comme texte et on retraite ce caractère.
                    text.append(head)
                    head.setLength(0)
                    state = St.NORMAL
                    step(c, out)
                }
            }

            St.PAYLOAD ->
                when (c) {
                    BEL -> endBlock(out)
                    ESC -> state = St.PAYLOAD_ESC
                    else -> appendPayload(c)
                }

            St.PAYLOAD_ESC ->
                if (c == '\\') {
                    endBlock(out)
                } else {
                    // ESC brut dans la charge utile : on termine le bloc localement et on signale l'erreur,
                    // sans laisser l'ESC fuiter dans le JSON.
                    flushText(out)
                    out.add(StreamEvent.Invalid("raw ESC in OSC payload"))
                    payload.setLength(0)
                    payloadBytes = 0
                    overflow = false
                    state = St.NORMAL
                    step(c, out)
                }
        }
    }

    private fun appendPayload(c: Char) {
        payloadBytes += utf8Len(c)
        if (overflow) return
        if (payloadBytes > maxPayload) {
            overflow = true
            payload.setLength(0)
        } else {
            payload.append(c)
        }
    }

    private fun endBlock(out: MutableList<StreamEvent>) {
        out.add(if (overflow) StreamEvent.Overflow(payloadBytes) else StreamEvent.Block(payload.toString()))
        payload.setLength(0)
        payloadBytes = 0
        overflow = false
        state = St.NORMAL
    }

    /** Longueur UTF-8 d'un code point Java (char seul ou paire suppléante). */
    private fun utf8Len(c: Char): Int = when {
        c.code <= 0x7f -> 1
        c.code <= 0x7ff -> 2
        Character.isHighSurrogate(c) -> 2 // moitié d'une paire : le total 4 sera compté sur la low surrogate
        Character.isLowSurrogate(c) -> 2
        else -> 3
    }

    private fun flushText(out: MutableList<StreamEvent>) {
        if (text.isNotEmpty()) {
            out.add(StreamEvent.Text(text.toString()))
            text.setLength(0)
        }
    }

    private companion object {
        const val ESC = '\u001b'
        const val BEL = '\u0007'
    }
}
