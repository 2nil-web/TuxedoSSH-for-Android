package org.tuxssh.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Composable
fun TuxedoSSHTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Couleurs sémantiques absentes de Material 3. */
object Semantic {
    @Composable
    fun success(): Color = if (isSystemInDarkTheme()) Color(0xFF7FD48A) else Color(0xFF1B7A2B)

    @Composable
    fun warning(): Color = if (isSystemInDarkTheme()) Color(0xFFFFB74D) else Color(0xFF9A5B00)

    /** Fond des boutons pleins : gris vert clair, moins saturé que le primary dynamique du système. */
    @Composable
    fun buttonContainer(): Color =
        if (isSystemInDarkTheme()) Color(0xFF5A6F5F) else Color(0xFF9CAD9B)

    /** Texte des boutons pleins, choisi pour garder un contraste lisible sur [buttonContainer]. */
    @Composable
    fun buttonContent(): Color =
        if (isSystemInDarkTheme()) Color(0xFFF2F6F2) else Color(0xFF1B2A1F)

    @Composable
    fun buttonColors() = ButtonDefaults.buttonColors(
        containerColor = buttonContainer(),
        contentColor = buttonContent(),
    )
}

/** Le terminal brut garde toujours un fond sombre, quel que soit le thème du téléphone. */
object TermColors {
    val bg = Color(0xFF1E1E1E)
    val fg = Color(0xFFD4D4D4)
}
