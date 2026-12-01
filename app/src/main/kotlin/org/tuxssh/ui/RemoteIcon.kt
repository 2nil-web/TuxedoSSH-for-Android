package org.tuxssh.ui

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tuxssh.core.IconKind
import org.tuxssh.core.IconRef

/**
 * Icône envoyée par le serveur (PNG ou SVG), affichée dans un carré de [size]. Le décodage se fait hors du fil
 * principal ; une icône illisible n'affiche rien (le bouton ou la carte reste utilisable).
 */
@Composable
fun RemoteIcon(icon: IconRef, size: Dp, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceIn(8, 512)
    val bitmap by produceState<ImageBitmap?>(null, icon, px) {
        value = withContext(Dispatchers.Default) { decode(icon, px) }
    }
    bitmap?.let { Image(it, contentDescription = null, modifier = modifier.size(size)) }
}

/**
 * Image du widget `image` : seules les URI `data:` sont chargées. [width] est exprimée en dp ; la hauteur suit
 * les proportions de l'image (ou [width] pour un SVG sans ratio exploitable).
 */
@Composable
fun RemoteImage(src: String, width: Int, alt: String, modifier: Modifier = Modifier) {
    val w = width.coerceIn(16, 512)
    val bitmap by produceState<ImageBitmap?>(null, src, w) {
        value = withContext(Dispatchers.Default) { decodeDataImage(src, w) }
    }
    bitmap?.let { Image(it, contentDescription = alt.ifEmpty { null }, modifier = modifier.width(w.dp)) }
}

/** @return l'image rendue à [px] × [px], ou null si le contenu est invalide. */
private fun decode(icon: IconRef, px: Int): ImageBitmap? {
    return try {
        when (icon.kind) {
            IconKind.PNG -> {
                val bytes = Base64.decode(b64(icon.data), Base64.DEFAULT)
                // lecture des dimensions d'abord : on refuse les images démesurées (bombe de décompression)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 4_000_000L) {
                    null
                } else {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }
            IconKind.SVG -> {
                val text = if (icon.base64) String(Base64.decode(b64(icon.data), Base64.DEFAULT), Charsets.UTF_8) else icon.data
                val svg = SVG.getFromString(text)
                // le document est mis à l'échelle du carré demandé (viewBox respectée, proportions conservées)
                svg.setDocumentWidth(px.toFloat())
                svg.setDocumentHeight(px.toFloat())
                val bmp = createBitmap(px, px)
                svg.renderToCanvas(Canvas(bmp))
                bmp.asImageBitmap()
            }
        }
    } catch (_: Exception) {
        null
    }
}

/** Base64 standard ou URL-safe (le cœur accepte les deux formes). */
private fun b64(data: String): String = data.replace('-', '+').replace('_', '/')

/** Décode une URI `data:image/…` en conservant les proportions (SVG : hauteur = largeur). */
private fun decodeDataImage(src: String, widthPx: Int): ImageBitmap? {
    return try {
        val comma = src.indexOf(',')
        if (!src.startsWith("data:image/") || comma < 0) return null
        val meta = src.substring(5, comma).lowercase()
        val data = src.substring(comma + 1)
        if (meta.contains("svg")) {
            val text = if (meta.contains("base64")) String(Base64.decode(b64(data), Base64.DEFAULT), Charsets.UTF_8) else data
            val svg = SVG.getFromString(text)
            val bounds = svg.documentViewBox
            val heightPx = if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                (widthPx.toFloat() * bounds.height() / bounds.width()).toInt().coerceIn(16, 512)
            } else widthPx
            val bmp = createBitmap(widthPx, heightPx)
            svg.setDocumentWidth(widthPx.toFloat())
            svg.setDocumentHeight(heightPx.toFloat())
            svg.renderToCanvas(Canvas(bmp))
            bmp.asImageBitmap()
        } else {
            val bytes = Base64.decode(b64(data), Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 4_000_000L) {
                null
            } else {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    } catch (_: Exception) {
        null
    }
}
