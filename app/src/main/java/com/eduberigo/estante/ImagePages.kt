package com.eduberigo.estante

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Imagens em páginas de PDF SEM PERDA:
 * - JPEG (sem rotação na EXIF): o arquivo vai para dentro do PDF exatamente como é (mesmos bytes,
 *   mesma resolução, mesmo tamanho);
 * - outros formatos (PNG, WebP, HEIC…) ou JPEG girado: resolução original, compressão sem perda
 *   (cinza em 8 bits quando a imagem é em tons de cinza, como quase toda partitura digitalizada).
 */
object ImagePages {
    /** Limite de memória: até ~36 megapixels (A4 a 600 dpi cabe inteiro). */
    private const val MAX_PIXELS = 36_000_000L

    fun addPage(doc: PDDocument, img: File) {
        val x = imageFor(doc, img)
        addPage(doc, x)
    }

    fun addPage(doc: PDDocument, x: PDImageXObject) {
        // Largura de uma folha A4 (595 pt); a altura segue a proporção. Só muda o tamanho "de papel":
        // os pixels são todos mantidos.
        val w = 595f
        val h = w * x.height / x.width
        val page = PDPage(PDRectangle(w, h))
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs -> cs.drawImage(x, 0f, 0f, w, h) }
    }

    fun imageFor(doc: PDDocument, img: File): PDImageXObject {
        val ext = img.extension.lowercase()
        if (ext == "jpg" || ext == "jpeg") {
            val orient = try {
                ExifInterface(img.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } catch (e: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            if (orient == ExifInterface.ORIENTATION_NORMAL || orient == ExifInterface.ORIENTATION_UNDEFINED) {
                try {
                    // Os bytes do JPEG entram como estão (sem recomprimir).
                    return img.inputStream().use { JPEGFactory.createFromStream(doc, it) }
                } catch (_: Throwable) {
                }
            }
        }
        val bmp = decodeFull(img)
        try {
            return lossless(doc, bmp)
        } finally {
            bmp.recycle()
        }
    }

    /** Imagem inteira, já na posição certa (EXIF), sem reduzir (a não ser acima de ~36 MP). */
    fun decodeFull(img: File): Bitmap {
        val src = ImageDecoder.createSource(img)
        return ImageDecoder.decodeBitmap(src) { d, info, _ ->
            val px = info.size.width.toLong() * info.size.height
            if (px > MAX_PIXELS) {
                val s = Math.sqrt(MAX_PIXELS.toDouble() / px)
                d.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
            }
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    /** Sem perda: tons de cinza em 8 bits quando a imagem é cinza; senão cores (Flate). */
    fun lossless(doc: PDDocument, bmp: Bitmap): PDImageXObject {
        val w = bmp.width
        val h = bmp.height
        val row = IntArray(w)
        var gray = true
        // 1) é tudo cinza (R = G = B)?
        run {
            for (y in 0 until h) {
                bmp.getPixels(row, 0, w, 0, y, w, 1)
                for (p in row) {
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    if (r != g || g != b || (p ushr 24) != 0xFF) {
                        gray = false
                        return@run
                    }
                }
            }
        }
        if (!gray) return LosslessFactory.createFromImage(doc, bmp)
        // 2) cinza: 1 byte por pixel, comprimido sem perda.
        val bos = ByteArrayOutputStream(w * h / 4)
        DeflaterOutputStream(bos, Deflater(Deflater.BEST_COMPRESSION), 64 * 1024).use { z ->
            val line = ByteArray(w)
            for (y in 0 until h) {
                bmp.getPixels(row, 0, w, 0, y, w, 1)
                for (i in 0 until w) line[i] = (row[i] and 0xFF).toByte()
                z.write(line)
            }
        }
        return PDImageXObject(doc, ByteArrayInputStream(bos.toByteArray()), COSName.FLATE_DECODE, w, h, 8, PDDeviceGray.INSTANCE)
    }
}
