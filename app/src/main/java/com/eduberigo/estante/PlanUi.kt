package com.eduberigo.estante

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Aplica um [OrganizePlan]: muda arquivos de pasta e de nome, dentro do mesmo armazenamento, e guarda como desfazer. */
object PlanApply {
    sealed class Step {
        data object Pick : Step()
        class Working(val text: String, val done: Int = 0, val total: Int = 0) : Step()
        class Ready(val plan: OrganizePlan, val ok: List<PlanMove>, val missing: Int, val busy: Int, val other: Int, val sets: List<PlanSet>, val out: List<String>, val songs: List<Pair<PlanSong, String>> = emptyList()) : Step()
        class Done(val text: String) : Step()
    }

    var open by mutableStateOf(false)
        private set
    var step by mutableStateOf<Step>(Step.Pick)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun show(ctx: Context, text: String? = null) {
        open = true
        if (step is Step.Working) return
        if (text != null) load(text) else step = Step.Pick
    }

    fun close() {
        open = false
        if (step !is Step.Working) step = Step.Pick
    }

    fun back() { step = Step.Pick }

    fun load(text: String) {
        step = Step.Working("Conferindo o plano…")
        scope.launch {
            step = try {
                withContext(Dispatchers.IO) { check(OrganizePlan.parse(text)) }
            } catch (e: Exception) {
                Step.Done("Não consegui ler o plano: ${e.message}")
            }
        }
    }

    private fun check(p: OrganizePlan): Step.Ready {
        var missing = 0
        var busy = 0
        var other = 0
        val ok = ArrayList<PlanMove>()
        val dest = HashSet<String>()
        // Nome sem extensão → arquivos da pasta com esse nome (cada pasta é lida uma vez).
        val dirs = HashMap<String, Map<String, List<String>>>()
        // A lista de livros simplifica alguns nomes ("X - Cópia", páginas "X 01.jpg"): procura também por ela.
        val byBook = HashMap<String, Map<String, List<String>>>()
        fun booksOf(d: String) = CopiesPlan.books(File(d).listFiles().orEmpty().filter { it.isFile && !it.name.startsWith(".") }.map { ScanFile(it.path, 0) })
            .filter { it.pages.size == 1 }.groupBy({ it.name.lowercase() }, { it.pages.values.first().path })
        fun real(path: String): List<String> {
            val d = path.substringBeforeLast('/')
            return dirs.getOrPut(d) { File(d).list().orEmpty().filter { !it.startsWith(".") }.groupBy { it.substringBeforeLast('.').lowercase() } }[
                path.substringAfterLast('/').lowercase()].orEmpty().map { "$d/$it" }.filter { File(it).isFile }
                .ifEmpty { byBook.getOrPut(d) { booksOf(d) }[path.substringAfterLast('/').lowercase()].orEmpty() }
        }
        val moves = p.moves.flatMap { m ->
            if (!m.noExt) listOf(m) else real(m.from).map { PlanMove(it, m.to + "." + it.substringAfterLast('.')) }.ifEmpty { missing++; emptyList() }
        }
        val leaving = moves.mapTo(HashSet()) { it.from.lowercase() }
        for (m in moves) {
            val low = m.to.lowercase()
            when {
                !File(m.from).exists() -> missing++
                OrganizePlan.storage(m.from) != OrganizePlan.storage(m.to) -> other++
                // Destino ocupado (a não ser pelo próprio, trocando maiúsculas, ou por um que também vai sair).
                !dest.add(low) || (low != m.from.lowercase() && low !in leaving && File(m.to).exists()) -> busy++
                else -> ok.add(m)
            }
        }
        return Step.Ready(p, ok, missing, busy, other, p.sets.filter { File(it.dir).isDirectory }, p.out.filter { File(it).exists() } + p.outNoExt.flatMap(::real),
            p.songs.flatMap { s -> (if (File(s.path).isFile) listOf(s.path) else real(s.path).take(1)).map { s to it } })
    }

    // ---- planos já aplicados (para desfazer)

    private fun dir(ctx: Context) = File(ctx.filesDir, "planos").apply { mkdirs() }

    fun applied(ctx: Context): List<File> = dir(ctx).listFiles { f -> f.name.endsWith(".tsv") }?.sortedByDescending { it.name }.orEmpty()

    fun apply(ctx: Context, lib: Library, r: Step.Ready, onMoved: (Map<String, String>, List<String>) -> Unit) {
        step = Step.Working("Organizando…", 0, r.ok.size)
        scope.launch {
            val map = LinkedHashMap<String, String>()
            var failed = 0
            var sets = 0
            try {
                // Primeiro os setlists, com as pastas como estão; depois os caminhos deles acompanham as mudanças.
                val lists = withContext(Dispatchers.IO) { r.sets.map { s -> s to Fs.list(File(s.dir)).filter { it.kind != Kind.DIR }.map { SetItem(it.path) } } }
                for ((folder, l) in lists.filter { it.second.isNotEmpty() }.groupBy { it.first.folder }) {
                    val new = l.filter { (s, _) -> lib.setlists.none { it.name == s.name && (it.folder ?: "") == folder } }
                    if (new.isNotEmpty()) sets += lib.importLists(new.map { (s, i) -> s.name to i }, folder.ifEmpty { null })
                }
                for ((folder, l) in r.songs.groupBy { it.first.folder }) {
                    val new = l.groupBy({ it.first.list }, { SetItem(it.second) }).filter { (n, _) -> lib.setlists.none { it.name == n && (it.folder ?: "") == folder } }
                    if (new.isNotEmpty()) sets += lib.importLists(new.toList(), folder.ifEmpty { null })
                }
                val log = File(dir(ctx), SimpleDateFormat("yyyy-MM-dd HH'h'mm'm'ss", Locale.ROOT).format(Date()) + " - " + r.plan.name.replace(Regex("[\\\\/:*?\"<>|\\t]"), " ").take(60) + ".tsv")
                withContext(Dispatchers.IO) {
                    log.bufferedWriter().use { w ->
                        r.out.forEach { w.write("fora\t$it\n") }
                        val left = HashSet<File>()
                        var todo: List<PlanMove> = r.ok
                        var n = 0
                        // Quem depende de outro sair do lugar espera a rodada seguinte.
                        while (todo.isNotEmpty()) {
                            val wait = ArrayList<PlanMove>()
                            for (m in todo) {
                                val a = File(m.from)
                                val b = File(m.to)
                                val sameName = m.from.equals(m.to, ignoreCase = true)
                                if (!sameName && b.exists()) { wait.add(m); continue }
                                b.parentFile?.mkdirs()
                                w.write("${m.from}\t${m.to}\n"); w.flush()
                                val done = FileOps.rename(a, b)
                                if (done) { map[m.from] = m.to; a.parentFile?.let { left.add(it) } } else failed++
                                if (++n % 50 == 0) withContext(Dispatchers.Main) { step = Step.Working("Organizando…", n, r.ok.size) }
                            }
                            if (wait.size == todo.size) { failed += wait.size; break }
                            todo = wait
                        }
                        // Pastas que ficaram vazias somem.
                        left.sortedByDescending { it.path.length }.forEach { d ->
                            var x: File? = d
                            while (x != null && x.path.count { it == '/' } > 4 && x.list()?.isEmpty() == true && x.delete()) x = x.parentFile
                        }
                    }
                }
                onMoved(map, r.out)
                step = Step.Done(
                    "${map.size} ${if (map.size == 1) "arquivo ou pasta mudou" else "arquivos ou pastas mudaram"} de lugar ou de nome. Nada foi apagado." +
                        (if (sets > 0) "\n\n$sets setlists criados." else "") +
                        (if (r.out.isNotEmpty()) "\n\n${r.out.size} itens saíram do app (continuam no aparelho)." else "") +
                        (if (failed > 0) "\n\n$failed não puderam ser movidos e ficaram onde estavam." else "")
                )
            } catch (e: Exception) {
                onMoved(map, emptyList())
                step = Step.Done("Parou: ${e.message}. ${map.size} mudanças já tinham sido feitas; dá para desfazer.")
            }
        }
    }

    fun undo(ctx: Context, log: File, onMoved: (Map<String, String>, List<String>) -> Unit, onBack: (List<String>) -> Unit) {
        step = Step.Working("Desfazendo…")
        scope.launch {
            val map = LinkedHashMap<String, String>()
            var bad = 0
            try {
                val lines = withContext(Dispatchers.IO) { log.readLines().filter { it.isNotBlank() }.map { it.split('\t') } }
                val out = lines.filter { it[0] == "fora" }.map { it[1] }
                val moves = lines.filter { it[0] != "fora" }.asReversed()
                withContext(Dispatchers.IO) {
                    val left = HashSet<File>()
                    moves.forEachIndexed { i, (a, b) ->
                        val from = File(b)
                        val to = File(a)
                        if (from.exists() && (a.equals(b, ignoreCase = true) || !to.exists())) {
                            to.parentFile?.mkdirs()
                            if (FileOps.rename(from, to)) { map[b] = a; from.parentFile?.let { left.add(it) } } else bad++
                        }
                        if (i % 50 == 0) withContext(Dispatchers.Main) { step = Step.Working("Desfazendo…", i, moves.size) }
                    }
                    left.sortedByDescending { it.path.length }.forEach { d ->
                        var x: File? = d
                        while (x != null && x.path.count { it == '/' } > 4 && x.list()?.isEmpty() == true && x.delete()) x = x.parentFile
                    }
                    if (bad == 0) log.delete()
                }
                onBack(out)
                onMoved(map, emptyList())
                step = Step.Done("${map.size} mudanças desfeitas." + if (bad > 0) "\n\n$bad não puderam voltar." else "")
            } catch (e: Exception) {
                onMoved(map, emptyList())
                step = Step.Done("Parou: ${e.message}. ${map.size} mudanças foram desfeitas.")
            }
        }
    }
}

private fun nice(p: String) = p.removePrefix("/storage/emulated/0/").removePrefix("/sdcard/").replace(Regex("^/storage/[^/]+/"), "Cartão/").replace("/", " › ")

/** Tela do plano: resumo por pasta de destino; nada muda antes de tocar em Aplicar. */
@Composable
fun PlanScreen(lib: Library, state: ExplorerState, onMoved: (Map<String, String>, List<String>) -> Unit, onBack: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    val st = PlanApply.step
    var ask by remember { mutableStateOf<File?>(null) }
    var runs by remember { mutableStateOf<List<File>>(emptyList()) }
    LaunchedEffect(st) { runs = withContext(Dispatchers.IO) { PlanApply.applied(ctx) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val t = ListImport.read(ctx, uri)
            if (t != null && OrganizePlan.isPlan(t)) PlanApply.load(t)
            else Toast.makeText(ctx, "Esse arquivo não é um plano do Estante", Toast.LENGTH_LONG).show()
        }
    }
    FullDialog(PlanApply::close) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = PlanApply::close, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fechar plano") }
                Text("Organizar pastas", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                LookButton(state)
            }
            HorizontalDivider()
            when (st) {
                is PlanApply.Step.Pick -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Escolha o arquivo do plano. Antes de mudar qualquer coisa, o app mostra um resumo por pasta.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { pick.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Escolher o plano…") }
                    if (runs.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Já aplicados", style = MaterialTheme.typography.titleMedium)
                        runs.forEach { f ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(f.name.removeSuffix(".tsv"), modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = { ask = f }) { Text("Desfazer") }
                            }
                        }
                        Text("Para desfazer mais de um, comece pelo de cima (o mais novo).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                is PlanApply.Step.Working -> Column(Modifier.weight(1f).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(st.text, style = MaterialTheme.typography.titleMedium)
                    if (st.total > 0) {
                        LinearProgressIndicator(progress = { st.done.toFloat() / st.total }, modifier = Modifier.fillMaxWidth())
                        Text("${st.done} de ${st.total}")
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is PlanApply.Step.Ready -> ReadyView(st, Modifier.weight(1f)) { PlanApply.apply(ctx, lib, st, onMoved) }
                is PlanApply.Step.Done -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Pronto", style = MaterialTheme.typography.titleLarge)
                    Text(st.text)
                    Button(onClick = PlanApply::back) { Text("OK") }
                }
            }
        }
    }
    ask?.let { f ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Desfazer o plano?") },
            text = { Text("Os arquivos voltam para as pastas e os nomes de antes. Os setlists criados ficam.") },
            confirmButton = { TextButton(onClick = { ask = null; PlanApply.undo(ctx, f, onMoved, onBack) }) { Text("Desfazer plano") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ReadyView(st: PlanApply.Step.Ready, modifier: Modifier, onApply: () -> Unit) {
    val groups = remember(st) { st.ok.groupBy { it.to.substringBeforeLast('/') }.toSortedMap(String.CASE_INSENSITIVE_ORDER).toList() }
    val open = remember(st) { mutableStateListOf<String>() }
    Column(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(st.plan.name, style = MaterialTheme.typography.titleMedium)
            Text("${st.ok.size} mudanças, em ${groups.size} pastas de destino. Toque numa pasta para ver os arquivos.")
            val notes = listOfNotNull(
                (st.sets.size + st.songs.distinctBy { it.first.folder to it.first.list }.size).let { if (it > 1) "$it setlists novos" else if (it == 1) "1 setlist novo" else null },
                if (st.out.isNotEmpty()) "${st.out.size} itens saem do app (continuam no aparelho)" else null,
                if (st.missing > 0) "${st.missing} já não estão no lugar: ficam de fora" else null,
                if (st.busy > 0) "${st.busy} já têm outro arquivo com o mesmo nome no destino: ficam onde estão" else null,
                if (st.other > 0) "${st.other} iriam para outro armazenamento: ficam onde estão" else null,
                if (st.plan.bad > 0) "${st.plan.bad} linhas que não entendi" else null,
            )
            notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            groups.forEach { (d, l) ->
                item(key = d) {
                    Row(Modifier.fillMaxWidth().clickable { if (d in open) open.remove(d) else open.add(d) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(nice(d), modifier = Modifier.weight(1f))
                        Text("${l.size}", color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (d in open) items(l) { m ->
                    Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 16.dp, top = 2.dp, bottom = 6.dp)) {
                        Text(m.to.substringAfterLast('/'), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("de: ${nice(m.from)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        HorizontalDivider()
        ButtonRow(Modifier.fillMaxWidth().padding(12.dp)) {
            TextButton(onClick = PlanApply::back) { Text("Voltar") }
            Button(enabled = st.ok.isNotEmpty() || st.out.isNotEmpty() || st.sets.isNotEmpty() || st.songs.isNotEmpty(), onClick = onApply) { Text("Aplicar ${st.ok.size} mudanças") }
        }
    }
}
