// Affiche « chemin<TAB>true|false » (clé protégée par une phrase secrète ?) pour chaque fichier donné.
// Utilisé par tools/gen_keys.py pour comparer KeyFormat avec de vraies clés.
import org.tuxssh.core.KeyFormat
import java.io.File

fun main(args: Array<String>) {
    for (a in args) println("$a\t${KeyFormat.isEncrypted(File(a).readText())}")
}
