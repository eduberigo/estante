package com.eduberigo.estante

/** O que há numa página, pelo desenho: pautas (5 linhas) e tablaturas (6 linhas). */
class StaffCount(val staves: Int, val tabs: Int)

/**
 * Acha pautas numa imagem em tons de cinza: 5 linhas com o mesmo espaço entre elas. Olha a página em tiras estreitas,
 * de cima a baixo, para aguentar foto torta; uma pauta só conta se aparecer em várias tiras, na mesma altura.
 */
object StaffFind {
    private const val STRIPS = 20

    fun count(g: ByteArray, w: Int, h: Int): StaffCount {
        if (w < 200 || h < 100) return StaffCount(0, 0)
        val sw = maxOf(16, w / 26)
        val five = ArrayList<IntArray>()   // tira, centro, espaço
        val six = ArrayList<IntArray>()
        for (s in 0 until STRIPS) {
            val x0 = (w * 0.06 + (w * 0.88 - sw) * s / (STRIPS - 1)).toInt()
            val lines = lines(g, w, h, x0, sw)
            var i = 0
            while (i < lines.size) {
                val n = run(lines, i)
                if (n == 5 || n == 6) {
                    val gap = (lines[i + n - 1] - lines[i]) / (n - 1f)
                    (if (n == 5) five else six).add(intArrayOf(s, ((lines[i] + lines[i + n - 1]) / 2).toInt(), gap.toInt()))
                    i += n
                } else i++
            }
        }
        return StaffCount(group(five), group(six))
    }

    /** Alturas das linhas horizontais finas que atravessam a tira. */
    private fun lines(g: ByteArray, w: Int, h: Int, x0: Int, sw: Int): FloatArray {
        val out = ArrayList<Float>()
        val block = maxOf(60, h / 10)
        var start = -1
        var thr = 0
        val hist = IntArray(256)
        for (y in 0..h) {
            var on = false
            if (y < h) {
                if (y % block == 0) {
                    // Fundo do papel neste trecho: assim sombra de foto não atrapalha.
                    hist.fill(0)
                    val y1 = minOf(h, y + block)
                    for (yy in y until y1) for (x in x0 until x0 + sw) hist[g[yy * w + x].toInt() and 255]++
                    var left = (y1 - y) * sw * 35 / 100
                    var v = 255
                    while (v > 0 && left - hist[v] > 0) left -= hist[v--]
                    thr = v - maxOf(28, v / 5)
                }
                var dark = 0
                for (x in x0 until x0 + sw) if ((g[y * w + x].toInt() and 255) < thr) dark++
                on = dark * 100 >= sw * 78
            }
            if (on) { if (start < 0) start = y }
            else if (start >= 0) {
                if (y - start <= maxOf(4, w / 220)) out.add((start + y - 1) / 2f)
                start = -1
            }
        }
        return out.toFloatArray()
    }

    /** Quantas linhas seguidas, a partir de [i], têm o mesmo espaço entre si. */
    private fun run(l: FloatArray, i: Int): Int {
        if (i + 4 >= l.size) return 1
        val gap = (l[i + 4] - l[i]) / 4
        if (gap < 3.5f || gap > 40f) return 1
        val tol = maxOf(1.1f, gap * 0.16f)
        for (k in 0 until 4) if (kotlin.math.abs(l[i + k + 1] - l[i + k] - gap) > tol) return 1
        var n = 5
        while (i + n < l.size && kotlin.math.abs(l[i + n] - l[i + n - 1] - gap) <= tol) n++
        return n
    }

    private fun group(hits: List<IntArray>): Int {
        val left = hits.sortedBy { it[0] }.toMutableList()
        var n = 0
        while (left.isNotEmpty()) {
            // Segue a pauta de tira em tira: a altura pode subir ou descer um pouco (folha torta).
            var last = left.removeAt(0)
            val strips = hashSetOf(last[0])
            val it = left.iterator()
            while (it.hasNext()) {
                val x = it.next()
                if (kotlin.math.abs(x[1] - last[1]) <= last[2] * 1.5f * (x[0] - last[0]).coerceIn(1, 3) && kotlin.math.abs(x[2] - last[2]) <= 2 && strips.add(x[0])) { last = x; it.remove() }
            }
            if (strips.size >= 3) n++
        }
        return n
    }
}

/** Linhas de acordes no texto lido da página ("C  Am7  F/A  G7"). */
object ChordText {
    private val chord = Regex("^\\(?[A-G](#|b|♯|♭)?(m|M|maj|Maj|min|dim|aug|sus|add|º|°|\\+|-|Δ|ø)?[0-9]{0,2}[M+º°-]?(\\(?[#b+-]?[0-9]{1,2}[M+-]?([/,][#b+-]?[0-9]{1,2}[M+-]?)?\\)?)?(sus[24]?|add9)?(/[A-G](#|b)?)?\\)?$")

    fun isChord(t: String) = chord.matches(t)

    fun lines(text: List<String>): Int = text.count { l ->
        val t = l.trim().split(Regex("[\\s|]+")).filter { it.isNotEmpty() }
        t.isNotEmpty() && t.count(::isChord) * 10 >= t.size * 7
    }

    /** partitura, tablatura, cifra, texto ou outro. */
    fun kind(c: StaffCount, text: List<String>): String = when {
        c.staves > 0 -> "partitura"
        lines(text) >= 3 -> "cifra"
        c.tabs > 0 -> "tablatura"
        text.sumOf { it.count(Char::isLetter) } >= 120 -> "texto"
        else -> "outro"
    }
}
