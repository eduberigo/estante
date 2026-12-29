package com.eduberigo.estante

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.view.WindowManager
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
 * Lê a primeira e a última página de cada música: se é partitura (tem pauta) ou cifra, o que está escrito no alto e
 * no pé da página. Não muda nenhum arquivo; o resultado é uma lista para conferir nomes e páginas que faltam.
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
                if (f.exists()) f.forEachLine { l -> l.indexOf('\t').let { i -> if (i > 0) seen[l.substring(0, i)] = l.substring(i + 1) } }
            } catch (_: Exception) {
            }
        }
    }

    private fun key(f: File) = "$VERSION:${f.length()}:${f.lastModified()}"

    fun stop() { job?.cancel(); step = Step.Idle }
    fun ok() { step = Step.Idle }

    private class Page(val staves: Int, val tabs: Int, val lines: List<String>, val top: String, val bottom: String)

    private fun clean(s: String) = s.replace(Regex("[\\t\\r\\n|]+"), " ").trim()

    private fun look(bmp: Bitmap, rec: com.google.mlkit.vision.text.TextRecognizer): Page {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        val g = ByteArray(w * h) { i -> val p = px[i]; (((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10).toByte() }
        val c = StaffFind.count(g, w, h)
        val t = Tasks.await(rec.process(InputImage.fromBitmap(bmp, 0)), 60, TimeUnit.SECONDS)
        val l = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }.sortedBy { it.boundingBox!!.top }
        // Altura da letra (em % da página) vai junto: o título costuma ser a maior.
        fun show(x: List<com.google.mlkit.vision.text.Text.Line>) = x.joinToString(" | ") { "${it.boundingBox!!.height() * 1000 / h}:${clean(it.text)}" }.take(400)
        return Page(c.staves, c.tabs, l.map { it.text }, show(l.filter { it.boundingBox!!.top < h * 0.28 }.take(9)), show(l.filter { it.boundingBox!!.top > h * 0.9 }.takeLast(4)))
    }

    private fun blank(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    /** paginas, tipo, pautas da 1ª, pautas da última, alto da 1ª, pé da 1ª, alto da última, pé da última */
    private fun read(f: File, rec: com.google.mlkit.vision.text.TextRecognizer): String {
        val pages = ArrayList<Page>()
        var n = 1
        if (f.extension.equals("pdf", true)) {
            ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                val r = PdfRenderer(fd)
                try {
                    n = r.pageCount
                    for (i in listOf(0, n - 1).distinct()) {
                        val p = r.openPage(i)
                        val b = try {
                            blank(W, (W.toFloat() * p.height / p.width).toInt().coerceIn(1, W * 2)).also { p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                        } finally {
                            p.close()
                        }
                        try { pages.add(look(b, rec)) } finally { b.recycle() }
                    }
                } finally {
                    r.close()
                }
            }
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            val raw = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(1, o.outWidth / W))) }) ?: error("imagem ilegível")
            val b = Bitmap.createScaledBitmap(raw, W, (W.toFloat() * raw.height / raw.width).toInt().coerceIn(1, W * 2), true)
            if (b !== raw) raw.recycle()
            try { pages.add(look(b, rec)) } finally { b.recycle() }
        }
        val a = pages.first()
        val z = pages.last()
        val kind = ChordText.kind(StaffCount(maxOf(a.staves, z.staves), a.tabs), if (pages.size > 1) a.lines + z.lines else a.lines)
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

    fun start(ctx: Context, dirs: List<File>) {
        job?.cancel()
        step = Step.Working("Listando os arquivos…")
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
                val todo = withContext(Dispatchers.IO) { files.filter { key(it) !in seen } }
                val next = AtomicInteger()
                val done = AtomicInteger(files.size - todo.size)
                val bad = AtomicInteger()
                val t0 = System.currentTimeMillis()
                val before = done.get()
                step = Step.Working("Lendo as páginas…", before, files.size)
                val log = file!!.appendingWriter()
                try {
                    withContext(Dispatchers.Default) {
                        repeat(WORKERS) {
                            launch {
                                val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                                try {
                                    while (true) {
                                        me.ensureActive()
                                        val f = todo.getOrNull(next.getAndIncrement()) ?: break
                                        val k = key(f)
                                        val r = try {
                                            read(f, rec)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Throwable) {   // com senha, estragado…
                                            bad.incrementAndGet()
                                            "0\tnão abriu\t0\t0\t\t\t\t"
                                        }
                                        seen[k] = r
                                        synchronized(log) { log.write("$k\t$r\n"); log.flush() }
                                        val n = done.incrementAndGet()
                                        if (n % 10 == 0) {
                                            val per = (System.currentTimeMillis() - t0) / (n - before).coerceAtLeast(1)
                                            val min = per * (files.size - n) / 60000
                                            val left = if (min < 1) "menos de 1 minuto" else if (min < 90) "uns $min minutos" else "umas ${(min + 30) / 60} horas"
                                            scope.launch { if (me.isActive) step = Step.Working("Lendo as páginas…", n, files.size, left) }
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
                step = Step.Done("${files.size} arquivos lidos." + if (bad.get() > 0) "\n\n${bad.get()} não abriram (com senha ou estragados)." else "")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                step = Step.Done("Parou: ${e.message}. O que já foi lido ficou guardado.")
            }
        }
    }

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
    val act = ctx as? Activity
    if (st is PageRead.Step.Working) DisposableEffect(Unit) {
        act?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { act?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    // Só a memória interna: o cartão fica para a etapa dos songbooks.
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
                        Text("O app olha a primeira e a última página de cada música da memória interna: separa partitura de cifra e lê o título escrito na folha. Nenhum arquivo é mudado, e funciona sem Internet.")
                        Button(onClick = { PageRead.start(ctx, roots()) }) { Text("Começar a ler") }
                        OutlinedButton(onClick = { PageRead.send(ctx, roots()) }) { Text("Enviar o que já foi lido…") }
                    }
                    is PageRead.Step.Working -> {
                        Text(st.text, style = MaterialTheme.typography.titleMedium)
                        if (st.total > 0) {
                            LinearProgressIndicator(progress = { st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
                            Text("${st.done} de ${st.total}" + if (st.left.isNotEmpty()) " • faltam ${st.left}" else "")
                        } else LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            "Deixe o tablet na tomada, com o app aberto. Se parar, na próxima vez continua de onde estava.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = PageRead::stop) { Text("Parar") }
                    }
                    is PageRead.Step.Done -> {
                        Text("Pronto", style = MaterialTheme.typography.titleLarge)
                        Text(st.text)
                        Button(onClick = { PageRead.send(ctx, roots()) }) { Text("Enviar a leitura…") }
                        OutlinedButton(onClick = PageRead::ok) { Text("OK") }
                    }
                }
            }
        }
    }
}
