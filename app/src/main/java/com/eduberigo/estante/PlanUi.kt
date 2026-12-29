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
    /** Setlists que saem, os que são feitos juntando ou renomeando, e quantos nomes do plano não existem. */
    class SetEdits(val gone: List<Setlist> = emptyList(), val made: List<Pair<Setlist, List<Setlist>>> = emptyList(), val missing: Int = 0) {
        val out get() = gone + made.flatMap { it.second }
        val any get() = gone.isNotEmpty() || made.isNotEmpty()
    }

    sealed class Step {
        data object Pick : Step()
        class Working(val text: String, val done: Int = 0, val total: Int = 0) : Step()
        class Ready(val plan: OrganizePlan, val ok: List<PlanMove>, val missing: Int, val busy: Int, val other: Int, val sets: List<PlanSet>, val out: List<String>, val songs: List<Pair<PlanSong, String>> = emptyList(), val edits: SetEdits = SetEdits()) : Step()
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
        if (text != null) waiting = text else step = Step.Pick
    }

    fun close() {
        open = false
        if (step !is Step.Working) step = Step.Pick
    }

    fun back() { step = Step.Pick }

    /** Plano aberto por fora do app: é lido quando a tela aparece (precisa dos setlists). */
    var waiting by mutableStateOf<String?>(null)

    private fun editsOf(p: OrganizePlan, lib: Library): SetEdits {
        val used = HashSet<String>()
        val gone = ArrayList<Setlist>()
        val made = ArrayList<Pair<Setlist, List<Setlist>>>()
        var missing = 0
        for (e in p.setEdits) {
            val src = e.from.flatMap { (where, name) ->
                val folder = lib.findFolder(where)
                lib.setlists.filter { (it.folder ?: "") == folder && it.id !in used && PlanSetEdit.same(it.name, name) }
                    .sortedBy { it.name.length }.also { l -> if (l.isEmpty()) missing++; l.forEach { used.add(it.id) } }
            }
            if (src.isEmpty()) continue
            if (e.into == null) { gone.addAll(src); continue }
            val seen = HashSet<String>()
            made.add(Setlist(java.util.UUID.randomUUID().toString(), e.into, src.flatMap { it.items }.filter { seen.add(it.path) }, lib.findFolder(e.toFolder).ifEmpty { null }) to src)
        }
        return SetEdits(gone, made, missing)
    }

    fun load(text: String, lib: Library) {
        step = Step.Working("Conferindo o plano…")
        scope.launch {
            step = try {
                val p = withContext(Dispatchers.IO) { OrganizePlan.parse(text) }
                val ed = editsOf(p, lib)
                withContext(Dispatchers.IO) { check(p, ed) }
            } catch (e: Exception) {
                Step.Done("Não consegui ler o plano: ${e.message}")
            }
        }
    }

    private fun check(p: OrganizePlan, ed: SetEdits): Step.Ready {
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
            p.songs.flatMap { s -> (if (File(s.path).isFile) listOf(s.path) else real(s.path).take(1)).map { s to it } }, ed)
    }

    // ---- planos já aplicados (para desfazer)

    private fun dir(ctx: Context) = File(ctx.filesDir, "planos").apply { mkdirs() }

    fun applied(ctx: Context): List<File> = dir(ctx).listFiles { f -> f.name.endsWith(".tsv") }?.sortedByDescending { it.name }.orEmpty()

    fun apply(ctx: Context, lib: Library, r: Step.Ready, onMoved: (Map<String, String>, List<String>) -> Unit) {
        step = Step.Working("Organizando…", 0, r.ok.size)
        scope.launch {
            val map = LinkedHashMap<String, String>()
            val failed = ArrayList<String>()
            var sets = 0
            try {
                // Primeiro os setlists, com as pastas como estão; depois os caminhos deles acompanham as mudanças.
                val lists = withContext(Dispatchers.IO) { r.sets.map { s -> s to Fs.list(File(s.dir)).filter { it.kind != Kind.DIR }.map { SetItem(it.path) } } }
                for ((folder, l) in lists.filter { it.second.isNotEmpty() }.groupBy { lib.findFolder(it.first.folder) }) {
                    val new = l.filter { (s, _) -> lib.setlists.none { it.name == s.name && (it.folder ?: "") == folder } }
                    if (new.isNotEmpty()) sets += lib.importLists(new.map { (s, i) -> s.name to i }, folder.ifEmpty { null })
                }
                for ((folder, l) in r.songs.groupBy { lib.findFolder(it.first.folder) }) {
                    val new = l.groupBy({ it.first.list }, { SetItem(it.second) }).filter { (n, _) -> lib.setlists.none { it.name == n && (it.folder ?: "") == folder } }
                    if (new.isNotEmpty()) sets += lib.importLists(new.toList(), folder.ifEmpty { null })
                }
                val log = File(dir(ctx), SimpleDateFormat("yyyy-MM-dd HH'h'mm'm'ss", Locale.ROOT).format(Date()) + " - " + r.plan.name.replace(Regex("[\\\\/:*?\"<>|\\t]"), " ").take(60) + ".tsv")
                if (r.edits.any) {
                    // O que sai fica guardado junto do plano, para o "Desfazer".
                    val e = r.edits
                    withContext(Dispatchers.IO) {
                        File(log.path + ".antes.json").writeText(lib.toJson(e.out))
                        File(log.path + ".novos.json").writeText(lib.toJson(e.made.map { it.first }))
                    }
                    lib.swap(e.out.map { it.id }.toSet(), e.made.map { it.first })
                    lib.dropEmpty(e.out.mapNotNull { it.folder }.distinct())
                }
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
                                if (done) { map[m.from] = m.to; a.parentFile?.let { left.add(it) } } else failed.add(m.from)
                                if (++n % 50 == 0) withContext(Dispatchers.Main) { step = Step.Working("Organizando…", n, r.ok.size) }
                            }
                            if (wait.size == todo.size) { failed.addAll(wait.map { it.from }); break }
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
                    (if (map.isEmpty() && r.edits.any) "" else "${map.size} ${if (map.size == 1) "arquivo ou pasta mudou" else "arquivos ou pastas mudaram"} de lugar ou de nome. Nada foi apagado.") +
                        (if (r.edits.any) "${if (map.isEmpty()) "" else "\n\n"}Setlists: ${r.edits.out.size} saíram e ${r.edits.made.size} ficaram no lugar deles, juntados ou renomeados. As partituras não mudaram, e dá para desfazer." else "") +
                        (if (sets > 0) "\n\n$sets setlists criados." else "") +
                        (if (r.out.isNotEmpty()) "\n\n${r.out.size} itens saíram do app (continuam no aparelho)." else "") +
                        (if (failed.isNotEmpty()) "\n\n${failed.size} não puderam ser movidos e ficaram onde estavam (em geral, já havia outro com o mesmo nome no destino):" +
                            failed.take(15).joinToString("") { "\n• ${nice(it)}" } + (if (failed.size > 15) "\n…" else "") else "")
                )
            } catch (e: Exception) {
                onMoved(map, emptyList())
                step = Step.Done("Parou: ${e.message}. ${map.size} mudanças já tinham sido feitas; dá para desfazer.")
            }
        }
    }

    fun undo(ctx: Context, lib: Library, log: File, onMoved: (Map<String, String>, List<String>) -> Unit, onBack: (List<String>) -> Unit) {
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
                val before = File(log.path + ".antes.json")
                val new = File(log.path + ".novos.json")
                var back = 0
                if (before.exists()) {
                    val (a, b) = withContext(Dispatchers.IO) { lib.fromJson(before.readText()) to (if (new.exists()) lib.fromJson(new.readText()) else emptyList()) }
                    back = a.size
                    lib.swap(b.map { it.id }.toSet(), a)
                    lib.dropEmpty(b.mapNotNull { it.folder }.distinct())
                    before.delete(); new.delete()
                }
                onBack(out)
                onMoved(map, emptyList())
                step = Step.Done("${map.size} mudanças desfeitas." + (if (back > 0) "\n\n$back setlists voltaram." else "") + if (bad > 0) "\n\n$bad não puderam voltar." else "")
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
    LaunchedEffect(PlanApply.waiting) { PlanApply.waiting?.let { PlanApply.waiting = null; PlanApply.load(it, lib) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val t = ListImport.read(ctx, uri)
            if (t != null && OrganizePlan.isPlan(t)) PlanApply.load(t, lib)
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
            text = { Text("Os arquivos voltam para as pastas e os nomes de antes. Os setlists que saíram voltam; os criados a partir de pastas ficam.") },
            confirmButton = { TextButton(onClick = { ask = null; PlanApply.undo(ctx, lib, f, onMoved, onBack) }) { Text("Desfazer plano") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SetHead(label: String, n: Int, open: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text((if (open) "▾ " else "▸ ") + label, modifier = Modifier.weight(1f))
        Text("$n", color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ReadyView(st: PlanApply.Step.Ready, modifier: Modifier, onApply: () -> Unit) {
    val groups = remember(st) { st.ok.groupBy { it.to.substringBeforeLast('/') }.toSortedMap(String.CASE_INSENSITIVE_ORDER).toList() }
    val open = remember(st) { mutableStateListOf<String>() }
    Column(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(st.plan.name, style = MaterialTheme.typography.titleMedium)
            if (st.ok.isNotEmpty() || !st.edits.any) Text("${st.ok.size} mudanças, em ${groups.size} pastas de destino. Toque numa pasta para ver os arquivos.")
            if (st.edits.any) Text("Setlists: ${st.edits.gone.size} saem e ${st.edits.made.sumOf { it.second.size }} viram ${st.edits.made.size}. As partituras não mudam de lugar.")
            val notes = listOfNotNull(
                (st.sets.size + st.songs.distinctBy { it.first.folder to it.first.list }.size).let { if (it > 1) "$it setlists novos" else if (it == 1) "1 setlist novo" else null },
                if (st.out.isNotEmpty()) "${st.out.size} itens saem do app (continuam no aparelho)" else null,
                if (st.missing > 0) "${st.missing} já não estão no lugar: ficam de fora" else null,
                if (st.busy > 0) "${st.busy} já têm outro arquivo com o mesmo nome no destino: ficam onde estão" else null,
                if (st.other > 0) "${st.other} iriam para outro armazenamento: ficam onde estão" else null,
                if (st.edits.missing > 0) "${st.edits.missing} nomes de setlist do plano não existem no aparelho" else null,
                if (st.plan.bad > 0) "${st.plan.bad} linhas que não entendi" else null,
            )
            notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (st.edits.any) {
                item(key = "set-ficam") { SetHead("Ficam, juntados ou renomeados", st.edits.made.size, "set-ficam" in open) { if (!open.remove("set-ficam")) open.add("set-ficam") } }
                if ("set-ficam" in open) items(st.edits.made) { (s, from) ->
                    Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 16.dp, top = 2.dp, bottom = 6.dp)) {
                        Text(listOfNotNull(s.folder, s.name).joinToString(" › ") + "  (${s.items.size})")
                        Text("de: ${from.joinToString(", ") { it.name }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item(key = "set-saem") { SetHead("Saem", st.edits.gone.size, "set-saem" in open) { if (!open.remove("set-saem")) open.add("set-saem") } }
                if ("set-saem" in open) items(st.edits.gone) { s ->
                    Text("${s.name}  (${s.items.size})", Modifier.fillMaxWidth().padding(start = 32.dp, end = 16.dp, top = 3.dp, bottom = 3.dp))
                }
            }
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
            Button(enabled = st.ok.isNotEmpty() || st.out.isNotEmpty() || st.sets.isNotEmpty() || st.songs.isNotEmpty() || st.edits.any, onClick = onApply) { Text(if (st.ok.isEmpty() && st.edits.any) "Aplicar nos setlists" else "Aplicar ${st.ok.size} mudanças") }
        }
    }
}
