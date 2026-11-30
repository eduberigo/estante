package com.eduberigo.estante

import android.content.Context
import android.util.Log
import kotlinx.coroutines.launch
import java.io.File

/** Teste automático (só roda quando o app é aberto com o extra "selftest"; usado no emulador). */
object SelfTest {
    fun run(ctx: Context, path: String) {
        AppScope.launch {
            val tag = "ESTANTE_SELFTEST"
            try {
                val dir = File(path)
                val files = dir.walkTopDown().filter { it.isFile }.toList()
                val pdfs = files.filter { Fs.kindOf(it) == Kind.PDF }
                val imgs = files.filter { Fs.kindOf(it) == Kind.IMAGE }
                Log.i(tag, "arquivos pdf=${pdfs.size} img=${imgs.size}")
                pdfs.firstOrNull()?.let { f ->
                    val d = openDoc(f)!!
                    val a = d.render(0, 800, 1200, false)
                    val b = d.render(0, 800, 1200, true)
                    Log.i(tag, "render sem recorte=${a?.width}x${a?.height} com recorte=${b?.width}x${b?.height}")
                    d.close()
                }
                imgs.firstOrNull()?.let { f ->
                    val d = openDoc(f)!!
                    Log.i(tag, "imagens em sequencia: paginas=${d.pageCount} inicio=${d.startPage}")
                }
                pdfs.firstOrNull()?.let { f ->
                    val d = openDoc(f)!!
                    val b = d.render(0, 800, 1200, true, Look.LEGIVEL)
                    Log.i(tag, "legivel ${b?.width}x${b?.height}")
                    imgs.firstOrNull()?.let { im ->
                        val e2 = openDoc(im)!!.render(0, 800, 1200, true, Look(true, 0.5f, -0.6f, -0.5f))
                        Log.i(tag, "legivel imagem ${e2?.width}x${e2?.height}")
                    }
                    d.close()
                }
                imgs.filter { it.name.startsWith("torta") }.forEach { f ->
                    val bmp = decodeImage(f, 1600, 2400)
                    val a = Enhance.skewAngle(bmp)
                    val fixed = Enhance.rotate(bmp, a)
                    Log.i(tag, "torta ${f.name}: angulo=$a depois=${Enhance.skewAngle(fixed)}")
                }
                pdfs.firstOrNull()?.let { f ->
                    val o = File(ctx.cacheDir, "legivel.pdf")
                    Export.enhanceFile(f, o, true, Look.LEGIVEL, null) { _, _ -> }
                    Log.i(tag, "arquivo legivel pdf bytes=${o.length()}")
                }
                imgs.firstOrNull { it.name.startsWith("torta") }?.let { f ->
                    val o = File(ctx.cacheDir, "legivel.jpg")
                    Export.enhanceFile(f, o, true, Look.LEGIVEL, null) { _, _ -> }
                    Log.i(tag, "arquivo legivel img bytes=${o.length()}")
                }
                val out = File(ctx.cacheDir, "teste-imagens.pdf")
                Export.imagesToPdf(imgs, out)
                Log.i(tag, "imagesToPdf ok bytes=${out.length()}")
                val s = Setlist("t", "Teste Export", (pdfs + imgs).map { SetItem(it.absolutePath) })
                val r = Export.binder(ctx, s, Flatten.Opts(true, true, false, true))
                Log.i(tag, "binder ok ${r.files.map { it.absolutePath + " " + it.length() }} pulados=${r.skipped}")
                val r2 = Export.separate(ctx, s, Flatten.Opts(true, true, true, false))
                Log.i(tag, "separados ok ${r2.files.size} pulados=${r2.skipped}")
                Log.i(tag, "txt ${Export.txt(s).length()}")
                pdfs.firstOrNull()?.let { f ->
                    val n = FileNotes()
                        .add(0, Ann("pen", -65536, 0.0035f, listOf(0.1f, 0.1f, 0.2f, 0.2f)))
                        .add(1, Ann("finger", -16777216, 0.03f, listOf(0.5f, 0.5f), "3"))
                        .copy(anchors = listOf(Anchor("Coda", 1, 0.1f, 0.6f)), jumps = listOf(Jump("Coda", 0, 0.9f, 0.9f)))
                    AnnStore.save(ctx, f.absolutePath, n)
                    val back = AnnStore.load(ctx, f.absolutePath)
                    Log.i(tag, "anotacoes ok=${back == n} paginas=${back.pages.keys} ancoras=${back.anchors.size}")
                }
                pdfs.firstOrNull()?.let { f ->
                    val o = File(ctx.cacheDir, "recortado.pdf")
                    Export.cropFile(f, o) { android.graphics.RectF(0.1f, 0.05f, 0.9f, 0.5f) }
                    val d = openDoc(o)!!
                    val b = d.render(0, 800, 1200, false)
                    Log.i(tag, "recorte gravado pdf: ${b?.width}x${b?.height} (esperado mais largo que alto)")
                    d.close()
                    val m = openDoc(f)!!.render(0, 800, 1200, false, null, android.graphics.RectF(0f, 0f, 1f, 0.5f))
                    Log.i(tag, "recorte manual tela: ${m?.width}x${m?.height}")
                }
                val ab = AppBackup.create(ctx)
                Log.i(tag, "backup app ${ab.name} bytes=${ab.length()} restaurados=${AppBackup.restore(ctx, ab)}")
                val plan = LibraryBackup.plan(listOf(dir))
                Log.i(tag, "plano backup ${plan.files.size} arquivos ${plan.bytes} bytes")
                LibraryBackup.start(ctx, listOf(dir.absolutePath), File(ctx.getExternalFilesDir(null), "bk").absolutePath)
                var w = 0
                while (w < 40 && (LibraryBackup.progress.value.running || LibraryBackup.progress.value.result == null)) {
                    kotlinx.coroutines.delay(250); w++
                }
                Log.i(tag, "backup partituras: ${LibraryBackup.progress.value.result}")
                pdfs.firstOrNull()?.let { f ->
                    val o1 = File(ctx.cacheDir, "flat-vetor.pdf")
                    Flatten.process(ctx, f, o1, Flatten.Opts(true, true, false, true))
                    val o2 = File(ctx.cacheDir, "flat-imagem.pdf")
                    AnnStore.save(ctx, f.absolutePath, AnnStore.load(ctx, f.absolutePath).copy(look = Look.LEGIVEL))
                    Flatten.process(ctx, f, o2, Flatten.Opts(true, true, true, false))
                    val links = com.tom_roush.pdfbox.pdmodel.PDDocument.load(o1).use { d -> d.pages.sumOf { it.annotations.size } }
                    Log.i(tag, "flatten vetor bytes=${o1.length()} links=$links imagem bytes=${o2.length()} original=${f.length()}")
                }
                run {
                    val saved = Meta.partFreq
                    val savedSolo = Meta.soloFreq
                    val names = listOf(
                        "Your Song - Elton John - X - pop - C - 64", "elton john - rocket man",
                        "ELTON JOHN - Tiny Dancer", "Kiki Dee - I Got the Music in Me",
                        "Don't Go Breaking My Heart - Elton John & Kiki Dee", "Hold Me Closer - Elton John feat. Britney Spears",
                        "Simon & Garfunkel - The Boxer", "Simon & Garfunkel - Mrs Robinson",
                    )
                    Meta.buildFreq(names.asSequence())
                    names.forEach { n ->
                        val i = Meta.info(n)
                        Log.i(tag, "artista '$n' -> ${i.artist} -> ${i.artist?.let { Meta.artistsOf(it) }} chave=${i.artist?.let { a -> Meta.artistsOf(a).map { Meta.key(it) } }}")
                    }
                    Meta.partFreq = saved
                    Meta.soloFreq = savedSolo
                }
                run {
                    // Biblioteca grande simulada: 20 mil nomes.
                    val big = File(ctx.getExternalFilesDir(null), "grande").apply { mkdirs() }
                    if ((big.list()?.size ?: 0) < 20000) {
                        for (i in 1..20000) File(big, "Musica ${i % 997} - Artista ${i % 311} - X - pop - C - ${60 + i % 100} ($i).pdf").createNewFile()
                    }
                    var t = System.currentTimeMillis()
                    val listed = Fs.list(big)
                    Log.i(tag, "desempenho: listar+ordenar ${listed.size} arquivos = ${System.currentTimeMillis() - t} ms")
                    t = System.currentTimeMillis()
                    val infos = listed.map { Meta.info(it.file.nameWithoutExtension) }
                    Log.i(tag, "desempenho: ler artista/título de ${infos.size} = ${System.currentTimeMillis() - t} ms")
                    t = System.currentTimeMillis()
                    val sorted = infos.sortedWith(Comparator { a, b -> NaturalOrder.compare(a.title, b.title) })
                    Log.i(tag, "desempenho: ordenar ${sorted.size} títulos = ${System.currentTimeMillis() - t} ms")
                }
                Log.i(tag, "FIM OK")
            } catch (e: Throwable) {
                Log.e(tag, "FALHOU", e)
            }
        }
    }

    /** Imagens → PDF sem perda: gera arquivos de teste e os PDFs (o script do emulador confere os bytes). */
    fun lossless(ctx: Context) {
        AppScope.launch {
            val tag = "ESTANTE_SEMPERDA"
            try {
                val dir = File(ctx.getExternalFilesDir(null), "semperda").apply { deleteRecursively(); mkdirs() }
                // a.jpg: 3000 x 4000 colorida; b.png: 2480 x 3508 em cinza; c.jpg: cópia de a.jpg com rotação 90° na EXIF.
                val a = File(dir, "a.jpg")
                android.graphics.Bitmap.createBitmap(3000, 4000, android.graphics.Bitmap.Config.ARGB_8888).also { bm ->
                    val cv = android.graphics.Canvas(bm)
                    cv.drawColor(android.graphics.Color.WHITE)
                    val p = android.graphics.Paint().apply { color = android.graphics.Color.rgb(200, 30, 30); strokeWidth = 6f }
                    for (i in 0 until 60) cv.drawLine(100f, 100f + i * 60, 2900f, 140f + i * 60, p)
                    a.outputStream().use { bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                    bm.recycle()
                }
                val b = File(dir, "b.png")
                android.graphics.Bitmap.createBitmap(2480, 3508, android.graphics.Bitmap.Config.ARGB_8888).also { bm ->
                    val cv = android.graphics.Canvas(bm)
                    cv.drawColor(android.graphics.Color.WHITE)
                    val p = android.graphics.Paint().apply { color = android.graphics.Color.rgb(90, 90, 90); strokeWidth = 3f }
                    for (i in 0 until 80) cv.drawLine(80f, 120f + i * 40, 2400f, 120f + i * 40, p)
                    b.outputStream().use { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    bm.recycle()
                }
                val c = File(dir, "c.jpg")
                a.copyTo(c, overwrite = true)
                android.media.ExifInterface(c.absolutePath).apply {
                    setAttribute(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_ROTATE_90.toString())
                    saveAttributes()
                }
                Export.imagesToPdf(listOf(a, b, c), File(dir, "salvar.pdf"))
                Flatten.process(ctx, a, File(dir, "exportar.pdf"), Flatten.Opts(true, true, false, true))
                Export.merge(ctx, listOf(a to "a", b to "b"), File(dir, "juntar.pdf"), Flatten.Opts(true, true, false, true))
                // Imagens trazidas pelo teste (JPEG em cinza, JPEG CMYK, PNG colorido…), uma página cada.
                File(android.os.Environment.getExternalStorageDirectory(), "Partituras/semperda-in").listFiles()
                    ?.filter { it.isFile }?.sortedBy { it.name }?.takeIf { it.isNotEmpty() }
                    ?.let { Export.imagesToPdf(it, File(dir, "extras.pdf")) }
                Log.i(tag, "PRONTO ${dir.absolutePath}")
            } catch (e: Throwable) {
                Log.e(tag, "FALHOU", e)
            }
        }
    }
}
