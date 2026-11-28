package org.tuxssh

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import org.tuxssh.core.IconStyle
import org.tuxssh.data.Profile

/** Raccourcis d'écran d'accueil : un appui lance directement la connexion (comme « Ajouter à l'écran d'accueil » de Chrome). */
object Shortcuts {
    const val ACTION = "org.tuxssh.CONNECT"
    const val EXTRA_PROFILE = "org.tuxssh.PROFILE"

    fun isSupported(ctx: Context): Boolean = try {
        ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)
    } catch (e: Exception) {
        false
    }

    /** Identifiant stable du raccourci : il doit rester le même lors des sauvegardes/restaurations Android. */
    fun idOf(id: String) = "conn-$id"

    private fun idOf(p: Profile) = idOf(p.id)

    private fun info(ctx: Context, p: Profile): ShortcutInfoCompat {
        val label = p.name.ifEmpty { p.host }.ifEmpty { "TuxedoSSH" }
        val intent = Intent(ctx, MainActivity::class.java).setAction(ACTION).putExtra(EXTRA_PROFILE, p.id)
        return ShortcutInfoCompat.Builder(ctx, idOf(p))
            .setShortLabel(label.take(24))
            .setLongLabel(label)
            .setIcon(IconCompat.createWithAdaptiveBitmap(bitmap(p)))
            .setIntent(intent)
            .build()
    }

    /**
     * Propose les connexions au long-appui sur l'icône de l'application. Sur les lanceurs qui ignorent
     * requestPinShortcut() (Xiaomi/HyperOS entre autres), l'utilisateur peut ainsi glisser un raccourci
     * sur l'écran d'accueil depuis le menu de l'application.
     */
    fun publish(ctx: Context, profiles: List<Profile>) {
        try {
            val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(ctx)
            if (max > 0) ShortcutManagerCompat.setDynamicShortcuts(ctx, profiles.take(max).map { info(ctx, it) })
        } catch (e: Exception) {
            // Lanceur sans raccourcis dynamiques, quota atteint ou liste modifiée entre temps : sans importance.
        }
    }

    /**
     * Demande au lanceur d'épingler le raccourci (le système affiche sa propre confirmation).
     * @return false si la demande est refusée immédiatement ; true ne garantit PAS la création : le lanceur peut
     * l'ignorer silencieusement (permission constructeur « Raccourcis écran d'accueil » désactivée, etc.).
     */
    fun pin(ctx: Context, p: Profile): Boolean = try {
        isSupported(ctx) && ShortcutManagerCompat.requestPinShortcut(ctx, info(ctx, p), null)
    } catch (e: Exception) {
        false
    }

    /** Après une modification : les raccourcis déjà épinglés suivent le nouveau nom / la nouvelle icône. */
    fun refresh(ctx: Context, p: Profile) {
        try {
            ShortcutManagerCompat.updateShortcuts(ctx, listOf(info(ctx, p)))
        } catch (e: Exception) {
            // pas de raccourci épinglé pour cette connexion, ou lanceur sans prise en charge : sans importance
        }
    }

    /** Après une suppression : le raccourci épinglé est grisé par le lanceur plutôt que de lancer une connexion inexistante. */
    fun disable(ctx: Context, p: Profile) {
        try {
            ShortcutManagerCompat.disableShortcuts(ctx, listOf(idOf(p)), ctx.getString(R.string.shortcut_deleted))
        } catch (e: Exception) {
        }
    }

    /**
     * Icône du raccourci : image « adaptative » de 108 dp (ici 216 px) dont seul le centre reste visible après
     * découpe par le lanceur, d'où un fond plein et un motif contenu dans les 60 % centraux.
     */
    private fun bitmap(p: Profile): Bitmap {
        val size = 216
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = IconStyle.color(p.host, p.iconColor).toInt() }
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bg)
        if (p.icon.isNotEmpty()) {
            val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size * 0.42f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT
            }
            val y = size / 2f - (t.descent() + t.ascent()) / 2f
            c.drawText(p.icon, size / 2f, y, t)
        } else {
            val l = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                style = Paint.Style.STROKE
                strokeWidth = size * 0.045f
                strokeCap = Paint.Cap.ROUND
            }
            val u = size / 100f
            c.drawLine(33 * u, 38 * u, 46 * u, 50 * u, l)
            c.drawLine(46 * u, 50 * u, 33 * u, 62 * u, l)
            c.drawLine(53 * u, 63 * u, 68 * u, 63 * u, l)
        }
        return bmp
    }
}
