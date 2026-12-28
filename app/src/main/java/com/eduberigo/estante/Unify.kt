package com.eduberigo.estante

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Uma cópia de uma música. */
data class Copy(val path: String, val size: Long, val notes: Boolean, val stars: Int) {
    val file get() = File(path)
}

/** Arquivos com o mesmo nome em pastas diferentes. [identical] = todos com o mesmo conteúdo (byte a byte). */
data class DupGroup(val key: String, val name: String, val copies: List<Copy>, val identical: Boolean)

/** Decisões guardadas (dá para ir decidindo aos poucos): nome → caminho da principal, ou "*" = manter todas. */
object Unify {
    const val KEEP = "*"
    private var file: File? = null
    val decisions = mutableStateMapOf<String, String>()

    /** Pasta → setlist criado dela (para, nas próximas rodadas, atualizar o mesmo setlist em vez de criar outro). */
    private val folderSets = HashMap<String, String>()
    private var setsFile: File? = null

    /** Última procura (fica na memória enquanto o app está aberto: voltar à tela não procura do zero). */
    @Volatile var lastGroups: List<DupGroup>? = null

    /** Comparações de conteúdo já feitas: "caminho\ttamanho\tdata" → md5 (guardado em unificar-md5.tsv). */
    private val md5Cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private var md5File: File? = null

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "unificar.json")
        file = f
        val mf = File(ctx.filesDir, "unificar-md5.tsv")
        md5File = mf
        try {
            if (mf.exists()) mf.forEachLine { l ->
                val i = l.lastIndexOf('\t')
                if (i > 0) md5Cache[l.substring(0, i)] = l.substring(i + 1)
            }
        } catch (_: Exception) {
        }
        try {
            if (f.exists()) JSONObject(f.readText()).let { o -> o.keys().forEach { k -> decisions[k] = o.getString(k) } }
        } catch (_: Exception) {
        }
        val sf = File(ctx.filesDir, "unificar-setlists.json")
        setsFile = sf
        try {
            if (sf.exists()) JSONObject(sf.readText()).let { o -> o.keys().forEach { k -> folderSets[k] = o.getString(k) } }
        } catch (_: Exception) {
        }
    }

    fun decide(key: String, value: String?) {
        if (value == null) decisions.remove(key) else decisions[key] = value
        save()
    }

    /** Várias decisões de uma vez (pasta principal, "preferir as anotadas"): grava uma vez só. */
    fun decideAll(m: Map<String, String>) {
        if (m.isEmpty()) return
        decisions.putAll(m)
        save()
    }

    /** Grava num arquivo temporário e troca: se o app fechar no meio, o arquivo anterior fica inteiro. */
    private fun save() {
        val f = file ?: return
        try {
            val tmp = File(f.path + ".tmp")
            tmp.writeText(JSONObject(decisions.toMap() as Map<*, *>).toString())
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        } catch (_: Exception) {
        }
    }

    private var md5New = 0

    private fun md5Of(f: File): String {
        val k = "${f.absolutePath}\t${f.length()}\t${f.lastModified()}"
        md5Cache[k]?.let { return it }
        return md5(f).also {
            md5Cache[k] = it
            md5New++
            // Guarda aos poucos: se o app for fechado no meio da primeira procura, o que já foi comparado fica.
            if (md5New % 200 == 0) saveMd5(null)
        }
    }

    /** keep = só os arquivos que ainda têm cópias (null = guarda tudo o que já foi comparado). */
    @Synchronized
    private fun saveMd5(keep: Set<String>?) {
        val mf = md5File ?: return
        try {
            val tmp = File(mf.path + ".tmp")
            tmp.bufferedWriter().use { w ->
                for ((k, v) in md5Cache) {
                    if (keep != null && k.substringBefore('\t') !in keep) continue
                    w.write(k); w.write("\t"); w.write(v); w.newLine()
                }
            }
            if (!tmp.renameTo(mf)) {
                mf.delete()
                tmp.renameTo(mf)
            }
        } catch (_: Exception) {
        }
    }

    private fun md5(f: File): String {
        val md = MessageDigest.getInstance("MD5")
        f.inputStream().use { inp ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Procura no acervo os arquivos com o mesmo nome e confere se o conteúdo é igual. */
    suspend fun scan(ctx: Context, progress: (Int, Int) -> Unit): List<DupGroup> = withContext(Dispatchers.IO) {
        val byName = SearchIndex.allPaths()
            .filter { !it.contains("/Estante-Lixeira/") && !it.contains("/Estante-Duplicadas/") }
            .groupBy { Fs.norm(it.substringAfterLast('/')) }
            .filter { it.value.size > 1 }
        val total = byName.size
        var done = 0
        md5New = 0
        val t0 = System.currentTimeMillis()
        val res = byName.mapNotNull { (k, paths) ->
            done++
            if (done % 20 == 0) withContext(Dispatchers.Main) { progress(done, total) }
            val files = paths.map(::File).filter { it.isFile }
            if (files.size < 2) return@mapNotNull null
            val sizes = files.map { it.length() }
            val identical = sizes.distinct().size == 1 && try {
                files.map { md5Of(it) }.distinct().size == 1
            } catch (e: Exception) {
                false
            }
            DupGroup(
                k, files.first().nameWithoutExtension,
                files.sortedWith(compareBy(NaturalOrder) { it.absolutePath }).map { f ->
                    Copy(f.absolutePath, f.length(), !AnnStore.load(ctx, f.absolutePath).isEmpty(), Ratings.of(f.absolutePath))
                },
                identical,
            )
        }.sortedWith(compareBy(NaturalOrder) { it.name })
        if (md5New > 0) saveMd5(res.flatMap { g -> g.copies.map { it.path } }.toHashSet())
        android.util.Log.i(
            "Estante",
            "unificar: ${res.size} grupos, $md5New comparação(ões) nova(s), ${System.currentTimeMillis() - t0} ms",
        )
        lastGroups = res
        res
    }

    class Result(val groups: Int, val removed: Int, val notesMoved: Int, val conflicts: List<String>, val setlists: List<String>)

    /**
     * Unifica os grupos decididos: estrelas (fica a maior) e anotações (se a principal não tiver) vão para a
     * principal; setlists, favoritos e histórico passam a apontar para ela; as pastas que perderem músicas
     * viram setlists (mesmo nome e ordem); as outras cópias saem do app ou vão para a Lixeira.
     */
    suspend fun apply(
        ctx: Context,
        lib: Library,
        state: ExplorerState,
        volumes: List<Volume>,
        groups: List<DupGroup>,
        toTrash: Boolean,
        makeSetlists: Boolean,
    ): Result {
        val map = LinkedHashMap<String, String>()
        var notesMoved = 0
        val conflicts = mutableListOf<String>()
        var count = 0
        for (g in groups) {
            val main = decisions[g.key] ?: continue
            if (main == KEEP || g.copies.none { it.path == main } || !File(main).isFile) continue
            count++
            val others = g.copies.filter { it.path != main && it.file.isFile }
            val best = g.copies.maxOf { Ratings.of(it.path) }
            if (best > Ratings.of(main)) Ratings.set(listOf(main), best)
            val withNotes = others.filter { !AnnStore.load(ctx, it.path).isEmpty() }
            if (AnnStore.load(ctx, main).isEmpty()) {
                withNotes.firstOrNull()?.let { AnnStore.save(ctx, main, AnnStore.load(ctx, it.path)); notesMoved++ }
                withNotes.drop(1).forEach { conflicts.add("${g.name} — ${it.file.parentFile?.name}") }
            } else {
                withNotes.forEach { conflicts.add("${g.name} — ${it.file.parentFile?.name}") }
            }
            others.forEach { map[it.path] = main }
        }
        if (map.isEmpty()) return Result(0, 0, 0, emptyList(), emptyList())
        // Pastas que perdem músicas → setlists com o mesmo nome e a mesma ordem.
        val made = mutableListOf<String>()
        if (makeSetlists) {
            val folders = map.keys.mapNotNull { File(it).parentFile }.distinctBy { it.absolutePath }
            for (d in folders) {
                // Na ordem da pasta; as músicas unificadas já entram apontando para a principal.
                val items = withContext(Dispatchers.IO) { Fs.list(d) }.filter { it.kind != Kind.DIR }.map { map[it.path] ?: it.path }.distinct()
                if (items.isEmpty()) continue
                val existing = folderSets[d.absolutePath]?.let { lib.get(it) }
                if (existing != null) {
                    // Já foi criado numa rodada anterior: o mesmo setlist é atualizado (as cópias trocadas logo abaixo;
                    // arquivos novos da pasta entram no fim).
                    val have = existing.items.map { map[it.path] ?: it.path }.toSet()
                    items.filter { it !in have }.forEach { lib.add(existing.id, it) }
                    made.add("${existing.name} (atualizado)")
                    continue
                }
                var name = d.name
                if (lib.setlists.any { it.name == name }) name = "${d.name} (pasta)"
                var n = 2
                while (lib.setlists.any { it.name == name }) name = "${d.name} (pasta $n)".also { n++ }
                val sl = lib.create(name, items)
                folderSets[d.absolutePath] = sl.id
                made.add(name)
            }
            try {
                setsFile?.writeText(JSONObject(folderSets as Map<*, *>).toString())
            } catch (_: Exception) {
            }
        }
        lib.replaceMissing(map)
        state.relink(map)
        val removed = map.keys.toList()
        if (toTrash) FileOps.trash(removed, volumes) else {
            Excluded.add(removed)
            SearchIndex.forget(removed)
        }
        groups.forEach { if (decisions[it.key] != null && decisions[it.key] != KEEP) decisions.remove(it.key) }
        save()
        return Result(count, removed.size, notesMoved, conflicts, made)
    }
}

private fun shortDir(p: String) =
    p.substringAfter("/emulated/0/").substringAfter("/storage/").substringBeforeLast('/').replace("/", " › ")

private fun sizeKb(b: Long) = if (b >= 1 shl 20) "%.1f MB".format(b / 1048576.0) else "${(b / 1024).coerceAtLeast(1)} KB"

/** Tela "Unificar cópias": decidir a principal de cada música (aos poucos) e unificar as decididas. */
@Composable
internal fun UnifyContent(
    state: ExplorerState,
    lib: Library,
    volumes: List<Volume>,
    onOpen: (File) -> Unit,
    onDone: (Unify.Result) -> Unit,
    onAuto: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    // A última procura aparece na hora (voltar ao app ou à tela não recomeça do zero).
    var groups by remember { mutableStateOf(Unify.lastGroups) }
    var prog by remember { mutableStateOf(0 to 0) }
    var refreshing by remember { mutableStateOf(false) }
    // Aba e busca ficam guardadas: voltando ao app (mesmo depois de o Android fechá-lo), continua de onde parou.
    var tab by remember { mutableStateOf(prefs.unifyTab) } // 0 = a decidir, 1 = decididas, 2 = versões diferentes, 3 = manter todas
    var filter by remember { mutableStateOf(prefs.unifyFilter) }
    var pickFolder by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(state.reloadTick) {
        refreshing = true
        // O índice precisa estar carregado, senão a procura acha menos cópias do que existem.
        SearchIndex.ensure(ctx, state.searchRoots(volumes), force = false) { }
        groups = Unify.scan(ctx) { a, b -> prog = a to b }
        refreshing = false
    }
    // Marca que esta tela está aberta: se o Android fechar o app em segundo plano, ela reabre aqui.
    DisposableEffect(Unit) {
        prefs.unifyOpen = true
        onDispose { prefs.unifyOpen = false }
    }
    val gs = groups
    if (gs == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Procurando cópias e comparando o conteúdo…")
            LinearProgressIndicator(
                progress = { if (prog.second > 0) prog.first.toFloat() / prog.second else 0f },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        return
    }
    val d = Unify.decisions
    fun status(g: DupGroup) = when {
        d[g.key] == Unify.KEEP -> 3
        d[g.key] != null && g.copies.any { it.path == d[g.key] } -> 1
        !g.identical -> 2
        else -> 0
    }
    val counts = IntArray(4).also { c -> gs.forEach { c[status(it)]++ } }
    val tokens = Fs.norm(filter).split(' ').filter { it.isNotBlank() }
    val shown = gs.filter { status(it) == tab && tokens.all { t -> it.key.contains(t) } }
    androidx.compose.runtime.SideEffect { state.visible = emptyList() }
    // Posição na lista, por aba: guarda a música que está no topo e volta para ela.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val currentShown by androidx.compose.runtime.rememberUpdatedState(shown)
    LaunchedEffect(tab) {
        val k = prefs.unifyKey(tab)
        val i = currentShown.indexOfFirst { it.key == k }
        listState.scrollToItem(if (i >= 0) i else 0)
        androidx.compose.runtime.snapshotFlow { listState.firstVisibleItemIndex }.collect { idx ->
            currentShown.getOrNull(idx)?.let { prefs.setUnifyKey(tab, it.key) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            "${gs.size} arquivos têm cópias com o mesmo nome. Para não escolher uma a uma, toque em \"Decidir tudo por mim\": " +
                "o app escolhe a que fica e põe as cópias idênticas numa pasta à parte (nada é apagado). Ou escolha a principal de cada uma (as decisões ficam guardadas). " +
                "Unificar junta estrelas e anotações na principal, aponta setlists e favoritos para ela e tira as outras do app.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        Button(enabled = !busy, onClick = onAuto, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) { Text("Decidir tudo por mim") }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("A decidir", "Decididas", "Versões diferentes", "Manter todas").forEachIndexed { i, l ->
                FilterChip(selected = tab == i, onClick = { tab = i; prefs.unifyTab = i }, label = { Text("$l (${counts[i]})") })
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { pickFolder = true }) { Text("Escolher pela pasta principal…") }
            TextButton(onClick = {
                // Onde só uma cópia tem anotações ou estrelas, ela vira a principal.
                val m = HashMap<String, String>()
                gs.filter { status(it) == 0 }.forEach { g ->
                    val marked = g.copies.filter { it.notes || it.stars > 0 }
                    if (marked.size == 1) m[g.key] = marked[0].path
                }
                Unify.decideAll(m)
            }) { Text("Preferir as que têm anotações/estrelas") }
        }
        OutlinedTextField(
            value = filter, onValueChange = { filter = it; prefs.unifyFilter = it }, singleLine = true,
            placeholder = { Text("Procurar música…") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        ButtonRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Button(enabled = counts[1] > 0 && !busy, onClick = { confirm = true }) { Text("Unificar as decididas (${counts[1]})") }
        }
        HorizontalDivider(Modifier.padding(top = 4.dp))
        if (refreshing) {
            // Atualizando em segundo plano (as decisões e a lista continuam valendo).
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    when (tab) {
                        0 -> "Nada a decidir aqui."
                        1 -> "Nenhuma decidida ainda. Toque na cópia que deve ser a principal."
                        2 -> "Nenhuma com conteúdo diferente."
                        else -> "Nenhuma marcada para manter todas as cópias."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                items(shown, key = { it.key }) { g ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                g.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (g.identical) "${g.copies.size} cópias iguais" else "conteúdo diferente",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (g.identical) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            )
                        }
                        g.copies.forEach { c ->
                            Row(
                                Modifier.fillMaxWidth().clickable { Unify.decide(g.key, c.path) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = d[g.key] == c.path, onClick = { Unify.decide(g.key, c.path) })
                                Column(Modifier.weight(1f)) {
                                    Text(shortDir(c.path), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(
                                            sizeKb(c.size),
                                            if (c.notes) "✎ anotações" else null,
                                            if (c.stars > 0) "★".repeat(c.stars) else null,
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onOpen(c.file) }) { Text("Ver") }
                            }
                        }
                        Row {
                            if (d[g.key] != Unify.KEEP) {
                                TextButton(onClick = { Unify.decide(g.key, Unify.KEEP) }) { Text("Manter todas") }
                            }
                            if (d[g.key] != null) TextButton(onClick = { Unify.decide(g.key, null) }) { Text("Desfazer a escolha") }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (pickFolder) {
        // Pastas onde estão as cópias "a decidir", com quantas músicas cada uma resolve.
        val undecided = gs.filter { status(it) == 0 }
        val folders = remember(undecided) {
            undecided.flatMap { g -> g.copies.map { File(it.path).parent.orEmpty() }.distinct() }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        }
        AlertDialog(
            onDismissRequest = { pickFolder = false },
            title = { Text("Pasta principal") },
            text = {
                Column {
                    Text(
                        "Nas músicas a decidir que têm uma cópia nesta pasta, essa cópia vira a principal. Dá para repetir com outra pasta depois.",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    val sc = rememberScrollState()
                    Column(Modifier.heightIn(max = 380.dp).scrollBar(sc).verticalScroll(sc)) {
                        folders.forEach { (dir, n) ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    val m = HashMap<String, String>()
                                    undecided.forEach { g ->
                                        val here = g.copies.filter { File(it.path).parent == dir }
                                        if (here.size == 1) m[g.key] = here[0].path
                                    }
                                    Unify.decideAll(m)
                                    pickFolder = false
                                }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(shortDir("$dir/x"), modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("$n", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickFolder = false }) { Text("Fechar") } },
        )
    }

    if (confirm) {
        var toTrash by remember { mutableStateOf(false) }
        var makeSetlists by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { if (!busy) confirm = false },
            title = { Text("Unificar ${counts[1]} música(s)?") },
            text = {
                Column {
                    Text(
                        "• Estrelas: fica a maior nota entre as cópias.\n" +
                            "• Anotações: se a principal não tiver, recebe as de uma cópia. Se mais de uma tiver, nada é misturado (aparece no relatório).\n" +
                            "• Setlists, favoritos e histórico passam a usar a principal.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(Modifier.fillMaxWidth().clickable { makeSetlists = !makeSetlists }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = makeSetlists, onCheckedChange = { makeSetlists = it })
                        Text("Transformar as pastas que perdem músicas em setlists (mesmo nome e ordem)")
                    }
                    Text("As outras cópias:", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth().clickable { toTrash = false }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !toTrash, onClick = { toTrash = false })
                        Text("Tirar do app (continuam no aparelho; volta em ⋮ → Fora do app)")
                    }
                    Row(Modifier.fillMaxWidth().clickable { toTrash = true }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = toTrash, onClick = { toTrash = true })
                        Text("Mandar para a Lixeira (libera espaço ao esvaziar)")
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        // Não para no meio se o app for para o segundo plano.
                        val r = withContext(kotlinx.coroutines.NonCancellable) {
                            Unify.apply(ctx, lib, state, volumes, gs, toTrash, makeSetlists)
                        }
                        busy = false
                        confirm = false
                        Unify.lastGroups = null
                        groups = null
                        onDone(r) // procura de novo (reloadTick)
                    }
                }) { Text("Unificar") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

/** Relatório depois de unificar. */
@Composable
fun UnifyReport(r: Unify.Result, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Unificadas: ${r.groups}") },
        text = {
            val sc = rememberScrollState()
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(sc)) {
                Text("${r.removed} cópia(s) a menos no app. Anotações levadas para a principal: ${r.notesMoved}.")
                if (r.setlists.isNotEmpty()) Text("\nSetlists das pastas: ${r.setlists.joinToString()}")
                if (r.conflicts.isNotEmpty()) {
                    Text(
                        "\nEstas cópias também tinham anotações e não foram misturadas (continuam nelas; veja em ⋮ → Fora do app ou na Lixeira):",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    r.conflicts.forEach { Text("• $it", style = MaterialTheme.typography.labelMedium) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}
