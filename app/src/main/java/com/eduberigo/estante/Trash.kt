package com.eduberigo.estante

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.io.File

/** Ações de arquivo que dá para desfazer. */
sealed class Act(val label: String) {
    class Trashed(val moved: Map<String, String>) : Act("apagar ${n(moved.size)}")
    class Moved(val moved: Map<String, String>) : Act("mover ${n(moved.size)}")
    class Copied(val created: List<String>) : Act("copiar ${n(created.size)}")
    class Renamed(val from: String, val to: String) : Act("renomear \"${File(to).name}\"")
    class LeftApp(val paths: List<String>) : Act("tirar do app ${n(paths.size)}")
    class Restored(val moved: Map<String, String>) : Act("restaurar ${n(moved.size)}")

    companion object {
        private fun n(k: Int) = if (k == 1) "1 item" else "$k itens"
    }
}

/** Pilha do "Desfazer" (as últimas 30 ações, a mais recente no fim). */
object Undo {
    val stack = mutableStateListOf<Act>()

    fun push(a: Act) {
        stack.add(a)
        while (stack.size > 30) stack.removeAt(0)
    }

    fun pop(): Act? = if (stack.isEmpty()) null else stack.removeAt(stack.lastIndex)

    /** Tira esta ação da pilha (se ainda estiver lá); true se tirou. */
    fun take(a: Act): Boolean = stack.remove(a)
}

private fun shortFrom(p: String?): String =
    p?.substringAfter("/emulated/0/")?.substringAfter("/storage/")?.substringBeforeLast('/')?.replace("/", " › ") ?: "origem desconhecida"

private fun sizeText(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024))
    b >= 1L shl 20 -> "%.1f MB".format(b / (1024.0 * 1024))
    else -> "${(b / 1024).coerceAtLeast(1)} KB"
}

/** Lixeira do Estante: memória do aparelho e cartão juntos, com Restaurar e Apagar de vez. */
@Composable
fun TrashDialog(
    volumes: List<Volume>,
    onRestore: suspend (List<FileOps.TrashItem>) -> Unit,
    onDeleteForever: suspend (List<FileOps.TrashItem>) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    fun restore(x: List<FileOps.TrashItem>) = scope.launch { onRestore(x); refresh++ }
    fun forever(x: List<FileOps.TrashItem>) = scope.launch { onDeleteForever(x); refresh++ }
    val items by produceState<List<FileOps.TrashItem>?>(null, refresh) { value = FileOps.trashItems(volumes) }
    var confirm by remember { mutableStateOf<List<FileOps.TrashItem>?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 8.dp)) {
                val list = items
                Text(
                    "Lixeira" + if (list != null) " (${list.size})" else "",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Text(
                    "Uma lixeira só para a memória do aparelho e o cartão. Cada arquivo fica guardado no próprio " +
                        "armazenamento (apagar do cartão não ocupa a memória do aparelho), e Restaurar devolve à pasta de onde veio.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
                HorizontalDivider()
                when {
                    list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    list.isEmpty() -> Text("A lixeira está vazia.", modifier = Modifier.padding(20.dp))
                    else -> {
                        val scroll = rememberScrollState()
                        Column(Modifier.heightIn(max = 460.dp).scrollBar(scroll).verticalScroll(scroll)) {
                            list.forEach { t ->
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            (if (t.file.isDirectory) "📁 " else "") + t.file.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "de: ${shortFrom(t.original)} • ${whenText(t.time)} • ${sizeText(t.size)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    TextButton(onClick = { restore(listOf(t)) }) { Text("Restaurar") }
                                    TextButton(onClick = { confirm = listOf(t) }) { Text("Apagar de vez") }
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                ) {
                    if (!list.isNullOrEmpty()) {
                        TextButton(onClick = { restore(list) }) { Text("Restaurar tudo") }
                        TextButton(onClick = { confirm = list }) { Text("Esvaziar") }
                    }
                    TextButton(onClick = onDismiss) { Text("Fechar") }
                }
            }
        }
    }
    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (c.size == 1) "Apagar de vez?" else "Esvaziar a lixeira?") },
            text = {
                Text(
                    (if (c.size == 1) "\"${c[0].file.name}\"" else "${c.size} itens") +
                        " (${sizeText(c.sumOf { it.size })}) serão apagados do aparelho. Isso não dá para desfazer."
                )
            },
            confirmButton = {
                TextButton(onClick = { forever(c); confirm = null }) {
                    Text("Apagar de vez", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
}
