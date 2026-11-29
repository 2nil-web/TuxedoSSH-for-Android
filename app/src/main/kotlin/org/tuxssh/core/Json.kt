package org.tuxssh.core

/** Erreur d'analyse JSON (position = index du caractère fautif). */
class JsonException(message: String, val position: Int) : Exception("$message (position $position)")

/**
 * Analyseur / écrivain JSON minimal, sans dépendance (donc identique sur toutes les versions d'Android
 * et testable hors Android).
 *
 * Types produits par [parse] : Map<String, Any?> (ordre conservé), List<Any?>, String, Long, Double,
 * Boolean, null. Le format JSON5 (commentaires, virgules finales, clés non citées, guillemets simples,
 * nombres hexadécimaux, NaN/Infinity…) n'est accepté que lorsque [parse] est appelé avec `json5 = true`.
 * L'écriture reste toujours du JSON strict sur une ligne.
 */
object Json {

    fun parse(text: String, json5: Boolean = false): Any? {
        val p = Parser(text, json5)
        p.skipWs()
        val v = p.readValue(0)
        p.skipWs()
        if (p.pos != text.length) throw JsonException("unexpected content after the JSON value", p.pos)
        return v
    }

    /** Sérialise en JSON compact sur UNE ligne (aucun retour à la ligne brut n'est émis). */
    fun write(value: Any?): String {
        val sb = StringBuilder()
        writeValue(sb, value)
        return sb.toString()
    }

    private fun writeValue(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> writeString(sb, v)
            is Boolean -> sb.append(if (v) "true" else "false")
            is Int -> sb.append(v)
            is Long -> sb.append(v)
            is Number -> {
                val d = v.toDouble()
                if (d.isNaN() || d.isInfinite()) {
                    sb.append("null")
                } else if (d == Math.floor(d) && Math.abs(d) < 1e15) {
                    sb.append(d.toLong())
                } else {
                    sb.append(d.toString())
                }
            }
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, x) in v) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k.toString())
                    sb.append(':')
                    writeValue(sb, x)
                }
                sb.append('}')
            }
            is List<*> -> {
                sb.append('[')
                var first = true
                for (x in v) {
                    if (!first) sb.append(',')
                    first = false
                    writeValue(sb, x)
                }
                sb.append(']')
            }
            else -> writeString(sb, v.toString())
        }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000c' -> sb.append("\\f")
                else ->
                    if (c < ' ' || c == ' ' || c == ' ') {
                        sb.append("\\u").append(String.format("%04x", c.code))
                    } else {
                        sb.append(c)
                    }
            }
        }
        sb.append('"')
    }

    private class Parser(val s: String, val json5: Boolean = false) {
        var pos = 0

        private fun hexVal(c: Char): Int = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> 10 + (c - 'a')
            in 'A'..'F' -> 10 + (c - 'A')
            else -> -1
        }

        private fun isLineTerminator(c: Char) =
            c == '\n' || c == '\r' || c == '\u2028' || c == '\u2029'

        // JSON5 reprend les espaces et terminateurs de ligne d'ECMAScript 5.1.
        private fun isJson5Space(c: Char) =
            c == '\t' || c == '\n' || c == '\u000b' || c == '\u000c' || c == '\r' ||
                c == ' ' || c == '\u00a0' || c == '\u2028' || c == '\u2029' ||
                c == '\ufeff' || Character.getType(c) == Character.SPACE_SEPARATOR.toInt()

        fun skipWs() {
            while (pos < s.length) {
                val c = s[pos]
                if (isJson5Space(c) &&
                    (json5 || c == ' ' || c == '\t' || c == '\n' || c == '\r')) { pos++; continue }
                if (json5 && (c == '\u0007' || c == '\u001b'))
                    throw JsonException("raw control character in JSON5 whitespace or comment", pos)
                if (json5 && c == '/' && pos + 1 < s.length) {
                    if (s[pos + 1] == '/') {
                        pos += 2
                        while (pos < s.length && !isLineTerminator(s[pos])) {
                            if (s[pos] == '\u0007' || s[pos] == '\u001b')
                                throw JsonException("raw control character in JSON5 comment", pos)
                            pos++
                        }
                        continue
                    }
                    if (s[pos + 1] == '*') {
                        pos += 2
                        while (pos + 1 < s.length && !(s[pos] == '*' && s[pos + 1] == '/')) {
                            if (s[pos] == '\u0007' || s[pos] == '\u001b')
                                throw JsonException("raw control character in JSON5 comment", pos)
                            pos++
                        }
                        if (pos + 1 >= s.length) throw JsonException("unterminated comment", pos)
                        pos += 2
                        continue
                    }
                }
                break
            }
        }

        fun readValue(depth: Int): Any? {
            if (depth > 64) throw JsonException("nesting too deep", pos)
            if (pos >= s.length) throw JsonException("unexpected end", pos)
            val c = s[pos]
            return when {
                c == '{' -> readObject(depth)
                c == '[' -> readArray(depth)
                c == '"' -> readString('"')
                json5 && c == '\'' -> readString('\'')
                c == 't' -> literal("true", true)
                c == 'f' -> literal("false", false)
                c == 'n' -> literal("null", null)
                json5 && c == 'I' -> literal("Infinity", Double.POSITIVE_INFINITY)
                json5 && c == 'N' -> literal("NaN", Double.NaN)
                json5 && c == '-' && s.startsWith("Infinity", pos + 1) -> {
                    pos += 9
                    Double.NEGATIVE_INFINITY
                }
                json5 && c == '+' && s.startsWith("Infinity", pos + 1) -> {
                    pos += 9
                    Double.POSITIVE_INFINITY
                }
                c == '-' || c == '+' || c in '0'..'9' || (json5 && c == '.') -> readNumber()
                else -> throw JsonException("unexpected character '$c'", pos)
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            if (!s.startsWith(word, pos)) throw JsonException("unknown value", pos)
            pos += word.length
            return value
        }

        private fun readObject(depth: Int): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++ // {
            skipWs()
            if (pos < s.length && s[pos] == '}') { pos++; return map }
            while (true) {
                skipWs()
                if (pos >= s.length) throw JsonException("string key expected", pos)
                val key = readKey()
                skipWs()
                if (pos >= s.length || s[pos] != ':') throw JsonException("':' expected", pos)
                pos++
                skipWs()
                map[key] = readValue(depth + 1)
                skipWs()
                if (pos >= s.length) throw JsonException("unexpected end inside the object", pos)
                val c = s[pos]
                if (c == ',') {
                    pos++
                    skipWs()
                    // JSON5 : {a:1,} est valide.
                    if (json5 && pos < s.length && s[pos] == '}') { pos++; return map }
                    continue
                }
                if (c == '}') { pos++; return map }
                throw JsonException("',' or '}' expected", pos)
            }
        }

        private fun isIdStartCp(cp: Int) =
            cp == 0x5F || cp == 0x24 || Character.isLetter(cp) ||
                Character.getType(cp) == Character.LETTER_NUMBER.toInt()

        private fun isIdPartCp(cp: Int) =
            isIdStartCp(cp) || Character.isDigit(cp) ||
                Character.getType(cp) in setOf(
                    Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
                    Character.CONNECTOR_PUNCTUATION.toInt()
                ) || cp == 0x200C || cp == 0x200D

        private fun isIdStart(c: Char) = isIdStartCp(c.code)
        private fun isIdPart(c: Char) = isIdPartCp(c.code)

        private fun readKey(): String {
            if (s[pos] == '"' || (json5 && s[pos] == '\'')) return readString(s[pos])
            if (!json5) throw JsonException("string key expected", pos)
            // JSON5 IdentifierName : lettre Unicode, '_' ou '$' puis lettres/chiffres/_/$.
            val start = pos
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos]
                when {
                    Character.isHighSurrogate(c) && pos + 1 < s.length &&
                        Character.isLowSurrogate(s[pos + 1]) -> {
                        val cp = Character.toCodePoint(c, s[pos + 1])
                        if (!(if (sb.isEmpty()) isIdStartCp(cp) else isIdPartCp(cp))) break
                        sb.appendCodePoint(cp)
                        pos += 2
                    }
                    (if (sb.isEmpty()) isIdStart(c) else isIdPart(c)) -> {
                        sb.append(c)
                        pos++
                    }
                    c == '\\' && pos + 5 < s.length && s[pos + 1] == 'u' -> {
                        var cp = 0
                        var ok = true
                        for (i in 0 until 4) {
                            val h = hexVal(s[pos + 2 + i])
                            if (h < 0) { ok = false; break }
                            cp = (cp shl 4) or h
                        }
                        if (!ok) throw JsonException("invalid identifier escape", start)
                        // Une paire de surrogates represente un seul caractere Unicode (hors BMP).
                        if (cp in 0xD800..0xDBFF && pos + 11 < s.length &&
                            s[pos + 6] == '\\' && s[pos + 7] == 'u') {
                            var cp2 = 0
                            var ok2 = true
                            for (i in 0 until 4) {
                                val h = hexVal(s[pos + 8 + i])
                                if (h < 0) { ok2 = false; break }
                                cp2 = (cp2 shl 4) or h
                            }
                            if (ok2 && cp2 in 0xDC00..0xDFFF) {
                                cp = Character.toCodePoint(cp.toChar(), cp2.toChar())
                                pos += 6
                            }
                        }
                        if (!(if (sb.isEmpty()) isIdStartCp(cp) else isIdPartCp(cp)))
                            throw JsonException("invalid identifier escape", start)
                        pos += 6
                        sb.appendCodePoint(cp)
                    }
                    else -> break
                }
            }
            if (sb.isEmpty()) throw JsonException("string key expected", start)
            return sb.toString()
        }

        private fun readArray(depth: Int): List<Any?> {
            val list = ArrayList<Any?>()
            pos++ // [
            skipWs()
            if (pos < s.length && s[pos] == ']') { pos++; return list }
            while (true) {
                skipWs()
                list.add(readValue(depth + 1))
                skipWs()
                if (pos >= s.length) throw JsonException("unexpected end inside the array", pos)
                val c = s[pos]
                if (c == ',') {
                    pos++
                    skipWs()
                    // JSON5 : [1,] est valide.
                    if (json5 && pos < s.length && s[pos] == ']') { pos++; return list }
                    continue
                }
                if (c == ']') { pos++; return list }
                throw JsonException("',' or ']' expected", pos)
            }
        }

        private fun readString(quote: Char = '"'): String {
            pos++ // guillemet d'ouverture
            val sb = StringBuilder()
            while (true) {
                if (pos >= s.length) throw JsonException("unterminated string", pos)
                val c = s[pos++]
                when (c) {
                    quote -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) throw JsonException("incomplete escape", pos)
                        when (val e = s[pos++]) {
                            '\n', '\r', '\u2028', '\u2029' -> {
                                // JSON5 : continuation de ligne (CRLF, LS et PS compris), rien ajouté.
                                if (!json5) throw JsonException("unknown escape '\\$e'", pos - 1)
                                if (e == '\r' && pos < s.length && s[pos] == '\n') pos++
                            }
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000c')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            '\'' -> {
                                if (!json5) throw JsonException("unknown escape '\\$e'", pos - 1)
                                sb.append('\'')
                            }
                            'v' -> {
                                if (!json5) throw JsonException("unknown escape '\\$e'", pos - 1)
                                sb.append('\u000b')
                            }
                            '0' -> {
                                if (!json5 || (pos < s.length && s[pos] in '0'..'9'))
                                    throw JsonException("invalid \\0 escape", pos - 1)
                                sb.append('\u0000')
                            }
                            'x' -> {
                                if (!json5) throw JsonException("unknown escape '\\$e'", pos - 1)
                                if (pos + 2 > s.length) throw JsonException("incomplete \\x sequence", pos)
                                val h1 = hexVal(s[pos])
                                val h2 = hexVal(s[pos + 1])
                                if (h1 < 0 || h2 < 0) throw JsonException("invalid \\x sequence", pos)
                                sb.append(((h1 shl 4) or h2).toChar())
                                pos += 2
                            }
                            'u' -> {
                                // JSON5 suit ECMAScript 5.1 : uniquement \\uXXXX (pas de \\u{...}).
                                if (pos + 4 > s.length) throw JsonException("incomplete \\u sequence", pos)
                                val code = s.substring(pos, pos + 4).toIntOrNull(16)
                                    ?: throw JsonException("invalid \\u sequence", pos)
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> {
                                // JSON5 : NonEscapeCharacter — tout caractère sauf les EscapeCharacter,
                                // les terminateurs de ligne et les caractères de contrôle du protocole.
                                if (!json5 || e in '0'..'9' || e == 'x' || e == 'u' ||
                                    e == '\u0007' || e == '\u001b' || isLineTerminator(e))
                                    throw JsonException("unknown escape '\\$e'", pos - 1)
                                sb.append(e)
                            }
                        }
                    }
                    else -> {
                        if (json5) {
                            // Le protocole interdit BEL et ESC bruts dans les blocs.
                            if (c == '\u0007' || c == '\u001b')
                                throw JsonException("raw control character in JSON5 string", pos - 1)
                        } else if (c < ' ') {
                            throw JsonException("control character in string", pos - 1)
                        }
                        sb.append(c)
                    }
                }
            }
        }

        private fun readNumber(): Any {
            val start = pos
            var isFloat = false
            if (s[pos] == '+') {
                if (!json5) throw JsonException("unexpected character '+'", pos)
                pos++
            } else if (s[pos] == '-') pos++

            if (json5 && pos + 1 < s.length && s[pos] == '0' && (s[pos + 1] == 'x' || s[pos + 1] == 'X')) {
                pos += 2
                val digitsStart = pos
                var v = 0UL
                var overflow = false
                while (pos < s.length) {
                    val h = hexVal(s[pos])
                    if (h < 0) break
                    val uh = h.toULong()
                    if (!overflow) {
                        if (v > (ULong.MAX_VALUE - uh) / 16UL) overflow = true
                        else v = v * 16UL + uh
                    }
                    pos++
                }
                if (pos == digitsStart) throw JsonException("invalid number", start)
                val negative = s[start] == '-'
                if (overflow) {
                    var d = 0.0
                    for (i in digitsStart until pos) d = d * 16.0 + hexVal(s[i])
                    return if (negative) -d else d
                }
                val limit = Long.MAX_VALUE.toULong()
                if (!negative) return if (v > limit) v.toDouble() else v.toLong()
                if (v > limit + 1UL) return -(v.toDouble())
                if (v == limit + 1UL) return Long.MIN_VALUE
                return -(v.toLong())
            }

            val intStart = pos
            while (pos < s.length && s[pos] in '0'..'9') pos++
            val intDigits = pos - intStart
            if (intDigits == 0 && !(json5 && pos < s.length && s[pos] == '.'))
                throw JsonException("invalid number", start)
            if (intDigits > 1 && s[intStart] == '0')
                throw JsonException("leading zero in number", start)
            if (pos < s.length && s[pos] == '.') {
                if (!json5 && intDigits == 0) throw JsonException("invalid number", start)
                isFloat = true
                pos++
                val fracStart = pos
                while (pos < s.length && s[pos] in '0'..'9') pos++
                // JSON5 autorise 1. mais pas . ; JSON strict exige au moins un chiffre après le point.
                if (if (json5) intDigits == 0 && pos == fracStart else pos == fracStart)
                    throw JsonException("invalid number", start)
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                val expStart = pos
                while (pos < s.length && s[pos] in '0'..'9') pos++
                if (pos == expStart) throw JsonException("invalid number", start)
            }
            val t = s.substring(start, pos)
            if (isFloat || t.contains('.') || t.contains('e') || t.contains('E')) {
                return t.toDoubleOrNull() ?: throw JsonException("invalid number", start)
            }
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: throw JsonException("invalid number", start)
        }
    }
}
