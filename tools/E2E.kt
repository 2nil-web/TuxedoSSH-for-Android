// Banc de test de bout en bout, sans Android ni SSH :
//   script serveur  ->  SessionModel (vrai cœur de l'appli)  ->  saisie simulée  ->  Responses.click  ->  script
// Usage : E2EKt <script.sh> <id_écran> <id_champ> <texte saisi> <id_bouton>
import org.sshmask.core.*
import java.io.InputStreamReader

fun main(args: Array<String>) {
    val (script, screenId, fieldId, typedText, buttonId) = args
    val p = ProcessBuilder("bash", script).redirectErrorStream(true).start()
    val out = InputStreamReader(p.inputStream, Charsets.UTF_8)
    val m = SessionModel(timeoutMs = 0, returnOnJson = true)
    m.onConnected()

    fun pump(ms: Long) {
        val end = System.currentTimeMillis() + ms
        val buf = CharArray(4096)
        while (System.currentTimeMillis() < end) {
            if (out.ready()) {
                val n = out.read(buf)
                if (n < 0) return
                for (reply in m.feed(buf, n).replies) { // « hello » en réponse au ping, comme l'appli
                    p.outputStream.write(reply.toByteArray()); p.outputStream.flush()
                }
            } else Thread.sleep(20)
        }
    }

    fun messages(): List<String> =
        m.snapshot().screens.firstOrNull { it.id == screenId }?.widgets?.filterIsInstance<TextW>()?.map { it.text } ?: emptyList()

    pump(1500)
    val screen = m.snapshot().screens.firstOrNull { it.id == screenId } ?: run { println("ÉCRAN « $screenId » ABSENT"); p.destroy(); System.exit(1); return }

    // Ce que fait l'interface quand l'utilisateur tape dans le champ : SessionViewModel.setValue
    val typed = HashMap<String, String>()
    if (typedText.isNotEmpty()) typed[Responses.valueKey(screenId, fieldId)] = typedText

    val button = screen.widgets.filterIsInstance<ButtonW>().first { it.id == buttonId }
    val click = Responses.click(screen.id, button.id, Responses.collectValues(screen, typed))
    print("clic envoyé : $click")
    p.outputStream.write(click.toByteArray()); p.outputStream.flush()
    pump(1500)
    println("réponse affichée : ${messages()}")
    p.destroy()
}
