// Banc de conformité des scripts serveur : joue un scénario de clics sur un script (bash, python, node...)
// à travers le VRAI cœur de l'application (SessionModel, Responses), comme le ferait le téléphone, et affiche
// l'état des écrans après chaque étape. Les lignes « ? texte » vérifient que l'état affiché contient ce texte.
//
//   ConformanceKt <scénario.steps> <commande> [arguments...]
//
// Format du scénario (une étape par ligne) :
//   identifiant_du_bouton                         clic (ou envoi au shell pour un bouton « send »)
//   identifiant_du_bouton|{"champ":"valeur",...}  idem, après avoir saisi ces valeurs dans les champs de la carte
//   ? texte attendu                               doit apparaître dans l'état qui suit l'étape précédente
//   !fin                                          le processus doit être terminé (code de sortie affiché)
//   # commentaire
import org.tuxssh.core.*
import java.io.File
import java.io.IOException
import java.io.InputStreamReader

fun main(args: Array<String>) {
    val steps = File(args[0]).readLines().map { it.trimEnd() }.filter { it.isNotBlank() && !it.startsWith("#") }
    val pb = ProcessBuilder(args.drop(1)).redirectErrorStream(true)
    pb.environment()["SM_DELAY"] = "0.01"
    val proc = pb.start()
    val input = InputStreamReader(proc.inputStream, Charsets.UTF_8)
    val model = SessionModel(timeoutMs = 0, returnOnJson = true)
    model.onConnected()
    model.setViewport(1000, 800)
    val typed = HashMap<String, String>() // saisies, clés « idEcran/idChamp » (comme SessionViewModel.values)

    /** Recopie les saisies du banc dans le cœur, pour que `ctx.values` et `change` les voient. */
    fun syncTyped() {
        for (s in model.snapshot().screens) {
            val prefix = "${s.id}/"
            model.syncValues(s.id, typed.filterKeys { it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) })
        }
    }
    var failures = 0
    var lastDump = ""

    fun send(text: String) {
        try {
            proc.outputStream.write(text.toByteArray(Charsets.UTF_8)); proc.outputStream.flush()
        } catch (e: IOException) {
            println("   (processus terminé : texte non reçu)")
        }
    }

    val exits = ArrayList<String>()

    fun pump(idleMs: Long, maxMs: Long = 20000) {
        val buf = CharArray(4096)
        val start = System.currentTimeMillis()
        var last = start
        while (System.currentTimeMillis() - start < maxMs) {
            if (input.ready()) {
                val n = input.read(buf)
                if (n < 0) return
                val r = model.feed(buf, n)
                r.resetScreens.forEach { id -> typed.keys.removeAll { it.startsWith("$id/") } }
                syncTyped()
                r.replies.forEach { send(it) } // l'application répond « hello » aux événements
                r.exit?.let { exits.add(it.name) }
                last = System.currentTimeMillis()
            } else {
                if (!proc.isAlive) return
                if (System.currentTimeMillis() - last > idleMs) return
                Thread.sleep(10)
            }
        }
    }

    // une icône en base64 peut peser des Ko : on ne garde que son type dans le compte rendu
    fun abbrev(w: Widget): String =
        if (w is ButtonW && w.icon != null) w.copy(icon = w.icon.copy(data = "…")).toString() else w.toString()

    fun dump(): String {
        val sb = StringBuilder()
        val snap = model.snapshot()
        for (s in snap.screens) {
            sb.append("  [${s.id}] titre=${s.title} icône=${s.icon?.kind ?: "aucune"}\n")
            for (w in s.widgets) sb.append("      ${abbrev(w)}\n")
        }
        for (x in exits) sb.append("  [exit] $x\n")
        sb.append("  brut: ${snap.lines.map { it.plain }.filter { it.isNotBlank() }}\n")
        return sb.toString()
    }

    pump(idleMs = 800)
    lastDump = dump()
    println("=== démarrage")
    print(lastDump)

    for ((i, line) in steps.withIndex()) {
        if (line.startsWith("?")) {
            val want = line.removePrefix("?").trim()
            if (!lastDump.contains(want)) {
                failures++
                println("   ÉCHEC attendu : $want")
            }
            continue
        }
        if (line.startsWith("!fin")) {
            val deadline = System.currentTimeMillis() + 3000
            while (proc.isAlive && System.currentTimeMillis() < deadline) Thread.sleep(20)
            if (proc.isAlive) { failures++; println("   ÉCHEC : le processus tourne encore") }
            else println("   processus terminé, code ${proc.exitValue()}")
            continue
        }
        val id = line.substringBefore('|').trim()
        val values = if (line.contains('|')) Json.parse(line.substringAfter('|')) as Map<*, *> else emptyMap<Any?, Any?>()
        val snap = model.snapshot()
        var found: Pair<Screen, ButtonW>? = null
        for (s in snap.screens) for (w in s.widgets) if (w is ButtonW && w.id == id && found == null) found = s to w
        println("=== étape ${i + 1} : « $id »")
        if (found == null) {
            failures++
            println("   ÉCHEC : bouton absent des écrans affichés")
            continue
        }
        val (screen, button) = found
        for ((k, v) in values) typed[Responses.valueKey(screen.id, k.toString())] = v.toString()
        if (button.confirm != null) println("   (confirmation acceptée : « ${button.confirm} »)")
        // Le cœur applique les handlers (tuxjson) avant l'action par défaut, comme dans l'application.
        syncTyped()
        val replies = model.onButton(screen.id, button.id)
        for (reply in replies) {
            print("   → $reply")
            send(reply)
        }
        pump(idleMs = 350)
        lastDump = dump()
        print(lastDump)
    }
    proc.destroy()
    println("=== ${if (failures == 0) "OK" else "$failures ÉCHEC(S)"}")
    if (failures > 0) System.exit(1)
}
