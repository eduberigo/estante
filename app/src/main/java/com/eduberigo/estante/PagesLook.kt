package com.eduberigo.estante

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Dois PDFs são a mesma partitura? Compara a imagem das páginas, não os bytes: um PDF que passou por OCR ou foi
 * regravado muda por dentro (datas, número de série) mas aparece igual na tela.
 */
object PagesLook {
    private const val W = 700
    private var file: File? = null
    private val seen = HashMap<String, Boolean>()

    /** O que já foi comparado fica guardado (se parar no meio, continua de onde estava). */
    fun init(ctx: Context) {
        if (file != null) return
        file = File(ctx.filesDir, "copias-imagem.tsv").also { f ->
            try {
                if (f.exists()) f.forEachLine { l -> l.lastIndexOf('\t').let { i -> if (i > 0) seen[l.substring(0, i)] = l.endsWith("1") } }
            } catch (_: Exception) {
            }
        }
    }

    fun same(a: ScanFile, b: ScanFile): Boolean {
        fun id(f: ScanFile) = "${f.path}\t${f.size}\t${File(f.path).lastModified()}"
        val k = id(a) + "\t" + id(b)
        seen[k]?.let { return it }
        val r = try {
            compare(File(a.path), File(b.path))
        } catch (_: Throwable) {   // com senha, estragado…: na dúvida, não é cópia
            false
        }
        seen[k] = r
        try { file?.appendText("$k\t${if (r) 1 else 0}\n") } catch (_: Exception) {}
        return r
    }

    private fun <T> open(f: File, block: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            val r = PdfRenderer(fd)
            try { block(r) } finally { r.close() }
        }

    /** Páginas olhadas: todas até 12; em livros grandes, 12 espalhadas do começo ao fim. */
    internal fun sample(n: Int): List<Int> = if (n <= 12) (0 until n).toList() else (0 until 12).map { it * (n - 1) / 11 }.distinct()

    private fun compare(a: File, b: File): Boolean = open(a) { ra ->
        open(b) { rb ->
            if (ra.pageCount != rb.pageCount || ra.pageCount == 0) return@open false
            var ink = false
            for (i in sample(ra.pageCount)) {
                val x = pixels(ra, i)
                val y = pixels(rb, i)
                if (x.size != y.size) return@open false
                var diff = 0
                for (p in x.indices) {
                    val g = (x[p] shr 8) and 255
                    val h = (y[p] shr 8) and 255
                    if (g < 128) ink = true
                    if (kotlin.math.abs(g - h) > 64 && ++diff > 20) return@open false
                }
            }
            ink   // páginas todas em branco não provam nada
        }
    }

    private fun pixels(r: PdfRenderer, i: Int): IntArray {
        val page = r.openPage(i)
        try {
            val h = (W.toFloat() * page.height / page.width).toInt().coerceIn(1, W * 3)
            val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
            try {
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return IntArray(W * h).also { bmp.getPixels(it, 0, W, 0, 0, W, h) }
            } finally {
                bmp.recycle()
            }
        } finally {
            page.close()
        }
    }
}
