package org.sshmask.core

/**
 * Style d'une cellule. Couleurs : [DEFAULT] (couleur par défaut du terminal), 0..255 (palette xterm),
 * ou [TRUECOLOR] | 0xRRGGBB.
 */
data class Style(val fg: Int = DEFAULT, val bg: Int = DEFAULT, val flags: Int = 0) {
    companion object {
        const val DEFAULT = -1
        const val TRUECOLOR = 0x01000000
        const val BOLD = 1
        const val ITALIC = 2
        const val UNDERLINE = 4
        const val REVERSE = 8
        const val DIM = 16
        const val STRIKE = 32
        val PLAIN = Style()
    }
}

class Span(val text: String, val style: Style)

/** Ligne figée, prête à être affichée. */
class TermLine(val spans: List<Span>) {
    val plain: String get() = spans.joinToString("") { it.text }
}

object AnsiColors {
    private val base16 = intArrayOf(
        0x2E3436, 0xCC0000, 0x4E9A06, 0xC4A000, 0x3465A4, 0x75507B, 0x06989A, 0xD3D7CF,
        0x555753, 0xEF2929, 0x8AE234, 0xFCE94F, 0x729FCF, 0xAD7FA8, 0x34E2E2, 0xEEEEEC,
    )

    /** Couleur RVB (0xRRGGBB) d'un index de la palette xterm 0..255. */
    fun rgb(index: Int): Int {
        val n = index.coerceIn(0, 255)
        return when {
            n < 16 -> base16[n]
            n < 232 -> {
                val v = n - 16
                val r = v / 36
                val g = (v / 6) % 6
                val b = v % 6
                (level(r) shl 16) or (level(g) shl 8) or level(b)
            }
            else -> {
                val gray = 8 + 10 * (n - 232)
                (gray shl 16) or (gray shl 8) or gray
            }
        }
    }

    private fun level(x: Int) = if (x == 0) 0 else 55 + 40 * x
}

/**
 * Tampon de terminal « défilant » : interprète les séquences ANSI usuelles (couleurs SGR, \r, \b, \t,
 * effacement de ligne, effacement d'écran, déplacements horizontaux) mais pas les applications plein écran.
 * Les séquences coupées entre deux appels à [write] sont gérées.
 */
class TerminalBuffer(private val maxLines: Int = 5000) {

    private class LineBuf {
        val chars = StringBuilder()
        val styles = ArrayList<Style>()
        var cache: TermLine? = null

        fun truncate(n: Int) {
            if (n < chars.length) {
                chars.setLength(n)
                styles.subList(n, styles.size).clear()
                cache = null
            }
        }
    }

    private enum class P { NORMAL, ESC, CSI, OSC, OSC_ESC, CHARSET }

    private val lines = ArrayList<LineBuf>().apply { add(LineBuf()) }
    private var row = 0
    private var col = 0
    private var cur = Style.PLAIN
    private var p = P.NORMAL
    private val csi = StringBuilder()

    fun write(s: String) {
        for (ch in s) put(ch)
    }

    fun clear() {
        lines.clear()
        lines.add(LineBuf())
        row = 0
        col = 0
    }

    fun snapshot(): List<TermLine> = lines.map { l ->
        l.cache ?: build(l).also { l.cache = it }
    }

    private fun build(l: LineBuf): TermLine {
        val n = l.chars.length
        val spans = ArrayList<Span>()
        var start = 0
        for (i in 1..n) {
            if (i == n || l.styles[i] != l.styles[start]) {
                spans.add(Span(l.chars.substring(start, i), l.styles[start]))
                start = i
            }
        }
        return TermLine(spans)
    }

    private fun put(ch: Char) {
        when (p) {
            P.NORMAL -> normal(ch)
            P.ESC -> when (ch) {
                '[' -> { csi.setLength(0); p = P.CSI }
                ']' -> p = P.OSC
                '(', ')', '*', '+' -> p = P.CHARSET
                '\u001b' -> p = P.ESC
                else -> p = P.NORMAL
            }
            P.CSI ->
                if (ch == '\u001b') {
                    p = P.ESC
                } else if (ch in '@'..'~') {
                    p = P.NORMAL
                    csiFinal(ch)
                } else if (csi.length < 64) {
                    csi.append(ch)
                }
            P.OSC -> when (ch) {
                '\u0007' -> p = P.NORMAL
                '\u001b' -> p = P.OSC_ESC
                else -> {}
            }
            P.OSC_ESC -> p = if (ch == '\\') P.NORMAL else if (ch == '\u001b') P.OSC_ESC else P.OSC
            P.CHARSET -> p = P.NORMAL
        }
    }

    private fun normal(ch: Char) {
        when {
            ch == '\u001b' -> p = P.ESC
            ch == '\n' -> lineFeed()
            ch == '\r' -> col = 0
            ch == '\b' -> if (col > 0) col--
            ch == '\t' -> col = (col / 8 + 1) * 8
            ch < ' ' || ch == '\u007f' -> {}
            else -> putChar(ch)
        }
    }

    private fun lineFeed() {
        row++
        if (row >= lines.size) {
            lines.add(LineBuf())
            if (lines.size > maxLines + 500) {
                val drop = lines.size - maxLines
                lines.subList(0, drop).clear()
                row = (row - drop).coerceAtLeast(0)
            }
        }
    }

    private fun putChar(ch: Char) {
        val l = lines[row]
        while (l.chars.length < col) {
            l.chars.append(' ')
            l.styles.add(Style.PLAIN)
        }
        if (col < l.chars.length) {
            l.chars.setCharAt(col, ch)
            l.styles[col] = cur
        } else {
            l.chars.append(ch)
            l.styles.add(cur)
        }
        l.cache = null
        col++
    }

    private fun arg(nums: List<Int>, i: Int, def: Int): Int = nums.getOrNull(i)?.takeIf { it > 0 } ?: def

    private fun csiFinal(f: Char) {
        val raw = csi.toString()
        if (raw.isNotEmpty() && raw[0] in "?>=<") return // modes privés : ignorés
        val nums = raw.split(';', ':').map { it.toIntOrNull() ?: 0 }
        when (f) {
            'm' -> sgr(nums)
            'K' -> eraseLine(nums[0])
            'J' -> eraseDisplay(nums[0])
            'A' -> row = (row - arg(nums, 0, 1)).coerceAtLeast(0)
            'B' -> row = (row + arg(nums, 0, 1)).coerceAtMost(lines.size - 1)
            'C' -> col += arg(nums, 0, 1)
            'D' -> col = (col - arg(nums, 0, 1)).coerceAtLeast(0)
            'G' -> col = arg(nums, 0, 1) - 1
            'H', 'f' -> col = arg(nums, 1, 1) - 1
            'P' -> {
                val l = lines[row]
                if (col < l.chars.length) {
                    val end = (col + arg(nums, 0, 1)).coerceAtMost(l.chars.length)
                    l.chars.delete(col, end)
                    l.styles.subList(col, end).clear()
                    l.cache = null
                }
            }
            'X' -> {
                val l = lines[row]
                val end = (col + arg(nums, 0, 1)).coerceAtMost(l.chars.length)
                for (i in col until end) {
                    l.chars.setCharAt(i, ' ')
                    l.styles[i] = Style.PLAIN
                }
                l.cache = null
            }
            else -> {}
        }
    }

    private fun eraseLine(mode: Int) {
        val l = lines[row]
        when (mode) {
            0 -> l.truncate(col)
            1 -> {
                val end = (col + 1).coerceAtMost(l.chars.length)
                for (i in 0 until end) {
                    l.chars.setCharAt(i, ' ')
                    l.styles[i] = Style.PLAIN
                }
                l.cache = null
            }
            2 -> l.truncate(0)
        }
    }

    private fun eraseDisplay(mode: Int) {
        when (mode) {
            0 -> {
                eraseLine(0)
                if (row + 1 < lines.size) lines.subList(row + 1, lines.size).clear()
            }
            2, 3 -> clear()
        }
    }

    private fun sgr(nums: List<Int>) {
        var i = 0
        while (i < nums.size) {
            when (val n = nums[i]) {
                0 -> cur = Style.PLAIN
                1 -> cur = cur.copy(flags = cur.flags or Style.BOLD)
                2 -> cur = cur.copy(flags = cur.flags or Style.DIM)
                3 -> cur = cur.copy(flags = cur.flags or Style.ITALIC)
                4 -> cur = cur.copy(flags = cur.flags or Style.UNDERLINE)
                7 -> cur = cur.copy(flags = cur.flags or Style.REVERSE)
                9 -> cur = cur.copy(flags = cur.flags or Style.STRIKE)
                22 -> cur = cur.copy(flags = cur.flags and (Style.BOLD or Style.DIM).inv())
                23 -> cur = cur.copy(flags = cur.flags and Style.ITALIC.inv())
                24 -> cur = cur.copy(flags = cur.flags and Style.UNDERLINE.inv())
                27 -> cur = cur.copy(flags = cur.flags and Style.REVERSE.inv())
                29 -> cur = cur.copy(flags = cur.flags and Style.STRIKE.inv())
                in 30..37 -> cur = cur.copy(fg = n - 30)
                39 -> cur = cur.copy(fg = Style.DEFAULT)
                in 40..47 -> cur = cur.copy(bg = n - 40)
                49 -> cur = cur.copy(bg = Style.DEFAULT)
                in 90..97 -> cur = cur.copy(fg = n - 90 + 8)
                in 100..107 -> cur = cur.copy(bg = n - 100 + 8)
                38, 48 -> {
                    var color = -2
                    val mode = nums.getOrNull(i + 1)
                    if (mode == 5) {
                        nums.getOrNull(i + 2)?.let { color = it.coerceIn(0, 255) }
                        i += 2
                    } else if (mode == 2) {
                        val r = nums.getOrElse(i + 2) { 0 }.coerceIn(0, 255)
                        val g = nums.getOrElse(i + 3) { 0 }.coerceIn(0, 255)
                        val b = nums.getOrElse(i + 4) { 0 }.coerceIn(0, 255)
                        color = Style.TRUECOLOR or (r shl 16) or (g shl 8) or b
                        i += 4
                    }
                    if (color != -2) cur = if (n == 38) cur.copy(fg = color) else cur.copy(bg = color)
                }
                else -> {}
            }
            i++
        }
    }
}
