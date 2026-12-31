package com.eduberigo.estante

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Conteúdo de um setlist (manual ou automático) na área da lista. */
@Composable
fun SetlistContent(
    state: ExplorerState,
    lib: Library,
    id: String,
    onClickItem: (List<Entry>, Int) -> Unit,
    onLongItem: (List<Entry>, Int) -> Unit,
    onPlay: (List<File>, Int) -> Unit,
    onDeleted: () -> Unit,
) {
    val ctx = LocalContext.current
    val manual = lib.get(id)
    val auto = if (manual == null) lib.autoSetlists().firstOrNull { it.id == id } else null
    val paths = manual?.items?.map { it.path } ?: auto?.items ?: emptyList()
    val labels = manual?.items?.map { it.label() } ?: paths.map { File(it).nameWithoutExtension }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var ordering by remember { mutableStateOf(false) }
    var folderPick by remember { mutableStateOf(false) }
    // Busca dentro do setlist (nome no setlist, nome do arquivo e pasta).
    var find by remember(id) { mutableStateOf("") }

    // Seleção de músicas vale só para este setlist.
    androidx.compose.runtime.DisposableEffect(id) {
        state.itemSel = emptySet()
        onDispose { state.itemSel = emptySet() }
    }

    val entries by produceState(emptyList<Entry>(), paths) {
        value = withContext(Dispatchers.IO) {
            paths.map { p ->
                val f = File(p)
                if (f.exists()) Fs.entry(f) else Entry(f, Fs.kindOf(f, false), 0L, 0L)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                enabled = paths.isNotEmpty(),
                onClick = { onPlay(paths.map { File(it) }, 0) },
            ) { Text("▶ Tocar") }
            if (manual != null) {
                OutlinedButton(enabled = paths.size > 1, onClick = { ordering = !ordering }) {
                    Text(if (ordering) "Concluir ordem" else "Ordenar")
                }
                OutlinedButton(enabled = paths.isNotEmpty(), onClick = { exporting = true }) { Text("Exportar") }
                OutlinedButton(onClick = { renaming = true }) { Text("Renomear") }
                OutlinedButton(onClick = { folderPick = true }) { Text(manual.folder?.let { "Pasta: $it" } ?: "Pasta…", maxLines = 1) }
                OutlinedButton(onClick = { deleting = true }) { Text("Excluir") }
            } else if (auto != null) {
                OutlinedButton(onClick = {
                    lib.create(auto.name, auto.items)
                    Toast.makeText(ctx, "Salvo como setlist \"${auto.name}\"", Toast.LENGTH_SHORT).show()
                }) { Text("Salvar como setlist") }
            }
        }
        Text(
            when {
                manual != null -> "${paths.size} música${if (paths.size == 1) "" else "s"} • segure o dedo numa música para selecionar (substituir, copiar ou mover para outro setlist, renomear, remover)"
                id == "auto:top" -> "Automático: as mais tocadas, da mais para a menos tocada"
                else -> "Automático: mais tocadas deste artista (artista estimado pelo nome do arquivo)"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (manual != null) {
            val miss = SetlistRepair.missing.count { it.setlistId == manual.id }
            val sw = SetlistRepair.swaps.count { it.setlistId == manual.id }
            if (miss > 0 || sw > 0) {
                Text(
                    listOfNotNull(
                        if (miss > 0) "⚠ $miss não encontrada(s): toque nela para substituir" else null,
                        if (sw > 0) "$sw trocada(s) sozinha(s) por outra cópia do mesmo arquivo" else null,
                    ).joinToString(" • ") + " — ver",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().clickable { state.repairOpen = true }.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
        if (paths.size > 1 || find.isNotEmpty()) {
            OutlinedTextField(
                value = find,
                onValueChange = { find = it },
                singleLine = true,
                placeholder = { Text("Procurar neste setlist…") },
                leadingIcon = { Icon(androidx.compose.material.icons.Icons.Filled.Search, null) },
                trailingIcon = {
                    if (find.isNotEmpty()) {
                        IconButton(onClick = { find = "" }) { Icon(androidx.compose.material.icons.Icons.Filled.Clear, "Limpar busca do setlist") }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        // Posições que aparecem (todas, ou as que batem com a busca). A posição original é mantida,
        // então seleção, mover, remover etc. continuam valendo para a música certa.
        // Lista fixa nesta composição: as funções da lista (chaves, toques) não podem ver outra versão
        // dela (depois de remover uma música a lista diminui e a posição antiga não existe mais).
        val ents = entries
        val findTokens = Fs.norm(find).split(' ', '\t').filter { it.isNotBlank() }
        val shownIdx = if (findTokens.isEmpty()) ents.indices.toList() else ents.indices.filter { i ->
            val e = ents[i]
            val k = Fs.norm((labels.getOrNull(i) ?: "") + " " + e.name + " " + state.shortFolder(e.file))
            findTokens.all { t -> if (state.searchWhole) SearchIndex.hasWord(k, t) else k.contains(t) }
        }
        if (findTokens.isNotEmpty()) {
            Text(
                if (shownIdx.isEmpty()) "Nenhuma música deste setlist tem \"${find.trim()}\"" else "${shownIdx.size} de ${ents.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        HorizontalDivider(Modifier.padding(top = 6.dp))
        if (paths.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Setlist vazio. Para adicionar músicas, segure o dedo sobre uma partitura " +
                        "(ou use o botão de setlist na pré-visualização) e escolha este setlist.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (!ordering && state.viewMode != 1) {
            // Miniaturas ou lista lado a lado (o modo "Ordenar" usa sempre a lista simples).
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = SearchSpace),
                columns = if (state.viewMode == 0) {
                    androidx.compose.foundation.lazy.grid.GridCells.Adaptive(gridMinDp(state.thumbSize))
                } else {
                    androidx.compose.foundation.lazy.grid.GridCells.Adaptive(ColumnWidth)
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                items(shownIdx.size, key = { "${shownIdx[it]}:${ents[shownIdx[it]].path}" }) { n ->
                    val i = shownIdx[n]
                    val e = ents[i]
                    val label = labels.getOrNull(i) ?: e.title
                    if (state.viewMode == 0) {
                        GridItem(
                            e = e,
                            selected = state.isSel(e.path) || i in state.itemSel,
                            checked = if (state.itemSel.isNotEmpty()) i in state.itemSel else null,
                            fav = state.isFav(e.path),
                            subtitle = if (e.file.exists() || manual == null) "${i + 1}." else "${i + 1}. toque para substituir",
                            dim = !e.file.exists(),
                            onClick = { onClickItem(ents, i) },
                            onLong = { onLongItem(ents, i) },
                            label = label,
                            thumbPx = gridPx(state.thumbSize),
                        )
                    } else {
                        ListItemRow(
                            e,
                            if (e.file.exists()) "${i + 1}. ${state.shortFolder(e.file)}" else "${i + 1}. ⚠ não encontrado — toque para substituir",
                            state.isSel(e.path) || i in state.itemSel, state.isFav(e.path),
                            { onClickItem(ents, i) }, { onLongItem(ents, i) }, state.thumbSize,
                            title = label,
                            checked = if (state.itemSel.isNotEmpty()) i in state.itemSel else null,
                        )
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = SearchSpace)) {
                items(shownIdx.size, key = { "${shownIdx[it]}:${ents[shownIdx[it]].path}" }) { n ->
                    val i = shownIdx[n]
                    val e = ents[i]
                    val plays = lib.playCount(e.path)
                    val sub = if (!e.file.exists()) {
                        "${i + 1}. ⚠ não encontrado — toque para substituir"
                    } else {
                        "${i + 1}. ${state.shortFolder(e.file)}" + if (plays > 0) " • tocada ${plays}x" else ""
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            ListItemRow(
                                e, sub, state.isSel(e.path) || i in state.itemSel, state.isFav(e.path),
                                { onClickItem(ents, i) }, { onLongItem(ents, i) }, state.thumbSize,
                                title = labels.getOrNull(i) ?: e.title,
                                checked = if (state.itemSel.isNotEmpty()) i in state.itemSel else null,
                            )
                        }
                        if (ordering && manual != null) {
                            androidx.compose.material3.FilledTonalIconButton(
                                enabled = i > 0,
                                onClick = { lib.move(manual.id, i, -1) },
                            ) { Text("▲") }
                            androidx.compose.material3.FilledTonalIconButton(
                                enabled = i < paths.lastIndex,
                                onClick = { lib.move(manual.id, i, 1) },
                                modifier = Modifier.padding(end = 8.dp),
                            ) { Text("▼") }
                        }
                    }
                }
            }
        }
    }

    if (renaming && manual != null) {
        NameDialog("Renomear setlist", manual.name, onDismiss = { renaming = false }) {
            lib.rename(manual.id, it)
            renaming = false
        }
    }
    if (exporting && manual != null) {
        ExportDialog(manual) { exporting = false }
    }
    if (folderPick && manual != null) {
        SetlistFolderDialog(lib, listOf(manual.id), manual.name) { folderPick = false }
    }
    if (deleting && manual != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Excluir \"${manual.name}\"?") },
            text = { Text("Só a lista é apagada. As partituras continuam onde estão.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    lib.delete(manual.id)
                    onDeleted()
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancelar") } },
        )
    }
}

/** Escolher em qual setlist colocar a música (ou criar um novo). */
@Composable
fun AddToSetlistDialog(lib: Library, paths: List<String>, onDismiss: () -> Unit) {
    SetlistPicker(lib, paths.map { SetItem(it) }, onDismiss = onDismiss)
}

/**
 * "Adicionar a setlist" como um navegador de arquivos: pastas de setlists e setlists, como no Início.
 * Toque numa pasta para entrar; "‹" volta. Toque num setlist para pôr as músicas nele.
 * Se alguma já estiver lá, pergunta se adiciona mesmo assim ou só as que faltam.
 * [excludeId] = setlist de origem (não aparece). [onAdded] recebe o setlist de destino.
 */
@Composable
fun SetlistPicker(
    lib: Library,
    items: List<SetItem>,
    title: String = "Adicionar a setlist",
    excludeId: String? = null,
    quiet: Boolean = false,
    onAdded: ((Setlist) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val many = items.size > 1
    var folder by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var creatingFolder by remember { mutableStateOf(false) }
    var dupAsk by remember { mutableStateOf<Setlist?>(null) }

    fun finish(target: Setlist, list: List<SetItem>) {
        lib.addItems(target.id, list)
        val n = list.size
        if (!quiet) Toast.makeText(
            ctx,
            when (n) {
                0 -> "Nada novo: todas já estavam em \"${target.name}\""
                1 -> "1 música em \"${target.name}\""
                else -> "$n músicas em \"${target.name}\""
            },
            Toast.LENGTH_SHORT,
        ).show()
        onAdded?.invoke(lib.get(target.id) ?: target)
        onDismiss()
    }

    fun choose(target: Setlist) {
        val have = target.items.map { it.path }.toHashSet()
        if (items.any { it.path in have }) dupAsk = target else finish(target, items)
    }

    if (creating) {
        NameDialog(if (folder != null) "Novo setlist em \"${folder?.let(SetFolder::leaf)}\"" else "Novo setlist", "", onDismiss = { creating = false }) { name ->
            val s = lib.createWith(name, emptyList())
            if (folder != null) lib.moveToFolder(listOf(s.id), folder)
            creating = false
            finish(lib.get(s.id) ?: s, items)
        }
        return
    }
    if (creatingFolder) {
        NameDialog(folder?.let { "Nova pasta em \"${SetFolder.leaf(it)}\"" } ?: "Nova pasta de setlists", "", onDismiss = { creatingFolder = false }) { name ->
            creatingFolder = false
            lib.createFolder(SetFolder.join(folder, SetFolder.clean(name)))?.let { folder = it }
        }
        return
    }
    dupAsk?.let { target ->
        val have = target.items.map { it.path }.toHashSet()
        val dups = items.filter { it.path in have }
        val fresh = items.filter { it.path !in have }
        AlertDialog(
            onDismissRequest = { dupAsk = null },
            title = { Text(if (dups.size == 1) "Já está em \"${target.name}\"" else "${dups.size} já estão em \"${target.name}\"") },
            text = {
                val sc = rememberScrollState()
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(sc)) {
                    dups.take(12).forEach { Text("• " + it.label(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    if (dups.size > 12) Text("… e mais ${dups.size - 12}", style = MaterialTheme.typography.labelMedium)
                    Text(
                        if (fresh.isEmpty()) "Adicionar de novo vai repetir no setlist." else if (fresh.size == 1) "1 ainda não está lá." else "${fresh.size} ainda não estão lá.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (fresh.isNotEmpty()) {
                        TextButton(onClick = { dupAsk = null; finish(target, fresh) }) { Text("Só as que faltam (${fresh.size})") }
                    }
                    TextButton(onClick = { dupAsk = null; finish(target, items) }) { Text("Adicionar todas mesmo assim") }
                    TextButton(onClick = { dupAsk = null }) { Text("Cancelar") }
                }
            },
        )
        return
    }

    Dialog(onDismissRequest = onDismiss, scroll = true) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 8.dp).fillMaxWidth()) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                Text(
                    if (many) "${items.size} músicas selecionadas" else items.firstOrNull()?.label() ?: "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
                )
                // Caminho, como num explorador de arquivos: Setlists › Pasta
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (folder != null) {
                        val up = folder?.let(SetFolder::parent)
                        IconButton(onClick = { folder = up }) {
                            Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, "Voltar para ${up?.let(SetFolder::leaf) ?: "Setlists"}")
                        }
                    }
                    Text(
                        if (folder == null) "Setlists" else "Setlists › $folder",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = if (folder == null) 12.dp else 0.dp),
                    )
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    TextButton(onClick = { creating = true }) { Text(if (folder == null) "+ Novo setlist" else "+ Novo setlist aqui") }
                    TextButton(onClick = { creatingFolder = true }) { Text(if (folder == null) "+ Pasta" else "+ Pasta aqui") }
                }
                val listScroll = rememberScrollState()
                // Barra discreta à direita: mostra que há mais para baixo.
                Column(Modifier.heightIn(max = 440.dp).scrollBar(listScroll).verticalScroll(listScroll)) {
                    val subs = lib.sortedFoldersIn(folder)
                    subs.forEach { f ->
                        val n = lib.countIn(f, excludeId)
                        PickerRow(R.drawable.ic_folder, SetFolder.leaf(f), "$n setlist${if (n == 1) "" else "s"} ›") { folder = f }
                    }
                    val list = lib.sortedIn(folder).filter { it.id != excludeId }
                    if (list.isEmpty() && subs.isEmpty()) {
                        Text(
                            if (folder != null) "Pasta vazia. Use \"+ Novo setlist aqui\"." else "Nenhum setlist ainda.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp),
                        )
                    }
                    list.forEach { s ->
                        val have = s.items.map { it.path }.toHashSet()
                        val dup = items.count { it.path in have }
                        val detail = "${s.items.size}" + when {
                            dup == 0 -> ""
                            !many -> " • já está"
                            else -> " • $dup já estão"
                        }
                        PickerRow(R.drawable.ic_setlist, s.name, detail) { choose(s) }
                    }
                }
                ButtonRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(icon: Int, name: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).weight(1f))
        Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Opções de uma música dentro de um setlist manual. */
@Composable
fun SetlistItemDialog(
    lib: Library,
    setlistId: String,
    index: Int,
    entry: Entry,
    onShowFolder: () -> Unit,
    onAddOther: () -> Unit,
    onDismiss: () -> Unit,
    onReplace: () -> Unit,
) {
    val s = lib.get(setlistId)
    var renamingItem by remember { mutableStateOf(false) }
    if (renamingItem && s != null) {
        NameDialog("Nome no setlist", s.items.getOrNull(index)?.label() ?: entry.title, onDismiss = onDismiss) {
            lib.renameItem(setlistId, index, it)
            onDismiss()
        }
        return
    }
    Dialog(onDismissRequest = onDismiss, scroll = true) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 8.dp).fillMaxWidth()) {
                Text(
                    "${index + 1}. ${s?.items?.getOrNull(index)?.label() ?: entry.title}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider()
                if (s != null) {
                    if (index > 0) {
                        ActionRow("Mover para cima") { lib.move(setlistId, index, -1); onDismiss() }
                        ActionRow("Mover para o início") { lib.move(setlistId, index, -index); onDismiss() }
                    }
                    if (index < s.items.lastIndex) {
                        ActionRow("Mover para baixo") { lib.move(setlistId, index, 1); onDismiss() }
                        ActionRow("Mover para o fim") { lib.move(setlistId, index, s.items.lastIndex - index); onDismiss() }
                    }
                    ActionRow("Renomear só no setlist…") { renamingItem = true }
                    if (s.items.getOrNull(index)?.name != null) {
                        ActionRow("Voltar ao nome do arquivo") { lib.renameItem(setlistId, index, null); onDismiss() }
                    }
                    ActionRow(
                        if (entry.file.exists()) "Substituir por outra versão ou outra música…" else "Substituir (arquivo não encontrado)…"
                    ) { onReplace() }
                    ActionRow("Remover deste setlist") { lib.removeAt(setlistId, index); onDismiss() }
                }
                ActionRow("Adicionar a outro setlist") { onAddOther() }
                ActionRow("Mostrar na pasta") { onShowFolder() }
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, extra: Pair<String, () -> Unit>? = null, onConfirm: (String) -> Unit) {
    // Nome atual já selecionado: digitar substitui; tocar no campo permite editar só um pedaço.
    var field by remember {
        mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(initial, androidx.compose.ui.text.TextRange(0, initial.length)))
    }
    val text = field.text
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                singleLine = true,
                placeholder = { Text("Ex.: Casamento Ana e Pedro") },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            if (extra != null) TextButton(onClick = extra.second) { Text(extra.first) }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Exportar o setlist: PDFs separados, fichário único, lista em texto. */
@Composable
fun ExportDialog(s: Setlist, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Export.Result?>(null) }
    val autoCrop = remember { Prefs(ctx).autoCrop }
    var withNotes by remember { mutableStateOf(true) }
    var withCrops by remember { mutableStateOf(true) }
    var withLook by remember { mutableStateOf(false) }
    val opts = Flatten.Opts(withNotes, withCrops, withLook, autoCrop)
    Dialog(onDismissRequest = { if (busy == null) onDismiss() }, scroll = true) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 8.dp).fillMaxWidth()) {
                Text(
                    "Exportar \"${s.name}\"",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                val r = result
                when {
                    busy != null -> Row(
                        Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.CircularProgressIndicator()
                        Text(busy!!, modifier = Modifier.padding(start = 16.dp))
                    }
                    r != null -> {
                        if (r.files.singleOrNull()?.extension.equals("pdf", true)) {
                            Text(
                                "Fichário criado. Quer abrir agora?",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                        }
                        if (r.files.singleOrNull()?.extension.equals("zip", true)) {
                            Text(
                                "Pacote pronto. Toque em Compartilhar e mande para o outro aparelho " +
                                    "(Quick Share, WhatsApp, Drive…). Lá, abra o arquivo com o Estante.",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            "Salvo em Documentos/Estante/${Export.safe(s.name)}\n" +
                                "${r.files.size} arquivo(s)" +
                                if (r.skipped.isNotEmpty()) "\nNão exportadas: ${r.skipped.joinToString()}" else "",
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        ButtonRow(Modifier.fillMaxWidth().padding(20.dp)) {
                            OutlinedButton(onClick = { Export.shareFiles(ctx, r.files) }) { Text("Compartilhar") }
                            val single = r.files.singleOrNull()?.takeIf { it.extension.equals("pdf", true) }
                            if (single != null) {
                                // Fichário criado: pergunta se quer abrir.
                                TextButton(onClick = onDismiss) { Text("Agora não") }
                                Button(onClick = { OpenRequest.file = single; onDismiss() }) { Text("Abrir") }
                            } else {
                                Button(onClick = onDismiss) { Text("OK") }
                            }
                        }
                    }
                    else -> {
                        val scroll = rememberScrollState()
                        Column(Modifier.heightIn(max = 560.dp).scrollBar(scroll).verticalScroll(scroll)) {
                            // 1) Só a lista
                            ExportHeader("1. Só a lista com os nomes (texto)")
                            ActionRow("Salvar a lista em .txt") {
                                scope.launch {
                                    val f = try { Export.txt(s) } catch (e: Throwable) { null }
                                    result = Export.Result(listOfNotNull(f), emptyList())
                                }
                            }
                            ActionRow("Enviar a lista como mensagem (WhatsApp, e-mail…)") {
                                Export.shareText(ctx, "Setlist ${s.name}", Export.text(s))
                            }
                            // 2) e 3) PDFs
                            ExportHeader("2. Um arquivo único: PDF \"fichário\" com índice")
                            ActionRow("Criar o PDF único") {
                                busy = "Montando o fichário…"
                                scope.launch {
                                    result = try { Export.binder(ctx, s, opts) } catch (e: Throwable) { Export.Result(emptyList(), listOf(e.message ?: "erro")) }
                                    busy = null
                                }
                            }
                            ExportHeader("3. Um arquivo por música (01 - música.pdf, 02 - …)")
                            ActionRow("Criar um PDF por música") {
                                busy = "Gerando PDFs…"
                                scope.launch {
                                    result = try { Export.separate(ctx, s, opts) } catch (e: Throwable) { Export.Result(emptyList(), listOf(e.message ?: "erro")) }
                                    busy = null
                                }
                            }
                            Text(
                                "Nas opções 2 e 3, gravar dentro dos PDFs (para abrir em qualquer leitor):",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                            CheckRow("Anotações, âncoras e saltos (saltos viram links)", withNotes) { withNotes = it }
                            CheckRow("Recortes${if (autoCrop) " (manuais e automáticos)" else " manuais"}", withCrops) { withCrops = it }
                            CheckRow("Ajustes de imagem (fundo, preto, nitidez; a página vira imagem)", withLook) { withLook = it }
                            // 4) Outro aparelho
                            ExportHeader("4. Para o Estante em outro aparelho")
                            Text(
                                "Um .zip com a lista, as partituras e, de cada uma, anotações, âncoras, recortes, " +
                                    "metrônomo e estrelas. No outro aparelho: abra o .zip com o Estante (ou ⋮ → Receber setlist).",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                            ActionRow("Criar o pacote para outro aparelho") {
                                busy = "Juntando as partituras…"
                                scope.launch {
                                    result = try { SetlistShare.export(ctx, s) } catch (e: Throwable) { Export.Result(emptyList(), listOf(e.message ?: "erro")) }
                                    busy = null
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 2.dp),
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}


/** Mover setlist(s) para uma pasta (ou tirar da pasta). Só organização: nenhuma partitura muda. */
@Composable
fun SetlistFolderDialog(lib: Library, ids: List<String>, title: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    val current = lib.setlists.filter { it.id in ids }.map { it.folder }.distinct().singleOrNull()
    fun choose(f: String?) {
        lib.moveToFolder(ids, f)
        Toast.makeText(ctx, if (f == null) "Fora das pastas" else "Na pasta \"${SetFolder.leaf(f)}\"", Toast.LENGTH_SHORT).show()
        onDismiss()
    }
    if (creating) {
        NameDialog("Nova pasta de setlists", "", onDismiss = { creating = false }) { n ->
            creating = false
            lib.createFolder(n)?.let { choose(it) }
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pasta de \"$title\"", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            val sc = rememberScrollState()
            Column(Modifier.heightIn(max = 420.dp).scrollBar(sc).verticalScroll(sc)) {
                ActionRow("+ Nova pasta…") { creating = true }
                HorizontalDivider()
                ActionRow((if (current == null) "● " else "○ ") + "Sem pasta") { choose(null) }
                FolderRows(lib, lib.sortedFolders(), current) { choose(it) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** As pastas em árvore, cada uma recuada dentro da de fora. */
@Composable
private fun FolderRows(lib: Library, list: List<String>, current: String?, onPick: (String) -> Unit) {
    list.forEach { f ->
        Box(Modifier.padding(start = (SetFolder.depth(f) * 22).dp)) {
            ActionRow((if (current == f) "● " else "○ ") + "${SetFolder.leaf(f)}  (${lib.countIn(f)})") { onPick(f) }
        }
    }
}

/** Opções de uma pasta de setlists: outra pasta dentro, mover, renomear, apagar (os setlists continuam). */
@Composable
fun SetlistFolderMenu(state: ExplorerState, lib: Library, folder: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val name = SetFolder.leaf(folder)
    val parent = SetFolder.parent(folder)
    // "" = opções; "dentro", "mover", "mover-nova", "nome", "apagar"
    var step by remember { mutableStateOf("") }
    fun move(into: String?) {
        val m = lib.moveFolder(folder, into)
        if (m == null) {
            Toast.makeText(ctx, "Já existe uma pasta \"$name\" ali. Troque o nome de uma delas antes.", Toast.LENGTH_LONG).show()
        } else {
            state.foldersMoved(m)
            Toast.makeText(ctx, if (into == null) "\"$name\" fora das pastas" else "\"$name\" em \"${SetFolder.leaf(into)}\"", Toast.LENGTH_SHORT).show()
        }
        onDismiss()
    }
    when (step) {
        "dentro" -> NameDialog("Nova pasta em \"$name\"", "", onDismiss = onDismiss) { n ->
            lib.createFolder(SetFolder.join(folder, SetFolder.clean(n)))
            if ("sf:$folder" in state.homeCollapsed) state.toggleCollapsed("sf:$folder")
            onDismiss()
        }
        "mover-nova" -> NameDialog("Nova pasta de setlists", "", onDismiss = onDismiss) { n ->
            // Se já houver uma com esse nome, é ela que vale (e a própria pasta não entra nela mesma).
            val at = SetFolder.clean(n)
            if (at.equals(folder, ignoreCase = true)) onDismiss() else lib.createFolder(at)?.let { move(it) }
        }
        "mover" -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Mover a pasta \"$name\" para", maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                val sc = rememberScrollState()
                Column(Modifier.heightIn(max = 420.dp).scrollBar(sc).verticalScroll(sc)) {
                    ActionRow("+ Nova pasta…") { step = "mover-nova" }
                    HorizontalDivider()
                    ActionRow((if (parent == null) "● " else "○ ") + "Fora das pastas") { move(null) }
                    FolderRows(lib, lib.sortedFolders().filter { !SetFolder.inside(it, folder) }, parent) { move(it) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        )
        "nome" -> NameDialog("Renomear pasta", name, onDismiss = onDismiss) { n ->
            val m = lib.renameFolder(folder, n)
            if (m == null) Toast.makeText(ctx, "Já existe uma pasta com esse nome ali.", Toast.LENGTH_LONG).show() else state.foldersMoved(m)
            onDismiss()
        }
        "apagar" -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Apagar a pasta \"$name\"?") },
            text = {
                Text(
                    if (parent == null) "Só a pasta sai. Os setlists e as pastas que estão nela continuam, fora dela."
                    else "Só a pasta sai. Os setlists e as pastas que estão nela continuam, em \"${SetFolder.leaf(parent)}\".",
                )
            },
            confirmButton = { TextButton(onClick = { state.foldersMoved(lib.deleteFolder(folder)); onDismiss() }) { Text("Apagar pasta") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        )
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(name) },
            text = {
                Column {
                    ActionRow("Nova pasta aqui dentro…") { step = "dentro" }
                    ActionRow("Mover para outra pasta…") { step = "mover" }
                    ActionRow("Renomear pasta…") { step = "nome" }
                    ActionRow("Apagar pasta…") { step = "apagar" }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
        )
    }
}
