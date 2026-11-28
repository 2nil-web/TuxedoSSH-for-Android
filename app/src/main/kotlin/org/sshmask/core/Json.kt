package org.sshmask.core

/** Erreur d'analyse JSON (position = index du caractère fautif). */
class JsonException(message: String, val position: Int) : Exception("$message (position $position)")

/**
 * Analyseur / écrivain JSON minimal, sans dépendance (donc identique sur toutes les versions d'Android
 * et testable hors Android).
 *
 * Types produits par [parse] : Map<String, Any?> (ordre conservé), List<Any?>, String, Long, Double,
 * Boolean, null.
 */
object Json {

    fun parse(text: String): Any? {
        val p = Parser(text)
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

    private class Parser(val s: String) {
        var pos = 0

        fun skipWs() {
            while (pos < s.length) {
                val c = s[pos]
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++ else break
            }
        }

        fun readValue(depth: Int): Any? {
            if (depth > 64) throw JsonException("nesting too deep", pos)
            if (pos >= s.length) throw JsonException("unexpected end", pos)
            val c = s[pos]
            return when {
                c == '{' -> readObject(depth)
                c == '[' -> readArray(depth)
                c == '"' -> readString()
                c == 't' -> literal("true", true)
                c == 'f' -> literal("false", false)
                c == 'n' -> literal("null", null)
                c == '-' || c in '0'..'9' -> readNumber()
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
                if (pos >= s.length || s[pos] != '"') throw JsonException("string key expected", pos)
                val key = readString()
                skipWs()
                if (pos >= s.length || s[pos] != ':') throw JsonException("':' expected", pos)
                pos++
                skipWs()
                map[key] = readValue(depth + 1)
                skipWs()
                if (pos >= s.length) throw JsonException("unexpected end inside the object", pos)
                val c = s[pos]
                if (c == ',') { pos++; continue }
                if (c == '}') { pos++; return map }
                throw JsonException("',' or '}' expected", pos)
            }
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
                if (c == ',') { pos++; continue }
                if (c == ']') { pos++; return list }
                throw JsonException("',' or ']' expected", pos)
            }
        }

        private fun readString(): String {
            pos++ // "
            val sb = StringBuilder()
            while (true) {
                if (pos >= s.length) throw JsonException("unterminated string", pos)
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) throw JsonException("incomplete escape", pos)
                        when (val e = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000c')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) throw JsonException("incomplete \\u sequence", pos)
                                val code = s.substring(pos, pos + 4).toIntOrNull(16)
                                    ?: throw JsonException("invalid \\u sequence", pos)
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw JsonException("unknown escape '\\$e'", pos - 1)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun readNumber(): Any {
            val start = pos
            while (pos < s.length && s[pos] in "+-0123456789.eE") pos++
            val t = s.substring(start, pos)
            if (t.any { it == '.' || it == 'e' || it == 'E' }) {
                return t.toDoubleOrNull() ?: throw JsonException("invalid number", start)
            }
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: throw JsonException("invalid number", start)
        }
    }
}
