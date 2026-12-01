// Auto-test du cœur du protocole (sans Android). Compiler avec kotlinc avec les sources de
// app/src/main/kotlin/org/tuxssh/core/*.kt puis lancer CoreSelfTestKt.
import org.tuxssh.core.*

var failures = 0
var checks = 0

fun check(name: String, cond: Boolean, detail: String = "") {
    checks++
    if (!cond) {
        failures++
        println("ÉCHEC : $name $detail")
    }
}

fun <T> eq(name: String, actual: T, expected: T) = check(name, actual == expected, "\n   attendu : $expected\n   obtenu  : $actual")

fun feedText(m: SessionModel, t: String) { val c = t.toCharArray(); m.feed(c, c.size) }

fun feedAll(p: StreamParser, chunks: List<String>): List<StreamEvent> = chunks.flatMap { p.feed(it) }

/** Fusionne les Text consécutifs (le découpage en morceaux peut fragmenter le texte). */
fun merged(ev: List<StreamEvent>): List<StreamEvent> {
    val out = ArrayList<StreamEvent>()
    for (e in ev) {
        val last = out.lastOrNull()
        if (e is StreamEvent.Text && last is StreamEvent.Text) out[out.size - 1] = StreamEvent.Text(last.text + e.text)
        else out.add(e)
    }
    return out
}

fun term(vararg parts: String): String {
    val t = TerminalBuffer()
    parts.forEach { t.write(it) }
    return t.snapshot().joinToString("\n") { it.plain }
}

fun main() {
    // ---------- Json ----------
    val j = Json.parse("""{"a":1,"b":[true,null,"x\né\"",2.5],"c":{"d":-3e2}}""") as Map<*, *>
    eq("json a", j["a"], 1L)
    eq("json b", j["b"], listOf(true, null, "x\né\"", 2.5))
    eq("json c.d", (j["c"] as Map<*, *>)["d"], -300.0)
    eq("json roundtrip", Json.write(Json.parse(Json.write(j))), Json.write(j))
    eq("json write ctrl", Json.write("a\u0001\n\"\\"), "\"a\\u0001\\n\\\"\\\\\"")
    check("json write one line", !Json.write(mapOf("k" to "l1\nl2")).contains('\n'))
    for (bad in listOf("{", "[1,]", "{\"a\"}", "tru", "{\"a\":1} x", "\"abc", "[1 2]", "")) {
        val r = try { Json.parse(bad); null } catch (e: JsonException) { e }
        check("json bad «$bad»", r != null)
    }
    check("json whitespace CRLF", Json.parse("{\r\n \"a\" :\r\n 1\r\n}") == mapOf("a" to 1L))

    // ---------- Json5 (opt-in) ----------
    val j5 = Json.parse(
        """{ // commentaire
            nom: 'Tuxedo', /* bloc */
            valeurs: [1, 0x10, +2, .5, -Infinity, NaN,],
            'é': 'caf\u00e9',
        }""",
        json5 = true,
    ) as Map<*, *>
    eq("json5 clé non citée", j5["nom"], "Tuxedo")
    eq("json5 hexadécimal", (j5["valeurs"] as List<*>)[1], 16L)
    eq("json5 signe plus", (j5["valeurs"] as List<*>)[2], 2L)
    eq("json5 nombre décimal court", (j5["valeurs"] as List<*>)[3], 0.5)
    eq("json5 -Infinity", (j5["valeurs"] as List<*>)[4], Double.NEGATIVE_INFINITY)
    check("json5 NaN", (j5["valeurs"] as List<*>)[5].let { it is Double && it.isNaN() })
    eq("json5 clé entre guillemets simples", j5["é"], "café")
    eq("json5 virgule finale objet", Json.parse("{a:1,}", true), mapOf("a" to 1L))
    eq("json5 hexadécimal minimal", Json.parse("-0x8000000000000000", true), Long.MIN_VALUE)
    check("json5 hexadécimal débordant => double", Json.parse("0x10000000000000000", true) is Double)
    eq("json5 espaces étendus", Json.parse("{\u000b\u000c\u00a0a:\ufeff1}", true), mapOf("a" to 1L))
    eq("json5 clé unicode", Json.parse("{é:1, 中文:2}", true), mapOf("é" to 1L, "中文" to 2L))
    eq("json5 échappement quelconque", Json.parse("{a:'\\a\\z'}", true), mapOf("a" to "az"))
    eq("json5 commentaire terminé par LS", Json.parse("{// note\u2028 a:1}", true), mapOf("a" to 1L))
    eq("json5 continuation LS", Json.parse("{a:'x\\\u2028y'}", true), mapOf("a" to "xy"))
    eq("json5 clé escape unicode", Json.parse("{" + '\\' + "u0061:1}", true), mapOf("a" to 1L))
    val astral = String(Character.toChars(0x10400))
    eq("json5 clé astrale brute", Json.parse("{$astral:1}", true), mapOf(astral to 1L))
    eq("json5 clé astrale échappée", Json.parse("{" + '\\' + "uD801" + '\\' + "uDC00:1}", true), mapOf(astral to 1L))
    eq("json5 escape \\0", Json.parse("{a:'" + '\\' + "0'}", true), mapOf("a" to Char(0).toString()))
    eq("json5 escape \\x et \\v", Json.parse("{a:'" + '\\' + "x41" + '\\' + "v'}", true), mapOf("a" to "A\u000B"))
    eq("json5 mots réservés comme clés", Json.parse("{if:1,true:2,null:3}", true), mapOf("if" to 1L, "true" to 2L, "null" to 3L))
    eq("json5 écriture reste JSON strict", Json.write(mapOf("a" to "'x'", "b" to 1)), "{\"a\":\"'x'\",\"b\":1}")
    for (bad in listOf("{a:1}", "{'a':1,}", "[1,]", "{a:'x'}", "{a:0x10}", "{a:.5}", "{a:NaN}",
        "01", "1.", "1e+", "\"\u0007\"", "{\u2028a:1}")) {
        val r = try { Json.parse(bad); null } catch (e: JsonException) { e }
        check("json strict refuse «$bad»", r != null)
    }
    for (bad in listOf("{a:}", "{a 1}", "{/*pas fermé", "{a:01}", "{a:1x}", "{'a':'x}", "{a:'\\1'}", "{a:'\\\u0007'}",
        "{" + '\\' + "u0031:1}", "{" + '\\' + "uD801:1}", "{a:'" + '\\' + "u{1F600}'}",
        "{a:1e+}", "{a:.}", "{a:'\u0007'}")) {
        val r = try { Json.parse(bad, true); null } catch (e: JsonException) { e }
        check("json5 refuse «$bad»", r != null)
    }

    // ---------- StreamParser ----------
    val e1 = "\u001b]7770;"
    val blk = e1 + """{"id":"m"}""" + "\u0007"
    eq("sp simple", merged(StreamParser().feed("avant" + blk + "après")),
        listOf(StreamEvent.Text("avant"), StreamEvent.Block("""{"id":"m"}"""), StreamEvent.Text("après")))
    eq("sp ST", merged(StreamParser().feed(e1 + "{}" + "\u001b\\" + "z")),
        listOf(StreamEvent.Block("{}"), StreamEvent.Text("z")))
    val full = "A\u001b[31mrouge\u001b[0m" + blk + "B\u001b]0;titre\u0007C" + e1 + "{\"x\":1}\u0007"
    val whole = merged(StreamParser().feed(full))
    for (size in listOf(1, 2, 3, 5, 7)) {
        val p = StreamParser()
        val chunks = full.chunked(size)
        eq("sp découpage $size", merged(feedAll(p, chunks)), whole)
    }
    eq("sp texte ANSI/OSC titre conservé", whole[0], StreamEvent.Text("A\u001b[31mrouge\u001b[0m"))
    eq("sp après bloc", whole[2], StreamEvent.Text("B\u001b]0;titre\u0007C"))
    eq("sp ESC isolé", merged(StreamParser().feed("a\u001bb")), listOf(StreamEvent.Text("a\u001bb")))
    eq("sp ESC ESC ]", merged(StreamParser().feed("\u001b" + blk)),
        listOf(StreamEvent.Text("\u001b"), StreamEvent.Block("""{"id":"m"}""")))
    val big = StreamParser(maxPayload = 10).feed(e1 + "x".repeat(50) + "\u0007ok")
    eq("sp overflow", merged(big), listOf(StreamEvent.Overflow(50), StreamEvent.Text("ok")))
    eq("sp retient préfixe partiel", StreamParser().feed("a\u001b]77"), listOf(StreamEvent.Text("a")))

    // ---------- TerminalBuffer ----------
    eq("tb simple", term("ab\r\ncd"), "ab\ncd")
    eq("tb CR écrase", term("hello\rHE"), "HEllo")
    eq("tb EL0", term("hello\u001b[3D\u001b[K"), "he")
    eq("tb EL2 + CR", term("progress 10%\r\u001b[2Kdone"), "done")
    eq("tb backspace", term("abc\b\bX"), "aXc")
    eq("tb tab", term("a\tb"), "a       b")
    eq("tb clear", term("x\r\ny\u001b[H\u001b[2Jz"), "z")
    eq("tb séquence coupée", term("a\u001b[3", "1mb\u001b[0m"), "ab")
    eq("tb OSC ignoré", term("a\u001b]0;titre\u0007b"), "ab")
    eq("tb mode privé ignoré", term("a\u001b[?25lb"), "ab")
    eq("tb ESC ( B", term("a\u001b(Bb"), "ab")
    val tb = TerminalBuffer()
    tb.write("n\u001b[1;31mR\u001b[0m\u001b[38;5;200mX\u001b[48;2;1;2;3mY")
    val sp = tb.snapshot()[0].spans
    eq("tb spans", sp.map { it.text }, listOf("n", "R", "X", "Y"))
    eq("tb bold+rouge", sp[1].style, Style(fg = 1, flags = Style.BOLD))
    eq("tb 256", sp[2].style, Style(fg = 200))
    eq("tb truecolor bg", sp[3].style.bg, Style.TRUECOLOR or (1 shl 16) or (2 shl 8) or 3)
    eq("tb 256 palette", AnsiColors.rgb(16), 0x000000)
    eq("tb 256 palette blanc", AnsiColors.rgb(231), 0xFFFFFF)
    val small = TerminalBuffer(maxLines = 10)
    for (i in 1..2000) small.write("l$i\r\n")
    val last = small.snapshot().map { it.plain }
    check("tb scrollback borné", last.size <= 600, "taille=${last.size}")
    check("tb scrollback conserve la fin", last[last.size - 2] == "l2000")

    // ---------- Widgets / SessionModel ----------
    var now = 0L
    val m = SessionModel(timeoutMs = 10_000, returnOnJson = true, clock = { now })
    m.onConnected()
    fun feed(s: String): FeedResult = m.feed(s.toCharArray(), s.length)
    fun osc(json: String) = "\u001b]7770;$json\u0007"

    var r = feed("bonjour\r\n" + osc("""{"v":1,"ping":true}"""))
    eq("ping -> une réponse", r.replies.size, 1)
    val hello = Json.parse(r.replies[0].trim()) as Map<*, *>
    eq("hello.event", hello["event"], "hello")
    eq("hello.protocol", hello["protocol"], 1L)
    eq("hello.spec", hello["spec"], "tuxedo-ui/1")
    eq("hello.replyFormat", hello["replyFormat"], "json")
    eq("hello.languages", hello["languages"], listOf("tuxjson"))
    check("hello.viewport", (hello["viewport"] as? Map<*, *>)?.containsKey("breakpoint") == true)
    check("hello.engine", (hello["engine"] as? String)?.startsWith("TuxedoSSH/") == true)
    eq("ping ne crée pas d'écran", m.snapshot().screens.size, 0)
    eq("texte brut", m.snapshot().lines.map { it.plain }, listOf("bonjour", ""))

    val form = """{"id":"f","title":"Formulaire","widgets":[
        {"type":"text","text":"Titre","style":"title"},
        {"type":"input","id":"host","label":"Hôte","default":"srv"},
        {"type":"select","id":"proto","options":["ssh",{"label":"Web","value":"http"}]},
        {"type":"checkbox","id":"v","label":"Verbeux","default":true},
        {"type":"button","id":"go","label":"Lancer","confirm":true},
        {"type":"button","label":"Ls","send":"ls -l"},
        {"type":"table","columns":["a","b"],"rows":[[1,"x"],[2.5,null]]},
        {"type":"kv","items":{"k":"v"}},
        {"type":"progress","label":"p","percent":42},
        {"type":"progress","label":"i"},
        {"type":"inconnu"}
    ]}"""
    feed(osc(form))
    var snap = m.snapshot()
    eq("1 écran", snap.screens.map { it.id }, listOf("f"))
    val ws = snap.screens[0].widgets
    eq("nb widgets", ws.size, 11)
    eq("input", ws[1], InputW("host", "Hôte", "", "srv", false, false))
    eq("select", ws[2], SelectW("proto", "", listOf(Option("ssh", "ssh"), Option("Web", "http")), ""))
    eq("bouton confirm (vide = message par défaut de l'interface)", (ws[4] as ButtonW).confirm, "")
    eq("bouton send", (ws[5] as ButtonW).send, "ls -l")
    eq("bouton id par défaut", (ws[5] as ButtonW).id, "Ls")
    eq("table", ws[6], TableW(listOf("a", "b"), listOf(listOf("1", "x"), listOf("2.5", ""))))
    eq("kv", ws[7], KvW(listOf("k" to "v")))
    eq("progress %", (ws[8] as ProgressW).fraction, 0.42f)
    eq("progress indéterminé", (ws[9] as ProgressW).fraction, null)
    eq("inconnu", ws[10], UnknownW("inconnu"))
    eq("focus nouvel écran", snap.focusId, "f")

    // La table est remplie comme le fait l'interface (SessionViewModel.setValue) : clé = valueKey(écran, champ).
    val typed = HashMap<String, String>()
    typed[Responses.valueKey("f", "host")] = "x\"y"
    val vals = Responses.collectValues(snap.screens[0], typed)
    eq("valeurs", vals, mapOf("host" to "x\"y", "proto" to "ssh", "v" to true))
    // Non-régression : une saisie « Denis » dans le champ « prenom » doit arriver au serveur (et pas le défaut vide).
    val salut = Screen("salut", "Salutations", listOf(InputW("prenom", "Prénom", "", "", false, false), ButtonW("bonjour", "Bonjour", null, true, "primary", null)))
    eq("saisie retrouvée", Responses.collectValues(salut, mapOf(Responses.valueKey("salut", "prenom") to "Denis")), mapOf("prenom" to "Denis"))
    eq("sans saisie : défaut", Responses.collectValues(salut, emptyMap()), mapOf("prenom" to ""))
    eq("saisie d'un autre écran ignorée", Responses.collectValues(salut, mapOf(Responses.valueKey("autre", "prenom") to "X")), mapOf("prenom" to ""))
    val click = Responses.click("f", "go", vals)
    val clickObj = Json.parse(click.trim()) as Map<*, *>
    eq("click.event", clickObj["event"], "click")
    eq("click.screen", clickObj["screen"], "f")
    eq("click.button", clickObj["button"], "go")
    eq("click.widget", clickObj["widget"], "go")
    eq("click.values", clickObj["values"], vals)
    check("click viewport/t", clickObj.containsKey("viewport") && clickObj.containsKey("t"))
    check("click réparsable", clickObj is Map<*, *>)

    // append / replace / clear
    feed(osc("""{"id":"f","mode":"append","widgets":[{"type":"text","text":"+"}]}"""))
    eq("append", m.snapshot().screens[0].widgets.size, 12)
    eq("append garde le titre", m.snapshot().screens[0].title, "Formulaire")
    val seq = m.snapshot().focusSeq
    feed(osc("""{"id":"f","widgets":[{"type":"text","text":"remplacé"}]}"""))
    eq("replace", m.snapshot().screens[0].widgets, listOf(TextW("remplacé", "normal")))
    eq("replace ne refocalise pas", m.snapshot().focusSeq, seq)
    eq("replace sans title garde le titre", m.snapshot().screens[0].title, "Formulaire")
    feed(osc("""{"id":"f","title":null,"mode":"append","widgets":[]}"""))
    eq("title null retire le titre", m.snapshot().screens[0].title, null)
    eq("title null : éléments conservés", m.snapshot().screens[0].widgets, listOf(TextW("remplacé", "normal")))
    feed(osc("""{"widgets":[{"type":"text","text":"sans id"}]}"""))
    check("bloc sans id -> carte « main »", m.snapshot().screens.any { it.id == "main" })
    feed(osc("""{"id":"main","mode":"clear"}"""))
    r = feed(osc("""{"id":"f","mode":"clear"}"""))
    eq("clear", m.snapshot().screens.size, 0)
    eq("clear -> reset valeurs", r.resetScreens, listOf("f"))
    r = feed(osc("""{"id":"g","reset":true,"type":"text","text":"seul"}"""))
    eq("widget unique + reset", m.snapshot().screens[0].widgets, listOf(TextW("seul", "normal")))
    eq("reset", r.resetScreens, listOf("g"))

    // JSON invalide
    feed(osc("{pas du json"))
    snap = m.snapshot()
    check("écran d'erreur", snap.screens.any { it.id == "_erreur" })
    check("erreur visible en brut", snap.lines.any { it.plain.contains("invalid JSON block") })
    feed(osc("""{"id":"g","widgets":[]}"""))
    check("erreur effacée au bloc valide suivant", m.snapshot().screens.none { it.id == "_erreur" })

    // Bloc de plus de 1 Mo : ignoré, signalé dans le terminal, et la session continue de fonctionner
    val oversize = "\u001b]7770;" + "x".repeat(1_100_000) + "\u0007"
    m.feed(oversize.toCharArray(), oversize.length)
    check("bloc > 1 Mo signalé en brut", m.snapshot().lines.any { it.plain.contains("too large") })
    feed(osc("""{"id":"apres","widgets":[{"type":"text","text":"ok"}]}"""))
    check("bloc valide après un bloc trop gros", m.snapshot().screens.any { it.id == "apres" })

    // ---------- Bascule automatique ----------
    val a = AutoSwitch(10_000, true)
    a.onConnected(0)
    check("auto: reste interprété", !a.tick(9_999) && a.tab == ViewTab.INTERPRETED)
    check("auto: bascule brut à 10 s", a.tick(10_000) && a.tab == ViewTab.RAW)
    check("auto: une seule bascule", !a.tick(30_000))
    check("auto: JSON ramène à l'interprété", a.onValidBlock(31_000) && a.tab == ViewTab.INTERPRETED)
    a.onUserActivity(38_000)
    check("auto: activité repousse", !a.tick(45_000) && a.tick(48_000))
    a.onManualSelect(ViewTab.INTERPRETED, 50_000)
    check("auto: choix manuel relance le délai", !a.tick(59_999) && a.tick(60_000))
    val off = AutoSwitch(0, true)
    off.onConnected(0)
    check("auto: 0 = désactivé", !off.tick(1_000_000))
    val noReturn = AutoSwitch(1_000, false)
    noReturn.onConnected(0); noReturn.tick(2_000)
    check("auto: sans retour automatique", !noReturn.onValidBlock(3_000) && noReturn.tab == ViewTab.RAW)

    // modèle complet : bascule via le temps
    val m2 = SessionModel(timeoutMs = 5_000, returnOnJson = true, clock = { now })
    now = 100; m2.onConnected()
    now = 5_099; m2.tick(); eq("model: pas encore", m2.snapshot().tab, ViewTab.INTERPRETED)
    now = 5_100; m2.tick(); eq("model: brut", m2.snapshot().tab, ViewTab.RAW)
    now = 6_000
    val s2 = osc("""{"widgets":[]}""")
    m2.feed(s2.toCharArray(), s2.length)
    eq("model: retour interprété sur JSON", m2.snapshot().tab, ViewTab.INTERPRETED)

    // ---------- KeyFormat (détection d'une clé protégée par phrase secrète) ----------
    // En-têtes synthétiques ; les vraies clés sont testées par tools/gen_keys.py.
    check("key PKCS8 chiffré", KeyFormat.isEncrypted("-----BEGIN ENCRYPTED PRIVATE KEY-----\nMIIF\n-----END ENCRYPTED PRIVATE KEY-----\n"))
    check("key PKCS8 clair", !KeyFormat.isEncrypted("-----BEGIN PRIVATE KEY-----\nMIIE\n-----END PRIVATE KEY-----\n"))
    check("key PEM chiffré", KeyFormat.isEncrypted("-----BEGIN RSA PRIVATE KEY-----\nProc-Type: 4,ENCRYPTED\nDEK-Info: AES-128-CBC,AB\n\nxx\n-----END RSA PRIVATE KEY-----\n"))
    check("key PEM chiffré CRLF", KeyFormat.isEncrypted("-----BEGIN RSA PRIVATE KEY-----\r\nProc-Type: 4,ENCRYPTED\r\nDEK-Info: AES-128-CBC,AB\r\n\r\nxx\r\n-----END RSA PRIVATE KEY-----\r\n"))
    check("key PEM clair", !KeyFormat.isEncrypted("-----BEGIN RSA PRIVATE KEY-----\nMIIE\n-----END RSA PRIVATE KEY-----\n"))
    check("key EC clair", !KeyFormat.isEncrypted("-----BEGIN EC PRIVATE KEY-----\nMHcC\n-----END EC PRIVATE KEY-----\n"))
    check("key OpenSSH illisible -> doute = chiffré", KeyFormat.isEncrypted("-----BEGIN OPENSSH PRIVATE KEY-----\n!!!!\n-----END OPENSSH PRIVATE KEY-----\n"))
    check("key OpenSSH tronqué -> doute = chiffré", KeyFormat.isEncrypted("-----BEGIN OPENSSH PRIVATE KEY-----\nb3Bl\n-----END OPENSSH PRIVATE KEY-----\n"))

    // ---------- ConnView (modes d'affichage des connexions) ----------
    eq("view: détails", ConnView.fromId("details"), ConnView.DETAILS)
    eq("view: tous les identifiants se retrouvent", ConnView.entries.map { ConnView.fromId(it.id) }, ConnView.entries.toList())
    eq("view: absent -> liste", ConnView.fromId(null), ConnView.LIST)
    eq("view: inconnu -> liste", ConnView.fromId("n'importe quoi"), ConnView.LIST)
    eq("view: identifiants uniques", ConnView.entries.map { it.id }.toSet().size, ConnView.entries.size)
        eq("view: la liste reste le mode par défaut", ConnView.entries.first(), ConnView.LIST)

    // ---------- Naming (copie d'une connexion, couleur d'icône) ----------
    eq("copie: première", Naming.copyName("Serveur", listOf("Serveur"), "copie"), "Serveur (copie)")
    eq("copie: deuxième", Naming.copyName("Serveur", listOf("Serveur", "Serveur (copie)"), "copie"), "Serveur (copie 2)")
    eq("copie: troisième", Naming.copyName("Serveur", listOf("Serveur", "Serveur (copie)", "Serveur (copie 2)"), "copie"), "Serveur (copie 3)")
    eq("copie: trou comblé", Naming.copyName("S", listOf("S", "S (copie 2)"), "copie"), "S (copie)")
    eq("copie: copier une copie repart de la base", Naming.copyName("S (copie)", listOf("S", "S (copie)"), "copie"), "S (copie 2)")
    eq("copie: copier « copie 2 »", Naming.copyName("S (copie 2)", listOf("S", "S (copie)", "S (copie 2)"), "copie"), "S (copie 3)")
    eq("copie: nom d'hôte", Naming.copyName("srv.lan (copie 5)", emptyList(), "copie"), "srv.lan (copie)")
    eq("copie: parenthèses légitimes conservées", Naming.copyName("NAS (salon)", emptyList(), "copie"), "NAS (salon) (copie)")
    eq("copie: vide", Naming.copyName("", emptyList(), "copie"), " (copie)")
    eq("copy: mot par défaut anglais", Naming.copyName("Server", listOf("Server")), "Server (copy)")
    eq("copia: espagnol", Naming.copyName("Servidor", listOf("Servidor"), "copia"), "Servidor (copia)")
    eq("copia: numérotée", Naming.copyName("S", listOf("S", "S (copia)"), "copia"), "S (copia 2)")
    eq("copie reconnue dans une autre langue", Naming.copyName("S (copie)", listOf("S", "S (copie)"), "copy"), "S (copy)")
    eq("copy reconnue en français", Naming.copyName("S (copy 3)", listOf("S"), "copie"), "S (copie)")
    check("couleur: dans l'intervalle", listOf("a", "srv.lan", "", "polygenelubricants", "é日本").all { Naming.colorIndex(it, 8) in 0 until 8 })
    eq("couleur: stable", Naming.colorIndex("srv.lan", 8), Naming.colorIndex("srv.lan", 8))
    check("couleur: varie selon l'hôte", (1..30).map { Naming.colorIndex("hote$it", 8) }.toSet().size > 3)

    // ---- icône personnalisée et sauvegarde ----
    eq("icône: couleur choisie", IconStyle.color("h", 2), IconStyle.COLORS[2])
    eq("icône: couleur auto stable", IconStyle.color("h", -1), IconStyle.color("h", -1))
    eq("icône: indice hors limites => auto", IconStyle.color("h", 99), IconStyle.color("h", -1))
    eq("icône: nettoyage espaces", IconStyle.sanitize("  🐧 "), "🐧")
    check("icône: borne le nombre de points de code", IconStyle.sanitize("abcdefghij").length == IconStyle.MAX_CODE_POINTS)
    check("icône: ne coupe pas une paire de substitution", IconStyle.sanitize("🐧🐧🐧🐧🐧🐧🐧🐧").codePointCount(0, IconStyle.sanitize("🐧🐧🐧🐧🐧🐧🐧🐧").length) == IconStyle.MAX_CODE_POINTS)
    check("icône: préréglages non vides", IconStyle.PRESETS.all { it.isNotEmpty() })
    val bk = Backup.encode(
        listOf(mapOf("id" to "a", "name" to "Sérveur \"é\"", "port" to 22, "keyData" to "-----BEGIN OPENSSH PRIVATE KEY-----\nxyz\n-----END OPENSSH PRIVATE KEY-----\n", "icon" to "🐧")),
        mapOf("h:22" to "ssh-ed25519 AAAA"),
    )
    val dec = Backup.decode(bk)
    eq("sauvegarde: 1 profil", dec.profiles.size, 1)
    eq("sauvegarde: nom", dec.profiles[0]["name"], "Sérveur \"é\"")
    eq("sauvegarde: emoji", dec.profiles[0]["icon"], "🐧")
    check("sauvegarde: clé avec retours à la ligne", (dec.profiles[0]["keyData"] as String).lines().size == 4)
    eq("sauvegarde: hôtes connus", dec.knownHosts["h:22"], "ssh-ed25519 AAAA")
    fun fails(t: String) = try { Backup.decode(t); false } catch (e: IllegalArgumentException) { true }
    check("sauvegarde: refuse du texte quelconque", fails("bonjour"))
    check("sauvegarde: refuse un autre JSON", fails("{\"a\":1}"))
    check("sauvegarde: refuse un format futur", fails("{\"app\":\"TuxedoSSH\",\"format\":99,\"profiles\":[]}"))
    eq("sauvegarde: profils vides acceptés", Backup.decode("{\"app\":\"TuxedoSSH\",\"format\":1}").profiles.size, 0)

    // ---- icônes SVG / PNG envoyées par le serveur ----
    val svgRaw = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\"><circle cx=\"5\" cy=\"5\" r=\"4\"/></svg>"
    eq("icône: svg brut", Icons.parse(svgRaw), IconRef(IconKind.SVG, false, svgRaw))
    eq("icône: svg brut précédé d'une déclaration XML ?", Icons.parse("<?xml version=\"1.0\"?>$svgRaw")?.kind, IconKind.SVG)
    val png1 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z8AAAAMBAQDJ/pLvAAAAAElFTkSuQmCC"
    val svgB64 = "PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAxMCAxMCI+PGNpcmNsZSBjeD0iNSIgY3k9IjUiIHI9IjQiLz48L3N2Zz4="
    eq("icône: png base64", Icons.parse("data:image/png;base64,$png1"), IconRef(IconKind.PNG, true, png1))
    eq("icône: svg base64", Icons.parse("data:image/svg+xml;base64,$svgB64")?.kind, IconKind.SVG)
    eq("icône: base64 multiligne nettoyé", Icons.parse("data:image/png;base64,${png1.chunked(12).joinToString("\n")}")?.data, png1)
    eq("icône: préfixe insensible à la casse", Icons.parse("DATA:IMAGE/PNG;BASE64,$png1")?.kind, IconKind.PNG)
    eq("icône: texte quelconque refusé", Icons.parse("bonjour"), null)
    eq("icône: html non svg refusé", Icons.parse("<div>x</div>"), null)
    eq("icône: jpeg refusé", Icons.parse("data:image/jpeg;base64,AAAA"), null)
    eq("icône: base64 invalide refusé", Icons.parse("data:image/png;base64,@@@@"), null)
    eq("icône: base64 vide refusé", Icons.parse("data:image/png;base64,"), null)
    eq("icône: png sans signature refusé", Icons.parse("data:image/png;base64,AAAA"), null)
    eq("icône: svg sans dimensions refusé", Icons.parse("data:image/svg+xml;base64,PHN2Zz48L3N2Zz4="), null)
    eq("icône: svg avec script refusé", Icons.parse("<svg viewBox=\"0 0 1 1\"><script>alert(1)</script></svg>"), null)
    eq("icône: non-chaîne refusée", Icons.parse(42), null)
    eq("icône: null", Icons.parse(null), null)
    eq("icône: trop grosse refusée", Icons.parse("data:image/png;base64," + "A".repeat(Icons.MAX_CHARS)), null)
    val bw = WidgetParser.parse(Json.parse("{\"type\":\"button\",\"label\":\"Ok\",\"icon\":\"data:image/png;base64,$png1\"}") as Map<*, *>) as ButtonW
    eq("icône: portée par le bouton", bw.icon?.kind, IconKind.PNG)
    val bw2 = WidgetParser.parse(Json.parse("{\"type\":\"button\",\"label\":\"Ok\",\"icon\":\"nimporte quoi\"}") as Map<*, *>) as ButtonW
    eq("icône invalide: le bouton reste affiché sans icône", bw2.icon to bw2.label, null to "Ok")
    run {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        feedText(m, "\u001b]7770;{\"id\":\"d\",\"title\":\"T\",\"icon\":\"data:image/png;base64,$png1\",\"widgets\":[{\"type\":\"text\",\"text\":\"a\"}]}\u0007")
        eq("icône d'écran: posée", m.snapshot().screens.first().icon?.kind, IconKind.PNG)
        feedText(m, "\u001b]7770;{\"id\":\"d\",\"mode\":\"append\",\"widgets\":[{\"type\":\"text\",\"text\":\"b\"}]}\u0007")
        eq("icône d'écran: conservée par un append sans icon", m.snapshot().screens.first().icon?.kind, IconKind.PNG)
        feedText(m, "\u001b]7770;{\"id\":\"d\",\"icon\":null,\"mode\":\"append\",\"widgets\":[{\"type\":\"text\",\"text\":\"c\"}]}\u0007")
        eq("icône d'écran: retirée par icon:null", m.snapshot().screens.first().icon, null)
    }

    // ---- JSON5 dans un bloc du protocole : uniquement quand l'option est activée ----
    val json5Block = "\u001b]7770;{id:'j5', widgets:[{type:'text', text:'salut',}],}\u0007"
    val strictModel = SessionModel(timeoutMs = 0, returnOnJson = true)
    feedText(strictModel, json5Block)
    check("bloc JSON5 refusé en mode strict", strictModel.snapshot().screens.none { it.id == "j5" })
    val json5Model = SessionModel(timeoutMs = 0, returnOnJson = true, json5 = true)
    feedText(json5Model, json5Block)
    eq("bloc JSON5 accepté quand activé", json5Model.snapshot().screens.size, 1)
    val reconfigured = SessionModel(timeoutMs = 0, returnOnJson = true)
    reconfigured.configure(0, true, true)
    feedText(reconfigured, json5Block)
    eq("configure() active JSON5 sur une session existante", reconfigured.snapshot().screens.size, 1)

    // ---- ordre de sortie envoyé par le serveur (champ « exit ») ----
    fun exitOf(block: String): ExitKind? {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        val c = ("\u001b]7770;" + block + "\u0007").toCharArray()
        return m.feed(c, c.size).exit
    }
    eq("exit: absent => aucun ordre", exitOf("{\"v\":1,\"id\":\"a\",\"widgets\":[]}"), null)
    eq("exit: \"session\"", exitOf("{\"v\":1,\"exit\":\"session\"}"), ExitKind.SESSION)
    eq("exit: true = session", exitOf("{\"v\":1,\"exit\":true}"), ExitKind.SESSION)
    eq("exit: \"app\"", exitOf("{\"v\":1,\"exit\":\"app\"}"), ExitKind.APP)
    eq("exit: insensible à la casse", exitOf("{\"v\":1,\"exit\":\"APP\"}"), ExitKind.APP)
    eq("exit: valeur inconnue ignorée", exitOf("{\"v\":1,\"exit\":\"reboot\"}"), null)
    eq("exit: false ignoré", exitOf("{\"v\":1,\"exit\":false}"), null)
    eq("exit: nombre ignoré", exitOf("{\"v\":1,\"exit\":1}"), null)
    eq("exit: bloc invalide => aucun ordre", exitOf("{\"exit\":\"app\""), null)
    run {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        val c = ("\u001b]7770;{\"exit\":\"session\"}\u0007\u001b]7770;{\"exit\":\"app\"}\u0007").toCharArray()
        eq("exit: la sortie de l'application l'emporte dans un même lot", m.feed(c, c.size).exit, ExitKind.APP)
        val c2 = "texte simple".toCharArray()
        eq("exit: pas d'ordre résiduel au lot suivant", m.feed(c2, c2.size).exit, null)
    }

    // ---------- Lot B/C/D : framing, layout, état, tuxjson, événements, fichier ----------
    run {
        val p = StreamParser(maxPayload = 8)
        val ev = merged(p.feed("\u001b]7770;${"é".repeat(5)}\u0007"))
        check("overflow compté en octets UTF-8", ev.any { it is StreamEvent.Overflow && it.size == 10 }, "$ev")
        val bad = merged(StreamParser().feed("\u001b]7770;{\"a\":1}\u001bBsortir"))
        check("ESC brut => Invalid", bad.any { it is StreamEvent.Invalid }, "$bad")
        check("ESC brut n'injecte pas de JSON", bad.none { it is StreamEvent.Block })
    }

    run {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        m.setViewport(600, 900) // sm
        feedText(m, "\u001b]7770;${"""{"id":"l","layout":{"type":"grid","columns":{"xs":1,"md":2}},"widgets":[
            {"type":"text","text":"A","order":2},
            {"type":"text","text":"B","order":1},
            {"type":"text","text":"C","show":"md"},
            {"type":"text","text":"D","hide":"xs"},
            {"type":"grid","columns":2,"children":[{"type":"text","text":"f1"},{"type":"text","text":"f2"}]},
            {"type":"tabs","children":[{"type":"text","text":"onglet1","label":"un"},{"type":"text","text":"onglet2","label":"deux"}]}
        ]}"""}""".trimIndent()}\u0007")
        val s = m.snapshot().screens.first { it.id == "l" }
        eq("columns breakpoint", s.layout.columnsAt("sm"), 1)
        eq("columns md", s.layout.columnsAt("md"), 2)
        val flat = Layout.flatten(s.widgets, "sm")
        eq("ordre et show/hide", flat.filterIsInstance<TextW>().map { it.text }, listOf("B", "A", "f1", "f2", "onglet1"))
        check("conteneur conservé dans docs", s.widgets.any { it is ContainerW && it.kind == "tabs" })
        m.setViewport(800, 900) // md
        val flat2 = Layout.flatten(m.snapshot().screens.first { it.id == "l" }.widgets, "md")
        check("show md apparaît", flat2.any { it is TextW && it.text == "C" })
        check("hide xs disparaît en md", flat2.none { it is TextW && it.text == "D" })
    }

    run {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        feedText(m, "\u001b]7770;${"""{"id":"c","state":{"n":0},"widgets":[
            {"type":"text","id":"counter","text":"n = {{state.n}}"},
            {"type":"button","id":"inc","label":"Plus"},
            {"type":"text","text":"{{values.name}}"},
            {"type":"input","id":"name","default":"Tux"}
        ],"on":{"click":[{"match":"#inc","lang":"tuxjson","code":{
            "state":{"n":"{{state.n + 1}}"},
            "setWidget":{"counter":{"text":"n = {{state.n}}"}},
            "emit":[{"name":"audit","data":{"widget":"#inc"}}],
            "send":{"text":"echo done","newline":true}
        }}]}}"""}""".trimIndent()}\u0007")
        val before = m.snapshot().screens.first()
        eq("interpolation état", before.widgets.filterIsInstance<TextW>().first().text, "n = 0")
        m.syncValues("c", mapOf("name" to "Denis"))
        check("interpolation valeurs", m.snapshot().screens.first().widgets.filterIsInstance<TextW>().any { it.text == "Denis" })
        val replies = m.onButton("c", "inc")
        check("handler tuxjson: emit", replies.any { it.contains("\"event\":\"custom\"") && it.contains("audit") }, "$replies")
        check("handler tuxjson: send", replies.any { it.contains("echo done") }, "$replies")
        check("handler tuxjson: état modifié", m.snapshot().screens.first().state["n"] == 1L)
        eq("handler tuxjson: setWidget", m.snapshot().screens.first().widgets.filterIsInstance<TextW>().first().text, "n = 1")
        check("pas de click après send", replies.none { it.contains("\"event\":\"click\"") })
    }

    run {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        feedText(m, "\u001b]7770;${"""{"id":"x","on":{"click":[
            {"match":"#a","lang":"js","code":"ignoré"},
            {"match":"#a","lang":"tuxjson","code":{"call":"log_click","preventDefault":true}}
        ]},"scripts":{"tuxjson":{"log_click":{"emit":{"name":"audit","data":"ok"}}}},
        "widgets":[{"type":"button","id":"a","label":"A"},{"type":"button","id":"b","label":"B","send":"ls"}]}"""}""".trimIndent()}\u0007")
        val r1 = m.onButton("x", "a")
        check("langue non supportée => error", r1.any { it.contains("\"event\":\"error\"") && it.contains("js") }, "$r1")
        check("call tuxjson => custom", r1.any { it.contains("\"event\":\"custom\"") }, "$r1")
        check("preventDefault annule click", r1.none { it.contains("\"event\":\"click\"") })
        val r2 = m.onButton("x", "b")
        check("bouton send sans handler => envoi brut", r2.any { it == "ls\n" }, "$r2")
        val ch = m.commitValue("x", "nope", "v")
        check("change inexistant ne crée pas de message", ch.isEmpty(), "$ch")
        feedText(m, "\u001b]7770;${"""{"id":"x","mode":"update","widgets":[{"id":"a","label":"AA"}]}"""}""".trimIndent() + "\u0007")
        eq("mode update garde l'ordre", (m.snapshot().screens.first().widgets[0] as ButtonW).label, "AA")
    }

    run {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        val doc = """{"id":"fichier","title":"Depuis fichier","widgets":[{"type":"text","text":"ok"}]}"""
        val r = m.loadDocument(doc)
        check("mode fichier => mount", r.replies.any { it.contains("\"event\":\"mount\"") }, "$r.replies")
        eq("mode fichier => écran", m.snapshot().screens.first().id, "fichier")
        val h = m.loadDocument("{id:'hjson',widgets:[]}", "hjson")
        check("HJSON refusé avec diagnostic", h.replies.any { it.contains("\"event\":\"error\"") }, "$h.replies")
        val j5 = m.loadDocument("{id:'j5',widgets:[{type:'text',text:'x',}],}", "json5")
        check("fichier JSON5 accepté", m.snapshot().screens.any { it.id == "j5" }, "$j5.replies")
        check("loadFile absent => diagnostic", m.loadFile("introuvable.tuxedo.json").replies.any { it.contains("\"event\":\"error\"") })
    }

    run {
        val m = SessionModel(timeoutMs = 0, returnOnJson = true)
        feedText(m, "\u001b]7770;${"""{"id":"ic","icon":"data:image/png;base64,$png1","widgets":[{"type":"text","text":"x"}]}"""}""".trimIndent() + "\u0007")
        val before = m.snapshot().screens.first().icon
        feedText(m, "\u001b]7770;${"""{"id":"ic","icon":"pas une image","mode":"append","widgets":[{"type":"text","text":"y"}]}"""}""".trimIndent() + "\u0007")
        eq("icône invalide conservée sur update", m.snapshot().screens.first().icon, before)
        feedText(m, "\u001b]7770;${"""{"id":"ic","icon":null,"mode":"append","widgets":[]}"""}""".trimIndent() + "\u0007")
        eq("icon null retire l'icône", m.snapshot().screens.first().icon, null)
    }

    println("$checks vérifications, $failures échec(s)")
    if (failures > 0) System.exit(1)
}
