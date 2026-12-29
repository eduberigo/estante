package com.eduberigo.estante

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lê as páginas das músicas. Primeiro a primeira e a última de cada uma: se é partitura (tem pauta) ou cifra, o que está
 * escrito no alto e no pé (lista para conferir nomes e páginas que faltam). Depois as do meio, só o texto, para a busca.
 * Não muda nenhum arquivo.
 */
object PageRead {
    sealed class Step {
        data object Idle : Step()
        class Working(val text: String, val done: Int = 0, val total: Int = 0, val left: String = "") : Step()
        class Done(val text: String) : Step()
    }

    var open by mutableStateOf(false)
    var step by mutableStateOf<Step>(Step.Idle)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private const val W = 1200
    private const val WORKERS = 3
    private const val VERSION = "1"

    // Guardado por tamanho e data do arquivo: continua valendo se ele mudar de pasta ou de nome.
    private var file: File? = null
    private val seen = ConcurrentHashMap<String, String>()

    private fun init(ctx: Context) {
        if (file != null) return
        file = File(ctx.filesDir, "leitura-paginas.tsv").also { f ->
            try {
                if (f.exists()) f.forEachLine { l -> l.indexOf('\t').let { i ->
                    // Os que não abriram são tentados de novo quando o app reabre: o aparelho pode ter dormido no meio.
                    if (i > 0 && !l.startsWith(BAD, i + 1)) seen[l.substring(0, i)] = l.substring(i + 1) } }
            } catch (_: Exception) {
            }
        }
    }

    /** No cartão há centenas de milhares de páginas soltas, com datas iguais: o nome entra junto para não confundir duas. */
    fun key(f: File) = "$VERSION:${f.length()}:${f.lastModified()}" + if (CardRead.onCard(f.path) && !isPdf(f)) ":" + Integer.toHexString(f.name.hashCode()) else ""

    private var app: Context? = null

    /** Guarda o que está sendo lido e liga o serviço que mantém a leitura com o tablet bloqueado. */
    private fun begin(ctx: Context, card: Boolean, dirs: List<File>, fromService: Boolean) {
        app = ctx.applicationContext
        ReadState.begin(ctx, card, dirs)
        if (!fromService) try {
            ReadService.start(ctx.applicationContext)
        } catch (e: Exception) {
            android.util.Log.w("Estante", "serviço da leitura", e)
        }
    }

    private fun finish(ctx: Context, s: Step) { ReadState.end(ctx); step = s }

    /** Continua a leitura que foi interrompida. */
    fun resume(ctx: Context, fromService: Boolean = false): Boolean {
        val a = ReadState.load(ctx) ?: return false
        Excluded.init(ctx.applicationContext)   // religado pelo Android, sem passar pela tela
        if (a.card) startCard(ctx, a.dirs, fromService) else start(ctx, a.dirs, fromService)
        return true
    }

    fun stop() { job?.cancel(); app?.let { ReadState.end(it) }; step = Step.Idle }

    /** Leitura do cartão: usa a mesma tela e o mesmo "Parar". */
    fun startCard(ctx: Context, dirs: List<File>, fromService: Boolean = false) {
        job?.cancel()
        step = Step.Working("Cartão: contando as páginas…")
        begin(ctx, true, dirs, fromService)
        job = scope.launch {
            val me = coroutineContext[Job]!!
            try {
                val r = CardRead.run(ctx, dirs, me) { s -> scope.launch { if (me.isActive) step = s } }
                finish(ctx, Step.Done(r))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                step = Step.Done("Parou: ${e.message}. O que já foi lido ficou guardado.")
            }
        }
    }

    fun sendCard(ctx: Context) {
        scope.launch {
            try {
                val zip = withContext(Dispatchers.IO) { CardRead.zip(ctx) }
                if (zip == null) Toast.makeText(ctx, "Ainda não há nada lido no cartão", Toast.LENGTH_LONG).show() else IndexExport.share(ctx, zip)
            } catch (e: Exception) {
                Toast.makeText(ctx, "Não deu certo: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
    fun ok() { step = Step.Idle }

    internal class Page(val staves: Int, val tabs: Int, val raw: List<String>, val lines: List<TextLine>, val top: String, val bottom: String)

    /** Espera a mesma leitura por alguns minutos: se o aparelho dormiu no meio, a imagem não pode ser descartada antes de acabar. */
    private fun <T> wait(t: com.google.android.gms.tasks.Task<T>): T {
        repeat(4) { try { return Tasks.await(t, 60, TimeUnit.SECONDS) } catch (_: java.util.concurrent.TimeoutException) { } }
        return Tasks.await(t, 60, TimeUnit.SECONDS)
    }

    private fun ocr(bmp: Bitmap, rec: com.google.mlkit.vision.text.TextRecognizer): List<com.google.mlkit.vision.text.Text.Line> =
        wait(rec.process(InputImage.fromBitmap(bmp, 0)))
            .textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }.sortedBy { it.boundingBox!!.top }

    /**
     * Linhas para a busca. A letra embaixo das notas vem em pedaços ("Yes - ter -", "day all my"): os que estão na mesma
     * altura e perto viram uma linha só, para a palavra ficar inteira.
     */
    private fun textLines(l: List<com.google.mlkit.vision.text.Text.Line>, w: Int, h: Int): List<TextLine> {
        val rows = ArrayList<Pair<StringBuilder, android.graphics.Rect>>()
        for (x in l.sortedBy { it.boundingBox!!.left }) {
            val b = x.boundingBox!!
            val row = rows.filter { (_, r) ->
                val over = minOf(r.bottom, b.bottom) - maxOf(r.top, b.top)
                over > minOf(r.height(), b.height()) * 0.6f && b.left - r.right < w * 0.3f && b.left > r.right - b.height()
            }.maxByOrNull { it.second.right }
            if (row == null) rows.add(StringBuilder(clean(x.text)) to android.graphics.Rect(b))
            else { row.first.append(' ').append(clean(x.text)); row.second.union(b) }
        }
        return rows.sortedBy { it.second.top }.map { (t, b) ->
            TextLine(t.toString(), android.graphics.RectF(b.left / w.toFloat(), b.top / h.toFloat(), b.right / w.toFloat(), b.bottom / h.toFloat()))
        }
    }

    internal fun clean(s: String) = s.replace(Regex("[\\t\\r\\n|]+"), " ").trim()

    internal fun look(bmp: Bitmap, rec: com.google.mlkit.vision.text.TextRecognizer): Page {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        val g = ByteArray(w * h) { i -> val p = px[i]; (((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10).toByte() }
        val c = StaffFind.count(g, w, h)
        val l = ocr(bmp, rec)
        // Altura da letra (em % da página) vai junto: o título costuma ser a maior.
        fun show(x: List<com.google.mlkit.vision.text.Text.Line>) = x.joinToString(" | ") { "${it.boundingBox!!.height() * 1000 / h}:${clean(it.text)}" }.take(400)
        return Page(c.staves, c.tabs, l.map { it.text }, textLines(l, w, h), show(l.filter { it.boundingBox!!.top < h * 0.28 }.take(9)), show(l.filter { it.boundingBox!!.top > h * 0.9 }.takeLast(4)))
    }

    private fun blank(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    internal fun draw(r: PdfRenderer, i: Int): Bitmap {
        val p = r.openPage(i)
        try {
            return blank(W, (W.toFloat() * p.height / p.width).toInt().coerceIn(1, W * 2)).also { p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        } finally {
            p.close()
        }
    }

    internal fun image(f: File): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        val raw = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(1, o.outWidth / W))) }) ?: error("imagem ilegível")
        val b = Bitmap.createScaledBitmap(raw, W, (W.toFloat() * raw.height / raw.width).toInt().coerceIn(1, W * 2), true)
        if (b !== raw) raw.recycle()
        return b
    }

    internal val isPdf: (File) -> Boolean = { it.extension.equals("pdf", true) }

    /** Lê só o texto das páginas [want] que ainda não foram lidas. [tick] a cada página. */
    fun texts(ctx: Context, f: File, want: (Int) -> List<Int>, rec: com.google.mlkit.vision.text.TextRecognizer, tick: (Int) -> Unit) {
        val k = key(f)
        val have = PageText.pages(ctx, k)
        fun one(b: Bitmap, n: Int, i: Int) {
            val l = try { textLines(ocr(b, rec), b.width, b.height) } finally { b.recycle() }
            PageText.put(ctx, k, f.path, n, i, l)
        }
        if (isPdf(f)) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            val r = PdfRenderer(fd)
            try {
                for (i in want(r.pageCount)) { if (i !in have) one(draw(r, i), r.pageCount, i); tick(i) }
            } finally {
                r.close()
            }
        } else { if (0 !in have) one(image(f), 1, 0); tick(0) }
    }

    fun recognizer() = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** paginas, tipo, pautas da 1ª, pautas da última, alto da 1ª, pé da 1ª, alto da última, pé da última */
    private fun read(ctx: Context, f: File, rec: com.google.mlkit.vision.text.TextRecognizer): String {
        val k = key(f)
        val pages = ArrayList<Page>()
        var n = 1
        if (f.extension.equals("pdf", true)) {
            ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                val r = PdfRenderer(fd)
                try {
                    n = r.pageCount
                    for (i in listOf(0, n - 1).distinct()) {
                        val b = draw(r, i)
                        try { pages.add(look(b, rec)) } finally { b.recycle() }
                        PageText.put(ctx, k, f.path, n, i, pages.last().lines)
                    }
                } finally {
                    r.close()
                }
            }
        } else {
            val b = image(f)
            try { pages.add(look(b, rec)) } finally { b.recycle() }
            PageText.put(ctx, k, f.path, 1, 0, pages.last().lines)
        }
        val a = pages.first()
        val z = pages.last()
        val kind = ChordText.kind(StaffCount(maxOf(a.staves, z.staves), a.tabs), if (pages.size > 1) a.raw + z.raw else a.raw)
        return listOf(n, kind, a.staves, z.staves, a.top, a.bottom, if (pages.size > 1) z.top else "", if (pages.size > 1) z.bottom else "").joinToString("\t")
    }

    private val exts = setOf("pdf", "jpg", "jpeg", "png", "webp")

    private fun list(d: File, out: MutableList<File>, job: Job) {
        job.ensureActive()
        for (f in d.listFiles() ?: return) {
            if (f.name.startsWith(".") || Excluded.has(f.path)) continue
            if (f.isFile) { if (f.extension.lowercase() in exts) out.add(f) }
            else if (f.name != "Estante-Lixeira" && f.name != Copies.FOLDER && f.name != "Android") list(f, out, job)
        }
    }

    // Primeiro o que está esperando esta leitura; o resto depois.
    private val first = listOf("/lorenza/", "/pastas antigas/", "/RBK", "/NRBK", "/real books nomeados/")
    private fun rank(p: String) = first.indexOfFirst { p.contains(it, true) }.let { if (it < 0) first.size else it }

    private const val BAD = "0\tnão abriu"

    private fun missing(f: File) = f.path !in ReadState.suspects && !seen.containsKey(key(f))

    fun start(ctx: Context, dirs: List<File>, fromService: Boolean = false) {
        job?.cancel()
        step = Step.Working("Listando os arquivos…")
        begin(ctx, false, dirs, fromService)
        job = scope.launch {
            val me = coroutineContext[Job]!!
            try {
                val files = withContext(Dispatchers.IO) {
                    init(ctx)
                    val l = ArrayList<File>()
                    val top = dirs.distinctBy { it.path }
                    top.filter { d -> top.none { d.path.startsWith(it.path + "/") } }.forEach { list(it, l, me) }
                    l.sortedWith(compareBy({ rank(it.path) }, { it.path }))
                }
                val todo = withContext(Dispatchers.IO) {
                    // Já lidos que mudaram de pasta ou de nome: atualiza o caminho.
                    PageText.touchAll(ctx, files.mapNotNull { f -> key(f).takeIf { seen.containsKey(it) }?.let { it to f.path } })
                    files.filter(::missing)
                }
                val next = AtomicInteger()
                val done = AtomicInteger(files.size - todo.size)
                val bad = AtomicInteger()
                val t0 = System.currentTimeMillis()
                val before = done.get()
                step = Step.Working(ONE, before, files.size)
                val log = file!!.appendingWriter()
                try {
                    withContext(Dispatchers.Default) {
                        repeat(WORKERS) {
                            launch {
                                val rec = recognizer()
                                try {
                                    while (true) {
                                        me.ensureActive()
                                        val f = todo.getOrNull(next.getAndIncrement()) ?: break
                                        val k = key(f)
                                        val r = try {
                                            ReadState.reading(ctx, f.path) { read(ctx, f, rec) }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: java.util.concurrent.TimeoutException) {   // demorou demais: fica para a próxima
                                            bad.incrementAndGet()
                                            null
                                        } catch (_: Throwable) {   // com senha, estragado…
                                            bad.incrementAndGet()
                                            "$BAD\t0\t0\t\t\t\t"
                                        }
                                        if (r != null) {
                                            seen[k] = r
                                            synchronized(log) { log.write("$k\t$r\n"); log.flush() }
                                        }
                                        val n = done.incrementAndGet()
                                        if (n % 10 == 0) {
                                            val left = left(t0, n - before, files.size - n)
                                            scope.launch { if (me.isActive) step = Step.Working(ONE, n, files.size, left) }
                                        }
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
                val mid = middle(ctx, files, me)
                finish(ctx, Step.Done("${files.size} arquivos lidos." + (if (mid > 0) " Nos que têm várias páginas, mais $mid páginas do meio, para a busca." else "") + (if (bad.get() > 0) "\n\n${bad.get()} não abriram (com senha ou estragados)." else "") + skipped()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                step = Step.Done("Parou: ${e.message}. O que já foi lido ficou guardado.")
            }
        }
    }

    private const val ONE = "Etapa 1 de 2: primeira e última página de cada música"
    private const val TWO = "Etapa 2 de 2: páginas do meio, para a busca"

    internal fun left(t0: Long, did: Int, todo: Int): String {
        val min = (System.currentTimeMillis() - t0) / did.coerceAtLeast(1) * todo / 60000
        return if (min < 1) "menos de 1 minuto" else if (min < 90) "uns $min minutos" else "umas ${(min + 30) / 60} horas"
    }

    /** Páginas do meio das músicas longas e dos livros em PDF: só o texto. Devolve quantas leu. */
    private suspend fun middle(ctx: Context, files: List<File>, me: Job): Int {
        val books = files.mapNotNull { f -> seen[key(f)]?.substringBefore('\t')?.toIntOrNull()?.takeIf { it > 2 && isPdf(f) && f.path !in ReadState.suspects }?.let { f to it } }.sortedBy { it.second }
        val total = books.sumOf { it.second - 2 }
        if (total == 0) return 0
        step = Step.Working(TWO, 0, total)
        val next = AtomicInteger()
        val done = AtomicInteger()
        val fresh = AtomicInteger()
        val t0 = System.currentTimeMillis()
        withContext(Dispatchers.Default) {
            repeat(WORKERS) {
                launch {
                    val rec = recognizer()
                    try {
                        while (true) {
                            me.ensureActive()
                            val (f, n) = books.getOrNull(next.getAndIncrement()) ?: break
                            val had = PageText.pages(ctx, key(f)).size
                            var i = 0
                            try {
                                if (had < n) ReadState.reading(ctx, f.path) { texts(ctx, f, { c -> (1 until c - 1).toList() }, rec) {
                                    me.ensureActive()
                                    i++
                                    if (i > had) fresh.incrementAndGet()
                                    val d = done.incrementAndGet()
                                    if (d % 10 == 0) {
                                        val l = if (fresh.get() > 0) left(t0, fresh.get(), total - d) else ""
                                        scope.launch { if (me.isActive) step = Step.Working(TWO, d, total, l) }
                                    }
                                } } else done.addAndGet(n - 2)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {   // uma página estragada não para o resto
                                android.util.Log.w("Estante", "leitura do meio: ${f.name}", e)
                                done.addAndGet((n - 2 - i).coerceAtLeast(0))
                            }
                        }
                    } finally {
                        rec.close()
                    }
                }
            }
        }
        return total
    }

    internal fun skipped() = ReadState.suspects.size.let { if (it == 0) "" else "\n\n$it ${if (it == 1) "arquivo ficou" else "arquivos ficaram"} de fora: o app fechou duas vezes enquanto lia." }

    private fun File.appendingWriter() = java.io.FileWriter(this, true).buffered()

    /** Junta tudo o que já foi lido (mesmo pela metade) e compartilha. */
    fun send(ctx: Context, dirs: List<File>) {
        scope.launch {
            try {
                val (zip, n) = withContext(Dispatchers.IO) {
                    init(ctx)
                    val l = ArrayList<File>()
                    dirs.distinctBy { it.path }.forEach { list(it, l, Job()) }
                    val docs = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Estante").apply { mkdirs() }
                    val out = File(docs, "Estante - leitura das paginas.zip")
                    var c = 0
                    java.util.zip.ZipOutputStream(out.outputStream().buffered()).use { z ->
                        z.putNextEntry(java.util.zip.ZipEntry("leitura.tsv"))
                        z.write("pasta\tarquivo\ttamanho\tpaginas\ttipo\tpautas_1\tpautas_ult\talto_1\tpe_1\talto_ult\tpe_ult\n".toByteArray())
                        for (f in l.distinctBy { it.path }) {
                            val r = seen[key(f)] ?: continue
                            z.write("${f.parent}\t${f.name.replace('\t', ' ')}\t${f.length()}\t$r\n".toByteArray()); c++
                        }
                        z.closeEntry()
                        z.putNextEntry(java.util.zip.ZipEntry("paradas.txt"))
                        z.write(ReadState.report(ctx).toByteArray())
                        z.closeEntry()
                    }
                    out to c
                }
                if (n == 0) Toast.makeText(ctx, "Ainda não há nada lido", Toast.LENGTH_LONG).show() else IndexExport.share(ctx, zip)
            } catch (e: Exception) {
                Toast.makeText(ctx, "Não deu certo: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Composable
fun PageReadScreen(state: ExplorerState, volumes: List<Volume>) {
    val ctx = LocalContext.current
    val st = PageRead.step
    // A leitura funciona sem o aviso; ele só mostra o andamento e o "Parar" com o tablet bloqueado.
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ask() { if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) perm.launch(Manifest.permission.POST_NOTIFICATIONS) }
    // O cartão é lido à parte: são os songbooks em páginas soltas.
    val cards = remember(volumes) { CardRead.roots(state.searchRoots(volumes), volumes) }
    var card by remember { mutableStateOf(CardRead.running) }
    fun roots() = state.searchRoots(volumes).filter { it.path.startsWith("/storage/emulated/") || it.path.startsWith("/sdcard/") }.flatMap { d ->
        if (volumes.any { it.dir.path == d.path }) d.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && f.name !in systemDirs }?.toList().orEmpty() else listOf(d)
    }
    FullDialog({ PageRead.open = false }) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { PageRead.open = false }, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fechar leitura") }
                Text("Ler as páginas", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                LookButton(state)
            }
            HorizontalDivider()
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (st) {
                    is PageRead.Step.Idle -> {
                        val cut = remember { ReadState.load(ctx) }
                        if (cut != null) {
                            Text("A leitura ${if (cut.card) "do cartão " else ""}foi interrompida", style = MaterialTheme.typography.titleMedium)
                            Text("O que já foi lido está guardado. " + remember { ReadState.lastExit(ctx) })
                            Button(onClick = { card = cut.card; ask(); PageRead.resume(ctx) }) { Text("Continuar a leitura") }
                            HorizontalDivider()
                        }
                        Text("O app lê o que está escrito nas músicas da memória interna. Serve para separar partitura de cifra, conferir os nomes e procurar pelo texto (letra, título, marcações). Nenhum arquivo é mudado, e funciona sem Internet.")
                        Button(onClick = { ask(); PageRead.start(ctx, roots()) }) { Text("Começar a ler") }
                        OutlinedButton(onClick = { PageRead.send(ctx, roots()) }) { Text("Enviar o que já foi lido…") }
                        if (cards.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Cartão", style = MaterialTheme.typography.titleMedium)
                            Text("São muitas páginas: leva várias noites. Primeiro vêm as 15 primeiras e as 15 últimas páginas de cada livro, onde ficam os índices; depois o resto. Pode parar e continuar quando quiser.")
                            Button(onClick = { card = true; ask(); PageRead.startCard(ctx, cards) }) { Text("Ler o cartão") }
                            OutlinedButton(onClick = { PageRead.sendCard(ctx) }) { Text("Enviar a leitura do cartão…") }
                        }
                    }
                    is PageRead.Step.Working -> {
                        Text(st.text, style = MaterialTheme.typography.titleMedium)
                        if (st.total > 0) {
                            LinearProgressIndicator(progress = { st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
                            Text("${st.done} de ${st.total}" + if (st.left.isNotEmpty()) " • faltam ${st.left}" else "")
                        } else LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            "Pode bloquear o tablet ou usar outro app: a leitura continua. Deixe na tomada.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = PageRead::stop) { Text("Parar") }
                        OutlinedButton(onClick = { if (CardRead.running) PageRead.sendCard(ctx) else PageRead.send(ctx, roots()) }) { Text("Enviar o que já foi lido…") }
                    }
                    is PageRead.Step.Done -> {
                        Text("Pronto", style = MaterialTheme.typography.titleLarge)
                        Text(st.text)
                        Button(onClick = { if (card) PageRead.sendCard(ctx) else PageRead.send(ctx, roots()) }) { Text("Enviar a leitura…") }
                        OutlinedButton(onClick = PageRead::ok) { Text("OK") }
                    }
                }
            }
        }
    }
}
