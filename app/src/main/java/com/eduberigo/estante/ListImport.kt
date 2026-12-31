package com.eduberigo.estante

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lista de músicas (texto) esperando virar setlists. */
object ListImport {
    /** null = fechado; "" = aberto, ainda sem texto. */
    var text by mutableStateOf<String?>(null)
    var fileName: String? = null

    fun open(t: String = "", name: String? = null) {
        fileName = name
        text = t
    }

    fun close() {
        text = null
        fileName = null
    }

    /** Lê um .txt escolhido ou compartilhado. */
    fun read(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.openInputStream(uri)?.use { i ->
            val b = i.readBytes()
            if ((b.size > 2_000_000 && !String(b, 0, 40, Charsets.UTF_8).startsWith(OrganizePlan.HEAD)) || b.size > 40_000_000 || b.take(2000).any { it == 0.toByte() }) null else {
                val u = b.toString(Charsets.UTF_8)
                if (u.contains('\uFFFD')) b.toString(Charsets.ISO_8859_1) else u
            }
        }
    } catch (e: Exception) {
        null
    }

    /** Onde "mora" a música que ainda não tem arquivo: quando um PDF com esse nome aparecer no acervo, ela entra sozinha. */
    fun placeholder(s: ListSong): String {
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val n = s.raw.replace(Regex("[\\\\/:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().take(120)
        return File(docs, "Estante/Partituras que faltam/$n.pdf").path
    }

    // O que você escolheu à mão fica lembrado para a próxima lista.
    private fun file(ctx: Context) = File(ctx.filesDir, "lista-escolhas.json")

    fun choices(ctx: Context): Map<String, String> = try {
        val o = JSONObject(file(ctx).readText())
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (e: Exception) {
        emptyMap()
    }

    fun remember(ctx: Context, m: Map<String, String>) {
        try {
            val o = JSONObject()
            (choices(ctx) + m).forEach { (k, v) -> o.put(k, v) }
            file(ctx).writeText(o.toString())
        } catch (_: Exception) {
        }
    }

    fun songKey(s: ListSong) = ListMatcher.key(s.raw)
}

internal fun shortDir(p: String): String =
    p.substringBeforeLast('/').removePrefix("/storage/emulated/0/").removePrefix("/sdcard/").replace(Regex("^/storage/[^/]+/"), "Cartão/").replace("/", " › ")

private val Green = Color(0xFF2E7D32)
private val Amber = Color(0xFFB26A00)

/** "De uma lista de músicas": cola ou abre o texto, confere e cria os setlists. */
@Composable
fun ListImportScreen(state: ExplorerState, lib: Library, onDone: (Int, String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(ListImport.text ?: "") }
    var go by remember { mutableStateOf(draft.isNotBlank()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val t = withContext(Dispatchers.IO) { ListImport.read(ctx, uri) }
            if (t.isNullOrBlank()) Toast.makeText(ctx, "Não consegui ler esse arquivo como texto", Toast.LENGTH_LONG).show()
            else { draft = t; go = true }
        }
    }
    val back = { if (go) go = false else ListImport.close() }
    FullDialog(back) {
        Box {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fechar a lista") }
                    Text("Setlists de uma lista", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    LookButton(state)
                }
                HorizontalDivider()
                if (!go) {
                    Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Uma música por linha: Título - Artista. Para criar vários setlists de uma vez, ponha o nome do " +
                                "setlist na primeira linha e uma linha em branco entre um e outro.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val t = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                if (t.isBlank()) Toast.makeText(ctx, "Nada copiado", Toast.LENGTH_SHORT).show() else draft = t
                            }) { Text("Colar") }
                            OutlinedButton(onClick = { pick.launch(arrayOf("text/*", "application/octet-stream")) }) { Text("Abrir arquivo .txt…") }
                        }
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("Perfect - Ed Sheeran\nYour Song - Elton John") },
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                        Button(enabled = draft.isNotBlank(), onClick = { go = true }, modifier = Modifier.align(Alignment.End)) { Text("Procurar as partituras") }
                    }
                } else {
                    ListReview(state, lib, draft, Modifier.weight(1f), onDone)
                }
            }
        }
    }
}

/** Está no cartão de memória (ou pen drive)? A memória interna é /storage/emulated/… */
internal fun onCard(p: String) = p.startsWith("/storage/") && !p.startsWith("/storage/emulated/") && !p.startsWith("/storage/self/")

private class Review(val blocks: List<ListBlock>, val found: Map<ListSong, ListMatchResult>)

@Composable
private fun ListReview(state: ExplorerState, lib: Library, text: String, modifier: Modifier, onDone: (Int, String) -> Unit) {
    val ctx = LocalContext.current
    val picked = remember { mutableStateMapOf<ListSong, String?>() }
    var filter by remember { mutableStateOf(0) }
    var choosing by remember { mutableStateOf<ListSong?>(null) }
    var folder by remember {
        mutableStateOf(ListImport.fileName?.substringBeforeLast('.')?.takeIf { it.any(Char::isLetter) && !it.contains("attachment", true) }
            ?: ("Lista " + SimpleDateFormat("dd-MM", Locale.ROOT).format(Date())))
    }
    var keepMissing by remember { mutableStateOf(true) }
    // Por padrão só a memória interna: no cartão estão as páginas soltas de songbooks.
    var card by remember { mutableStateOf(false) }
    var hasCard by remember { mutableStateOf(false) }
    val review by produceState<Review?>(null, text, card) {
        value = null
        value = withContext(Dispatchers.Default) {
            // Logo depois de abrir o app o índice pode ainda estar carregando.
            var n = 0
            while (SearchIndex.size == 0 && n++ < 60) delay(500)
            val blocks = ListParser.parse(text)
            val opens = lib.opened.groupingBy { it.path }.eachCount()
            val stars = Ratings.map
            val every = SearchIndex.allPaths()
            hasCard = every.any { onCard(it) }
            val paths = if (card) every else every.filter { !onCard(it) }
            val m = ListMatcher(paths) { p -> (opens[p] ?: 0).coerceAtMost(15) + (stars[p] ?: 0) * 2 }
            val known = ListImport.choices(ctx)
            val all = every.toHashSet()
            val res = m.findAll(blocks).mapValues { (s, r) ->
                val k = known[ListImport.songKey(s)]
                if (k != null && k in all) ListMatchResult(MatchLevel.SURE, k, (listOf(k) + r.options).distinct(), "escolhida por você") else r
            }
            Review(blocks, res)
        }
    }
    val rv = review
    if (rv == null) {
        Column(modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text("Procurando as músicas no seu acervo…", modifier = Modifier.padding(16.dp))
        }
        return
    }
    if (rv.blocks.isEmpty()) {
        Text("Não achei nenhuma música nesse texto.", modifier = modifier.padding(20.dp))
        return
    }
    fun pathOf(s: ListSong): String? = if (s in picked) picked[s] else rv.found[s]?.best
    fun levelOf(s: ListSong): MatchLevel =
        if (s in picked) (if (picked[s] == null) MatchLevel.NONE else MatchLevel.SURE) else rv.found[s]?.level ?: MatchLevel.NONE
    val songs = rv.blocks.flatMap { it.songs }
    val sure = songs.count { levelOf(it) == MatchLevel.SURE }
    val check = songs.count { levelOf(it) == MatchLevel.CHECK }
    val none = songs.size - sure - check
    val exist = rv.blocks.count { b -> lib.setlists.any { it.name == b.name && it.folder.orEmpty().equals(folder.trim(), true) } }
    val n = rv.blocks.size
    Column(modifier) {
        Text(
            "$n ${if (n == 1) "setlist" else "setlists"}, ${songs.size} músicas: $sure certas, $check para conferir, $none não achei.",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("Todas (${songs.size})", "Conferir ($check)", "Não achei ($none)").forEachIndexed { i, l ->
                FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(l) })
            }
            if (hasCard) FilterChip(selected = card, onClick = { card = !card }, label = { Text(if (card) "✓ Com o cartão" else "Procurar também no cartão") })
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            // Dentro da lista, e não no rodapé: assim o botão de criar sempre cabe na tela.
            item(key = "opcoes") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                            value = folder,
                            onValueChange = { folder = it },
                            singleLine = true,
                            label = { Text(if (n == 1) "Pasta de setlists (vazio = sem pasta)" else "Pasta onde criar os $n setlists (vazio = sem pasta)") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (none > 0) {
                            Row(Modifier.fillMaxWidth().clickable { keepMissing = !keepMissing }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = keepMissing, onCheckedChange = { keepMissing = it })
                                Text("Guardar o lugar das que faltam ($none)", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (exist > 0) {
                            Text(
                                "$exist já ${if (exist == 1) "existe" else "existem"} nessa pasta com o mesmo nome: as músicas serão trocadas pelas desta lista.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    Text(
                        "Toque numa música para trocar a partitura.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            rv.blocks.forEach { b ->
                val list = b.songs.filter { filter == 0 || levelOf(it) == (if (filter == 1) MatchLevel.CHECK else MatchLevel.NONE) }
                if (list.isNotEmpty()) {
                    item {
                        Text(
                            b.name.ifEmpty { folder },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(list) { s ->
                        val lv = levelOf(s)
                        val p = pathOf(s)
                        Row(
                            Modifier.fillMaxWidth().clickable { choosing = s }.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                when (lv) { MatchLevel.SURE -> "✓"; MatchLevel.CHECK -> "?"; MatchLevel.NONE -> "✕" },
                                color = when (lv) { MatchLevel.SURE -> Green; MatchLevel.CHECK -> Amber; MatchLevel.NONE -> MaterialTheme.colorScheme.error },
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.widthIn(min = 28.dp).padding(end = 4.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(s.raw, style = MaterialTheme.typography.bodyLarge)
                                val why = if (s in picked) "" else rv.found[s]?.why.orEmpty()
                                Text(
                                    if (p == null) "sem partitura • toque para procurar"
                                    else (if (lv == MatchLevel.CHECK && why.isNotEmpty()) "($why) " else "") + File(p).nameWithoutExtension + " • " + shortDir(p),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            ButtonRow(Modifier.fillMaxWidth()) {
                if (none > 0) TextButton(onClick = {
                    val t = songs.filter { levelOf(it) == MatchLevel.NONE }.map { it.raw }.distinct().joinToString("\n")
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Partituras que faltam", t))
                    Toast.makeText(ctx, "Lista das que faltam copiada", Toast.LENGTH_SHORT).show()
                }) { Text("Copiar as que faltam") }
                Button(onClick = {
                    ListImport.remember(ctx, picked.entries.mapNotNull { (s, p) -> p?.let { ListImport.songKey(s) to it } }.toMap())
                    val f = folder.trim().ifEmpty { null }
                    val made = lib.importLists(
                        rv.blocks.map { b ->
                            (b.name.ifEmpty { f ?: "Lista" }) to b.songs.mapNotNull { s ->
                                pathOf(s)?.let { SetItem(it) } ?: if (keepMissing) SetItem(ListImport.placeholder(s), s.raw) else null
                            }
                        },
                        f,
                    )
                    ListImport.close()
                    onDone(made, f.orEmpty())
                }) { Text(if (n == 1) "Criar o setlist" else "Criar os $n setlists") }
            }
        }
    }
    choosing?.let { s ->
        ChooseScore(state, s, pathOf(s), rv.found[s]?.options.orEmpty(), onPick = { picked[s] = it; choosing = null }, onDismiss = { choosing = null })
    }
}

/** Escolher a partitura de uma música: as sugestões e a busca no acervo, com a miniatura. */
@Composable
private fun ChooseScore(state: ExplorerState, song: ListSong, current: String?, options: List<String>, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val list by produceState(options, q) {
        value = if (q.isBlank()) options else {
            delay(250)
            withContext(Dispatchers.Default) { SearchIndex.search(q, false, 60).let { it.whole + it.part }.map { it.path } }
        }
    }
    FullDialog(onDismiss) {
        Box {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fechar a escolha") }
                    Text(song.raw, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    TextButton(onClick = { onPick(null) }) { Text("Sem partitura") }
                    LookButton(state)
                }
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text("Procurar no acervo…") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (list.isEmpty()) Text(if (q.isBlank()) "Nenhuma sugestão. Procure pelo nome acima." else "Nada encontrado.", modifier = Modifier.padding(20.dp))
                LazyColumn(Modifier.weight(1f)) {
                    items(list, key = { it }) { p ->
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (p == current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                .clickable { onPick(p) }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SmallThumb(p, state.thumbSize)
                            Column(Modifier.weight(1f)) {
                                Text((if (p == current) "✓ " else "") + File(p).nameWithoutExtension, style = MaterialTheme.typography.bodyLarge)
                                Text(shortDir(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SmallThumb(path: String, size: Int) {
    val w = listOf(56, 84, 110, 150, 200, 260)[size.coerceIn(0, 5)]
    val ctx = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, path, size) {
        value = withContext(Dispatchers.IO) { try { Thumbs.load(ctx, Fs.entryOrMissing(File(path)), gridPx(size)) } catch (e: Exception) { null } }
    }
    Box(Modifier.size(w.dp, (w * 4 / 3).dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
    }
}

/**
 * Lista de tudo o que o app conhece (sem as partituras), para planejar a organização fora do tablet:
 * caminho, tamanho, data, estrelas, vezes aberta e tocada, anotações e setlists.
 */
object IndexExport {
    suspend fun make(ctx: Context, lib: Library, roots: List<File>, card: Boolean, onProgress: (Int, Int) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Estante").apply { mkdirs() }
        val out = File(dir, "Estante - lista da biblioteca.zip")
        val opened = lib.opened.groupingBy { it.path }.eachCount()
        val played = lib.history.groupingBy { it.path }.eachCount()
        val inSets = HashMap<String, MutableList<String>>()
        lib.setlists.forEach { s -> s.items.forEach { inSets.getOrPut(it.path) { mutableListOf() }.add(s.name) } }
        val paths = SearchIndex.allPaths().filter { card || !onCard(it) }
        fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
        java.util.zip.ZipOutputStream(out.outputStream().buffered()).use { z ->
            val w = z.bufferedWriter()
            z.putNextEntry(java.util.zip.ZipEntry("arquivos.tsv"))
            w.write("caminho\ttamanho\tmodificado\testrelas\taberta\ttocada\tanotacoes\tsetlists\n")
            paths.forEachIndexed { i, p ->
                if (i % 500 == 0) withContext(Dispatchers.Main) { onProgress(i, paths.size) }
                val f = File(p)
                val touched = p in opened || Ratings.of(p) > 0 || p in inSets
                val notes = touched && try { !AnnStore.load(ctx, p).isEmpty() } catch (e: Exception) { false }
                w.write("${clean(p)}\t${f.length()}\t${f.lastModified()}\t${Ratings.of(p)}\t${opened[p] ?: 0}\t${played[p] ?: 0}\t${if (notes) 1 else 0}\t${clean(inSets[p].orEmpty().joinToString(" | "))}\n")
            }
            w.flush(); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("setlists.tsv"))
            w.write("pasta\tsetlist\tposicao\tnome\tcaminho\n")
            lib.setlists.forEach { s -> s.items.forEachIndexed { i, it -> w.write("${clean(s.folder.orEmpty())}\t${clean(s.name)}\t${i + 1}\t${clean(it.label())}\t${clean(it.path)}\n") } }
            w.flush(); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("biblioteca.txt"))
            roots.forEach { w.write("pasta\t${it.absolutePath}\n") }
            Excluded.set.sorted().forEach { w.write("fora\t$it\n") }
            w.flush(); z.closeEntry()
        }
        out
    }

    fun share(ctx: Context, f: File) {
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Enviar a lista da biblioteca"))
    }
}

/** Fazendo a lista da biblioteca (pode levar um pouco com cartão de memória). */
@Composable
fun IndexExportDialog(state: ExplorerState, lib: Library, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var progress by remember { mutableStateOf("Preparando…") }
    var made by remember { mutableStateOf<File?>(null) }
    // null = ainda perguntando (só pergunta se houver arquivos no cartão)
    var card by remember { mutableStateOf(if (SearchIndex.allPaths().any { onCard(it) }) null else false) }
    LaunchedEffect(card) {
        val c = card ?: return@LaunchedEffect
        try {
            made = IndexExport.make(ctx, lib, state.searchRoots(Fs.volumes(ctx)), c) { a, b -> progress = "$a de $b arquivos" }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            progress = "Não deu certo: ${e.message}"
        }
    }
    val f = made
    if (card == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Exportar a lista da biblioteca") },
            text = { Text("Quais arquivos entram na lista?") },
            confirmButton = { TextButton(onClick = { card = false }) { Text("Só a memória interna") } },
            dismissButton = { TextButton(onClick = { card = true }) { Text("Tudo, com o cartão") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (f == null) "Fazendo a lista da biblioteca…" else "Lista pronta") },
        text = {
            Text(
                if (f == null) progress
                else "Só nomes, pastas, tamanhos e o que você tocou; as partituras não vão junto.\n\nEstá em Documentos/Estante/${f.name} (${Fs.humanSize(f.length())})."
            )
        },
        confirmButton = { if (f != null) TextButton(onClick = { IndexExport.share(ctx, f) }) { Text("Enviar…") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (f == null) "Cancelar" else "Fechar") } },
    )
}
