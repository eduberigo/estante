package com.eduberigo.estante

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import com.google.mlkit.vision.text.TextRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lê os songbooks do cartão, que são páginas soltas em imagem (centenas de milhares). Etapa 1: as primeiras e as últimas
 * páginas de cada livro, onde ficam os índices. Etapa 2: o resto. O texto vai para a busca; uma linha por página fica em
 * leitura-cartao.tsv, para achar onde começa cada música. Não muda nenhum arquivo.
 */
object CardRead {
    private const val EDGE = 15
    private const val BOOK = 20
    private const val WORKERS = 3
    private const val MIN_FREE = 1_500_000_000L
    private val exts = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")

    @Volatile var running = false
        private set

    fun onCard(p: String) = p.startsWith("/storage/") && !p.startsWith("/storage/emulated/")

    /** Pastas do cartão: as que estão na biblioteca ou, se nenhuma estiver, todas as do cartão. */
    fun roots(library: List<File>, volumes: List<Volume>): List<File> {
        val card = library.filter { onCard(it.path) }.ifEmpty { volumes.map { it.dir }.filter { onCard(it.path) } }
        return card.flatMap { d ->
            if (volumes.any { it.dir.path == d.path }) d.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && f.name !in systemDirs }?.toList().orEmpty() else listOf(d)
        }.distinctBy { it.path }.let { l -> l.filter { d -> l.none { d.path.startsWith(it.path + "/") } } }
    }

    // ---- o que já foi lido: só um número por página na memória
    private var file: File? = null
    private val seen = HashSet<Long>()

    /** Um número de 64 bits para "caminho + página" (FNV-1a). */
    internal fun mark(path: String, page: Int): Long {
        var h = -0x340d631b7bdddcdbL
        for (c in "$path#$page") { h = h xor c.code.toLong(); h *= 0x100000001b3L }
        return h
    }

    private fun load(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "leitura-cartao.tsv")
        if (f.exists()) f.forEachLine { l ->
            val a = l.indexOf('\t')
            val b = if (a > 0) l.indexOf('\t', a + 1) else -1
            if (b > 0) l.substring(a + 1, b).toIntOrNull()?.takeIf { "\tnão abriu\t" !in l }?.let { seen.add(mark(l.substring(0, a), it)) }
        }
        file = f
    }

    private fun has(m: Long) = synchronized(seen) { m in seen }

    // ---- o que ler
    /** Uma imagem ([part] = 0) ou o começo e fim (1) ou o miolo (2) de um PDF. */
    private class Item(val f: File, val part: Int) { val mark get() = mark(f.path, -part) }

    private fun folders(d: File, out: MutableList<File>, job: Job) {
        job.ensureActive()
        out.add(d)
        for (f in d.listFiles().orEmpty().sortedBy { it.name.lowercase() }) {
            if (f.name.startsWith(".") || f.name == "Estante-Lixeira" || f.name == Copies.FOLDER || f.name == "Android") continue
            if ('.' in f.name && f.extension.lowercase().let { it in exts || it == "pdf" }) continue
            if (f.isDirectory && !Excluded.has(f.path)) folders(f, out, job)
        }
    }

    /** Páginas desta pasta para a etapa, ainda não lidas; [count] recebe quantas são ao todo. */
    private fun items(d: File, stage: Int, count: (Int) -> Unit): List<Item> {
        val all = d.listFiles().orEmpty().filter { !it.name.startsWith(".") && !Excluded.has(it.path) }
        val out = ArrayList<Item>()
        val pics = all.filter { it.extension.lowercase() in exts }
        for (b in CopiesPlan.books(pics.map { ScanFile(it.path, 0) })) {
            for (p in pick(b.pages.entries.map { (k, f) -> (k.substringBefore('.').toIntOrNull() ?: 0) to f.path }, stage)) out.add(Item(File(p), 0))
        }
        all.filter { it.extension.equals("pdf", true) }.forEach { out.add(Item(it, stage)) }
        count(out.size)
        return out.filter { !has(it.mark) && it.f.path !in ReadState.suspects }
    }

    /** Etapa 1: de um livro, as [EDGE] primeiras e as [EDGE] últimas páginas. Etapa 2: o miolo e as músicas soltas. */
    internal fun pick(pages: List<Pair<Int, String>>, stage: Int): List<String> {
        if (pages.size < BOOK) return if (stage == 1) emptyList() else pages.sortedBy { it.first }.map { it.second }
        val s = pages.sortedWith(compareBy({ it.first }, { it.second }))
        return s.filterIndexed { i, _ -> (i < EDGE || i >= s.size - EDGE) == (stage == 1) }.map { it.second }
    }

    private class NoCard : Exception("o cartão não está acessível")
    private class NoSpace : Exception("falta espaço na memória interna (deixe pelo menos 2 GB livres)")

    private fun free(ctx: Context) = try { StatFs(ctx.filesDir.path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

    /** Lê tudo o que falta. Devolve o texto do fim. */
    suspend fun run(ctx: Context, dirs: List<File>, me: Job, show: (PageRead.Step) -> Unit): String {
        running = true
        try {
            val folders = withContext(Dispatchers.IO) {
                load(ctx)
                ArrayList<File>().also { l -> dirs.forEach { folders(it, l, me) } }
            }
            var bad = 0
            var read = 0
            for (stage in 1..2) {
                val title = if (stage == 1) "Cartão, etapa 1 de 2: começo e fim de cada livro" else "Cartão, etapa 2 de 2: as outras páginas"
                var total = 0
                var todo = 0
                withContext(Dispatchers.IO) { for (d in folders) { me.ensureActive(); todo += items(d, stage) { total += it }.size } }
                if (todo == 0) continue
                val (n, b) = pass(ctx, folders, stage, title, total, todo, me, show)
                read += n; bad += b
            }
            return (if (read == 0) "Não há página nova para ler no cartão." else "$read páginas do cartão lidas agora.") +
                (if (bad > 0) "\n\n$bad não abriram (estragadas ou com senha)." else "") + PageRead.skipped()
        } finally {
            running = false
        }
    }

    private suspend fun pass(ctx: Context, folders: List<File>, stage: Int, title: String, total: Int, todo: Int, me: Job, show: (PageRead.Step) -> Unit): Pair<Int, Int> {
        val before = total - todo
        val done = AtomicInteger()
        val bad = AtomicInteger()
        val t0 = System.currentTimeMillis()
        show(PageRead.Step.Working(title, before, total))
        val log = java.io.FileWriter(file!!, true).buffered()
        val q = Channel<Item>(64)
        fun write(f: File, page: Int, rest: String) {
            synchronized(log) { log.write("${f.path}\t$page\t$rest\n"); log.flush() }
            synchronized(seen) { seen.add(mark(f.path, page)) }
        }
        try {
            coroutineScope {
                launch(Dispatchers.IO) {
                    for (d in folders) { me.ensureActive(); for (x in items(d, stage) {}) q.send(x) }
                    q.close()
                }
                repeat(WORKERS) {
                    launch(Dispatchers.Default) {
                        val rec = PageRead.recognizer()
                        try {
                            for (x in q) {
                                me.ensureActive()
                                try {
                                    ReadState.reading(ctx, x.f.path) { if (x.part == 0) write(x.f, 0, "1\t" + page(ctx, x.f, 0, 1, rec) { PageRead.image(x.f) })
                                    else { pdf(ctx, x, rec, me, ::write); write(x.f, -x.part, "0\tfim\t0\t0\t\t\t") } }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: java.util.concurrent.TimeoutException) {   // demorou demais: fica para a próxima
                                    bad.incrementAndGet()
                                } catch (e: Throwable) {
                                    if (!x.f.exists()) throw NoCard()
                                    bad.incrementAndGet()
                                    write(x.f, -x.part, "0\tnão abriu\t0\t0\t\t\t")
                                }
                                val n = done.incrementAndGet()
                                if (n % 500 == 1 && free(ctx) < MIN_FREE) throw NoSpace()
                                if (n % 10 == 0) show(PageRead.Step.Working(title, before + n, total, PageRead.left(t0, n, todo - n)))
                            }
                        } finally {
                            rec.close()
                        }
                    }
                }
            }
        } finally {
            log.close()
        }
        return done.get() to bad.get()
    }

    /** tipo, pautas, tablaturas, alto, pé e, se não há pauta (índice, capa, história), o texto todo com o lugar de cada linha. */
    private fun page(ctx: Context, f: File, i: Int, n: Int, rec: TextRecognizer, bmp: () -> android.graphics.Bitmap): String {
        val b = bmp()
        val p = try { PageRead.look(b, rec) } finally { b.recycle() }
        PageText.put(ctx, PageRead.key(f), f.path, n, i, p.lines)
        val text = if (p.staves > 0) "" else p.lines.joinToString("|") { l -> "${(l.box.left * 100).toInt()},${(l.box.top * 1000).toInt()},${(l.box.right * 100).toInt()}:${l.text}" }.take(8000)
        return listOf(ChordText.kind(StaffCount(p.staves, p.tabs), p.raw), p.staves, p.tabs, p.top, p.bottom, text).joinToString("\t")
    }

    private fun pdf(ctx: Context, x: Item, rec: TextRecognizer, me: Job, write: (File, Int, String) -> Unit) {
        ParcelFileDescriptor.open(x.f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            val r = PdfRenderer(fd)
            try {
                val n = r.pageCount
                for (i in 0 until n) {
                    if ((i < EDGE || i >= n - EDGE) != (x.part == 1) || has(mark(x.f.path, i + 1))) continue
                    me.ensureActive()
                    write(x.f, i + 1, "$n\t" + page(ctx, x.f, i, n, rec) { PageRead.draw(r, i) })
                }
            } finally {
                r.close()
            }
        }
    }

    /** O que já foi lido, mesmo pela metade. */
    fun zip(ctx: Context): File? {
        load(ctx)
        val f = file?.takeIf { it.length() > 0 } ?: return null
        val docs = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Estante").apply { mkdirs() }
        val out = File(docs, "Estante - leitura do cartao.zip")
        java.util.zip.ZipOutputStream(out.outputStream().buffered()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("cartao.tsv"))
            z.write("caminho\tpagina\tpaginas\ttipo\tpautas\ttabs\talto\tpe\ttexto\n".toByteArray())
            f.inputStream().buffered().use { it.copyTo(z) }
            z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("paradas.txt"))
            z.write(ReadState.report(ctx).toByteArray())
            z.closeEntry()
        }
        return out
    }
}
