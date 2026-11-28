package org.sshmask.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.sshmask.core.IconKind
import org.sshmask.core.IconRef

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

/** @return l'image rendue à [px] × [px], ou null si le contenu est invalide. */
private fun decode(icon: IconRef, px: Int): ImageBitmap? = try {
    when (icon.kind) {
        IconKind.PNG -> {
            val bytes = Base64.decode(icon.data, Base64.DEFAULT)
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
            val text = if (icon.base64) String(Base64.decode(icon.data, Base64.DEFAULT), Charsets.UTF_8) else icon.data
            val svg = SVG.getFromString(text)
            // le document est mis à l'échelle du carré demandé (viewBox respectée, proportions conservées)
            svg.setDocumentWidth(px.toFloat())
            svg.setDocumentHeight(px.toFloat())
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            svg.renderToCanvas(Canvas(bmp))
            bmp.asImageBitmap()
        }
    }
} catch (e: Exception) {
    null
}
