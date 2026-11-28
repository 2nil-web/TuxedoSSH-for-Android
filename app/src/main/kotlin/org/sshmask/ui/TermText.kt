package org.sshmask.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import org.sshmask.core.AnsiColors
import org.sshmask.core.Style
import org.sshmask.core.TermLine

private fun colorOf(c: Int): Color? = when {
    c == Style.DEFAULT -> null
    (c and Style.TRUECOLOR) != 0 -> Color(0xFF000000.toInt() or (c and 0xFFFFFF))
    else -> Color(0xFF000000.toInt() or AnsiColors.rgb(c))
}

fun Style.toSpanStyle(): SpanStyle {
    var fgc = colorOf(fg)
    var bgc = colorOf(bg)
    if ((flags and Style.REVERSE) != 0) {
        val nf = bgc ?: TermColors.bg
        val nb = fgc ?: TermColors.fg
        fgc = nf
        bgc = nb
    }
    if ((flags and Style.DIM) != 0) fgc = (fgc ?: TermColors.fg).copy(alpha = 0.6f)
    val decorations = ArrayList<TextDecoration>()
    if ((flags and Style.UNDERLINE) != 0) decorations.add(TextDecoration.Underline)
    if ((flags and Style.STRIKE) != 0) decorations.add(TextDecoration.LineThrough)
    return SpanStyle(
        color = fgc ?: Color.Unspecified,
        background = bgc ?: Color.Unspecified,
        fontWeight = if ((flags and Style.BOLD) != 0) FontWeight.Bold else null,
        fontStyle = if ((flags and Style.ITALIC) != 0) FontStyle.Italic else null,
        textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
    )
}

fun TermLine.toAnnotated(): AnnotatedString = buildAnnotatedString {
    if (spans.isEmpty()) append(" ") // une ligne vide garde sa hauteur
    for (s in spans) {
        withStyle(s.style.toSpanStyle()) { append(s.text) }
    }
}

@Composable
fun TermLineText(line: TermLine, fontSize: TextUnit) {
    val text = remember(line) { line.toAnnotated() }
    BasicText(
        text = text,
        style = TextStyle(
            color = TermColors.fg,
            fontFamily = FontFamily.Monospace,
            fontSize = fontSize,
            lineHeight = fontSize * 1.25f,
        ),
        softWrap = false,
    )
}
