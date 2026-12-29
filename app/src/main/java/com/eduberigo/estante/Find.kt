package com.eduberigo.estante

import android.content.Context
import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Procura no texto da partitura aberta. Página ainda não lida é lida na hora (e fica guardada). */
class FindInDoc(private val ctx: Context, private val file: File, private val images: List<File>?, first: String) {
    class Hit(val page: Int, val text: String, val box: RectF)

    var asking by mutableStateOf(false)
    var query by mutableStateOf(first)
    /** Páginas já olhadas nesta busca; -1 = não está procurando. */
    var progress by mutableIntStateOf(-1)
        private set
    var failed by mutableStateOf(false)
        private set
    private val found = mutableStateMapOf<Int, List<Hit>>()
    private val text = HashMap<Int, List<TextLine>>()

    val hits: List<Hit> get() = found.keys.sorted().flatMap { found[it].orEmpty() }
    fun marks(page: Int): List<RectF> = found[page]?.map { it.box }.orEmpty()

    fun clear() { query = ""; found.clear(); progress = -1 }

    suspend fun run(count: Int) {
        found.clear()
        failed = false
        val q = query
        if (TextMatch.words(q).isEmpty()) { progress = -1; return }
        delay(250)
        progress = 0
        withContext(Dispatchers.IO) {
            var rec: com.google.mlkit.vision.text.TextRecognizer? = null
            try {
                for (p in 0 until count) {
                    ensureActive()
                    val l = text[p] ?: load(p) ?: run {
                        val r = rec ?: PageRead.recognizer().also { rec = it }
                        val f = images?.getOrNull(p) ?: file
                        try {
                            PageRead.texts(ctx, f, { listOf(if (images != null) 0 else p) }, r) { }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            withContext(Dispatchers.Main) { failed = true }
                        }
                        load(p)
                    } ?: emptyList()
                    text[p] = l
                    val h = TextMatch.lines(l, q).map { Hit(p, l[it].text, l[it].box) }
                    withContext(Dispatchers.Main) { if (h.isNotEmpty()) found[p] = h; progress = p + 1 }
                }
            } finally {
                rec?.close()
            }
        }
        progress = -1
    }

    private fun load(p: Int): List<TextLine>? = try {
        PageText.lines(ctx, PageRead.key(images?.getOrNull(p) ?: file), if (images != null) 0 else p)
    } catch (_: Exception) {
        null
    }
}

@Composable
fun FindDialog(find: FindInDoc, count: Int, page: Int, onGo: (Int) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(200); try { focus.requestFocus() } catch (_: Exception) {} }
    AlertDialog(
        onDismissRequest = { find.asking = false },
        title = { Text("Buscar nesta partitura") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = find.query, onValueChange = { find.query = it }, singleLine = true,
                    placeholder = { Text("Letra, título, marcação…") }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                val hits = find.hits
                if (find.progress >= 0) {
                    LinearProgressIndicator(progress = { find.progress.toFloat() / count }, modifier = Modifier.fillMaxWidth())
                    if (count > 3) Text("Lendo: página ${find.progress} de $count", style = MaterialTheme.typography.labelMedium)
                }
                if (find.query.isNotBlank() && find.progress < 0) Text(
                    if (hits.isEmpty()) "Não achei no texto lido." + (if (find.failed) " Algumas páginas não puderam ser lidas." else " Manuscrito e escaneado ruim podem escapar.")
                    else "${hits.size} ${if (hits.size == 1) "lugar" else "lugares"}",
                    style = MaterialTheme.typography.labelMedium,
                )
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(hits) { h ->
                        Row(Modifier.fillMaxWidth().clickable { onGo(h.page) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(h.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("p. ${h.page + 1}" + if (h.page == page) " (esta)" else "", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { find.asking = false }) { Text("Ver na partitura") } },
        dismissButton = { TextButton(onClick = { find.clear(); find.asking = false }) { Text("Limpar") } },
    )
}

/** Faixa pequena embaixo: anterior, próximo, fechar. */
@Composable
fun FindBar(find: FindInDoc, page: Int, modifier: Modifier, onGo: (Int) -> Unit) {
    val pages = find.hits.map { it.page }.distinct()
    Row(
        modifier.background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(24.dp)).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val prev = pages.lastOrNull { it < page }
        val next = pages.firstOrNull { it > page }
        TextButton(enabled = prev != null, onClick = { prev?.let(onGo) }) { Text("◀", color = if (prev != null) Color.White else Color.Gray) }
        TextButton(onClick = { find.asking = true }) {
            Text(
                "\"${find.query}\"  " + when {
                    find.progress >= 0 && pages.isEmpty() -> "procurando…"
                    pages.isEmpty() -> "não achei"
                    else -> "p. " + pages.take(6).joinToString(", ") { "${it + 1}" } + if (pages.size > 6) "…" else ""
                },
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 320.dp),
            )
        }
        TextButton(enabled = next != null, onClick = { next?.let(onGo) }) { Text("▶", color = if (next != null) Color.White else Color.Gray) }
        TextButton(onClick = find::clear) { Text("✕", color = Color.White) }
    }
}
