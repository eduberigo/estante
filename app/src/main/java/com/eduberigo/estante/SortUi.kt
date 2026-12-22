package com.eduberigo.estante

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Botão "⇅" no título de uma seção do Início. */
@Composable
fun SortButton(what: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = "Ordenar $what" }) {
        Text("⇅", style = MaterialTheme.typography.titleMedium)
    }
}

/** Escolher a ordem de uma lista do Início. */
@Composable
fun SortDialog(what: String, list: String, onArrange: () -> Unit, onDismiss: () -> Unit) {
    val current = Order.mode(list)
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(
                    "Ordenar $what",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Text(
                    "Só muda a ordem na tela. Nenhum arquivo muda.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                SortMode.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().clickable { Order.setMode(list, m); onDismiss() }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = m == current, onClick = { Order.setMode(list, m); onDismiss() })
                        Text(m.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = onArrange) { Text("Arrumar a ordem livre…") }
                    TextButton(onClick = onDismiss) { Text("Fechar") }
                }
            }
        }
    }
}

/** Um grupo da tela de arrumar: título (null = sem título) e os itens (id, nome). */
class ArrangeGroup(val title: String?, items: List<Pair<String, String>>) {
    val items: SnapshotStateList<Pair<String, String>> = mutableStateListOf<Pair<String, String>>().apply { addAll(items) }
}

/**
 * Arrumar a ordem livre com ▲ ▼. Cada grupo se arruma por dentro (ex.: as pastas; os setlists de
 * cada pasta). [onDone] recebe os grupos na ordem final.
 */
@Composable
fun ArrangeDialog(title: String, groups: List<ArrangeGroup>, onDone: (List<ArrangeGroup>) -> Unit, onDismiss: () -> Unit) {
    val gs = remember { groups }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.92f), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
                Text(
                    "Use ▲ ▼ para mudar a posição. Ao tocar em OK, a ordem passa a ser a ordem livre.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                HorizontalDivider(Modifier.padding(top = 8.dp))
                val scroll = rememberScrollState()
                Column(Modifier.heightIn(max = 520.dp).scrollBar(scroll).verticalScroll(scroll)) {
                    gs.forEach { g ->
                        if (g.title != null) {
                            Text(
                                g.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp),
                            )
                        }
                        if (g.items.isEmpty()) {
                            Text(
                                "(vazia)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 28.dp),
                            )
                        }
                        g.items.forEachIndexed { i, (_, name) ->
                            Row(
                                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${i + 1}. $name",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    enabled = i > 0,
                                    onClick = { g.items.add(i - 1, g.items.removeAt(i)) },
                                    modifier = Modifier.semantics { contentDescription = "Subir $name" },
                                ) { Text("▲") }
                                TextButton(
                                    enabled = i < g.items.lastIndex,
                                    onClick = { g.items.add(i + 1, g.items.removeAt(i)) },
                                    modifier = Modifier.semantics { contentDescription = "Descer $name" },
                                ) { Text("▼") }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                    TextButton(onClick = { onDone(gs); onDismiss() }) { Text("OK") }
                }
            }
        }
    }
}

/** Arrumar setlists: as pastas entre si e os setlists dentro de cada pasta. */
@Composable
fun ArrangeSetlistsDialog(lib: Library, onDismiss: () -> Unit) {
    val groups = remember {
        val folders = lib.sortedFolders()
        buildList {
            if (folders.isNotEmpty()) add(ArrangeGroup("Pastas", folders.map { it to it }))
            folders.forEach { f -> add(ArrangeGroup("Na pasta $f", lib.sortedIn(f).map { it.id to it.name })) }
            add(ArrangeGroup(if (folders.isEmpty()) null else "Sem pasta", lib.sortedIn(null).map { it.id to it.name }))
        }
    }
    ArrangeDialog("Ordem livre dos setlists", groups, onDone = { gs ->
        val hasFolders = gs.first().title == "Pastas"
        if (hasFolders) Order.setFree(Order.SET_FOLDERS, gs.first().items.map { it.first })
        Order.setFree(Order.SETS, gs.drop(if (hasFolders) 1 else 0).flatMap { g -> g.items.map { it.first } })
        Order.setMode(Order.SETS, SortMode.FREE)
    }, onDismiss = onDismiss)
}

/** Arrumar as pastas do Início. */
@Composable
fun ArrangePinnedDialog(pinned: List<Entry>, onDismiss: () -> Unit) {
    val groups = remember {
        listOf(ArrangeGroup(null, Order.sort(Order.PINNED, pinned, { it.path }, { it.file.name }).map { it.path to it.file.name }))
    }
    ArrangeDialog("Ordem livre das pastas do Início", groups, onDone = { gs ->
        Order.setFree(Order.PINNED, gs.first().items.map { it.first })
        Order.setMode(Order.PINNED, SortMode.FREE)
    }, onDismiss = onDismiss)
}

/** Ordena o conteúdo de uma pasta do aparelho. Pastas sempre antes dos arquivos. */
internal fun sortFolder(dir: java.io.File, list: List<Entry>, mode: FileSort, opened: Map<String, Long>): List<Entry> {
    val (dirs, files) = list.partition { it.kind == Kind.DIR }
    val pos = if (mode == FileSort.FREE) Order.freePositions(Order.dirKey(dir)) else emptyMap()
    fun sorted(xs: List<Entry>): List<Entry> = when (mode) {
        FileSort.AZ -> xs.sortedWith { a, b -> NaturalOrder.compare(a.name, b.name) }
        FileSort.ZA -> xs.sortedWith { a, b -> NaturalOrder.compare(b.name, a.name) }
        FileSort.NEW -> xs.sortedByDescending { it.modified }
        FileSort.OLD -> xs.sortedBy { it.modified }
        // Empates (nunca abertos) ficam em ordem de nome.
        FileSort.OPENED -> xs.sortedByDescending { opened[it.path] ?: 0L }
        FileSort.FREE -> xs.sortedBy { pos[it.path] ?: Int.MAX_VALUE }
    }
    return sorted(dirs) + sorted(files)
}

/** Quando cada arquivo (e cada pasta, pelo que há dentro) foi aberto por último. */
internal fun openedTimes(opened: List<Opened>): Map<String, Long> {
    val out = HashMap<String, Long>()
    for (o in opened) {
        out[o.path] = maxOf(out[o.path] ?: 0L, o.time)
        var p = o.path.substringBeforeLast('/', "")
        var guard = 0
        while (p.isNotEmpty() && guard++ < 40) {
            if ((out[p] ?: 0L) < o.time) out[p] = o.time
            p = p.substringBeforeLast('/', "")
        }
    }
    return out
}

/** ⇅ dentro de uma pasta: como ordenar (vale para todas as pastas) e arrumar a ordem livre desta. */
@Composable
fun FileSortDialog(count: Int, onArrange: () -> Unit, onDismiss: () -> Unit) {
    val current = Order.fileSort()
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text("Ordenar pastas e arquivos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
                Text(
                    "Vale para todas as pastas. As pastas vêm sempre antes dos arquivos. Nenhum arquivo muda.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                FileSort.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().clickable { Order.setFileSort(m); onDismiss() }.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = m == current, onClick = { Order.setFileSort(m); onDismiss() })
                        Text(m.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                val tooMany = count > MaxArrange
                if (tooMany) {
                    Text(
                        "Esta pasta tem $count itens: muitos para arrumar um a um (até $MaxArrange).",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(enabled = !tooMany && count > 1, onClick = onArrange) { Text("Arrumar esta pasta…") }
                    TextButton(onClick = onDismiss) { Text("Fechar") }
                }
            }
        }
    }
}

/** Quantos itens dá para arrumar à mão numa pasta. */
const val MaxArrange = 300

/** Arrumar a ordem livre de uma pasta do aparelho (pastas entre si, arquivos entre si). */
@Composable
fun ArrangeFolderDialog(dir: java.io.File, shown: List<Entry>, onDismiss: () -> Unit) {
    val groups = remember {
        val (dirs, files) = shown.partition { it.kind == Kind.DIR }
        buildList {
            if (dirs.isNotEmpty()) add(ArrangeGroup("Pastas", dirs.map { it.path to it.name }))
            if (files.isNotEmpty()) add(ArrangeGroup(if (dirs.isEmpty()) null else "Arquivos", files.map { it.path to it.title }))
        }
    }
    ArrangeDialog("Ordem livre de \"${dir.name}\"", groups, onDone = { gs ->
        Order.setFree(Order.dirKey(dir), gs.flatMap { g -> g.items.map { it.first } })
        Order.setFileSort(FileSort.FREE)
    }, onDismiss = onDismiss)
}
