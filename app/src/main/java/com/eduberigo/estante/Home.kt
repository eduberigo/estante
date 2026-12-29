package com.eduberigo.estante

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Seções do Início: chave → título. A ordem da lista é a ordem padrão. */
object HomeSections {
    val titles = linkedMapOf(
        "fav" to "Favoritos",
        "sets" to "Setlists",
        "auto" to "Setlists automáticos",
        "recent" to "Recentes",
        "played" to "Tocadas por período",
        "rating" to "Classificação",
        "browse" to "Navegar por",
        "storage" to "Armazenamento",
        "folders" to "Pastas",
    )
    val default: List<String> = titles.keys.toList()

    /** Ordem salva + seções novas (no lugar padrão) − seções que não existem mais. */
    fun normalize(saved: List<String>): List<String> {
        val known = saved.filter { it in titles }.distinct()
        if (known.isEmpty()) return default
        val out = known.toMutableList()
        default.forEachIndexed { i, k ->
            if (k !in out) {
                // entra depois da seção que vem antes dela no padrão
                val prev = default.take(i).lastOrNull { it in out }
                out.add(if (prev == null) 0 else out.indexOf(prev) + 1, k)
            }
        }
        return out
    }
}

/** "hoje 21:40", "ontem 08:15", "27/11 21:40", "27/11/2025". */
internal fun whenText(ms: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    val hm = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(ms))
    val days = dayIndex(now) - dayIndex(c)
    return when {
        days == 0L -> "hoje $hm"
        days == 1L -> "ontem $hm"
        c.get(Calendar.YEAR) == now.get(Calendar.YEAR) -> SimpleDateFormat("dd/MM", Locale("pt", "BR")).format(Date(ms)) + " $hm"
        else -> SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(ms))
    }
}

private fun dayIndex(c: Calendar): Long {
    val x = c.clone() as Calendar
    x.set(Calendar.HOUR_OF_DAY, 12); x.set(Calendar.MINUTE, 0); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0)
    return x.timeInMillis / 86_400_000L
}

/** Dia por extenso para os títulos dos Recentes: "Hoje", "Ontem", "sexta, 27 de novembro". */
internal fun dayTitle(ms: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    val days = dayIndex(now) - dayIndex(c)
    val pt = Locale("pt", "BR")
    return when {
        days == 0L -> "Hoje"
        days == 1L -> "Ontem"
        c.get(Calendar.YEAR) == now.get(Calendar.YEAR) -> SimpleDateFormat("EEEE, d 'de' MMMM", pt).format(Date(ms))
        else -> SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", pt).format(Date(ms))
    }.replaceFirstChar { it.uppercase() }
}

/** Abertos recentemente, sem repetir: o mais novo primeiro. */
internal fun recentFiles(lib: Library, max: Int): List<Pair<String, Long>> {
    val seen = HashSet<String>()
    val out = mutableListOf<Pair<String, Long>>()
    for (o in lib.opened.asReversed()) {
        if (seen.add(o.path)) {
            out.add(o.path to o.time)
            if (out.size >= max) break
        }
    }
    return out
}

private fun isInternal(v: Volume) = v.dir.absolutePath.startsWith("/storage/emulated") || v.dir.absolutePath.startsWith("/sdcard")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeContent(
    state: ExplorerState,
    lib: Library,
    pinned: List<Entry>,
    favs: List<Entry>,
    volumes: List<Volume>,
    onClick: (Entry) -> Unit,
    onLong: (Entry) -> Unit,
    onOpenSetlist: (String) -> Unit,
    onNewSetlist: () -> Unit,
    onAddFolder: () -> Unit,
    onBrowse: (BrowseKind) -> Unit,
    onRating: (Int) -> Unit,
    onOrganize: () -> Unit,
) {
    val gs = remember { LazyGridState(state.scrollMem["#home"] ?: 0) }
    var newFolder by remember { mutableStateOf(false) }
    var folderMenu by remember { mutableStateOf<String?>(null) }
    var moveSetlist by remember { mutableStateOf<Setlist?>(null) }
    // ⇅ Ordenar: qual lista (Order.SETS / Order.PINNED) e se está arrumando a ordem livre.
    var sortOpen by remember { mutableStateOf<String?>(null) }
    var arrange by remember { mutableStateOf<String?>(null) }
    // A seleção de setlists vale só no Início.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { state.setSel = emptySet() } }
    val autos = remember(lib.history) { lib.autoSetlists() }
    val recents = remember(lib.opened) { recentFiles(lib, 8) }
    // Quantas músicas diferentes já foram abertas (a tela Recentes mostra todas).
    val recentTotal = remember(lib.opened) { lib.opened.asSequence().map { it.path }.toHashSet().size }
    DisposableEffect(gs) { onDispose { state.scrollMem["#home"] = gs.firstVisibleItemIndex } }
    val view = state.homeView
    val columns = when (view) {
        0 -> GridCells.Adaptive(GridMin[state.thumbSize].dp)
        1 -> GridCells.Fixed(1)
        else -> GridCells.Adaptive(300.dp)
    }
    fun LazyGridScope.fileTile(prefix: String, list: List<Pair<Entry, String?>>) {
        items(list.size, key = { prefix + list[it].first.path }) { i ->
            val (e, detail) = list[i]
            if (view == 0) {
                GridItem(
                    e = e, selected = state.isSel(e.path), fav = false, subtitle = detail,
                    dim = !e.file.exists(), onClick = { onClick(e) }, onLong = { onLong(e) },
                    thumbPx = GridPx[state.thumbSize],
                )
            } else {
                HomeRow(
                    icon = if (e.kind == Kind.DIR) R.drawable.ic_folder else R.drawable.ic_file,
                    title = e.title, detail = detail, dim = !e.file.exists(),
                    selected = state.isSel(e.path), onClick = { onClick(e) }, onLong = { onLong(e) },
                    today = e.kind != Kind.DIR && Played.key(e.path) in LocalPlayedToday.current,
                )
            }
        }
    }
    fun LazyGridScope.iconTile(
        key: String, icon: Int, title: String, detail: String?,
        onLongTap: (() -> Unit)? = null, checked: Boolean? = null, indent: Int = 0, onTap: () -> Unit,
    ) {
        item(key = key) {
            if (view == 0) {
                GridItem(
                    e = Entry(File(key), Kind.OTHER, 0L, 0L), label = title, selected = checked == true, fav = false,
                    subtitle = detail, dim = false, onClick = onTap, onLong = onLongTap ?: onTap, icon = icon, checked = checked,
                )
            } else {
                Box(Modifier.padding(start = (indent * 18).dp)) {
                    HomeRow(
                        icon = icon, title = title, detail = detail, dim = false, selected = checked == true,
                        onClick = onTap, onLong = onLongTap ?: onTap, checked = checked,
                    )
                }
            }
        }
    }
    fun LazyGridScope.full(key: String, content: @Composable () -> Unit) {
        item(span = { GridItemSpan(maxLineSpan) }, key = key) { content() }
    }

    LazyVerticalGrid(
        columns = columns,
        state = gs,
        // Embaixo sobra espaço para a lupa não cobrir o último item.
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 2.dp, bottom = SearchSpace),
        modifier = Modifier.fillMaxSize(),
    ) {
        for (sec in state.homeOrder) {
            val collapsed = sec in state.homeCollapsed
            val title = HomeSections.titles[sec] ?: continue
            when (sec) {
                "fav" -> {
                    full("h-fav") { HomeHeader(title, favs.size, collapsed, { state.toggleCollapsed(sec) }) }
                    if (collapsed) continue
                    if (favs.isEmpty()) full("e-fav") {
                        HintText("Nenhum favorito ainda. Toque na estrela ★ na pré-visualização, ou segure o dedo sobre um arquivo ou pasta.")
                    }
                    // Pasta favorita: só o nome. Arquivo favorito: mostra a pasta (cópias em contextos diferentes).
                    fileTile("f:", favs.map { it to if (it.kind == Kind.DIR) null else it.file.parentFile?.name })
                }
                "sets" -> {
                    full("h-sets") {
                        HomeHeader(
                            title, lib.setlists.size, collapsed, { state.toggleCollapsed(sec) }, "+ Novo", onNewSetlist,
                            action2 = "+ Pasta", onAction2 = { newFolder = true },
                            onSort = if (lib.setlists.size + lib.folders().size > 1) ({ sortOpen = Order.SETS }) else null,
                        )
                    }
                    if (SetlistRepair.missing.isNotEmpty() || SetlistRepair.swaps.isNotEmpty()) {
                        full("h-sets-repair") { RepairNotice { state.repairOpen = true } }
                    }
                    if (collapsed) continue
                    val folders = lib.sortedFoldersIn(null)
                    if (lib.setlists.isEmpty() && folders.isEmpty()) {
                        full("e-sets") { HintText("Nenhum setlist ainda. Toque em \"+ Novo\". Para organizar, crie pastas em \"+ Pasta\" (uma pasta pode ficar dentro de outra).") }
                    }
                    // Setlists funcionam como arquivos: segurar o dedo começa a seleção (caixinhas);
                    // com a seleção ativa, tocar marca/desmarca. Ações na barra de cima.
                    val selecting = state.setSel.isNotEmpty()
                    fun setTile(sl: Setlist, indent: Int = 0) {
                        iconTile(
                            "s:" + sl.id, R.drawable.ic_setlist, sl.name,
                            "${sl.items.size} ${if (sl.items.size == 1) "música" else "músicas"}",
                            onLongTap = { state.setSel = state.setSel + sl.id },
                            checked = if (selecting) sl.id in state.setSel else null,
                            indent = indent,
                        ) {
                            if (selecting) {
                                state.setSel = if (sl.id in state.setSel) state.setSel - sl.id else state.setSel + sl.id
                            } else {
                                onOpenSetlist(sl.id)
                            }
                        }
                    }
                    fun smallLabel(key: String, text: String, start: Int) = full(key) {
                        Text(
                            text,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = start.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                    // Pastas de setlists: cada uma recolhe/abre, com as pastas de dentro primeiro;
                    // segurar (ou ⋮) para criar outra dentro, mover, renomear ou apagar.
                    fun folderBlock(f: String, depth: Int) {
                        val inside = lib.sortedIn(f)
                        val subs = lib.sortedFoldersIn(f)
                        val key = "sf:$f"
                        val fc = key in state.homeCollapsed
                        full("hf:$f") {
                            SetlistFolderRow(SetFolder.leaf(f), lib.countIn(f), fc, depth, onToggle = { state.toggleCollapsed(key) }, onMenu = { folderMenu = f })
                        }
                        if (!fc) {
                            subs.forEach { folderBlock(it, depth + 1) }
                            if (inside.isEmpty() && subs.isEmpty()) full("ef:$f") { HintText("Pasta vazia. Segure o dedo num setlist e toque em \"Pasta\" para pôr aqui.") }
                            if (inside.isNotEmpty() && subs.isNotEmpty()) smallLabel("hs:$f", "Soltos em \"${SetFolder.leaf(f)}\"", 32 + depth * 18)
                            inside.forEach { setTile(it, depth) }
                        }
                    }
                    folders.forEach { folderBlock(it, 0) }
                    val loose = lib.sortedIn(null)
                    if (folders.isNotEmpty() && loose.isNotEmpty()) {
                        smallLabel("hf-none", "Sem pasta", 14)
                    }
                    loose.forEach { setTile(it) }
                }
                "auto" -> {
                    full("h-auto") { HomeHeader(title, autos.size, collapsed, { state.toggleCollapsed(sec) }) }
                    if (collapsed) continue
                    if (autos.isEmpty()) full("e-auto") { HintText("Aparecem sozinhos conforme você toca (partitura aberta por 30 segundos ou mais).") }
                    autos.forEach { a ->
                        iconTile("a:" + a.id, R.drawable.ic_setlist, a.name, if (a.id == "auto:top") "${a.items.size} músicas" else "artista • ${a.items.size}") {
                            onOpenSetlist(a.id)
                        }
                    }
                }
                "recent" -> {
                    full("h-recent") {
                        HomeHeader(
                            title, recentTotal, collapsed, { state.toggleCollapsed(sec) },
                            action = "Ver todas", onAction = { state.openRecent() },
                            onTitle = { state.openRecent() }, actionWhenCollapsed = true,
                        )
                    }
                    if (collapsed) continue
                    if (recents.isEmpty()) full("e-recent") { HintText("As partituras que você abrir aparecem aqui, com o dia e a hora.") }
                    fileTile("r:", recents.map { (p, t) -> Fs.entryOrMissing(File(p)) to whenText(t) })
                }
                "played" -> {
                    full("h-played") {
                        HomeHeader(title, null, collapsed, { state.toggleCollapsed(sec) }, "Ver", { state.openPlayed() }, actionWhenCollapsed = true)
                    }
                    if (collapsed) continue
                    val (pname, from, to) = Played.range()
                    val songs = Played.songs(lib.history, from, to)
                    iconTile(
                        "played-now", R.drawable.ic_setlist, pname,
                        "${songs.size} música(s)" + songs.count { it.count > 1 }.let { if (it > 0) " • $it repetida(s)" else "" },
                    ) { state.openPlayed() }
                }
                "rating" -> {
                    full("h-rating") { HomeHeader(title, null, collapsed, { state.toggleCollapsed(sec) }) }
                    if (collapsed) continue
                    val levels = (5 downTo 1).filter { Ratings.count(it) > 0 }
                    full("c-rating") {
                        if (levels.isEmpty()) {
                            HintText("Dê de 1 a 5 estrelas a qualquer partitura (nas estrelas da lista, no leitor ou na pré-visualização).")
                        } else {
                            FlowRow(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                levels.forEach { n ->
                                    AssistChip(
                                        onClick = { onRating(n) },
                                        label = { Text("${"★".repeat(n)}  ${Ratings.count(n)}") },
                                    )
                                }
                            }
                        }
                    }
                }
                "browse" -> {
                    full("h-browse") { HomeHeader(title, null, collapsed, { state.toggleCollapsed(sec) }) }
                    if (collapsed) continue
                    full("c-browse") {
                        FlowRow(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BrowseKind.entries.forEach { k ->
                                AssistChip(onClick = { onBrowse(k) }, label = { Text(k.plural) })
                            }
                        }
                    }
                }
                "storage" -> {
                    full("h-storage") { HomeHeader(title, null, collapsed, { state.toggleCollapsed(sec) }) }
                    if (collapsed) continue
                    full("c-storage") {
                        FlowRow(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            volumes.forEach { v ->
                                val e = Entry(v.dir, Kind.DIR, 0L, 0L)
                                AssistChip(
                                    onClick = { onClick(e) },
                                    label = { Text(v.label) },
                                    leadingIcon = {
                                        // Ícones diferentes: tablet/celular = memória do aparelho; cartão = cartão SD.
                                        Icon(
                                            painterResource(if (isInternal(v)) R.drawable.ic_device else R.drawable.ic_storage),
                                            null, Modifier.size(20.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                "folders" -> {
                    full("h-folders") {
                        HomeHeader(
                            title, pinned.size, collapsed, { state.toggleCollapsed(sec) }, "+ Adicionar", onAddFolder,
                            onSort = if (pinned.size > 1) ({ sortOpen = Order.PINNED }) else null,
                        )
                    }
                    if (collapsed) continue
                    if (pinned.isEmpty()) full("e-folders") {
                        HintText(
                            "Nenhuma pasta escolhida ainda. Toque em \"+ Adicionar\" ou entre numa pasta e, no menu ⋮, " +
                                "toque em \"Adicionar esta pasta ao Início\"."
                        )
                    }
                    // Só o nome da pasta (sem a pasta-mãe).
                    fileTile("p:", Order.sort(Order.PINNED, pinned, { it.path }, { it.file.name }).map { it to null })
                }
            }
        }
        full("organize") {
            TextButton(onClick = onOrganize, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)) {
                Text("Organizar o Início…")
            }
        }
    }

    if (newFolder) {
        NameDialog("Nova pasta de setlists", "", onDismiss = { newFolder = false }) { n ->
            lib.createFolder(n)
            newFolder = false
        }
    }
    folderMenu?.let { f -> SetlistFolderMenu(state, lib, f) { folderMenu = null } }
    sortOpen?.let { list ->
        SortDialog(
            if (list == Order.SETS) "setlists" else "pastas do Início", list,
            onArrange = { arrange = list; sortOpen = null },
            onDismiss = { sortOpen = null },
        )
    }
    when (arrange) {
        Order.SETS -> ArrangeSetlistsDialog(lib) { arrange = null }
        Order.PINNED -> ArrangePinnedDialog(pinned) { arrange = null }
    }
    moveSetlist?.let { sl -> SetlistFolderDialog(lib, listOf(sl.id), sl.name) { moveSetlist = null } }
}

/** Cabeçalho de uma pasta de setlists no Início. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SetlistFolderRow(name: String, count: Int, collapsed: Boolean, depth: Int, onToggle: () -> Unit, onMenu: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = (6 + depth * 18).dp, top = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onToggle, onLongClick = onMenu)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (collapsed) "▸" else "▾", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(18.dp))
        Icon(painterResource(R.drawable.ic_folder), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(
            "$name  ($count)",
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        IconButton(onClick = onMenu) { Icon(Icons.Filled.MoreVert, "Opções da pasta $name") }
    }
}

/** Título de seção do Início: toca para minimizar/abrir; ação opcional à direita. */
@Composable
private fun HomeHeader(
    title: String,
    count: Int?,
    collapsed: Boolean,
    onToggle: () -> Unit,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    action2: String? = null,
    onAction2: (() -> Unit)? = null,
    onTitle: (() -> Unit)? = null,
    actionWhenCollapsed: Boolean = false,
    onSort: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onTitle == null) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggle).padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (collapsed) "▸" else "▾",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(20.dp),
                )
                Text(
                    title + if (count != null && (collapsed || count > 0)) "  ($count)" else "",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            // A setinha recolhe/abre a seção; o título abre a lista completa.
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggle).padding(horizontal = 8.dp, vertical = 10.dp)
                    .semantics { contentDescription = "Recolher ou abrir $title" },
            ) {
                Text(if (collapsed) "▸" else "▾", color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(20.dp))
            }
            Text(
                title + if (count != null) "  ($count)" else "",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClick = onTitle).padding(vertical = 10.dp, horizontal = 4.dp),
            )
        }
        if (onSort != null && !collapsed) SortButton(title, onSort)
        if (action2 != null && onAction2 != null && (!collapsed || actionWhenCollapsed)) {
            TextButton(onClick = onAction2) { Text(action2) }
        }
        if (action != null && onAction != null && (!collapsed || actionWhenCollapsed)) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

/** Linha compacta do Início: ícone pequeno, nome e um detalhe à direita. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeRow(
    icon: Int,
    title: String,
    detail: String?,
    dim: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
    checked: Boolean? = null,
    today: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.secondaryContainer
                    today -> TodayGreen.copy(alpha = 0.10f)
                    else -> Color.Transparent
                }
            )
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .alpha(if (dim) 0.45f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked != null) androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = { onClick() })
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(
            if (dim) "$title (não encontrado)" else title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (today) TodayBadge(Modifier.padding(start = 8.dp))
        if (detail != null) {
            Text(
                detail,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** ⋮ → Organizar o Início: ordem das seções e quais ficam minimizadas. */
@Composable
fun HomeOrderDialog(state: ExplorerState, onDismiss: () -> Unit) {
    var order by remember { mutableStateOf(state.homeOrder) }
    Dialog(onDismissRequest = { state.saveHomeOrder(order); onDismiss() }, scroll = true) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 8.dp).fillMaxWidth()) {
                Text(
                    "Organizar o Início",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Text(
                    "Use ▲ ▼ para mudar a ordem. Desligue para deixar a seção minimizada (dá para abrir tocando no título).",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                HorizontalDivider(Modifier.padding(top = 8.dp))
                val scroll = rememberScrollState()
                Column(Modifier.heightIn(max = 480.dp).scrollBar(scroll).verticalScroll(scroll)) {
                    order.forEachIndexed { i, k ->
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${i + 1}. ${HomeSections.titles[k]}", modifier = Modifier.weight(1f))
                            TextButton(enabled = i > 0, onClick = {
                                order = order.toMutableList().apply { add(i - 1, removeAt(i)) }
                            }) { Text("▲") }
                            TextButton(enabled = i < order.lastIndex, onClick = {
                                order = order.toMutableList().apply { add(i + 1, removeAt(i)) }
                            }) { Text("▼") }
                            Switch(checked = k !in state.homeCollapsed, onCheckedChange = { state.toggleCollapsed(k) })
                        }
                    }
                }
                ButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    TextButton(onClick = { order = HomeSections.default }) { Text("Ordem padrão") }
                    TextButton(onClick = { state.saveHomeOrder(order); onDismiss() }) { Text("OK") }
                }
            }
        }
    }
}

/** Tela "Recentes": o que foi aberto, separado por dia, do mais novo para o mais antigo. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecentContent(
    state: ExplorerState,
    lib: Library,
    onClick: (Entry) -> Unit,
    onLong: (Entry) -> Unit,
    onSaveDay: (String, List<String>) -> Unit,
) {
    // dia (índice) → arquivos daquele dia (cada um uma vez, com a hora mais recente)
    val days = remember(lib.opened) {
        lib.opened.asReversed()
            .groupBy { dayIndex(Calendar.getInstance().apply { timeInMillis = it.time }) }
            .map { (_, list) ->
                val seen = HashSet<String>()
                list.first().time to list.filter { seen.add(it.path) }
            }
    }
    if (days.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nada aberto ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val visible = remember(days) { days.flatMap { (_, l) -> l.map { Fs.entryOrMissing(File(it.path)) } } }
    androidx.compose.runtime.SideEffect { state.visible = visible }
    val grid = state.viewMode == 0
    LazyVerticalGrid(
        columns = when (state.viewMode) {
            0 -> GridCells.Adaptive(GridMin[state.thumbSize].dp)
            1 -> GridCells.Fixed(1)
            else -> GridCells.Adaptive(ColumnWidth)
        },
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = SearchSpace),
        modifier = Modifier.fillMaxSize(),
    ) {
        days.forEach { (time, list) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "d$time") {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${dayTitle(time)}  (${list.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    TextButton(onClick = {
                        // Na ordem em que foram abertos naquele dia.
                        onSaveDay(dayTitle(time), list.reversed().map { it.path })
                    }) { Text("Salvar como setlist") }
                }
            }
            items(list.size, key = { "d$time:" + list[it].path }) { i ->
                val o = list[i]
                val e = Fs.entryOrMissing(File(o.path))
                val hm = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(o.time))
                if (grid) {
                    GridItem(
                        e = e, selected = state.isSel(e.path), fav = state.isFav(e.path), subtitle = hm,
                        dim = !e.file.exists(), onClick = { onClick(e) }, onLong = { onLong(e) },
                        thumbPx = GridPx[state.thumbSize],
                    )
                } else {
                    ListItemRow(
                        e, "$hm • ${state.shortFolder(e.file)}", state.isSel(e.path), state.isFav(e.path),
                        { onClick(e) }, { onLong(e) }, state.thumbSize,
                    )
                }
            }
        }
    }
}
