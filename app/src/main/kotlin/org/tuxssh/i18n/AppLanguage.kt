package org.tuxssh.i18n

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.tuxssh.R
import java.util.Locale

/**
 * Langues embarquées, dans l'ordre proposé dans les réglages.
 *
 * Les codes sont stables et enregistrés tels quels dans `settings.json` (SharedPreferences). `system`
 * suit la langue du système ; sur Android 13+ l'utilisateur peut aussi choisir par application dans les
 * paramètres Android. Le sélecteur interne utilise AppCompat pour fonctionner sur Android 7 et plus.
 */
object AppLanguage {
    const val SYSTEM = "system"
    const val ENGLISH = "en"
    const val FRENCH = "fr"
    const val SPANISH = "es"
    const val GERMAN = "de"
    const val ITALIAN = "it"
    const val PORTUGUESE = "pt"
    const val ARABIC = "ar"
    const val CHINESE = "zh"

    /** Ordre d'affichage ; identique à celui de la version C++/FLTK. */
    val codes: List<String> = listOf(
        SYSTEM, ENGLISH, FRENCH, SPANISH, GERMAN, ITALIAN, PORTUGUESE, ARABIC, CHINESE,
    )

    /**
     * Libellés natifs, non traduits : « Deutsch » reste « Deutsch » quelle que soit la langue courante.
     * Seul « System » est traduit, comme le libellé « System » de la version PC.
     */
    fun label(code: String, context: Context): String = when (sanitize(code)) {
        ENGLISH -> "English"
        FRENCH -> "Français"
        SPANISH -> "Español"
        GERMAN -> "Deutsch"
        ITALIAN -> "Italiano"
        PORTUGUESE -> "Português"
        ARABIC -> "العربية"
        CHINESE -> "中文"
        else -> context.getString(R.string.language_system)
    }

    fun sanitize(code: String?): String = if (code in codes) code!! else SYSTEM

    /** `zh` désigne le chinois simplifié, comme dans les catalogues gettext de la version PC. */
    private fun localeTag(code: String): String? = when (sanitize(code)) {
        SYSTEM -> null
        CHINESE -> "zh-CN"
        else -> sanitize(code)
    }

    /**
     * Applique immédiatement la langue choisie. [SYSTEM] efface la surcharge d'application et rend la main
     * à la langue du système. L'égalité évite de relancer l'activité pour rien.
     */
    fun apply(code: String) {
        val wanted = localeTag(code)
            ?.let { LocaleListCompat.create(Locale.forLanguageTag(it)) }
            ?: LocaleListCompat.getEmptyLocaleList()
        if (AppCompatDelegate.getApplicationLocales() != wanted) {
            AppCompatDelegate.setApplicationLocales(wanted)
        }
    }
}
