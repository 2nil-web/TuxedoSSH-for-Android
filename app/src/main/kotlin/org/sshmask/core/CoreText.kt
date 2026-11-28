package org.sshmask.core

/**
 * Textes de diagnostic produits par le cœur (sans dépendance Android, donc pas de ressources `R.string`) : l'application
 * les fournit dans la langue de l'utilisateur ; les valeurs par défaut (anglais) servent aux tests et outils hors téléphone.
 * Les messages détaillés de l'analyseur JSON (« unexpected end », « position 12 »…) restent en anglais : ce sont des
 * diagnostics techniques destinés à l'auteur du script serveur.
 */
class CoreText(
    val blockTooLarge: (chars: Int) -> String = { "JSON block ignored (too large: $it characters)" },
    val invalidBlockLog: (detail: String) -> String = { "invalid JSON block: $it" },
    val invalidBlockTitle: String = "Invalid JSON block",
    val mustBeObject: String = "the block must be a JSON object",
)
