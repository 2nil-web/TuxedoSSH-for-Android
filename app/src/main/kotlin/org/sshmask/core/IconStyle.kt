package org.sshmask.core

/** Apparence personnalisable de l'icône d'une connexion : un caractère (souvent un emoji) sur une pastille colorée. */
object IconStyle {

    /** Couleurs proposées (ARGB). L'indice -1 signifie « automatique » : couleur tirée du nom d'hôte. */
    val COLORS: List<Long> = listOf(
        0xFF5E35B1, 0xFF1E88E5, 0xFF00897B, 0xFF43A047,
        0xFFF4511E, 0xFFD81B60, 0xFF6D4C41, 0xFF3949AB,
    )

    /** Caractères proposés d'emblée ; tout autre caractère ou emoji peut être saisi. Vide = petit terminal « > _ ». */
    val PRESETS: List<String> = listOf(
        "🖥️", "☁️", "🏠", "🔒", "🗄️", "🌐", "⚙️", "📡",
        "🍓", "🐧", "📊", "🎮", "📁", "🔧", "🛰️", "🧪",
    )

    const val MAX_CODE_POINTS = 6

    fun color(host: String, index: Int): Long =
        if (index in COLORS.indices) COLORS[index] else COLORS[Naming.colorIndex(host, COLORS.size)]

    /** Nettoie la saisie : espaces retirés, au plus [MAX_CODE_POINTS] points de code (un emoji composé en demande plusieurs). */
    fun sanitize(text: String): String {
        val t = text.trim()
        val cps = t.codePoints().toArray()
        if (cps.size <= MAX_CODE_POINTS) return t
        return String(cps, 0, MAX_CODE_POINTS)
    }
}
