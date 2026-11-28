package org.sshmask.core

/**
 * Modes d'affichage de la liste des connexions (réglage), à la manière de l'explorateur de fichiers.
 * Les libellés affichés sont des ressources Android (voir `ConnViewText` dans l'interface), pas du texte ici.
 */
enum class ConnView(val id: String) {
    LIST("list"),
    DETAILS("details"),
    TILES("tiles"),
    ICONS("icons"),
    SMALL_ICONS("small");

    companion object {
        /** Mode enregistré ; la liste si l'identifiant est absent ou inconnu (ancienne version de l'appli). */
        fun fromId(id: String?): ConnView = entries.firstOrNull { it.id == id } ?: LIST
    }
}
