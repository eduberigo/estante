package com.eduberigo.estante

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Procurar outra versão de uma música (ou outra música) para pôr no lugar dela no setlist. */
object ReplaceSearch {
    class Out(val paths: List<String>, /** Nada tinha todas as palavras: são as que têm quase todas. */ val near: Boolean)

    private val paren = Regex("[(\\[][^)\\]]*[)\\]]")
    private val quotes = Regex("['’‘`´]")

    /** O que já vem escrito na busca: só o título, sem artista, tom, livro nem o que está entre parênteses. */
    fun firstQuery(old: String, label: String): String {
        val t = Meta.guess(File(old).nameWithoutExtension).title
        return paren.replace(t, " ").replace(Regex("\\s+"), " ").trim().ifEmpty { t.trim() }.ifEmpty { label }
    }

    fun titleKeys(name: String): List<String> = Meta.guess(name).title.let { t -> (listOf(t) + t.split(" + ")).flatMap { ListMatcher.titles(it) } }

    fun sameTitle(a: String, b: String): Boolean = titleKeys(a).toSet().let { k -> titleKeys(b).any { it in k } }

    private fun ok(p: String) = !p.contains("/Estante-Lixeira/") && !p.contains("/Estante-Duplicadas/")

    /** As de título igual vêm antes; depois as que começam igual; depois o resto. */
    fun find(query: String): Out {
        // "Don't" também acha "Dont".
        val q = quotes.replace(query, " ").trim()
        if (q.isEmpty()) return Out(emptyList(), false)
        fun run(s: String): Pair<List<String>, List<String>> = SearchIndex.search(s, true).let { f -> f.whole.map { it.path }.filter(::ok) to f.part.map { it.path }.filter(::ok) }
        val want = ListMatcher.key(query)
        fun rank(p: String): Int {
            val k = titleKeys(File(p).nameWithoutExtension)
            return if (k.any { it == want }) 0 else if (k.any { it.startsWith("$want ") }) 1 else 2
        }
        val (whole, part) = run(q)
        if (whole.isNotEmpty() || part.isNotEmpty()) return Out(whole.sortedBy(::rank) + part, false)
        // Nome com um erro: tira uma palavra de cada vez.
        val w = q.split(Regex("\\s+")).filter { it.length > 1 }
        if (w.size < 2) return Out(emptyList(), false)
        val near = LinkedHashSet<String>()
        for (i in w.indices) near.addAll(run((w - w[i]).joinToString(" ")).first.take(60))
        return Out(near.toList().take(200), true)
    }
}

/**
 * "Substituir": abre já procurando pelo nome da música; a busca pode ser corrigida ou trocada por outra música.
 * Tocar num resultado mostra a partitura; "Usar esta" põe no lugar da antiga, na mesma posição do setlist.
 */
@Composable
fun ReplaceDialog(state: ExplorerState, rp: ExplorerState.Replacing, onPick: (String) -> Unit, onFolders: () -> Unit, onDismiss: () -> Unit) {
    var q by remember(rp) { mutableStateOf(ReplaceSearch.firstQuery(rp.old, rp.label)) }
    var look by remember(rp) { mutableStateOf(rp.old.takeIf { File(it).exists() }) }
    // No celular a partitura abre por cima da lista; no tablet fica ao lado.
    var over by remember(rp) { mutableStateOf(false) }
    var wide by remember { mutableStateOf(false) }
    val out by produceState<ReplaceSearch.Out?>(null, q, rp) {
        if (value != null) delay(250)
        while (SearchIndex.size == 0) delay(300)
        value = withContext(Dispatchers.IO) { ReplaceSearch.find(q) }
    }
    FullDialog({ if (over && !wide) over = false else onDismiss() }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth >= 760.dp
            androidx.compose.runtime.SideEffect { wide = w }
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cancelar a troca") }
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            Text("Substituir: ${rp.label}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Música ${rp.index + 1} de \"${rp.setlist}\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        LookButton(state)
                    }
                    OutlinedTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        placeholder = { Text("Nome da música…") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Clear, "Apagar a busca") } },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                    val o = out
                    val list = o?.paths.orEmpty()
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                q.isBlank() -> "Escreva o nome da música"
                                o == null -> "Procurando…"
                                list.isEmpty() -> "Nada encontrado. Tente só uma parte do nome."
                                o.near -> "Nada com todas as palavras. ${list.size} parecidas:"
                                list.size == 1 -> "1 partitura"
                                else -> "${list.size} partituras"
                            },
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onFolders) { Text("Procurar nas pastas") }
                    }
                    HorizontalDivider()
                    LazyColumn(Modifier.weight(1f)) {
                        items(list, key = { it }) { p ->
                            val cur = p == rp.old
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(if (w && p == look) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                    .clickable { look = p; over = true }
                                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SmallThumb(p, state.thumbSize)
                                Column(Modifier.weight(1f)) {
                                    Text(File(p).nameWithoutExtension, style = MaterialTheme.typography.bodyLarge)
                                    Text(shortDir(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (cur) Text("✓ atual", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
                                else Button(onClick = { onPick(p) }) { Text("Usar") }
                            }
                        }
                    }
                }
                if (w) {
                    Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        look?.let { p -> Look1(p, p == rp.old, null) { onPick(p) } }
                            ?: Text("Toque numa partitura para ver aqui.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                    }
                }
            }
            if (!w && over) look?.let { p ->
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).pointerInput(Unit) { detectTapGestures { } }) {
                    Look1(p, p == rp.old, { over = false }) { onPick(p) }
                }
            }
        }
    }
}

/** A partitura inteira, para conferir antes de trocar: toque nos lados vira a página. */
@Composable
private fun Look1(path: String, current: Boolean, onBack: (() -> Unit)?, onUse: () -> Unit) {
    val doc by produceState<Pair<Boolean, Doc?>>(false to null, path) {
        value = false to null
        val d = withContext(Dispatchers.IO) { openDoc(File(path)) }
        value = true to d
        try { kotlinx.coroutines.awaitCancellation() } finally { d?.close() }
    }
    val d = doc.second
    var page by remember(path, d) { mutableIntStateOf(d?.startPage ?: 0) }
    val n by rememberUpdatedState(d?.pageCount ?: 0)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar aos resultados") }
            Text(File(path).nameWithoutExtension, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            if (current) Text("✓ é a atual", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp))
            else Button(onClick = onUse) { Text("Usar esta") }
        }
        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).pointerInput(path) {
                detectTapGestures { p ->
                    if (p.x < size.width * 0.4f && page > 0) page--
                    else if (p.x > size.width * 0.6f && page < n - 1) page++
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            val pw = constraints.maxWidth
            val ph = constraints.maxHeight
            val bmp by produceState<android.graphics.Bitmap?>(null, d, page, pw, ph) {
                value = d?.let { try { it.render(page, pw, ph) } catch (e: Exception) { null } }
            }
            bmp?.let { Image(it.asImageBitmap(), "Página ${page + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                ?: if (doc.first && d == null) Text("Não foi possível abrir este arquivo.") else CircularProgressIndicator()
            if (n > 1) Text(
                "${page + 1} / $n", color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}
