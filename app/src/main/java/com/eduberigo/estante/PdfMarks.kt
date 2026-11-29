package com.eduberigo.estante

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateMapOf
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Anotações feitas em outros apps (caneta, marca-texto, texto, carimbos…) gravadas dentro do PDF.
 * O leitor de PDF do Android não desenha essas anotações. Então, para cada PDF aberto, o app confere
 * (em segundo plano) se ele tem anotações; se tiver, faz uma cópia "achatada" (anotações desenhadas na
 * página) numa pasta de cache e passa a mostrar essa cópia. O arquivo original nunca é alterado.
 */
object PdfMarks {
    private class Info(val size: Long, val mtime: Long, val has: Boolean)

    private var ctx: Context? = null
    private val known = ConcurrentHashMap<String, Info>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "pdf-marcas").apply { priority = Thread.MIN_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())

    /** Muda quando a cópia com as anotações de um arquivo fica pronta (a tela recarrega). */
    val version = mutableStateMapOf<String, Int>()

    private fun listFile(c: Context) = File(c.filesDir, "pdf-marcas.tsv")
    private fun dir(c: Context) = File(c.cacheDir, "marcas").apply { mkdirs() }

    fun init(c: Context) {
        if (ctx != null) return
        ctx = c.applicationContext
        try {
            listFile(c).takeIf { it.exists() }?.readLines()?.forEach { line ->
                val p = line.split('\t')
                if (p.size == 4) known[p[0]] = Info(p[1].toLongOrNull() ?: -1, p[2].toLongOrNull() ?: -1, p[3] == "1")
            }
        } catch (_: Exception) {
        }
    }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun copyFor(c: Context, f: File) = File(dir(c), "${md5(f.absolutePath)}-${f.length()}-${f.lastModified()}.pdf")

    /** O arquivo a desenhar: a cópia com as anotações, se já existir; senão o próprio PDF. */
    fun renderFile(f: File): File {
        val c = ctx ?: return f
        val i = known[f.absolutePath] ?: return f
        if (!i.has || i.size != f.length() || i.mtime != f.lastModified()) return f
        val copy = copyFor(c, f)
        return if (copy.exists()) copy else f
    }

    /** Este PDF tem anotações de outro app (e a cópia está pronta)? Usado na chave das miniaturas. */
    fun hasCopy(f: File): Boolean = renderFile(f) != f

    /** Confere o PDF em segundo plano (uma vez por versão do arquivo). */
    fun ensure(f: File) {
        val c = ctx ?: return
        val path = f.absolutePath
        val i = known[path]
        if (i != null && i.size == f.length() && i.mtime == f.lastModified() && (!i.has || copyFor(c, f).exists())) return
        if (!pending.add(path)) return
        worker.execute {
            try {
                val size = f.length()
                val mtime = f.lastModified()
                val out = copyFor(c, f)
                val tmp = File(out.path + ".tmp")
                val has = try {
                    flatten(f, tmp)
                } catch (e: Throwable) {
                    false
                }
                if (has) tmp.renameTo(out) else tmp.delete()
                known[path] = Info(size, mtime, has)
                save(c)
                if (has) {
                    trim(c)
                    main.post { version[path] = (version[path] ?: 0) + 1 }
                }
            } finally {
                pending.remove(path)
            }
        }
    }

    /**
     * Desenha na página as anotações visíveis (com aparência própria) e tira-as da lista de anotações.
     * Links, campos de formulário e balões (popups) ficam como estão. Devolve true se desenhou alguma.
     */
    internal fun flatten(src: File, out: File): Boolean {
        PDDocument.load(src, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            if (doc.isEncrypted) doc.setAllSecurityToBeRemoved(true)
            var any = false
            for (page in doc.pages) {
                val annots = try { page.annotations } catch (e: Exception) { continue }
                if (annots.isEmpty()) continue
                val keep = mutableListOf<PDAnnotation>()
                var cs: PDPageContentStream? = null
                var drew = false
                for (a in annots) {
                    val sub = a.subtype ?: ""
                    if (a is PDAnnotationLink || a is PDAnnotationWidget || sub == "Popup" || a.isHidden || a.isNoView) {
                        keep.add(a)
                        continue
                    }
                    var ap = try { a.normalAppearanceStream } catch (e: Exception) { null }
                    if (ap == null) {
                        // Alguns apps não gravam a aparência: o PdfBox tenta montar (caneta, marca-texto, formas).
                        try {
                            a.javaClass.getMethod("constructAppearances", PDDocument::class.java).invoke(a, doc)
                        } catch (_: Throwable) {
                        }
                        ap = try { a.normalAppearanceStream } catch (e: Exception) { null }
                    }
                    val rect = a.rectangle
                    val bbox = ap?.bBox
                    if (ap == null || rect == null || bbox == null || rect.width <= 0f || rect.height <= 0f) {
                        keep.add(a)
                        continue
                    }
                    // Caixa da aparência depois da matriz dela (PDF 12.5.5) → encaixada no retângulo da anotação.
                    val m = ap.matrix
                    val xs = FloatArray(4)
                    val ys = FloatArray(4)
                    val px = floatArrayOf(bbox.lowerLeftX, bbox.upperRightX, bbox.lowerLeftX, bbox.upperRightX)
                    val py = floatArrayOf(bbox.lowerLeftY, bbox.lowerLeftY, bbox.upperRightY, bbox.upperRightY)
                    for (k in 0 until 4) {
                        xs[k] = m.scaleX * px[k] + m.shearX * py[k] + m.translateX
                        ys[k] = m.shearY * px[k] + m.scaleY * py[k] + m.translateY
                    }
                    val minX = xs.min()
                    val minY = ys.min()
                    val tw = xs.max() - minX
                    val th = ys.max() - minY
                    if (tw <= 0f || th <= 0f) {
                        keep.add(a)
                        continue
                    }
                    val sx = rect.width / tw
                    val sy = rect.height / th
                    if (cs == null) cs = PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true)
                    cs.saveGraphicsState()
                    cs.transform(Matrix(sx, 0f, 0f, sy, rect.lowerLeftX - minX * sx, rect.lowerLeftY - minY * sy))
                    cs.drawForm(ap)
                    cs.restoreGraphicsState()
                    drew = true
                }
                cs?.close()
                if (drew) {
                    page.annotations = keep
                    any = true
                }
            }
            if (any) doc.save(out)
            return any
        }
    }

    private fun save(c: Context) {
        try {
            listFile(c).writeText(known.entries.joinToString("") { (p, i) -> "$p\t${i.size}\t${i.mtime}\t${if (i.has) 1 else 0}\n" })
        } catch (_: Exception) {
        }
    }

    /** Cache limitado a ~800 MB: apaga as cópias mais antigas. */
    private fun trim(c: Context) {
        val files = dir(c).listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total < 800L * 1024 * 1024) break
            total -= f.length()
            f.delete()
        }
    }
}
