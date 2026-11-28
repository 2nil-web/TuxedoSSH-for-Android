// Rejoue un flux de sortie serveur (entrée standard) à travers le cœur de l'application et affiche
// les écrans obtenus. Sert à vérifier que les scripts serveur produisent des blocs valides.
import org.sshmask.core.*

fun main() {
    val text = String(System.`in`.readBytes(), Charsets.UTF_8)
    val m = SessionModel(timeoutMs = 0, returnOnJson = true)
    m.onConnected()
    val r = m.feed(text.toCharArray(), text.length)
    val snap = m.snapshot()
    println("réponses à renvoyer : ${r.replies.size}")
    println("écrans : ${snap.screens.map { it.id }}")
    for (s in snap.screens) {
        println("--- écran « ${s.id} » titre=${s.title}")
        for (w in s.widgets) println("   $w")
    }
    println("texte brut : ${snap.lines.map { it.plain }.filter { it.isNotBlank() }}")
    if (snap.screens.any { it.id == "_erreur" }) {
        println("ERREUR : bloc invalide")
        System.exit(1)
    }
}
