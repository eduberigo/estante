package com.eduberigo.estante

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Janelas abertas pelas barras de seleção de setlists e de músicas dentro do setlist. */
sealed class SetDialog {
    data class Folder(val ids: List<String>) : SetDialog()
    data class Merge(val ids: List<String>) : SetDialog()
    data class Rename(val id: String) : SetDialog()
    data class Delete(val ids: List<String>) : SetDialog()
    /** Músicas [indices] do setlist [fromId] para outro setlist; [move] = tirar daqui depois. */
    data class Send(val fromId: String, val indices: List<Int>, val move: Boolean) : SetDialog()
    data class Remove(val id: String, val indices: Set<Int>) : SetDialog()
    data class RenameItem(val id: String, val index: Int) : SetDialog()
}

/** Barra de cima com título e, embaixo, os botões numa faixa que rola (cabe no celular). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelBarLayout(title: String, onClose: () -> Unit, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Column {
        TopAppBar(
            navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Clear, "Sair da seleção") } },
            title = { Text(title, maxLines = 1) },
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
        HorizontalDivider()
    }
}

/** Barra de cima enquanto setlists estão selecionados no Início. */
@Composable
fun SetlistSelBar(state: ExplorerState, lib: Library) {
    val ctx = LocalContext.current
    val ids = lib.setlists.map { it.id }.filter { it in state.setSel }
    SelBarLayout("${ids.size} setlist${if (ids.size == 1) "" else "s"}", onClose = { state.setSel = emptySet() }) {
        TextButton(onClick = {
            state.setSel = if (ids.size == lib.setlists.size) emptySet() else lib.setlists.map { it.id }.toSet()
        }) { Text("Todos") }
        TextButton(onClick = { state.setDialog = SetDialog.Folder(ids) }) { Text("Pasta") }
        if (ids.size >= 2) TextButton(onClick = { state.setDialog = SetDialog.Merge(ids) }) { Text("Juntar") }
        TextButton(onClick = {
            val made = lib.duplicate(ids)
            state.setSel = emptySet()
            Toast.makeText(ctx, if (made.size == 1) "Cópia criada: \"${made[0].name}\"" else "${made.size} cópias criadas", Toast.LENGTH_SHORT).show()
        }) { Text("Copiar") }
        if (ids.size == 1) TextButton(onClick = { state.setDialog = SetDialog.Rename(ids[0]) }) { Text("Renomear") }
        TextButton(onClick = { state.setDialog = SetDialog.Delete(ids) }) {
            Text("Excluir", color = MaterialTheme.colorScheme.error)
        }
    }
}

/** Barra de cima enquanto músicas de um setlist estão selecionadas. */
@Composable
fun ItemSelBar(state: ExplorerState, lib: Library, setlistId: String, onOptions: (Int) -> Unit) {
    val s = lib.get(setlistId)
    val sel = state.itemSel.filter { s != null && it in s.items.indices }.sorted()
    SelBarLayout("${sel.size} música${if (sel.size == 1) "" else "s"}", onClose = { state.itemSel = emptySet() }) {
        if (s != null) {
            TextButton(onClick = {
                state.itemSel = if (sel.size == s.items.size) emptySet() else s.items.indices.toSet()
            }) { Text("Todas") }
            if (sel.size == 1) TextButton(onClick = {
                val it = s.items[sel[0]]
                state.itemSel = emptySet()
                state.replacing = ExplorerState.Replacing(setlistId, sel[0], it.path, it.label(), s.name)
            }) { Text("Substituir") }
            TextButton(onClick = { state.setDialog = SetDialog.Send(setlistId, sel, move = false) }) { Text("Copiar para…") }
            TextButton(onClick = { state.setDialog = SetDialog.Send(setlistId, sel, move = true) }) { Text("Mover para…") }
            if (sel.size == 1) {
                TextButton(onClick = { state.setDialog = SetDialog.RenameItem(setlistId, sel[0]) }) { Text("Renomear") }
                TextButton(onClick = { onOptions(sel[0]) }) { Text("Mais…") }
            }
            TextButton(onClick = { state.setDialog = SetDialog.Remove(setlistId, sel.toSet()) }) {
                Text("Remover", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** As janelas das barras acima. */
@Composable
fun SetlistSelectionDialogs(state: ExplorerState, lib: Library) {
    val ctx = LocalContext.current
    when (val d = state.setDialog) {
        null -> {}
        is SetDialog.Folder -> SetlistFolderDialog(
            lib, d.ids,
            if (d.ids.size == 1) lib.get(d.ids[0])?.name ?: "" else "${d.ids.size} setlists",
        ) {
            state.setDialog = null
            state.setSel = emptySet()
        }
        is SetDialog.Merge -> MergeSetlistsDialog(lib, d.ids) { done ->
            state.setDialog = null
            if (done != null) {
                state.setSel = emptySet()
                Toast.makeText(ctx, "Juntados em \"${done.name}\" (${done.items.size} músicas)", Toast.LENGTH_LONG).show()
            }
        }
        is SetDialog.Rename -> {
            val s = lib.get(d.id)
            if (s == null) state.setDialog = null else NameDialog("Renomear setlist", s.name, onDismiss = { state.setDialog = null }) {
                lib.rename(s.id, it)
                state.setDialog = null
                state.setSel = emptySet()
            }
        }
        is SetDialog.Delete -> {
            val names = lib.setlists.filter { it.id in d.ids }.map { it.name }
            AlertDialog(
                onDismissRequest = { state.setDialog = null },
                title = { Text(if (names.size == 1) "Excluir \"${names[0]}\"?" else "Excluir ${names.size} setlists?") },
                text = {
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        if (names.size > 1) names.forEach { Text("• $it", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        Text(
                            "Só as listas são apagadas. As partituras continuam onde estão.",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        lib.deleteMany(d.ids)
                        state.setDialog = null
                        state.setSel = emptySet()
                        if (state.openSetlist != null && state.openSetlist in d.ids) state.goHome()
                    }) { Text("Excluir", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { state.setDialog = null }) { Text("Cancelar") } },
            )
        }
        is SetDialog.Send -> {
            val s = lib.get(d.fromId)
            val items = d.indices.mapNotNull { s?.items?.getOrNull(it) }
            SetlistPicker(
                lib, items,
                title = if (d.move) "Mover para o setlist" else "Copiar para o setlist",
                excludeId = d.fromId,
                onAdded = {
                    if (d.move) lib.removeIndices(d.fromId, d.indices.toSet())
                    state.itemSel = emptySet()
                },
                onDismiss = { state.setDialog = null },
            )
        }
        is SetDialog.Remove -> {
            val s = lib.get(d.id)
            AlertDialog(
                onDismissRequest = { state.setDialog = null },
                title = { Text(if (d.indices.size == 1) "Remover do setlist?" else "Remover ${d.indices.size} músicas do setlist?") },
                text = { Text("Só saem do setlist \"${s?.name ?: ""}\". Os arquivos continuam onde estão.") },
                confirmButton = {
                    TextButton(onClick = {
                        lib.removeIndices(d.id, d.indices)
                        state.setDialog = null
                        state.itemSel = emptySet()
                    }) { Text("Remover", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { state.setDialog = null }) { Text("Cancelar") } },
            )
        }
        is SetDialog.RenameItem -> {
            val it0 = lib.get(d.id)?.items?.getOrNull(d.index)
            if (it0 == null) state.setDialog = null else NameDialog("Nome só neste setlist", it0.label(), onDismiss = { state.setDialog = null }) {
                lib.renameItem(d.id, d.index, it)
                state.setDialog = null
                state.itemSel = emptySet()
            }
        }
    }
}

/**
 * Juntar setlists: num setlist novo ou dentro de um deles; sem repetir a mesma partitura (padrão);
 * opcionalmente apagar os que foram juntados. Devolve o setlist resultante (ou null se cancelou).
 */
@Composable
fun MergeSetlistsDialog(lib: Library, ids: List<String>, onDone: (Setlist?) -> Unit) {
    val src = lib.setlists.filter { it.id in ids }
    var into by remember { mutableStateOf<String?>(null) } // null = novo
    var name by remember { mutableStateOf(src.joinToString(" + ") { it.name }.take(60)) }
    var noRepeat by remember { mutableStateOf(true) }
    var deleteOthers by remember { mutableStateOf(false) }
    val total = src.sumOf { it.items.size }
    val unique = src.flatMap { it.items }.map { it.path }.distinct().size
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("Juntar ${src.size} setlists") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text("Onde juntar:", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    RadioButton(selected = into == null, onClick = { into = null })
                    Text("Num setlist novo")
                }
                if (into == null) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text("Nome") },
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 4.dp),
                    )
                }
                src.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        RadioButton(selected = into == s.id, onClick = { into = s.id })
                        Text("Dentro de \"${s.name}\"", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = noRepeat, onCheckedChange = { noRepeat = it })
                    Text("Sem repetir músicas ($unique em vez de $total)")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = deleteOthers, onCheckedChange = { deleteOthers = it })
                    Text(if (into == null) "Apagar os setlists juntados" else "Apagar os outros depois de juntar")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(lib.merge(src.map { it.id }, into, name, noRepeat, deleteOthers)) }) { Text("Juntar") }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancelar") } },
    )
}

/** Caixinha para itens que não são arquivos (setlists, músicas de setlist por posição). */
@Composable
fun SelBox(checked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Checkbox(checked = checked, onCheckedChange = { onClick() }, modifier = modifier)
}
