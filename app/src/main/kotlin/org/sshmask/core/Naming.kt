package org.sshmask.core

/** Petites règles de nommage des connexions, sans dépendance Android (donc testables hors téléphone). */
object Naming {

    /** Le mot « copie » existe dans chaque langue de l'appli : une copie faite dans une langue se reconnaît dans une autre. */
    private val COPY_SUFFIX = Regex("""^(.*) \((?:copy|copie|copia)(?: \d+)?\)$""", RegexOption.IGNORE_CASE)

    /**
     * Nom d'une copie : « X (copy) », puis « X (copy 2) », « X (copy 3) »… jamais déjà présent dans [existing].
     * [word] est le mot « copie » dans la langue de l'utilisateur. Dupliquer une copie repart du nom de base :
     * « X (copy) » donne « X (copy 2) », pas « X (copy) (copy) ».
     */
    fun copyName(label: String, existing: Collection<String>, word: String = "copy"): String {
        val base = COPY_SUFFIX.matchEntire(label)?.groupValues?.get(1)?.ifEmpty { null } ?: label
        val first = "$base ($word)"
        if (first !in existing) return first
        var n = 2
        while ("$base ($word $n)" in existing) n++
        return "$base ($word $n)"
    }

    /** Indice stable dans 0 until [n], tiré d'un texte : une même connexion garde toujours la même couleur d'icône. */
    fun colorIndex(key: String, n: Int): Int = Math.floorMod(key.hashCode(), n)
}
