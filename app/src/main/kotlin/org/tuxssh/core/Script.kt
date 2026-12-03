package org.tuxssh.core

/** Un gestionnaire d'événement déclaré dans un objet `on` (widget ou document). */
data class Handler(
    val match: String = "*",
    val lang: String = "js",
    val code: Any? = null,
    val call: String? = null,
    val timeout: Int? = null,
    val permissions: List<String> = emptyList(),
) {
    companion object {
        fun parse(value: Any?): List<Handler> = when (value) {
            null -> emptyList()
            is List<*> -> value.flatMap { parse(it) }
            is Map<*, *> -> listOf(
                Handler(
                    match = Fields.str(value, "match", "*").ifEmpty { "*" },
                    lang = Fields.str(value, "lang", "js").ifEmpty { "js" }.lowercase(),
                    code = value["code"],
                    call = (value["call"] as? String)?.takeIf { it.isNotEmpty() },
                    timeout = Fields.num(value, "timeout")?.toInt(),
                    permissions = (value["permissions"] as? List<*>)?.mapNotNull { Fields.display(it) } ?: emptyList(),
                ),
            )
            else -> emptyList()
        }
    }
}

object Handlers {
    /** Transforme un objet `on` en carte événement → gestionnaires, dans l'ordre de déclaration. */
    fun parseOn(value: Any?): Map<String, List<Handler>> {
        val map = value as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, List<Handler>>()
        for ((k, v) in map) {
            val event = k?.toString()?.takeIf { it.isNotEmpty() } ?: continue
            val handlers = Handler.parse(v)
            if (handlers.isNotEmpty()) out[event] = handlers
        }
        return out
    }
}

/**
 * Interpolation `{{state.x}}`, `{{values.x}}`, `{{event.x}}` et petites expressions numériques.
 *
 * Le moteur ne supporte volontairement ni JavaScript ni Python : seules les expressions listées dans le plan
 * (`+ - * /`, parenthèses, chemins et littéraux JSON) sont évaluées, sans accès ambiant.
 */
object Interpolation {

    fun display(value: Any?): String = when (value) {
        null -> ""
        is String -> value
        is Boolean -> value.toString()
        is Double -> if (value == Math.floor(value) && Math.abs(value) < 1e15) value.toLong().toString() else value.toString()
        is Number -> value.toString()
        else -> Json.write(value)
    }

    /** Remplace les `{{…}}` d'une chaîne ; une expression invalide est laissée telle quelle. */
    fun substitute(
        text: String,
        state: Map<String, Any?>,
        values: Map<String, Any?> = emptyMap(),
        event: Map<String, Any?> = emptyMap(),
    ): String {
        if (!text.contains("{{")) return text
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val start = text.indexOf("{{", i)
            if (start < 0) {
                sb.append(text, i, text.length)
                break
            }
            sb.append(text, i, start)
            val end = text.indexOf("}}", start + 2)
            if (end < 0) {
                sb.append(text, start, text.length)
                break
            }
            val expr = text.substring(start + 2, end).trim()
            val result = try {
                Expr.eval(expr, state, values, event)
            } catch (e: Exception) {
                null
            }
            if (result == null) sb.append(text, start, end + 2) else sb.append(display(result))
            i = end + 2
        }
        return sb.toString()
    }

    /**
     * Évalue récursivement une valeur d'action. Une chaîne réduite à un seul `{{…}}` renvoie la valeur typée
     * (nombre, booléen…), sinon les placeholders sont remplacés dans le texte.
     */
    fun eval(
        value: Any?,
        state: Map<String, Any?>,
        values: Map<String, Any?> = emptyMap(),
        event: Map<String, Any?> = emptyMap(),
    ): Any? = when (value) {
        is String -> {
            val t = value.trim()
            if (t.startsWith("{{") && t.endsWith("}}") && t.indexOf("}}") == t.length - 2) {
                try {
                    Expr.eval(t.substring(2, t.length - 2).trim(), state, values, event)
                } catch (e: Exception) {
                    value
                }
            } else {
                substitute(value, state, values, event)
            }
        }
        is Map<*, *> -> {
            val out = LinkedHashMap<String, Any?>()
            for ((k, v) in value) out[k.toString()] = eval(v, state, values, event)
            out
        }
        is List<*> -> value.map { eval(it, state, values, event) }
        else -> value
    }
}

/** Analyseur d'expressions minimal (aucune exécution de code arbitraire). */
object Expr {

    fun eval(src: String, state: Map<String, Any?>, values: Map<String, Any?>, event: Map<String, Any?>): Any? =
        Parser(src, state, values, event).parse()

    private class Parser(
        private val s: String,
        private val state: Map<String, Any?>,
        private val values: Map<String, Any?>,
        private val event: Map<String, Any?>,
    ) {
        private var pos = 0

        fun parse(): Any? {
            val v = add()
            ws()
            if (pos != s.length) throw IllegalArgumentException("unexpected '${s[pos]}'")
            return v
        }

        private fun ws() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun add(): Any? {
            var left = mul()
            while (true) {
                ws()
                val c = if (pos < s.length) s[pos] else return left
                if (c != '+' && c != '-') return left
                pos++
                val right = mul()
                left = if (c == '+') plus(left, right) else num(left) - num(right)
            }
        }

        private fun mul(): Any? {
            var left = unary()
            while (true) {
                ws()
                val c = if (pos < s.length) s[pos] else return left
                if (c != '*' && c != '/') return left
                pos++
                val right = unary()
                left = if (c == '*') num(left) * num(right) else {
                    val d = num(right)
                    if (d == 0.0) Double.NaN else num(left) / d
                }
            }
        }

        private fun unary(): Any? {
            ws()
            if (pos < s.length && (s[pos] == '-' || s[pos] == '+')) {
                val neg = s[pos] == '-'
                pos++
                val v = unary()
                return if (neg) -num(v) else num(v)
            }
            return primary()
        }

        private fun primary(): Any? {
            ws()
            if (pos >= s.length) throw IllegalArgumentException("unexpected end")
            val c = s[pos]
            if (c == '(') {
                pos++
                val v = add()
                ws()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("')' expected")
                pos++
                return v
            }
            if (c == '"' || c == '\'') return string(c)
            if (c.isDigit() || (c == '.' && pos + 1 < s.length && s[pos + 1].isDigit())) return number()
            val start = pos
            while (pos < s.length && (s[pos].isLetterOrDigit() || s[pos] == '_' || s[pos] == '$' || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("value expected")
            val word = s.substring(start, pos)
            return when (word) {
                "true" -> true
                "false" -> false
                "null" -> null
                else -> path(word)
            }
        }

        private fun string(quote: Char): String {
            pos++
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                if (c == quote) return sb.toString()
                if (c == '\\' && pos < s.length) {
                    when (val e = s[pos++]) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        else -> sb.append(e)
                    }
                } else {
                    sb.append(c)
                }
            }
            throw IllegalArgumentException("unterminated string")
        }

        private fun number(): Any {
            val start = pos
            while (pos < s.length && s[pos].isDigit()) pos++
            if (pos < s.length && s[pos] == '.') {
                pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            val text = s.substring(start, pos)
            return text.toLongOrNull() ?: text.toDoubleOrNull() ?: throw IllegalArgumentException("invalid number")
        }

        private fun path(word: String): Any? {
            val parts = word.split('.')
            val root: Map<*, *> = when (parts.first()) {
                "state" -> state
                "values" -> values
                "event" -> event
                else -> return null
            }
            var current: Any? = root
            for (p in parts.drop(1)) {
                current = (current as? Map<*, *>)?.get(p) ?: return null
            }
            return current
        }

        private fun plus(a: Any?, b: Any?): Any =
            if (a is String || b is String) Interpolation.display(a) + Interpolation.display(b) else num(a) + num(b)

        private fun num(v: Any?): Double = when (v) {
            is Number -> v.toDouble()
            is String -> v.trim().toDoubleOrNull() ?: 0.0
            is Boolean -> if (v) 1.0 else 0.0
            else -> 0.0
        }
    }
}

/** Contexte fourni à l'hôte `tuxjson`. Les actions sont exécutées par [TuxJson], jamais du code arbitraire. */
interface ScriptHost {
    val state: MutableMap<String, Any?>
    val values: Map<String, Any?>
    val event: Map<String, Any?>
    val scripts: Map<String, Any?>
    val json5: Boolean

    fun screenId(): String
    fun widgetId(): String?
    fun setWidget(id: String, patch: Map<String, Any?>)
    fun update(screenId: String, patch: Map<String, Any?>)
    fun render(ids: List<String>)
    fun emit(name: String, data: Any?)
    fun send(text: String, newline: Boolean)
    fun log(level: String, message: String)
    fun error(message: String)
    fun script(data: String)
    fun applyReturn(value: Any?)
}

class ScriptOutcome(var prevented: Boolean = false, var stopped: Boolean = false)

/**
 * Hôte du langage `tuxjson` : le champ `code` (objet ou chaîne JSON) décrit des actions déclaratives.
 * Aucun JavaScript, Python ni shell n'est exécuté ; un handler d'un autre langage est ignoré avec diagnostic.
 */
object TuxJson {

    fun run(code: Any?, host: ScriptHost): ScriptOutcome {
        val actions = actionsOf(code, host.json5)
        if (actions == null) {
            if (code != null) host.error("tuxjson: code must be a JSON object")
            return ScriptOutcome()
        }
        return execute(actions, host, 0)
    }

    /** Résout un nom `scripts["tuxjson"][name]` (objet ou chaîne JSON). */
    fun call(scripts: Map<String, Any?>, name: String, json5: Boolean): Any? {
        val table = when (val t = scripts["tuxjson"]) {
            is Map<*, *> -> t
            is String -> try {
                Json.parse(t, json5) as? Map<*, *>
            } catch (e: JsonException) {
                null
            }
            else -> null
        } ?: return null
        val raw = table[name] ?: return null
        if (raw is String) {
            val t = raw.trim()
            if (t.startsWith("{") || t.startsWith("[")) {
                return try {
                    Json.parse(t, json5)
                } catch (e: JsonException) {
                    raw
                }
            }
        }
        return raw
    }

    private fun actionsOf(code: Any?, json5: Boolean): Map<*, *>? = when (code) {
        is Map<*, *> -> code
        is String -> try {
            Json.parse(code, json5) as? Map<*, *>
        } catch (e: JsonException) {
            null
        }
        else -> null
    }

    private fun execute(actions: Map<*, *>, host: ScriptHost, depth: Int): ScriptOutcome {
        val out = ScriptOutcome()
        if (depth > 16) {
            host.error("tuxjson: call depth exceeded")
            return out
        }
        for ((rawKey, rawValue) in actions) {
            val key = rawKey.toString()
            when (key) {
                "state" -> {
                    val m = value(rawValue, host) as? Map<*, *>
                    if (m == null) {
                        host.error("tuxjson: state must be an object")
                    } else {
                        for ((k, v) in m) host.state[k.toString()] = v
                    }
                }
                "setWidget" -> {
                    val m = value(rawValue, host) as? Map<*, *>
                    if (m == null) {
                        host.error("tuxjson: setWidget must be an object")
                    } else {
                        for ((k, v) in m) {
                            val patch = v as? Map<*, *>
                            if (patch == null) host.error("tuxjson: setWidget '$k' must be an object")
                            else host.setWidget(k.toString(), patch.mapKeys { it.key.toString() })
                        }
                    }
                }
                "update" -> {
                    val m = value(rawValue, host) as? Map<*, *>
                    if (m == null) {
                        host.error("tuxjson: update must be an object")
                    } else {
                        for ((k, v) in m) {
                            val patch = v as? Map<*, *>
                            if (patch == null) host.error("tuxjson: update '$k' must be an object")
                            else host.update(k.toString(), patch.mapKeys { it.key.toString() })
                        }
                    }
                }
                "render" -> host.render(ids(value(rawValue, host)))
                "emit" -> {
                    val emitted = value(rawValue, host)
                    for (e in emittedList(emitted)) host.emit(e.first, e.second)
                }
                "send" -> {
                    val v = value(rawValue, host)
                    when (v) {
                        is Map<*, *> -> host.send(
                            Interpolation.display(v["text"]),
                            v["newline"] as? Boolean ?: true,
                        )
                        null -> host.error("tuxjson: send needs text")
                        else -> host.send(Interpolation.display(v), true)
                    }
                }
                "log" -> {
                    val v = value(rawValue, host)
                    when (v) {
                        is Map<*, *> -> host.log(
                            Fields.str(v, "level", "info"),
                            Interpolation.display(v["message"]),
                        )
                        else -> host.log("info", Interpolation.display(v))
                    }
                }
                "preventDefault" -> if (truth(rawValue, host)) out.prevented = true
                "stopPropagation" -> if (truth(rawValue, host)) out.stopped = true
                "return" -> {
                    val v = value(rawValue, host)
                    when (v) {
                        false -> out.prevented = true
                        is Map<*, *> -> host.applyReturn(v)
                        is String -> host.script(v)
                        else -> {}
                    }
                }
                "call" -> {
                    val name = Interpolation.display(value(rawValue, host))
                    val called = call(host.scripts, name, host.json5)
                    if (called == null) {
                        host.error("tuxjson: unknown script '$name'")
                    } else {
                        val r = run(called, host)
                        out.prevented = out.prevented || r.prevented
                        out.stopped = out.stopped || r.stopped
                    }
                }
                else -> host.error("tuxjson: unknown action '$key'")
            }
        }
        return out
    }

    private fun value(v: Any?, host: ScriptHost): Any? {
        if (v is String && v.startsWith("call:")) {
            val name = v.removePrefix("call:")
            return call(host.scripts, name, host.json5)
        }
        return Interpolation.eval(v, host.state, host.values, host.event)
    }

    private fun truth(v: Any?, host: ScriptHost): Boolean = when (val x = value(v, host)) {
        is Boolean -> x
        is Number -> x.toDouble() != 0.0
        null -> false
        else -> Interpolation.display(x).equals("true", ignoreCase = true)
    }

    private fun ids(v: Any?): List<String> = when (v) {
        null -> emptyList()
        is String -> listOf(v)
        is List<*> -> v.mapNotNull { Fields.display(it)?.takeIf { s -> s.isNotEmpty() } }
        else -> listOfNotNull(Fields.display(v)?.takeIf { it.isNotEmpty() })
    }

    /** `[{"name":…,"data":…}]`, `{"name":…,"data":…}` ou `{"nom": data}`. */
    private fun emittedList(v: Any?): List<Pair<String, Any?>> {
        fun one(x: Any?): List<Pair<String, Any?>> = when (x) {
            is Map<*, *> -> {
                val name = (x["name"] ?: x["event"])?.toString()
                if (name != null) listOf(name to x["data"]) else x.entries.map { (k, d) -> k.toString() to d }
            }
            is List<*> -> x.flatMap { one(it) }
            null -> emptyList()
            else -> listOf(x.toString() to null)
        }
        return one(v)
    }
}
