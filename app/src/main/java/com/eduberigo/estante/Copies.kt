package com.eduberigo.estante

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Separar cópias idênticas de uma pasta: acha livros e músicas repetidos (mesmo nome, mesmo conteúdo) e move as
 * cópias para "Estante-Duplicadas", no mesmo armazenamento, guardando de onde vieram. Nada é apagado e dá para
 * devolver tudo. Roda fora da tela: fechar a janela não interrompe.
 */
object Copies {
    const val FOLDER = "Estante-Duplicadas"
    private const val MAP = "mapa.tsv"

    sealed class Step {
        data object Idle : Step()
        class Working(val text: String, val done: Int = 0, val total: Int = 0) : Step()
        class Found(val dir: File, val files: Int, val result: CopiesPlanResult) : Step()
        class Done(val text: String, val run: File?) : Step()
    }

    var step by mutableStateOf<Step>(Step.Idle)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    fun reset() {
        job?.cancel()
        step = Step.Idle
    }

    // ---- impressão digital (guardada: se parar no meio, continua de onde estava)

    private var cacheFile: File? = null
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun loadCache(ctx: Context) {
        if (cacheFile != null) return
        cacheFile = File(ctx.filesDir, "copias-md5.tsv").also { f ->
            try {
                if (f.exists()) f.forEachLine { l -> l.lastIndexOf('\t').let { i -> if (i > 0) cache[l.substring(0, i)] = l.substring(i + 1) } }
            } catch (_: Exception) {
            }
        }
    }

    private fun hash(f: ScanFile): String? {
        val file = File(f.path)
        val k = "${f.path}\t${f.size}\t${file.lastModified()}"
        cache[k]?.let { return it }
        return try {
            val md = MessageDigest.getInstance("MD5")
            val buf = ByteArray(1 shl 17)
            file.inputStream().use { s -> while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
            val h = md.digest().joinToString("") { "%02x".format(it) }
            cache[k] = h
            cacheFile?.appendText("$k\t$h\n")
            h
        } catch (e: Exception) {
            null
        }
    }

    private val exts = setOf("pdf", "jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif")

    private fun list(dir: File, out: MutableList<ScanFile>, job: Job, tick: (Int) -> Unit) {
        job.ensureActive()
        for (f in dir.listFiles() ?: return) {
            val n = f.name
            if (n.startsWith(".")) continue
            if (n.substringAfterLast('.', "").lowercase() in exts && f.isFile) {
                out.add(ScanFile(f.path, f.length()))
                if (out.size % 500 == 0) tick(out.size)
            } else if (n != "Estante-Lixeira" && n != FOLDER && f.isDirectory) list(f, out, job, tick)
        }
    }

    fun scan(ctx: Context, dir: File) {
        job?.cancel()
        step = Step.Working("Listando os arquivos…")
        job = scope.launch {
            try {
                val me = coroutineContext[Job]!!
                val files = ArrayList<ScanFile>()
                val res = withContext(Dispatchers.IO) {
                    loadCache(ctx)
                    list(dir, files, me) { n -> scope.launch { if (me.isActive) step = Step.Working("Listando os arquivos: $n") } }
                    var last = 0L
                    CopiesPlan.plan(files, { me.ensureActive(); hash(it) }) { a, b ->
                        me.ensureActive()
                        val t = System.currentTimeMillis()
                        if (t - last > 300) { last = t; scope.launch { if (me.isActive) step = Step.Working("Comparando o conteúdo de ${files.size} arquivos…", a, b) } }
                    }
                }
                step = Step.Found(dir, files.size, res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                step = Step.Done("Não deu certo: ${e.message}", null)
            }
        }
    }

    // ---- separar

    fun separate(ctx: Context, lib: Library, state: ExplorerState, volumes: List<Volume>, found: Step.Found, chosen: List<CopyPair>) {
        job?.cancel()
        val total = chosen.sumOf { it.extra.pages.size }
        step = Step.Working("Separando…", 0, total)
        // Não pode parar no meio da troca de referências: roda até o fim.
        job = scope.launch {
            val map = HashMap<String, String>()
            var skipped = 0
            var failed = 0
            val root = Fs.volumeOf(found.dir, volumes)?.dir ?: found.dir.parentFile!!
            val run = File(File(root, FOLDER), SimpleDateFormat("yyyy-MM-dd HH'h'mm'm'ss", Locale.ROOT).format(Date()) + " - " + found.dir.name)
            try {
                withContext(Dispatchers.IO) {
                    if (!run.mkdirs()) throw IllegalStateException("não consegui criar a pasta $FOLDER")
                    // As imagens separadas não aparecem na Galeria.
                    try { File(run.parentFile, ".nomedia").createNewFile() } catch (_: Exception) {}
                    writeReport(File(run, "livros.tsv"), found, chosen)
                    val dirs = HashSet<File>()
                    var done = 0
                    File(run, MAP).bufferedWriter().use { log ->
                        for (c in chosen) {
                            val pairs = c.extra.pages.map { (n, f) -> f.path to c.keep.pages.getValue(n).path }
                            // Se algo mudou desde a comparação (arquivo que fica sumiu), não mexe.
                            if (pairs.any { (a, b) -> !File(b).isFile || !File(a).isFile || File(a).length() != File(b).length() }) { skipped++; continue }
                            // Anotações nas duas cópias da mesma página: deixa como está.
                            if (pairs.any { (a, b) -> !AnnStore.load(ctx, a).isEmpty() && !AnnStore.load(ctx, b).isEmpty() }) { skipped++; continue }
                            for ((a, b) in pairs) {
                                val src = File(a)
                                val dst = File(run, a.removePrefix(root.path).trimStart('/'))
                                dst.parentFile?.mkdirs()
                                // Primeiro anota, depois move: se a bateria acabar aqui, dá para devolver.
                                log.write("$a\t${dst.path}\t$b\n"); log.flush()
                                if (src.renameTo(dst)) {
                                    val ann = AnnStore.load(ctx, a)
                                    if (!ann.isEmpty()) AnnStore.save(ctx, b, ann)
                                    map[a] = b
                                    src.parentFile?.let { dirs.add(it) }
                                } else failed++
                                done++
                                if (done % 50 == 0) withContext(Dispatchers.Main) { step = Step.Working("Separando…", done, total) }
                            }
                        }
                    }
                    // Pastas que ficaram vazias somem (só as vazias; voltam se você devolver).
                    dirs.sortedByDescending { it.path.length }.forEach { d ->
                        var x: File? = d
                        while (x != null && x.path.startsWith(found.dir.path + "/") && x.list()?.isEmpty() == true && x.delete()) x = x.parentFile
                    }
                }
                map.entries.filter { Ratings.of(it.key) > Ratings.of(it.value) }.forEach { Ratings.set(listOf(it.value), Ratings.of(it.key)) }
                lib.replaceMissing(map)
                state.relink(map)
                SearchIndex.forget(map.keys)
                state.reloadTick++
                val gb = chosen.flatMap { it.extra.pages.values }.filter { it.path in map }.sumOf { it.size }
                step = Step.Done(
                    "${map.size} arquivos (${Fs.humanSize(gb)}) foram para \"$FOLDER\", no mesmo armazenamento. Nada foi apagado." +
                        (if (skipped > 0) "\n\n$skipped cópias ficaram onde estavam, porque algo mudou nelas ou porque há anotações nas duas." else "") +
                        (if (failed > 0) "\n\n$failed arquivos não puderam ser movidos." else ""),
                    run,
                )
            } catch (e: Exception) {
                lib.replaceMissing(map); state.relink(map); SearchIndex.forget(map.keys)
                step = Step.Done("Parou: ${e.message}. ${map.size} arquivos já tinham sido separados; dá para devolver.", if (run.exists()) run else null)
            }
        }
    }

    /** Lista de livros: páginas, buracos na numeração e o que foi feito. Serve para planejar a próxima etapa. */
    private fun writeReport(f: File, found: Step.Found, chosen: List<CopyPair>) {
        val out = chosen.associate { it.extra to it.keep }
        val part = found.result.partial.associate { it.extra to it.keep }
        f.bufferedWriter().use { w ->
            w.write("situacao\tpasta\tlivro\tpaginas\ttamanho\tprimeira\tultima\tfaltam\tigual_a\n")
            for (b in found.result.books) {
                val n = b.pages.keys.mapNotNull { it.substringBefore('.').toIntOrNull() }
                val other = out[b] ?: part[b]
                w.write(
                    listOf(
                        if (b in out) "copia" else if (b in part) "parecido" else "fica",
                        b.dir, b.name, b.pages.size, b.bytes, n.minOrNull() ?: "", n.maxOrNull() ?: "",
                        b.gaps().take(60).joinToString(","), other?.let { "${it.dir}/${it.name}" } ?: "",
                    ).joinToString("\t") { it.toString().replace('\t', ' ').replace('\n', ' ') } + "\n"
                )
            }
        }
    }

    // ---- devolver

    class Run(val dir: File, val files: Int)

    suspend fun runs(volumes: List<Volume>): List<Run> = withContext(Dispatchers.IO) {
        volumes.flatMap { v -> File(v.dir, FOLDER).listFiles { f -> f.isDirectory && File(f, MAP).isFile }?.toList() ?: emptyList() }
            .sortedByDescending { it.name }
            .map { d -> Run(d, File(d, MAP).useLines { l -> l.count { it.isNotBlank() } }) }
    }

    fun giveBack(run: File, state: ExplorerState, onReindex: () -> Unit) {
        job?.cancel()
        step = Step.Working("Devolvendo…")
        job = scope.launch {
            try {
                var ok = 0
                var bad = 0
                withContext(Dispatchers.IO) {
                    val lines = File(run, MAP).readLines().filter { it.isNotBlank() }
                    val left = ArrayList<String>()
                    lines.forEachIndexed { i, l ->
                        val (a, b) = l.split('\t')
                        val src = File(b)
                        val dst = File(a)
                        if (src.isFile) {
                            dst.parentFile?.mkdirs()
                            if (!dst.exists() && src.renameTo(dst)) ok++ else { bad++; left.add(l) }
                        }
                        if (i % 50 == 0) withContext(Dispatchers.Main) { step = Step.Working("Devolvendo…", i, lines.size) }
                    }
                    if (left.isEmpty()) {
                        File(run, MAP).delete()
                        File(run, "livros.tsv").delete()
                        run.walkBottomUp().filter { it.isDirectory }.forEach { d -> if (d.list()?.isEmpty() == true) d.delete() }
                    } else File(run, MAP).writeText(left.joinToString("\n") + "\n")
                }
                state.reloadTick++
                onReindex()
                step = Step.Done("$ok arquivos voltaram para onde estavam." + if (bad > 0) "\n\n$bad ficaram, porque já existe outro arquivo com o mesmo nome no lugar." else "", null)
            } catch (e: Exception) {
                step = Step.Done("Parou: ${e.message}", null)
            }
        }
    }

    fun report(run: File): File? = File(run, "livros.tsv").takeIf { it.isFile }
}

private fun short(p: String) = p.removePrefix("/storage/emulated/0/").replace(Regex("^/storage/[^/]+/"), "Cartão/").replace("/", " › ")

private val systemDirs = setOf(
    Copies.FOLDER, "Estante-Lixeira", "Android", "LOST.DIR", "DCIM", "Alarms", "Audiobooks", "Movies", "Music", "Notifications",
    "Pictures", "Podcasts", "Recordings", "Ringtones",
)

/** Tela "Separar cópias idênticas". [start] = pasta já escolhida (segurar o dedo numa pasta). */
@Composable
fun CopiesScreen(state: ExplorerState, lib: Library, volumes: List<Volume>, start: File?, onReindex: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val st = Copies.step
    val act = ctx as? Activity
    // A comparação pode demorar: a tela fica acesa enquanto esta janela está aberta.
    if (st is Copies.Step.Working) DisposableEffect(Unit) {
        act?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { act?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    var runs by remember { mutableStateOf<List<Copies.Run>>(emptyList()) }
    var folders by remember { mutableStateOf<List<File>>(emptyList()) }
    LaunchedEffect(st is Copies.Step.Idle, st is Copies.Step.Done) {
        runs = Copies.runs(volumes)
        folders = withContext(Dispatchers.IO) {
            // Pastas do cartão (e da raiz do aparelho com nome de acervo) e as da biblioteca.
            val card = volumes.filter { !it.dir.path.startsWith("/storage/emulated") }
                .flatMap { v -> v.dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && f.name !in systemDirs }?.toList() ?: emptyList() }
            (listOfNotNull(start) + card.sortedBy { it.name.lowercase() } + state.library.map(::File).filter { it.isDirectory }).distinctBy { it.path }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fechar cópias") }
                    Text("Separar cópias idênticas", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
                }
                HorizontalDivider()
                when (st) {
                    is Copies.Step.Idle -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "O app compara os arquivos por dentro e separa os livros e músicas repetidos. As cópias vão para a pasta " +
                                "\"${Copies.FOLDER}\", no mesmo armazenamento. Nada é apagado e dá para devolver tudo.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (runs.isNotEmpty()) {
                            Text("Já separadas", style = MaterialTheme.typography.titleMedium)
                            runs.forEach { r -> RunRow(state, r, onReindex) }
                            HorizontalDivider()
                        }
                        Text("Qual pasta?", style = MaterialTheme.typography.titleMedium)
                        folders.forEach { f ->
                            OutlinedButton(onClick = { Copies.scan(ctx, f) }, modifier = Modifier.fillMaxWidth()) { Text(short(f.path), modifier = Modifier.weight(1f)) }
                        }
                        Text(
                            "Outra pasta: no navegador, segure o dedo nela e escolha \"Separar cópias idênticas…\".",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is Copies.Step.Working -> Column(Modifier.weight(1f).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(st.text, style = MaterialTheme.typography.titleMedium)
                        if (st.total > 0) {
                            LinearProgressIndicator(progress = { st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
                            Text("${st.done} de ${st.total}")
                        } else LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            "Num cartão grande pode levar bastante tempo. Deixe o tablet na tomada, com o app aberto. " +
                                "Se parar na comparação, na próxima vez ele continua de onde estava.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (st.text.startsWith("Listando") || st.text.startsWith("Comparando")) TextButton(onClick = { Copies.reset() }) { Text("Parar") }
                    }
                    is Copies.Step.Found -> FoundView(state, lib, volumes, st, Modifier.weight(1f))
                    is Copies.Step.Done -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Pronto", style = MaterialTheme.typography.titleLarge)
                        Text(st.text)
                        val r = st.run
                        if (r != null) runs.firstOrNull { it.dir == r }?.let { RunRow(state, it, onReindex) }
                        Button(onClick = { Copies.reset() }) { Text("OK") }
                    }
                }
            }
        }
    }
}

@Composable
private fun RunRow(state: ExplorerState, r: Copies.Run, onReindex: () -> Unit) {
    val ctx = LocalContext.current
    var ask by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text(r.dir.name, style = MaterialTheme.typography.bodyLarge)
        Text("${r.files} arquivos em ${short(r.dir.path)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { ask = true }) { Text("Devolver tudo") }
            if (Copies.report(r.dir) != null) TextButton(onClick = { Copies.report(r.dir)?.let { shareReport(ctx, it) } }) { Text("Enviar a lista de livros…") }
        }
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Devolver tudo?") },
        text = { Text("Os ${r.files} arquivos voltam para as pastas de onde saíram.") },
        confirmButton = { TextButton(onClick = { ask = false; Copies.giveBack(r.dir, state, onReindex) }) { Text("Devolver") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancelar") } },
    )
}

/** Compacta e compartilha a lista de livros (sem as partituras). */
private fun shareReport(ctx: Context, f: File) {
    try {
        val docs = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS), "Estante").apply { mkdirs() }
        val out = File(docs, "Estante - lista de livros.zip")
        java.util.zip.ZipOutputStream(out.outputStream().buffered()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("livros.tsv")); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
        }
        IndexExport.share(ctx, out)
    } catch (e: Exception) {
        android.widget.Toast.makeText(ctx, "Não deu certo: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun FoundView(state: ExplorerState, lib: Library, volumes: List<Volume>, st: Copies.Step.Found, modifier: Modifier) {
    val ctx = LocalContext.current
    val list = remember(st) { st.result.copies.sortedByDescending { it.extra.bytes } }
    // Desmarcados (o normal é tudo marcado).
    val off = remember(st) { mutableStateListOf<CopyPair>() }
    val chosen = list.filter { it !in off }
    val files = chosen.sumOf { it.extra.pages.size }
    val bytes = chosen.sumOf { it.extra.bytes }
    Column(modifier) {
        Column(Modifier.padding(16.dp)) {
            if (list.isEmpty()) Text("Nenhuma cópia idêntica em ${short(st.dir.path)}.", style = MaterialTheme.typography.titleMedium)
            else Text("${list.size} livros e músicas repetidos: $files arquivos, ${Fs.humanSize(bytes)}.", style = MaterialTheme.typography.titleMedium)
            Text(
                "De ${st.files} arquivos olhados." + if (st.result.partial.isNotEmpty()) st.result.partial.size.let { n -> if (n == 1) " Mais 1 parecido, mas não igual por inteiro: fica onde está." else " Mais $n parecidos, mas não iguais por inteiro: ficam onde estão." } else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(list) { c ->
                Row(
                    Modifier.fillMaxWidth().clickable { if (c in off) off.remove(c) else off.add(c) }.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = c !in off, onCheckedChange = { if (c in off) off.remove(c) else off.add(c) })
                    Column(Modifier.weight(1f)) {
                        Text(
                            c.extra.name + if (c.extra.pages.size > 1) "  (${c.extra.pages.size} páginas)" else "",
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Text("sai de: ${short(c.extra.dir)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("fica em: ${short(c.keep.dir)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = { Copies.reset() }) { Text("Voltar") }
            if (list.isNotEmpty()) Button(enabled = files > 0, onClick = { Copies.separate(ctx, lib, state, volumes, st, chosen) }) { Text("Separar $files arquivos") }
        }
    }
}
