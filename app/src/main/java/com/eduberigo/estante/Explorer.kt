package com.eduberigo.estante

import android.graphics.Bitmap
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

internal val FavColor = Color(0xFFFFB300)

/** Limites das escalas. */
internal const val TextMin = 0.7f
internal const val TextMax = 2f
internal const val UiMin = 0.7f
internal const val UiMax = 1.5f

internal val ThumbNames = listOf("Pequenas", "Médias", "Grandes", "Enormes", "Gigantes", "Máximas")
internal val GridMin = listOf(90, 120, 170, 240, 330, 450)
internal val GridPx = listOf(240, 320, 460, 640, 880, 1200)
private val ListW = listOf(36, 44, 64, 96, 128, 170)
private val ListPx = listOf(100, 130, 200, 300, 400, 520)

internal fun gridMinDp(size: Int) = GridMin[size.coerceIn(0, GridMin.lastIndex)].dp
internal fun gridPx(size: Int) = GridPx[size.coerceIn(0, GridPx.lastIndex)]

/** Estado do explorador. Fica vivo enquanto o leitor está aberto, para voltar ao mesmo ponto. */
class ExplorerState(private val prefs: Prefs) {
    /** true = tela Início (pastas escolhidas + favoritos); false = dentro de uma pasta. */
    var atHome by mutableStateOf(true)
        private set
    var dir by mutableStateOf(startDir())
        private set
    var entries by mutableStateOf<List<Entry>>(emptyList())
    var loading by mutableStateOf(false)
    var selected by mutableStateOf<Entry?>(null)
    var viewMode by mutableIntStateOf(prefs.viewMode)
        private set
    val grid: Boolean get() = viewMode == 0

    var groupByFolder by mutableStateOf(prefs.groupByFolder)
        private set

    fun toggleGroupByFolder() {
        groupByFolder = !groupByFolder
        prefs.groupByFolder = groupByFolder
    }

    var groupByVolume by mutableStateOf(prefs.groupByVolume)
        private set

    fun toggleGroupByVolume() {
        groupByVolume = !groupByVolume
        prefs.groupByVolume = groupByVolume
    }

    var pinned by mutableStateOf(prefs.pinned)
        private set

    /** Pastas da biblioteca (o que entra no índice). Na primeira vez: as do Início, como era antes. */
    var library by mutableStateOf(prefs.library ?: prefs.pinned.also { prefs.library = it })
        private set

    fun addLibrary(path: String) {
        // Uma pasta que já está dentro de outra da biblioteca não precisa entrar; e a nova engloba as de dentro.
        if (inLibrary(path)) return
        library = library.filterNot { it.startsWith("$path/") } + path
        prefs.library = library
    }

    fun removeLibrary(path: String) {
        library = library - path
        prefs.library = library
    }

    /** A pasta/arquivo está dentro de alguma pasta da biblioteca? */
    fun inLibrary(path: String): Boolean = library.any { path == it || path.startsWith("$it/") }

    /** Escolhendo pasta: para o Início (false) ou para a biblioteca (true). */
    var pickingLibrary by mutableStateOf(false)
    var favorites by mutableStateOf(prefs.favorites)
        private set

    var thumbSize by mutableIntStateOf(prefs.thumbSize)
        private set

    fun updateThumbSize(v: Int) {
        thumbSize = v.coerceIn(0, ThumbNames.lastIndex)
        prefs.thumbSize = thumbSize
    }

    var autoCrop by mutableStateOf(prefs.autoCrop)
        private set

    var textScale by mutableFloatStateOf(prefs.textScale)
        private set

    fun updateTextScale(v: Float) {
        textScale = (Math.round(v * 10) / 10f).coerceIn(TextMin, TextMax)
        prefs.textScale = textScale
    }

    /** Escala da tela toda (texto, botões e espaços). */
    var uiScale by mutableFloatStateOf(prefs.uiScale)
        private set

    fun updateUiScale(v: Float) {
        uiScale = (Math.round(v * 20) / 20f).coerceIn(UiMin, UiMax)
        prefs.uiScale = uiScale
    }

    fun updateColumn(v: Int) {
        ViewSizes.column = v.coerceIn(0, ViewSizes.columns.lastIndex)
        prefs.columnSize = ViewSizes.column
    }

    fun updateSearchSize(v: Int) {
        ViewSizes.search = v.coerceIn(0, ViewSizes.searchSizes.lastIndex)
        prefs.searchSize = ViewSizes.search
    }

    /** Painel "Tamanho e visualização" aberto. */
    var viewPanel by mutableStateOf(false)

    /** Tamanhos de volta ao padrão (o modo grade/lista e a pré-visualização ficam como estão). */
    fun resetLook() {
        updateUiScale(1f)
        updateTextScale(1f)
        updateThumbSize(1)
        updateColumn(2)
        updateSearchSize(2)
    }

    /** Seleção múltipla (caminhos). Vazia = modo normal. */
    var selection by mutableStateOf<Set<String>>(emptySet())

    /** Setlists selecionados no Início (ids) e músicas selecionadas dentro do setlist aberto (posições). */
    var setSel by mutableStateOf<Set<String>>(emptySet())
    var itemSel by mutableStateOf<Set<Int>>(emptySet())
    var setDialog by mutableStateOf<SetDialog?>(null)

    fun toggleSel(p: String) {
        selection = if (p in selection) selection - p else selection + p
    }

    fun isSel(p: String) = selected?.path == p || p in selection

    /** Itens "recortados/copiados" aguardando colar numa pasta. */
    data class Clip(val paths: List<String>, val move: Boolean)

    var clip by mutableStateOf<Clip?>(null)

    /** Depois de mover: favoritos e pastas do Início seguem os caminhos novos. */
    fun relink(moved: Map<String, String>) {
        if (moved.isEmpty()) return
        fun map(p: String) = relinked(moved, p)
        favorites = favorites.map(::map).distinct()
        favSet = favorites.toHashSet()
        prefs.favorites = favorites
        pinned = pinned.map(::map)
        prefs.pinned = pinned
    }
    var showPreviewPref by mutableStateOf(prefs.showPreview)
        private set
    var splitPortrait by mutableFloatStateOf(prefs.splitPortrait)
    var splitLandscape by mutableFloatStateOf(prefs.splitLandscape)

    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    var results by mutableStateOf<List<Entry>>(emptyList())

    /** Busca por palavra inteira (padrão): "ship" não acha "Friendship". Desligado = qualquer parte da palavra. */
    var searchText by mutableStateOf(prefs.searchText)
        private set

    fun updateSearchText(v: Boolean) { searchText = v; prefs.searchText = v }

    /** Achadas pelo texto das páginas: caminho → onde. */
    var textHits by mutableStateOf<Map<String, PageText.Hit>>(emptyMap())
    var textEntries by mutableStateOf<List<Entry>>(emptyList())
    var textError by mutableStateOf<String?>(null)

    var searchWhole by mutableStateOf(prefs.searchWhole)
        private set

    fun updateSearchWhole(v: Boolean) {
        searchWhole = v
        prefs.searchWhole = v
    }

    /** Resultados onde a palavra só aparece dentro de outra (menos relevantes; ficam recolhidos). */
    var resultsPart by mutableStateOf<List<Entry>>(emptyList())
    var showPart by mutableStateOf(false)
    var indexing by mutableStateOf<Int?>(null)
    var indexVersion by mutableIntStateOf(0)
    var reloadTick by mutableIntStateOf(0)

    /** Setlist aberto (id de um manual, ou "auto:..."); null = pasta ou Início. */
    var openSetlist by mutableStateOf<String?>(null)
        private set

    /** Dentro de uma pasta de verdade (não Início, setlist nem navegação por artista…). */
    val inFolder: Boolean get() = !atHome && openSetlist == null && browse == null && ratingView == null && !recentView && !playedView && !dupView

    /** Tela "Unificar cópias". */
    var dupView by mutableStateOf(false)
        private set

    fun openDup() {
        selected = null
        openSetlist = null
        browse = null
        ratingView = null
        recentView = false
        playedView = false
        dupView = true
        atHome = false
    }

    /** Tela "Tocadas por período". */
    var playedView by mutableStateOf(false)
        private set

    fun openPlayed() {
        selected = null
        openSetlist = null
        browse = null
        ratingView = null
        recentView = false
        playedView = true
        dupView = false
        atHome = false
    }

    /** Tela "Recentes" (o que foi aberto, separado por dia). */
    var recentView by mutableStateOf(false)
        private set

    fun openRecent() {
        selected = null
        openSetlist = null
        browse = null
        ratingView = null
        recentView = true
        playedView = false
        dupView = false
        atHome = false
    }

    // ---------- Início ----------
    var homeView by mutableIntStateOf(prefs.homeView)
        private set

    fun toggleHomeView() = pickHomeView((homeView + 1) % 3)

    fun pickHomeView(v: Int) {
        homeView = v
        prefs.homeView = homeView
    }

    var homeOrder by mutableStateOf(HomeSections.normalize(prefs.homeOrder))
        private set
    var homeCollapsed by mutableStateOf(prefs.homeCollapsed.toSet())
        private set

    fun saveHomeOrder(o: List<String>) {
        homeOrder = HomeSections.normalize(o)
        prefs.homeOrder = homeOrder
    }

    fun toggleCollapsed(key: String) {
        homeCollapsed = if (key in homeCollapsed) homeCollapsed - key else homeCollapsed + key
        prefs.homeCollapsed = homeCollapsed.toList()
    }

    /** Pastas de setlists que mudaram de nome ou de lugar: continuam abertas ou fechadas como estavam. */
    fun foldersMoved(map: Map<String, String>) {
        if (map.isEmpty()) return
        homeCollapsed = homeCollapsed.map { k -> if (k.startsWith("sf:")) map[k.drop(3)]?.let { "sf:$it" } ?: k else k }.toSet()
        prefs.homeCollapsed = homeCollapsed.toList()
    }

    /** Lista de arquivos com N estrelas aberta (null = não). */
    var ratingView by mutableStateOf<Int?>(null)
        private set

    fun openRating(n: Int) {
        selected = null
        openSetlist = null
        browse = null
        recentView = false
        playedView = false
        dupView = false
        ratingView = n
        atHome = false
    }

    /** Segunda busca, dentro dos resultados da primeira. */
    var query2 by mutableStateOf("")

    /** Trocando uma música de setlist por outro arquivo: o próximo arquivo tocado substitui [old]. */
    data class Replacing(
        val setlistId: String, val index: Int, val old: String, val label: String, val setlist: String,
        /** Escolhendo pelas pastas (o próximo arquivo tocado entra); senão, pela tela "Substituir". */
        val folders: Boolean = false,
        /** Pedido com a partitura aberta no leitor. */
        val reader: Boolean = false,
    )

    var replacing by mutableStateOf<Replacing?>(null)

    /** Lista "Setlists: músicas para conferir" aberta. */
    var repairOpen by mutableStateOf(false)

    /** Filtro do que está na pasta aberta (null = campo fechado). */
    var folderFilter by mutableStateOf<String?>(null)

    /** O que está na tela agora (para "Selecionar todos"). */
    var visible: List<Entry> = emptyList()

    /** Navegar por artista/título/gênero/tom; browseGroup = grupo aberto (ex.: "Tom Jobim"). */
    var browse by mutableStateOf<BrowseKind?>(null)
        private set
    var browseGroup by mutableStateOf<String?>(null)

    fun openBrowse(k: BrowseKind) {
        selected = null
        openSetlist = null
        ratingView = null
        recentView = false
        playedView = false
        dupView = false
        browse = k
        browseGroup = null
        atHome = false
    }

    fun openSet(id: String) {
        selected = null
        openSetlist = id
        Order.markUsed(Order.SETS, id)
        browse = null
        ratingView = null
        recentView = false
        playedView = false
        dupView = false
        atHome = false
    }

    /** Arquivo a destacar depois de "Mostrar na pasta". */
    var pendingFocus by mutableStateOf<String?>(null)

    val scrollMem = HashMap<String, Int>()

    init {
        // Migração: a versão 0.1 tinha uma única pasta "Início".
        val old = prefs.home
        if (old != null) {
            if (old !in pinned) {
                pinned = listOf(old) + pinned
                prefs.pinned = pinned
            }
            prefs.home = null
        }
    }

    private fun startDir(): File {
        val last = prefs.lastDir?.let { File(it) }
        return last?.takeIf { it.isDirectory } ?: Environment.getExternalStorageDirectory()
    }

    fun navigate(to: File) {
        if (!to.isDirectory) return
        selected = null
        if (to.absolutePath != dir.absolutePath) folderFilter = null
        dir = to
        // "Usadas por último" das pastas do Início: entrar nela ou numa pasta de dentro conta.
        val p = to.absolutePath
        pinned.filter { p == it || p.startsWith("$it/") }.forEach { Order.markUsed(Order.PINNED, it) }
        atHome = false
        openSetlist = null
        browse = null
        ratingView = null
        recentView = false
        playedView = false
        dupView = false
    }

    fun goHome() {
        selected = null
        atHome = true
        openSetlist = null
        browse = null
        ratingView = null
        recentView = false
        playedView = false
        dupView = false
    }

    fun toggleGrid() = pickViewMode((viewMode + 1) % 3)

    fun pickViewMode(v: Int) {
        viewMode = v
        prefs.viewMode = viewMode
    }

    fun updateAutoCrop(v: Boolean) {
        autoCrop = v
        prefs.autoCrop = v
    }

    fun setShowPreview(v: Boolean) {
        showPreviewPref = v
        prefs.showPreview = v
    }

    fun saveSplits() {
        prefs.splitPortrait = splitPortrait
        prefs.splitLandscape = splitLandscape
    }

    fun isPinned(path: String) = path in pinned

    fun togglePin(path: String) {
        pinned = if (path in pinned) pinned - path else pinned + path
        prefs.pinned = pinned
    }

    fun movePin(path: String, delta: Int) {
        val i = pinned.indexOf(path)
        val j = i + delta
        if (i < 0 || j !in pinned.indices) return
        val m = pinned.toMutableList()
        m.removeAt(i)
        m.add(j, path)
        pinned = m
        prefs.pinned = pinned
    }

    private var favSet: Set<String> = favorites.toHashSet()
    fun isFav(path: String): Boolean {
        if (favSet.size != favorites.size) favSet = favorites.toHashSet()
        return path in favSet
    }

    fun toggleFav(path: String) {
        favorites = if (path in favorites) favorites - path else listOf(path) + favorites
        favSet = favorites.toHashSet()
        prefs.favorites = favorites
    }

    /** Onde a busca procura: as pastas da biblioteca; sem nenhuma, todo o armazenamento. */
    fun searchRoots(volumes: List<Volume>): List<File> =
        library.map { File(it) }.filter { it.isDirectory }
            .ifEmpty { volumes.map { it.dir }.ifEmpty { listOf(Environment.getExternalStorageDirectory()) } }

    var recents by mutableStateOf(prefs.recentSearches)
        private set

    fun rememberSearch(q: String) {
        val t = q.trim()
        if (t.length < 2) return
        recents = (listOf(t) + recents.filter { !it.equals(t, ignoreCase = true) }).take(20)
        prefs.recentSearches = recents
    }

    fun forgetSearch(q: String) {
        recents = recents - q
        prefs.recentSearches = recents
    }

    fun clearRecents() {
        recents = emptyList()
        prefs.recentSearches = recents
    }

    /** Modo "escolher pasta para o Início": navega normalmente e mostra o botão de adicionar. */
    var pickingFolder by mutableStateOf(false)

    /** Caminho curto para mostrar: relativo à pasta do Início que contém o arquivo. */
    fun shortFolder(f: File): String {
        val parent = f.parent.orEmpty()
        val root = pinned
            .filter { parent == it || parent.startsWith("$it/") }
            .maxByOrNull { it.length }
        if (root == null) {
            return parent.removePrefix(Environment.getExternalStorageDirectory().absolutePath)
                .trimStart('/').replace("/", " › ").ifEmpty { "Memória interna" }
        }
        val rest = parent.removePrefix(root).trimStart('/')
        return File(root).name + if (rest.isEmpty()) "" else " › " + rest.replace("/", " › ")
    }

    /** Busca nova, em branco (a lupa do leitor). */
    fun newSearch() {
        selection = emptySet()
        query2 = ""
        query = ""
        results = emptyList()
        searching = true
    }

    fun closeSearch() {
        searching = false
        OpenAt.clear()
        textHits = emptyMap()
        textEntries = emptyList()
        query2 = ""
        query = ""
        results = emptyList()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplorerScreen(
    state: ExplorerState, lib: Library, onOpen: (List<File>, Int, String?) -> Unit,
    /** Música trocada com a partitura aberta: arquivo antigo, novo e como desfazer no setlist. */
    onReplaced: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onLeaveReader: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val volumes = remember { Fs.volumes(ctx) }
    var menuOpen by remember { mutableStateOf(false) }
    var previewEntry by remember { mutableStateOf<Entry?>(null) }
    var actionsEntry by remember { mutableStateOf<Entry?>(null) }
    var addToSetlist by remember { mutableStateOf<String?>(null) }
    var addToSetlistMany by remember { mutableStateOf<List<String>?>(null) }
    var confirmDelete by remember { mutableStateOf<List<String>?>(null) }
    var prepare by remember { mutableStateOf<List<String>?>(null) }
    var backup by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Entry?>(null) }
    var details by remember { mutableStateOf<Entry?>(null) }
    var bulk by remember { mutableStateOf(false) }
    var pedalTest by remember { mutableStateOf(false) }
    var excludedOpen by remember { mutableStateOf(false) }
    var libraryOpen by remember { mutableStateOf(false) }
    // ⇅ dentro de uma pasta: escolher a ordem / arrumar a ordem livre desta pasta.
    var fileSortOpen by remember { mutableStateOf(false) }
    var arrangeFolder by remember { mutableStateOf(false) }
    val fileSort = Order.fileSort()
    val openedAt = remember(lib.opened, fileSort) { if (fileSort == FileSort.OPENED) openedTimes(lib.opened) else emptyMap() }
    var homeOrderOpen by remember { mutableStateOf(false) }
    var trashOpen by remember { mutableStateOf(false) }
    var unifyReport by remember { mutableStateOf<Unify.Result?>(null) }
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    val pickSetlist = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) Incoming.receive(ctx, uri) }
    var merging by remember { mutableStateOf<List<String>?>(null) }
    var fullscreenPref by remember { mutableIntStateOf(Prefs(ctx).readerFullscreenMode) }
    var backBtnPref by remember { mutableStateOf(Prefs(ctx).readerBackButton) }
    var addBtnPref by remember { mutableStateOf(Prefs(ctx).readerAddButton) }
    var searchBtnPref by remember { mutableStateOf(Prefs(ctx).readerSearchButton) }
    var settingsOpen by remember { mutableStateOf(false) }
    var indexExport by remember { mutableStateOf(false) }
    // Separar cópias idênticas: aberta? e a pasta já escolhida.
    var copiesOpen by remember { mutableStateOf(false) }
    var copiesDir by remember { mutableStateOf<File?>(null) }
    var pageAnimPref by remember { mutableIntStateOf(Prefs(ctx).pageAnim) }

    /** Depois de apagar/mover/renomear/criar: índice da busca atualizado. */
    fun reindex(removed: Collection<String> = emptyList()) {
        if (removed.isNotEmpty()) SearchIndex.forget(removed)
        state.indexVersion++
        scope.launch { SearchIndex.ensure(ctx, state.searchRoots(volumes), force = true) { }; state.indexVersion++ }
    }

    fun bringBack(paths: List<String>) {
        Excluded.remove(paths)
        state.reloadTick++
        reindex()
    }

    /** Caminhos mudaram (mover, renomear, restaurar…): setlists, anotações, estrelas e listas acompanham. */
    fun relinkAll(map: Map<String, String>) {
        if (map.isEmpty()) return
        lib.relink(map)
        AnnStore.relink(ctx, map)
        state.relink(map)
        Excluded.relink(map)
        SearchIndex.moved(state.searchRoots(volumes), map)
        AppScope.launch { try { PageText.relink(ctx, map) } catch (_: Exception) {} }
    }

    /** Desfaz uma ação de arquivo. */
    suspend fun undo(a: Act) {
        when (a) {
            is Act.Trashed -> {
                val items = a.moved.map { (orig, t) -> FileOps.TrashItem(File(t), orig, 0L, 0L) }.filter { it.file.exists() }
                val r = FileOps.restore(items, volumes)
                // Se o lugar original foi ocupado nesse meio-tempo, voltou como "nome (2)".
                relinkAll(items.mapNotNull { i -> r.moved[i.file.absolutePath]?.takeIf { it != i.original }?.let { i.original!! to it } }.toMap())
            }
            is Act.Moved -> {
                val back = LinkedHashMap<String, String>()
                a.moved.forEach { (src, dst) ->
                    val r = FileOps.move(listOf(dst), File(src).parentFile!!.apply { mkdirs() })
                    back.putAll(r.moved)
                }
                relinkAll(back)
            }
            is Act.Copied -> FileOps.trash(a.created.filter { File(it).exists() }, volumes)
            is Act.Renamed -> {
                val to = File(a.to)
                val from = File(a.from)
                if (to.exists() && !from.exists() && to.renameTo(from)) relinkAll(mapOf(a.to to a.from))
            }
            is Act.LeftApp -> bringBack(a.paths)
            is Act.Restored -> FileOps.trash(a.moved.values.filter { File(it).exists() }, volumes)
        }
        state.selection = emptySet()
        state.reloadTick++
        reindex()
    }

    /** Aviso no rodapé com "Desfazer" (a ação também fica em ⋮ → Desfazer). */
    fun announce(msg: String, act: Act?) {
        if (act != null) Undo.push(act)
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            val r = snack.showSnackbar(
                msg,
                actionLabel = if (act != null) "Desfazer" else null,
                withDismissAction = true,
                duration = androidx.compose.material3.SnackbarDuration.Long,
            )
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed && act != null && Undo.take(act)) {
                undo(act)
                snack.showSnackbar("Desfeito: ${act.label}", duration = androidx.compose.material3.SnackbarDuration.Short)
            }
        }
    }

    /** Tira do app (não apaga do aparelho): some das listas, da busca e da navegação. */
    fun excludeFromApp(paths: List<String>) {
        if (paths.isEmpty()) return
        Excluded.add(paths)
        SearchIndex.forget(paths)
        state.selection = emptySet()
        if (state.selected?.let { Excluded.has(it.path) } == true) state.selected = null
        if (state.searching) {
            state.results = state.results.filterNot { Excluded.has(it.path) }
            state.resultsPart = state.resultsPart.filterNot { Excluded.has(it.path) }
        }
        state.reloadTick++
        state.indexVersion++
        announce(
            "Fora do app: ${paths.size} ${if (paths.size == 1) "item" else "itens"} (continuam no aparelho)",
            Act.LeftApp(paths),
        )
    }

    // Ao voltar para o app (arquivos podem ter mudado em outro app): atualiza o índice.
    val resumed by AppEvents.resumed.collectAsState()
    LaunchedEffect(resumed) {
        if (resumed > 1) {
            state.reloadTick++
            // Voltou ao app: relê as pastas em silêncio, no máximo a cada 10 minutos.
            if (System.currentTimeMillis() - SearchIndex.lastFull > 10 * 60_000L) {
                SearchIndex.ensure(ctx, state.searchRoots(volumes), force = true) { }
                state.indexVersion++
            }
        }
    }
    var newSetlist by remember { mutableStateOf(false) }
    var setItem by remember { mutableStateOf<Pair<Entry, Int>?>(null) }

    // Carrega a pasta atual.
    LaunchedEffect(state.dir, state.reloadTick) {
        state.loading = true
        val d = state.dir
        state.entries = withContext(Dispatchers.IO) { Fs.list(d) }
        state.loading = false
        Prefs(ctx).lastDir = d.absolutePath
    }

    // Itens da tela Início.
    val pinnedEntries by produceState(emptyList<Entry>(), state.pinned, state.reloadTick) {
        value = state.pinned.map { Entry(File(it), Kind.DIR, 0L, 0L) }
    }
    val favEntries by produceState(emptyList<Entry>(), state.favorites, state.reloadTick) {
        value = withContext(Dispatchers.IO) {
            state.favorites.map { p ->
                val f = File(p)
                if (f.exists()) Fs.entry(f) else Entry(f, Fs.kindOf(f, false), 0L, 0L)
            }
        }
    }

    val roots = remember(state.library, volumes) { state.searchRoots(volumes) }
    val rootsKey = roots.joinToString("|") { it.absolutePath }

    /** Troca o nome de um arquivo ou pasta (a extensão fica); setlists, anotações e estrelas acompanham. */
    fun renameFile(f: File, newName: String) {
        val ext = if (f.isFile && f.extension.isNotEmpty()) "." + f.extension else ""
        val clean = newName.trim().replace(Regex("[\\/:*?\"<>|]"), "-")
        val dst = File(f.parentFile, clean + ext)
        when {
            clean.isEmpty() || dst.absolutePath == f.absolutePath -> Unit
            dst.exists() && !dst.path.equals(f.path, ignoreCase = true) -> Toast.makeText(ctx, "Já existe \"${dst.name}\" nesta pasta", Toast.LENGTH_LONG).show()
            FileOps.rename(f, dst) -> {
                relinkAll(mapOf(f.absolutePath to dst.absolutePath))
                announce("Renomeado para \"${dst.name}\"", Act.Renamed(f.absolutePath, dst.absolutePath))
                if (state.selected?.path == f.absolutePath) state.selected = Fs.entry(dst)
                state.reloadTick++
                if (state.searching) {
                    state.results = state.results.map { if (it.path == f.absolutePath) Fs.entry(dst) else it }
                    state.resultsPart = state.resultsPart.map { if (it.path == f.absolutePath) Fs.entry(dst) else it }
                }
                scope.launch { SearchIndex.ensure(ctx, roots, force = true) { }; state.indexVersion++ }
            }
            else -> Toast.makeText(ctx, "Não foi possível renomear", Toast.LENGTH_LONG).show()
        }
    }

    // Índice em segundo plano: deixa a busca pronta e ajuda a estimar artistas.
    LaunchedEffect(rootsKey) {
        SearchIndex.ensure(ctx, roots, force = false) { }
        state.indexVersion++
        // Atualiza em silêncio (arquivos novos, cartão de memória inserido depois), depois de o app
        // já estar aberto e respondendo. O índice guardado vale enquanto isso.
        delay(6000)
        SearchIndex.ensure(ctx, roots, force = true) { }
        state.indexVersion++
    }

    // Monta (ou carrega) o índice da busca ao abrir a busca.
    LaunchedEffect(state.searching, rootsKey) {
        if (state.searching) {
            state.indexing = 0
            SearchIndex.ensure(ctx, roots, force = false) { n -> state.indexing = n }
            state.indexing = null
            state.indexVersion++
        }
    }

    // Setlists: arquivo apagado/movido fora do app → procura outra cópia do mesmo arquivo; senão marca.
    LaunchedEffect(state.indexVersion) {
        if (state.indexVersion > 0) SetlistRepair.check(ctx, lib)
    }

    fun startReplace(r: ExplorerState.Replacing) {
        state.repairOpen = false
        state.selection = emptySet()
        state.itemSel = emptySet()
        state.replacing = r
    }

    /** Põe [path] no lugar da música que está sendo trocada, com "Desfazer". */
    fun finishReplace(rp: ExplorerState.Replacing, path: String) {
        val was = lib.replaceItem(rp.setlistId, rp.index, rp.old, path)
        state.replacing = null
        state.selected = null
        Order.markUsed(Order.SETS, rp.setlistId)
        if (was == null) {
            Toast.makeText(ctx, "Essa música não está mais no setlist", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch { SetlistRepair.check(ctx, lib) }
        val back = {
            if (lib.get(rp.setlistId)?.items?.getOrNull(was.first)?.path == path) lib.putItem(rp.setlistId, was.first, was.second)
            scope.launch { SetlistRepair.check(ctx, lib) }
            Unit
        }
        if (rp.reader) {
            onReplaced(rp.old, path, back)
            return
        }
        if (state.searching) state.closeSearch()
        if (state.openSetlist != rp.setlistId) state.openSet(rp.setlistId)
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            val r = snack.showSnackbar(
                "Trocada por \"${File(path).nameWithoutExtension}\"", actionLabel = "Desfazer", withDismissAction = true,
                duration = androidx.compose.material3.SnackbarDuration.Long,
            )
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) back()
        }
    }

    // Busca com pequeno atraso enquanto digita.
    LaunchedEffect(state.query, state.indexVersion, state.searching, state.searchWhole, state.searchText) {
        if (!state.searching) return@LaunchedEffect
        delay(200)
        val q = state.query
        val f = if (q.isBlank()) SearchIndex.Found(emptyList(), emptyList()) else withContext(Dispatchers.Default) {
            SearchIndex.search(q, state.searchWhole)
        }
        state.results = f.whole
        state.resultsPart = f.part
        val hits = if (!state.searchText || q.isBlank()) emptyList() else withContext(Dispatchers.IO) {
            val have = f.whole.mapTo(HashSet()) { it.path }
            try { PageText.search(ctx, q, state.searchWhole).filter { it.path !in have }.map { it to Fs.entry(File(it.path)) }.also { state.textError = null } } catch (e: Exception) {
                android.util.Log.e("Estante", "busca no texto", e); state.textError = e.message ?: e.javaClass.simpleName; emptyList()
            }
        }
        state.textHits = hits.associate { it.first.path to it.first }
        state.textEntries = hits.map { it.second }
    }
    LaunchedEffect(state.query) { state.showPart = false }

    val atVolumeRoot = volumes.any { it.dir.absolutePath == state.dir.absolutePath } ||
        state.dir.parentFile == null

    /** Voltar: fecha a busca; de uma pasta do Início (ou da raiz) volta para o Início; senão sobe. */
    fun goBack() {
        when {
            state.searching -> state.closeSearch()
            state.atHome -> Unit
            state.openSetlist != null -> state.goHome()
            state.ratingView != null -> state.goHome()
            state.recentView -> state.goHome()
            state.playedView -> state.goHome()
            state.dupView -> state.goHome()
            state.browse != null && state.browseGroup != null -> state.browseGroup = null
            state.browse != null -> state.goHome()
            state.isPinned(state.dir.absolutePath) || atVolumeRoot -> state.goHome()
            else -> state.dir.parentFile?.let { state.navigate(it) } ?: state.goHome()
        }
    }
    BackHandler(
        enabled = state.searching || !state.atHome || state.selection.isNotEmpty() || state.clip != null ||
            state.setSel.isNotEmpty() || state.itemSel.isNotEmpty(),
    ) {
        when {
            state.setSel.isNotEmpty() -> state.setSel = emptySet()
            state.itemSel.isNotEmpty() -> state.itemSel = emptySet()
            state.selection.isNotEmpty() -> state.selection = emptySet()
            state.clip != null && state.atHome -> state.clip = null
            else -> goBack()
        }
    }

    fun open(e: Entry) {
        if (state.searching) state.rememberSearch(state.query)
        if (!e.file.exists()) {
            Toast.makeText(ctx, "Não encontrado: ${e.path}", Toast.LENGTH_LONG).show()
            return
        }
        when (e.kind) {
            Kind.DIR -> state.navigate(e.file)
            Kind.PDF, Kind.IMAGE -> onOpen(listOf(e.file), 0, null)
            Kind.OTHER -> Fs.openExternal(ctx, e.file)
        }
    }

    fun showInFolder(f: File) {
        val parent = f.parentFile ?: return
        state.closeSearch()
        state.pendingFocus = f.absolutePath
        state.navigate(parent)
        state.selected = Fs.entry(f)
    }

    // Em quais setlists cada partitura está (na busca e na pré-visualização).
    var setsOf by remember { mutableStateOf<String?>(null) }
    val setsByPath = remember(lib.setlists) { InSets.map(lib.setlists) }
    val inSets = remember(setsByPath) { InSets(setsByPath, rows = false) { setsOf = it } }
    setsOf?.let { p ->
        InSetsDialog(File(p).nameWithoutExtension, setsByPath[p].orEmpty(), onOpen = { id ->
            if (state.searching) { state.rememberSearch(state.query); state.closeSearch() }
            state.openSet(id)
        }) { setsOf = null }
    }

    val playedCounts = remember(lib.history, Played.active, Played.periods, Played.resetAt, Played.cruiseStart(), state.reloadTick) {
        Played.counts(lib.history)
    }
    // Recalcula ao voltar ao app (reloadTick), para "hoje" virar no dia seguinte.
    val playedToday = remember(lib.history, state.reloadTick) { Played.today(lib.history) }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSelection provides state.selection.takeIf { it.isNotEmpty() },
        LocalPlayed provides playedCounts,
        LocalPlayedToday provides playedToday,
        LocalInSets provides inSets,
    ) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bigScreen = maxWidth >= 600.dp
        val portrait = maxHeight >= maxWidth
        val previewOn = state.showPreviewPref ?: bigScreen
        val showFolderAction = state.searching || state.atHome || state.openSetlist != null

        fun click(e: Entry) {
            val hit = if (state.searching) state.textHits[e.path] else null
            if (hit != null) OpenAt.set(e.path, hit.page, state.query) else OpenAt.clear()
            if (state.selection.isNotEmpty()) {
                state.toggleSel(e.path)
                return
            }
            val rp = state.replacing
            if (rp != null && rp.folders && e.kind != Kind.DIR && e.file.exists()) {
                // Escolhendo o arquivo que substitui uma música do setlist.
                state.closeSearch()
                state.openSet(rp.setlistId)
                finishReplace(rp, e.path)
                return
            }
            when {
                e.kind == Kind.DIR || !e.file.exists() -> open(e)
                previewOn && state.isSel(e.path) -> open(e)
                previewOn -> state.selected = e
                else -> open(e)
            }
        }

        fun longClick(e: Entry) {
            // No Início (pastas, favoritos): menu de opções. Nas listas: seleção com caixinhas, como no Windows.
            if (state.atHome && !state.searching) {
                actionsEntry = e
                return
            }
            if (e.kind != Kind.DIR && previewOn) state.selected = e
            state.selection = state.selection + e.path
        }

        // Lupa grande embaixo, à direita da lista. Na barra de cima só quando a de baixo não cabe.
        val searchBelow = !state.searching && state.selection.isEmpty() && state.setSel.isEmpty() &&
            state.itemSel.isEmpty() && !state.pickingFolder && !state.dupView

        Scaffold(
            snackbarHost = { androidx.compose.material3.SnackbarHost(snack) },
            topBar = {
                if (state.setSel.isNotEmpty() && state.atHome) {
                    SetlistSelBar(state, lib)
                } else if (state.itemSel.isNotEmpty() && state.openSetlist != null && lib.get(state.openSetlist!!) != null) {
                    ItemSelBar(state, lib, state.openSetlist!!) { i ->
                        val p = lib.get(state.openSetlist!!)?.items?.getOrNull(i)?.path
                        if (p != null) {
                            val f = File(p)
                            setItem = (if (f.exists()) Fs.entry(f) else Entry(f, Fs.kindOf(f, false), 0L, 0L)) to i
                        }
                    }
                } else if (state.selection.isNotEmpty()) {
                    SelectionTopBar(
                        state = state,
                        visible = state.visible,
                        onOptions = {
                            val sel = state.selection.toList()
                            if (sel.size == 1) {
                                val f = File(sel[0])
                                actionsEntry = if (f.exists()) Fs.entry(f) else Entry(f, Fs.kindOf(f, false), 0L, 0L)
                            } else {
                                bulk = true
                            }
                        },
                        onDelete = { confirmDelete = state.selection.toList() },
                        onExclude = { excludeFromApp(state.selection.toList()) },
                        onPin = {
                            val dirs = state.selection.filter { File(it).isDirectory }
                            dirs.forEach { if (!state.isPinned(it)) state.togglePin(it) }
                            state.selection = emptySet()
                            Toast.makeText(ctx, "${dirs.size} pasta(s) no Início", Toast.LENGTH_SHORT).show()
                        },
                    )
                } else TopAppBar(
                    title = {
                        when {
                            state.searching -> SearchField(state)
                            state.atHome -> Text("Início")
                            state.recentView -> Text("Recentes")
                            state.playedView -> Text("Tocadas por período")
                            state.dupView -> Text("Unificar cópias")
                            state.ratingView != null -> Text("★".repeat(state.ratingView!!) + "  ${state.ratingView} estrela(s)")
                            state.browse != null -> Text(
                                state.browseGroup ?: "Por ${state.browse!!.label.lowercase()}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            state.openSetlist != null -> {
                                val id = state.openSetlist!!
                                Text(
                                    lib.get(id)?.name
                                        ?: lib.autoSetlists().firstOrNull { it.id == id }?.name
                                        ?: "Setlist",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            else -> Text(
                                Fs.volumeOf(state.dir, volumes)
                                    ?.takeIf { it.dir.absolutePath == state.dir.absolutePath }?.label
                                    ?: state.dir.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        if (state.searching || !state.atHome) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { goBack() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                                }
                                // Botão Início grande, em todas as telas.
                                androidx.compose.material3.FilledTonalIconButton(
                                    onClick = { if (state.searching) state.closeSearch(); state.goHome() },
                                    modifier = Modifier.size(52.dp),
                                ) {
                                    Icon(Icons.Filled.Home, "Início", Modifier.size(32.dp))
                                }
                            }
                        }
                    },
                    actions = {
                        if (state.searching) {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { state.query = "" }) {
                                    Icon(Icons.Filled.Clear, "Limpar")
                                }
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    state.indexing = 0
                                    SearchIndex.ensure(ctx, roots, force = true) { n -> state.indexing = n }
                                    state.indexing = null
                                    state.indexVersion++
                                }
                            }) { Icon(Icons.Filled.Refresh, "Reindexar") }
                        } else {
                            if (!searchBelow) {
                                IconButton(onClick = { state.searching = true }) {
                                    Icon(Icons.Filled.Search, "Buscar")
                                }
                            }
                            if (state.inFolder) {
                                val here = state.dir.absolutePath
                                IconButton(onClick = { state.toggleFav(here) }) {
                                    Icon(
                                        Icons.Filled.Star, "Favoritar esta pasta",
                                        tint = if (state.isFav(here)) FavColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { state.setShowPreview(!previewOn) }) {
                            Icon(
                                painterResource(R.drawable.ic_split),
                                if (previewOn) "Esconder pré-visualização" else "Mostrar pré-visualização",
                                tint = if (previewOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.atHome && !state.searching) {
                            // O Início tem a sua própria visualização (compacta por padrão).
                            IconButton(onClick = { state.toggleHomeView() }) {
                                when (state.homeView) {
                                    0 -> Icon(Icons.AutoMirrored.Filled.List, "Início em lista")
                                    1 -> Icon(painterResource(R.drawable.ic_columns), "Início em lista lado a lado")
                                    else -> Icon(painterResource(R.drawable.ic_grid), "Início em grade")
                                }
                            }
                        }
                        if (state.searching || !state.atHome) {
                            IconButton(onClick = { state.toggleGrid() }) {
                                when (state.viewMode) {
                                    0 -> Icon(Icons.AutoMirrored.Filled.List, "Ver em lista")
                                    1 -> Icon(painterResource(R.drawable.ic_columns), "Ver lista lado a lado")
                                    else -> Icon(painterResource(R.drawable.ic_grid), "Ver em grade")
                                }
                            }
                        }
                        if (!state.searching) {
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Filled.MoreVert, "Mais")
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Texto", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 8.dp))
                                        OutlinedButton(onClick = { state.updateTextScale(state.textScale - 0.1f) }) { Text("A−") }
                                        Text(
                                            "${Math.round(state.textScale * 100)}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                        )
                                        OutlinedButton(onClick = { state.updateTextScale(state.textScale + 0.1f) }) { Text("A+") }
                                    }
                                    // Miniaturas: uma linha com − / +
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Miniaturas", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 8.dp))
                                        OutlinedButton(
                                            enabled = state.thumbSize > 0,
                                            onClick = { state.updateThumbSize(state.thumbSize - 1) },
                                        ) { Text("−") }
                                        Text(
                                            ThumbNames[state.thumbSize],
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                        )
                                        OutlinedButton(
                                            enabled = state.thumbSize < ThumbNames.lastIndex,
                                            onClick = { state.updateThumbSize(state.thumbSize + 1) },
                                        ) { Text("+") }
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Tamanho e visualização…") },
                                        onClick = { menuOpen = false; state.viewPanel = true },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (Study.on) "Modo estudo: ligado" else "Modo estudo: desligado") },
                                        onClick = { menuOpen = false; Study.set(ctx, !Study.on) },
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Organizar o Início…") },
                                        onClick = { menuOpen = false; homeOrderOpen = true },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Unificar cópias…") },
                                        onClick = { menuOpen = false; state.openDup() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Receber setlist de outro aparelho…") },
                                        onClick = {
                                            menuOpen = false
                                            pickSetlist.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Atualizar") },
                                        onClick = { menuOpen = false; state.reloadTick++ },
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Configurações…") },
                                        onClick = { menuOpen = false; settingsOpen = true },
                                    )
                                }
                            }
                        }
                    },
                )
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                if (Study.on) StudyBanner { Study.set(ctx, false) }
                val browser: @Composable () -> Unit = {
                    Column(Modifier.fillMaxSize()) {
                        state.replacing?.takeIf { it.folders }?.let { rp -> ReplaceBar(rp) { state.replacing = null } }
                        when {
                            state.searching -> SearchInfo(state, roots) { libraryOpen = true }
                            state.inFolder -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { Breadcrumbs(state.dir, volumes) { state.navigate(it) } }
                                    // Pôr esta pasta no Início (ou tirar), sem apagar nada.
                                    val here = state.dir.absolutePath
                                    androidx.compose.material3.TextButton(onClick = {
                                        state.togglePin(here)
                                        Toast.makeText(
                                            ctx,
                                            if (state.isPinned(here)) "\"${state.dir.name}\" adicionada ao Início" else "\"${state.dir.name}\" saiu do Início (nada foi apagado)",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }) { Text(if (state.isPinned(here)) "No Início ✓" else "+ Início", maxLines = 1) }
                                    // Pasta fora da biblioteca: os arquivos daqui não aparecem na busca.
                                    if (!state.inLibrary(here)) {
                                        androidx.compose.material3.TextButton(onClick = {
                                            state.addLibrary(here)
                                            Toast.makeText(ctx, "\"${state.dir.name}\" está na biblioteca (entra na busca)", Toast.LENGTH_SHORT).show()
                                        }) { Text("+ Biblioteca", maxLines = 1) }
                                    }
                                    SortButton("esta pasta") { fileSortOpen = true }
                                    IconButton(onClick = {
                                        state.folderFilter = if (state.folderFilter == null) "" else null
                                    }) {
                                        Icon(
                                            Icons.Filled.Search, "Filtrar nesta pasta",
                                            tint = if (state.folderFilter != null) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (state.folderFilter != null) FolderFilterField(state)
                            }
                        }
                        if (state.loading && !state.searching && state.inFolder) {
                            LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .pinchSteps { d -> state.updateThumbSize(state.thumbSize + d) },
                        ) {
                            when {
                                state.searching -> ResultsList(state, lib, ::click, ::longClick)
                                state.atHome -> HomeContent(
                                    state, lib, pinnedEntries, favEntries, volumes, ::click, ::longClick,
                                    onOpenSetlist = { state.openSet(it) },
                                    onNewSetlist = { newSetlist = true },
                                    onBrowse = { state.openBrowse(it) },
                                    onRating = { state.openRating(it) },
                                    onAddFolder = {
                                        state.pickingFolder = true
                                        state.navigate(volumes.first().dir)
                                    },
                                    onOrganize = { homeOrderOpen = true },
                                )
                                state.dupView -> UnifyContent(
                                    state, lib, volumes,
                                    onOpen = { f -> onOpen(listOf(f), 0, null) },
                                    onDone = { r ->
                                        unifyReport = r
                                        state.reloadTick++
                                        reindex()
                                    },
                                    onAuto = {
                                        if (Copies.step !is Copies.Step.Working) Copies.scanAll(ctx, state, volumes)
                                        copiesDir = null
                                        copiesOpen = true
                                    },
                                )
                                state.playedView -> PlayedContent(
                                    state, lib, ctx, ::click, ::longClick,
                                    onSaveSetlist = { title, paths ->
                                        val ok = paths.filter { File(it).exists() }
                                        if (ok.isNotEmpty()) {
                                            val sl = lib.create(title, ok)
                                            Toast.makeText(ctx, "Setlist \"${sl.name}\" criado com ${ok.size} música(s)", Toast.LENGTH_LONG).show()
                                            state.openSet(sl.id)
                                        }
                                    },
                                )
                                state.recentView -> RecentContent(
                                    state, lib, ::click, ::longClick,
                                    onSaveDay = { title, paths ->
                                        val ok = paths.filter { File(it).exists() }
                                        if (ok.isEmpty()) {
                                            Toast.makeText(ctx, "Nenhum desses arquivos existe mais", Toast.LENGTH_SHORT).show()
                                        } else {
                                            val sl = lib.create("Abertas — $title", ok)
                                            Toast.makeText(ctx, "Setlist \"${sl.name}\" criado com ${ok.size} música(s)", Toast.LENGTH_LONG).show()
                                            state.openSet(sl.id)
                                        }
                                    },
                                )
                                state.ratingView != null -> RatingContent(state, state.ratingView!!, ::click, ::longClick)
                                state.browse != null -> BrowseContent(
                                    state = state,
                                    kind = state.browse!!,
                                    group = state.browseGroup,
                                    onGroup = { state.browseGroup = it },
                                    onClick = ::click,
                                    onLong = ::longClick,
                                )
                                state.openSetlist != null -> SetlistContent(
                                    state = state,
                                    lib = lib,
                                    id = state.openSetlist!!,
                                    onClickItem = { list, i ->
                                        val e = list[i]
                                        if (state.itemSel.isNotEmpty()) {
                                            state.itemSel = if (i in state.itemSel) state.itemSel - i else state.itemSel + i
                                        } else if (previewOn && state.selected?.path != e.path && e.file.exists()) {
                                            state.selected = e
                                        } else if (e.file.exists()) {
                                            val name = lib.get(state.openSetlist!!)?.name ?: "Setlist"
                                            val ok = list.map { it.file }.filter { it.exists() }
                                            onOpen(ok, ok.indexOf(e.file).coerceAtLeast(0), name)
                                        } else {
                                            val sl = lib.get(state.openSetlist!!)
                                            if (sl != null) {
                                                startReplace(
                                                    ExplorerState.Replacing(sl.id, i, e.path, sl.items.getOrNull(i)?.label() ?: e.title, sl.name)
                                                )
                                            } else {
                                                open(e)
                                            }
                                        }
                                    },
                                    onLongItem = { list, i ->
                                        val id = state.openSetlist!!
                                        // Segurar começa a seleção (caixinhas): copiar/mover para outro setlist, remover, renomear…
                                        if (lib.get(id) != null) state.itemSel = state.itemSel + i else actionsEntry = list[i]
                                    },
                                    onPlay = { files, i ->
                                        val id = state.openSetlist!!
                                        val name = lib.get(id)?.name ?: lib.autoSetlists().firstOrNull { it.id == id }?.name
                                        // Músicas sem arquivo são puladas.
                                        val ok = files.filter { it.exists() }
                                        if (ok.size < files.size) {
                                            Toast.makeText(ctx, "${files.size - ok.size} música(s) sem arquivo foram puladas", Toast.LENGTH_LONG).show()
                                        }
                                        if (ok.isNotEmpty()) onOpen(ok, ok.indexOf(files.getOrNull(i)).coerceAtLeast(0), name)
                                    },
                                    onDeleted = { state.goHome() },
                                )
                                else -> FolderContent(state, fileSort, openedAt, ::click, ::longClick, onShowExcluded = { excludedOpen = true })
                            }
                            if (searchBelow) {
                                BigSearchButton(Modifier.align(Alignment.BottomEnd)) { state.searching = true }
                            }
                        }
                        val c = state.clip
                        if (c != null && !state.searching) {
                            PasteBar(
                                clip = c,
                                canPaste = state.inFolder,
                                here = state.dir.name,
                                onPaste = {
                                    val dest = state.dir
                                    state.clip = null
                                    scope.launch {
                                        val r = if (c.move) FileOps.move(c.paths, dest) else FileOps.copy(c.paths, dest)
                                        relinkAll(r.moved)
                                        state.reloadTick++
                                        reindex(r.moved.keys)
                                        announce(
                                            "${if (c.move) "Movidos" else "Copiados"}: ${r.done}" +
                                                if (r.failed.isNotEmpty()) " • falharam: ${r.failed.joinToString()}" else "",
                                            when {
                                                r.done == 0 -> null
                                                c.move -> Act.Moved(r.moved)
                                                else -> Act.Copied(r.created)
                                            },
                                        )
                                    }
                                },
                                onCancel = { state.clip = null },
                            )
                        }
                        if (state.pickingFolder && state.inFolder && !state.searching) {
                            PickFolderBar(
                                state = state,
                                volumes = volumes,
                                onAdd = {
                                    val here = state.dir.absolutePath
                                    if (state.pickingLibrary) {
                                        state.addLibrary(here)
                                        Toast.makeText(ctx, "\"${state.dir.name}\" está na biblioteca (entra na busca)", Toast.LENGTH_SHORT).show()
                                        libraryOpen = true
                                    } else {
                                        if (!state.isPinned(here)) state.togglePin(here)
                                        Toast.makeText(ctx, "\"${state.dir.name}\" adicionada ao Início", Toast.LENGTH_SHORT).show()
                                    }
                                    state.pickingFolder = false
                                    state.pickingLibrary = false
                                    state.goHome()
                                },
                                onCancel = { state.pickingFolder = false; state.pickingLibrary = false; state.goHome() },
                            )
                        }
                    }
                }
                if (!previewOn) {
                    browser()
                } else {
                    val preview: @Composable () -> Unit = {
                        val sel = state.selected
                        PreviewPane(
                            entry = sel,
                            crop = state.autoCrop,
                            favorite = sel != null && state.isFav(sel.path),
                            onToggleFav = { e -> state.toggleFav(e.path) },
                            onAddToSetlist = { e -> addToSetlist = e.path },
                            onOpen = { open(it) },
                            onShowFolder = if (showFolderAction) ({ f: File -> showInFolder(f) }) else null,
                        )
                    }
                    SplitLayout(
                        portrait = portrait,
                        fraction = if (portrait) state.splitPortrait else state.splitLandscape,
                        onFraction = { if (portrait) state.splitPortrait = it else state.splitLandscape = it },
                        onDone = { state.saveSplits() },
                        preview = preview,
                        browser = browser,
                    )
                }
            }
        }

        previewEntry?.let { e ->
            Dialog(
                onDismissRequest = { previewEntry = null },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Surface(
                    Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.92f),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    PreviewPane(
                        entry = e,
                        crop = state.autoCrop,
                        favorite = state.isFav(e.path),
                        onToggleFav = { x -> state.toggleFav(x.path) },
                        onAddToSetlist = { x -> previewEntry = null; addToSetlist = x.path },
                        onOpen = { previewEntry = null; open(it) },
                        onShowFolder = if (showFolderAction) ({ f: File -> previewEntry = null; showInFolder(f) }) else null,
                    )
                }
            }
        }

        addToSetlist?.let { p ->
            AddToSetlistDialog(lib, listOf(p)) { addToSetlist = null }
        }
        addToSetlistMany?.let { ps ->
            AddToSetlistDialog(lib, ps) { addToSetlistMany = null; state.selection = emptySet() }
        }
        if (backup) BackupDialog(state, volumes) { backup = false }
        renaming?.let { e ->
            val f = e.file
            NameDialog(
                "Renomear" + if (f.isFile && f.extension.isNotEmpty()) " (a extensão .${f.extension} é mantida)" else "",
                if (f.isFile) f.nameWithoutExtension else f.name,
                onDismiss = { renaming = null },
            ) { newName ->
                renaming = null
                renameFile(f, newName)
            }
        }
        details?.let { e -> DetailsDialog(e.file, onDismiss = { details = null }) { n -> details = null; renameFile(e.file, n) } }
        prepare?.let { ps ->
            PrepareFilesDialog(
                ps, volumes, lib, state.autoCrop,
                onRelink = { state.relink(it); state.reloadTick++ },
            ) { prepare = null; state.selection = emptySet() }
        }
        confirmDelete?.let { ps ->
            AlertDialog(
                onDismissRequest = { confirmDelete = null },
                title = { Text("Apagar ${ps.size} ${if (ps.size == 1) "item" else "itens"}?") },
                text = {
                    Text(
                        "Vão para a Lixeira do Estante. Dá para desfazer logo em seguida, ou restaurar depois em ⋮ → Lixeira."
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        confirmDelete = null
                        state.selection = emptySet()
                        scope.launch {
                            val r = FileOps.trash(ps, volumes)
                            state.reloadTick++
                            reindex(r.moved.keys)
                            announce(
                                "Na lixeira: ${r.done}" + if (r.failed.isNotEmpty()) " • falharam: ${r.failed.joinToString()}" else "",
                                if (r.done > 0) Act.Trashed(r.moved) else null,
                            )
                        }
                    }) { Text("Apagar") }
                },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = null }) { Text("Cancelar") } },
            )
        }
        if (newSetlist) {
            NameDialog(
                "Novo setlist", "", onDismiss = { newSetlist = false },
                extra = "Criar de uma lista de músicas…" to { newSetlist = false; ListImport.open() },
            ) { name ->
                newSetlist = false
                val s = lib.create(name)
                state.openSet(s.id)
            }
        }
        SetlistSelectionDialogs(state, lib)
        if (ListImport.text != null) androidx.compose.runtime.key(ListImport.text) {
            ListImportScreen(state, lib) { n, folder ->
                if (state.searching) state.closeSearch()
                state.goHome()
                // Confere na hora: marca as que faltam e atualiza a lista em Documentos/Estante.
                state.indexVersion++
                scope.launch {
                    snack.showSnackbar((if (n == 1) "Setlist criado" else "$n setlists criados") + if (folder.isNotEmpty()) " na pasta \"$folder\"" else "")
                }
            }
        }
        if (PlanApply.open) PlanScreen(lib, state, onMoved = { map, out ->
            relinkAll(map)
            if (out.isNotEmpty()) { Excluded.add(out); SearchIndex.forget(out) }
            state.reloadTick++
            reindex(map.keys)
        }, onBack = { paths -> Excluded.remove(paths) })
        if (PageRead.open) PageReadScreen(state, volumes)
        if (indexExport) IndexExportDialog(state, lib) { indexExport = false }
        if (copiesOpen) CopiesScreen(state, lib, volumes, copiesDir, onReindex = { reindex() }) { copiesOpen = false }

        state.replacing?.takeIf { !it.folders }?.let { rp ->
            ReplaceDialog(
                state, rp,
                onPick = { finishReplace(rp, it) },
                onFolders = {
                    // Navegar pelas pastas (ou usar a busca normal) e tocar no arquivo.
                    if (rp.reader) onLeaveReader()
                    state.replacing = rp.copy(folders = true, reader = false)
                    state.newSearch()
                    state.query = ReplaceSearch.firstQuery(rp.old, rp.label)
                },
                onDismiss = { state.replacing = null },
            )
        }

        setItem?.let { (e, i) ->
            SetlistItemDialog(
                lib = lib,
                setlistId = state.openSetlist ?: "",
                index = i,
                entry = e,
                onShowFolder = { setItem = null; showInFolder(e.file) },
                onAddOther = { setItem = null; addToSetlist = e.path },
                onReplace = {
                    setItem = null
                    val sl = lib.get(state.openSetlist ?: "")
                    if (sl != null) {
                        startReplace(ExplorerState.Replacing(sl.id, i, e.path, sl.items.getOrNull(i)?.label() ?: e.title, sl.name))
                    }
                },
                onDismiss = { setItem = null },
            )
        }

        if (state.viewPanel) ViewPanel(state, bigScreen) { state.viewPanel = false }

        if (settingsOpen) {
            // Abre a janela da opção e fecha as Configurações.
            fun go(f: () -> Unit): () -> Unit = { settingsOpen = false; f() }
            SettingsScreen(
                sections = listOf(
                    SettingSection(
                        "Aparência",
                        listOf(
                            SettingItem("Tamanho e visualização…", "Tela, texto, miniaturas, colunas, lupa, grade ou lista", onClick = go { state.viewPanel = true }),
                        ),
                    ),
                    SettingSection(
                        "Músicas e busca",
                        listOf(
                            SettingItem("Biblioteca (pastas na busca)…", "Quais pastas o app conhece", onClick = go { libraryOpen = true }),
                            SettingItem("Fora do app (${Excluded.set.size})…", "O que você tirou do app sem apagar", onClick = go { excludedOpen = true }),
                            SettingItem(
                                if (state.searchWhole) "Busca: palavra inteira" else "Busca: qualquer parte da palavra",
                                "Ligado: \"ship\" não acha \"Friendship\"",
                                checked = state.searchWhole,
                            ) { state.updateSearchWhole(!state.searchWhole) },
                        ),
                    ),
                    SettingSection(
                        "Setlists",
                        listOf(
                            SettingItem("Criar setlists de uma lista de músicas…", "Cole o texto ou abra um .txt; o app acha as partituras", onClick = go { ListImport.open() }),
                        ),
                    ),
                    SettingSection(
                        "Cruzeiro",
                        listOf(
                            SettingItem("Cruzeiro: duração e contagem…", "Quando começa, quantos dias dura, zerar as vezes tocadas", onClick = go {
                                Played.setActive(ctx, "semana")
                                if (state.searching) state.closeSearch()
                                state.openPlayed()
                            }),
                        ),
                    ),
                    SettingSection(
                        "Leitor de partituras",
                        listOf(
                            SettingItem(
                                if (searchBtnPref) "Lupa no leitor: ligada" else "Lupa no leitor: desligada",
                                "Buscar outra música sem sair da partitura antes",
                                checked = searchBtnPref,
                            ) { searchBtnPref = !searchBtnPref; Prefs(ctx).readerSearchButton = searchBtnPref },
                            SettingItem(
                                if (addBtnPref) "Adicionar a setlist no leitor: ligado" else "Adicionar a setlist no leitor: desligado",
                                "Botão para pôr a partitura aberta num setlist",
                                checked = addBtnPref,
                            ) { addBtnPref = !addBtnPref; Prefs(ctx).readerAddButton = addBtnPref },
                            SettingItem(
                                if (backBtnPref) "Botão Voltar no leitor: ligado" else "Botão Voltar no leitor: desligado",
                                checked = backBtnPref,
                            ) { backBtnPref = !backBtnPref; Prefs(ctx).readerBackButton = backBtnPref },
                            SettingItem(
                                if (state.autoCrop) "Recorte automático: ligado" else "Recorte automático: desligado",
                                "Corta as margens brancas",
                                checked = state.autoCrop,
                            ) { state.updateAutoCrop(!state.autoCrop) },
                            SettingItem(
                                "Virada de página: " + listOf("sem animação", "deslizar", "piscar")[pageAnimPref.coerceIn(0, 2)],
                                "Toque para trocar",
                            ) {
                                pageAnimPref = when (pageAnimPref) { 1 -> 2; 2 -> 0; else -> 1 }
                                Prefs(ctx).pageAnim = pageAnimPref
                            },
                            SettingItem(
                                "Tela cheia do leitor: " + listOf(
                                    "desligada", "sem a barra de cima", "total (gestos de borda podem falhar)",
                                )[fullscreenPref.coerceIn(0, 2)],
                                "Toque para trocar",
                            ) {
                                fullscreenPref = when (fullscreenPref) { 1 -> 2; 2 -> 0; else -> 1 }
                                Prefs(ctx).readerFullscreenMode = fullscreenPref
                            },
                            SettingItem("Testar pedal e gestos…", onClick = go { pedalTest = true }),
                        ),
                    ),
                    SettingSection(
                        "Arquivos",
                        listOfNotNull(
                            Undo.stack.lastOrNull()?.let { last ->
                                SettingItem("Desfazer: ${last.label}", onClick = go {
                                    Undo.pop()?.let { a -> scope.launch { undo(a); snack.showSnackbar("Desfeito: ${a.label}") } }
                                })
                            },
                            SettingItem("Lixeira…", onClick = go { trashOpen = true }),
                            SettingItem("Backup…", onClick = go { backup = true }),
                            SettingItem("Separar cópias idênticas…", "Junta os repetidos numa pasta à parte; nada é apagado", onClick = go { copiesDir = null; copiesOpen = true }),
                            SettingItem("Organizar pastas com um plano…", "Aplica uma lista de mudanças de pasta e nome; dá para desfazer", onClick = go { PlanApply.show(ctx) }),
                            SettingItem("Ler as páginas…", "Separa partitura de cifra e lê o título na folha, para conferir os nomes", onClick = go { PageRead.open = true }),
                            SettingItem("Exportar a lista da biblioteca…", "Nomes, pastas e tamanhos, sem as partituras", onClick = go { indexExport = true }),
                        ),
                    ),
                    SettingSection(
                        "Abrir o armazenamento",
                        volumes.map { v ->
                            SettingItem(v.label, onClick = go {
                                if (state.searching) state.closeSearch()
                                state.navigate(v.dir)
                            })
                        },
                    ),
                ),
                version = appVersion(ctx),
                onDismiss = { settingsOpen = false },
            )
        }

        if (pedalTest) {
            AlertDialog(
                onDismissRequest = { pedalTest = false },
                title = { Text("Testar pedal e gestos") },
                text = {
                    Column {
                        Text(
                            "Cada comando que chega ao app aparece aqui, com o horário: pedal, e também o gesto de " +
                                "voltar (aparece \"VOLTAR\"). Se um gesto ou pedal não funcionar e nada aparecer aqui, o " +
                                "comando não chegou ao app. A lista guarda os últimos 60, mesmo com esta janela fechada.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Column(Modifier.padding(top = 8.dp).heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                            if (KeyLog.events.isEmpty()) Text("Nenhum toque recebido ainda.", style = MaterialTheme.typography.labelMedium)
                            KeyLog.events.forEach { Text(it, style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { pedalTest = false }) { Text("Fechar") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { KeyLog.events.clear() }) { Text("Limpar") } },
            )
        }
        if (bulk) {
            BulkDialog(
                count = state.selection.size,
                onDismiss = { bulk = false },
                onAddToSetlist = { bulk = false; addToSetlistMany = state.selection.filter { File(it).isFile } },
                onMove = {
                    bulk = false
                    state.clip = ExplorerState.Clip(state.selection.toList(), move = true)
                    state.selection = emptySet()
                    if (state.searching) state.closeSearch()
                    if (!state.inFolder) File(state.clip!!.paths.first()).parentFile?.let { state.navigate(it) }
                },
                onCopy = {
                    bulk = false
                    state.clip = ExplorerState.Clip(state.selection.toList(), move = false)
                    state.selection = emptySet()
                    if (state.searching) state.closeSearch()
                    if (!state.inFolder) File(state.clip!!.paths.first()).parentFile?.let { state.navigate(it) }
                },
                onFav = {
                    bulk = false
                    state.selection.filterNot { state.isFav(it) }.forEach { state.toggleFav(it) }
                    state.selection = emptySet()
                },
                onStars = { n -> Ratings.set(state.selection.filter { File(it).isFile }, n) },
                onPrepare = { bulk = false; prepare = state.selection.toList() },
                onDelete = { bulk = false; confirmDelete = state.selection.toList() },
                onMerge = { bulk = false; merging = state.selection.filter { File(it).isFile } },
                onExclude = { bulk = false; excludeFromApp(state.selection.toList()) },
            )
        }

        actionsEntry?.let { e ->
            ActionsDialog(
                e = e,
                state = state,
                onCopies = if (e.kind == Kind.DIR && e.file.exists()) ({ actionsEntry = null; Copies.reset(); copiesDir = e.file; copiesOpen = true }) else null,
                onSelect = if ((!state.atHome || state.searching) && state.selection.isEmpty()) ({ actionsEntry = null; state.selection = setOf(e.path) }) else null,
                onPreview = if (e.kind != Kind.DIR && e.file.exists()) ({
                    actionsEntry = null
                    state.selection = emptySet()
                    if (previewOn) state.selected = e else previewEntry = e
                }) else null,
                onCopy = if (e.file.exists()) ({
                    actionsEntry = null
                    state.clip = ExplorerState.Clip(listOf(e.path), move = false)
                    if (state.searching) state.closeSearch()
                    if (!state.inFolder) e.file.parentFile?.let { state.navigate(it) }
                }) else null,
                onMove = if (e.file.exists()) ({
                    actionsEntry = null
                    state.clip = ExplorerState.Clip(listOf(e.path), move = true)
                    if (state.searching) state.closeSearch()
                    if (!state.inFolder) e.file.parentFile?.let { state.navigate(it) }
                }) else null,
                onRename = if (e.file.exists()) ({ actionsEntry = null; renaming = e }) else null,
                onDetails = if (e.file.isFile) ({ actionsEntry = null; details = e }) else null,
                onDelete = if (e.file.exists()) ({ actionsEntry = null; confirmDelete = listOf(e.path) }) else null,
                onAddToSetlist = if (e.kind != Kind.DIR) ({ actionsEntry = null; addToSetlist = e.path }) else null,
                onPrepare = if (e.kind == Kind.PDF || e.kind == Kind.IMAGE) ({ actionsEntry = null; prepare = listOf(e.path) }) else null,
                onDismiss = {
                    actionsEntry = null
                    if (state.selection == setOf(e.path)) state.selection = emptySet()
                },
                onShowFolder = if (showFolderAction && e.kind != Kind.DIR) ({ actionsEntry = null; showInFolder(e.file) }) else null,
                // Pasta do Início: use "Remover do Início".
                onExclude = if (!state.isPinned(e.path)) ({ actionsEntry = null; excludeFromApp(listOf(e.path)) }) else null,
            )
        }

        if (state.repairOpen) {
            RepairDialog(
                onReplace = { m -> startReplace(ExplorerState.Replacing(m.setlistId, m.index, m.old, m.label, m.setlist)) },
                onReplaceSwap = { s ->
                    val sl = lib.get(s.setlistId)
                    val i = sl?.items?.indexOfFirst { it.path == s.new } ?: -1
                    if (sl != null && i >= 0) {
                        SetlistRepair.forgetSwap(s)
                        startReplace(ExplorerState.Replacing(sl.id, i, s.new, s.label, sl.name))
                    } else {
                        Toast.makeText(ctx, "Essa música não está mais no setlist", Toast.LENGTH_SHORT).show()
                        SetlistRepair.forgetSwap(s)
                    }
                },
                onDismiss = { state.repairOpen = false },
            )
        }
        if (homeOrderOpen) HomeOrderDialog(state) { homeOrderOpen = false }
        unifyReport?.let { UnifyReport(it) { unifyReport = null } }
        if (trashOpen) {
            TrashDialog(
                volumes = volumes,
                onRestore = { items ->
                    val r = FileOps.restore(items, volumes)
                    // Restaurado em lugar diferente do original ("nome (2)" ou "Restaurados da lixeira").
                    relinkAll(items.mapNotNull { i -> val d = r.moved[i.file.absolutePath]; if (i.original != null && d != null && d != i.original) i.original to d else null }.toMap())
                    state.reloadTick++
                    reindex()
                    announce("Restaurados: ${r.done}" + if (r.failed.isNotEmpty()) " • falharam: ${r.failed.joinToString()}" else "",
                        if (r.done > 0) Act.Restored(r.moved) else null)
                },
                onDeleteForever = { items ->
                    val r = FileOps.deleteForever(items)
                    announce("Apagados de vez: ${r.done}", null)
                },
                onDismiss = { trashOpen = false },
            )
        }
        if (fileSortOpen) {
            FileSortDialog(
                count = state.entries.size,
                onArrange = { fileSortOpen = false; arrangeFolder = true },
                onDismiss = { fileSortOpen = false },
            )
        }
        if (arrangeFolder) {
            ArrangeFolderDialog(state.dir, sortFolder(state.dir, state.entries, fileSort, openedAt)) { arrangeFolder = false }
        }
        if (libraryOpen) {
            LibraryDialog(
                state = state,
                volumes = volumes,
                onAddFolder = {
                    libraryOpen = false
                    state.pickingLibrary = true
                    state.pickingFolder = true
                    state.navigate(volumes.first().dir)
                },
                onShowExcluded = { libraryOpen = false; excludedOpen = true },
                onDismiss = { libraryOpen = false },
            )
        }
        if (excludedOpen) {
            ExcludedDialog(
                onBringBack = { bringBack(it) },
                onDismiss = { excludedOpen = false },
            )
        }
        merging?.let { ps ->
            MergePdfDialog(
                paths = ps,
                lib = lib,
                onCreated = {
                    state.selection = emptySet()
                    state.reloadTick++
                    reindex()
                },
                onDismiss = { merging = null },
            )
        }
    }
    }
}

/**
 * Pré-visualização + lista com divisória arrastável.
 * Em pé: pré-visualização em cima, lista embaixo. Deitado: lista à esquerda, pré-visualização à direita.
 */
@Composable
private fun SplitLayout(
    portrait: Boolean,
    fraction: Float,
    onFraction: (Float) -> Unit,
    onDone: () -> Unit,
    preview: @Composable () -> Unit,
    browser: @Composable () -> Unit,
) {
    val frac by rememberUpdatedState(fraction.coerceIn(0.15f, 0.92f))
    val setFrac by rememberUpdatedState(onFraction)
    val done by rememberUpdatedState(onDone)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val totalPx = if (portrait) constraints.maxHeight.toFloat() else constraints.maxWidth.toFloat()
        val total by rememberUpdatedState(totalPx)
        val handle: @Composable () -> Unit = {
            Box(
                Modifier
                    .then(if (portrait) Modifier.fillMaxWidth().height(22.dp) else Modifier.fillMaxHeight().width(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .pointerInput(portrait) {
                        detectDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { change, amount ->
                            change.consume()
                            val d = if (portrait) amount.y / total else -amount.x / total
                            setFrac((frac + d).coerceIn(0.15f, 0.92f))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .then(if (portrait) Modifier.size(width = 56.dp, height = 5.dp) else Modifier.size(width = 5.dp, height = 56.dp))
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.outline)
                )
            }
        }
        if (portrait) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(frac).fillMaxWidth()) { preview() }
                handle()
                Box(Modifier.weight(1f - frac).fillMaxWidth()) { browser() }
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f - frac).fillMaxHeight()) { browser() }
                handle()
                Box(Modifier.weight(frac).fillMaxHeight()) { preview() }
            }
        }
    }
}

private fun appVersion(ctx: android.content.Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
} catch (e: Exception) {
    "?"
}

/** Menu ao segurar o dedo: Início, favoritos, ordem. */
@Composable
private fun ActionsDialog(
    e: Entry,
    state: ExplorerState,
    onSelect: (() -> Unit)?,
    onPreview: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onMove: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDetails: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onAddToSetlist: (() -> Unit)?,
    onPrepare: (() -> Unit)?,
    onDismiss: () -> Unit,
    onShowFolder: (() -> Unit)?,
    onExclude: (() -> Unit)?,
    onCopies: (() -> Unit)?,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            val scroll = rememberScrollState()
            Column(Modifier.padding(vertical = 8.dp).fillMaxWidth().scrollBar(scroll).verticalScroll(scroll)) {
                Text(
                    e.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Text(
                    state.shortFolder(e.file),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                )
                HorizontalDivider()
                if (e.kind != Kind.DIR) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Classificação", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        StarsRow(Ratings.of(e.path), { n -> Ratings.set(listOf(e.path), n) })
                    }
                }
                // Raiz do armazenamento ("0", cartão): nunca mover, renomear nem apagar.
                val storageRoot = e.kind == Kind.DIR && e.file.parentFile?.absolutePath.let { it == "/storage/emulated" || it == "/storage" }
                val pinned = state.isPinned(e.path)
                // Primeiro o que NÃO apaga nada: tirar do Início / do app.
                if (e.kind == Kind.DIR) {
                    ActionRow(if (pinned) "Remover do Início (não apaga nada)" else "Adicionar ao Início") {
                        state.togglePin(e.path); onDismiss()
                    }
                }
                // Biblioteca (o que entra na busca): pôr pasta de fora; tirar uma pasta da lista.
                if (e.kind == Kind.DIR) {
                    if (e.path in state.library) {
                        ActionRow("Tirar da biblioteca (sai da busca; não apaga nada)") { state.removeLibrary(e.path); onDismiss() }
                    } else if (!state.inLibrary(e.path)) {
                        ActionRow("Pôr na biblioteca (entra na busca)") { state.addLibrary(e.path); onDismiss() }
                    }
                }
                if (onCopies != null) ActionRow("Separar cópias idênticas…") { onCopies() }
                if (onExclude != null && !storageRoot && state.inLibrary(e.path) && e.path !in state.library) {
                    ActionRow("Tirar do app (não apaga do aparelho)") { onExclude() }
                }
                HorizontalDivider()
                if (onPreview != null) ActionRow("Pré-visualizar") { onPreview() }
                if (onMove != null && !storageRoot) ActionRow("Mover para…") { onMove() }
                if (onCopy != null) ActionRow("Copiar para…") { onCopy() }
                if (onRename != null && !storageRoot) ActionRow("Renomear…") { onRename() }
                if (onDetails != null && !storageRoot) ActionRow("Artista, álbum, tom…") { onDetails() }
                if (onSelect != null) ActionRow("Selecionar vários…") { onSelect() }
                ActionRow(if (state.isFav(e.path)) "Remover dos favoritos" else "Adicionar aos favoritos") {
                    state.toggleFav(e.path); onDismiss()
                }
                if (pinned && state.atHome && !state.searching) {
                    val i = state.pinned.indexOf(e.path)
                    if (i > 0) ActionRow("Mover para antes") { state.movePin(e.path, -1); onDismiss() }
                    if (i < state.pinned.lastIndex) ActionRow("Mover para depois") { state.movePin(e.path, 1); onDismiss() }
                }
                if (onAddToSetlist != null) ActionRow("Adicionar a setlist…") { onAddToSetlist() }
                if (onPrepare != null) ActionRow("Gravar ajustes de imagem no arquivo (modo legível)…") { onPrepare() }
                if (onShowFolder != null) ActionRow("Mostrar na pasta") { onShowFolder() }
                // Apagar de verdade fica por último e diz o que faz.
                if (onDelete != null && !storageRoot) {
                    HorizontalDivider()
                    Text(
                        if (e.kind == Kind.DIR) "Apagar a pasta do aparelho (vai para a lixeira)" else "Apagar do aparelho (vai para a lixeira)",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().clickable { onDelete() }.padding(horizontal = 20.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ActionRow(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    )
}

@Composable
private fun SearchField(state: ExplorerState) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = state.query,
        onValueChange = { state.query = it },
        singleLine = true,
        placeholder = { Text("Título, artista, pasta, setlist…") },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { state.rememberSearch(state.query); keyboard?.hide() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
private fun SearchInfo(state: ExplorerState, roots: List<File>, onLibrary: () -> Unit) {
    val n = state.indexing
    val where = when {
        state.library.isEmpty() -> "todo o armazenamento"
        roots.size == 1 -> roots[0].name
        else -> "${roots.size} pastas da biblioteca"
    }
    val text = when {
        n != null -> "Indexando $where… $n arquivos"
        state.query.isBlank() -> "Buscando em $where (${SearchIndex.size} arquivos). Várias palavras: todas precisam aparecer."
        else -> "${state.results.size}${if (state.results.size >= 400) "+" else ""} resultado${if (state.results.size == 1) "" else "s"}" +
            (if (state.searchWhole) " com a palavra inteira" else "") + " em $where"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            // Liga/desliga a busca por palavra inteira (fica guardado).
            androidx.compose.material3.TextButton(onClick = onLibrary) { Text("Biblioteca…") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.FilterChip(
                selected = state.searchWhole,
                onClick = { state.updateSearchWhole(!state.searchWhole) },
                label = { Text("Palavra inteira") },
            )
            // Procura também no que está escrito nas folhas (o que já foi lido em "Ler as páginas").
            androidx.compose.material3.FilterChip(
                selected = state.searchText,
                onClick = { state.updateSearchText(!state.searchText) },
                label = { Text("Texto das páginas") },
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        val part = state.resultsPart.size
        if (state.searchWhole && part > 0 && n == null && state.query.isNotBlank()) {
            // Menos relevantes: a palavra aparece dentro de outra (ex.: "ship" em "Friendship").
            androidx.compose.material3.TextButton(
                onClick = { state.showPart = !state.showPart },
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
            ) {
                Text(
                    (if (state.showPart) "▾ " else "▸ ") +
                        "$part${if (part >= 400) "+" else ""} também contêm \"${state.query.trim()}\" dentro de outra palavra" +
                        if (state.showPart) " (no fim da lista)" else " — mostrar",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (state.searchText && state.query.isNotBlank()) {
            val ctx = LocalContext.current
            val read by androidx.compose.runtime.produceState(-1, state.query.isBlank()) { value = withContext(Dispatchers.IO) { try { PageText.count(ctx) } catch (_: Exception) { 0 } } }
            if (read == 0) androidx.compose.material3.TextButton(onClick = { PageRead.open = true }, contentPadding = PaddingValues(0.dp)) {
                Text("Nenhuma página foi lida ainda. Ler as páginas…", style = MaterialTheme.typography.labelMedium)
            } else if (read > 0) Text(
                state.textError?.let { "A busca no texto não funcionou: $it" } ?: "No texto das páginas: ${state.textEntries.size} ($read arquivos já lidos)",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (n != null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp).height(2.dp))
        if (state.query.isNotBlank()) {
            androidx.compose.material3.OutlinedTextField(
                value = state.query2,
                onValueChange = { state.query2 = it },
                singleLine = true,
                placeholder = { Text("Buscar dentro destes resultados…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (state.query2.isNotEmpty()) {
                        IconButton(onClick = { state.query2 = "" }) { Icon(Icons.Filled.Clear, "Limpar") }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun Breadcrumbs(dir: File, volumes: List<Volume>, onClick: (File) -> Unit) {
    val crumbs: List<Pair<String, File>> = remember(dir) {
        val vol = Fs.volumeOf(dir, volumes)
        if (vol == null) {
            listOf(dir.absolutePath to dir)
        } else {
            val list = mutableListOf(vol.label to vol.dir)
            var cur = vol.dir
            dir.absolutePath.removePrefix(vol.dir.absolutePath).trim('/')
                .split('/').filter { it.isNotEmpty() }
                .forEach { seg ->
                    cur = File(cur, seg)
                    list.add(seg to cur)
                }
            list
        }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(dir) {
        snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        crumbs.forEachIndexed { i, (label, f) ->
            if (i > 0) {
                Text("›", Modifier.padding(horizontal = 2.dp), color = MaterialTheme.colorScheme.outline)
            }
            val last = i == crumbs.lastIndex
            Text(
                label,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onClick(f) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (last) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Tela Início: pastas escolhidas, favoritos e os armazenamentos do aparelho. */
@Composable
internal fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
internal fun HintText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun FolderContent(
    state: ExplorerState,
    sort: FileSort,
    openedAt: Map<String, Long>,
    onClick: (Entry) -> Unit,
    onLong: (Entry) -> Unit,
    onShowExcluded: () -> Unit,
) {
    val tokens = remember(state.folderFilter) {
        Fs.norm(state.folderFilter.orEmpty()).split(' ', '\t').filter { it.isNotBlank() }
    }
    val free = if (sort == FileSort.FREE) Order.freePositions(Order.dirKey(state.dir)) else null
    val entries = remember(state.entries, tokens, sort, openedAt, free) {
        val all = sortFolder(state.dir, state.entries, sort, openedAt)
        if (tokens.isEmpty()) all else all.filter { e -> Fs.norm(e.name).let { k -> tokens.all { k.contains(it) } } }
    }
    androidx.compose.runtime.SideEffect { state.visible = entries }
    val hidden = remember(state.dir, Excluded.set) { Excluded.countIn(state.dir) }
    Column(Modifier.fillMaxSize()) {
        if (hidden > 0) {
            Text(
                "$hidden ${if (hidden == 1) "item desta pasta está" else "itens desta pasta estão"} fora do app • ver",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().clickable { onShowExcluded() }.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            FolderEntries(state, entries, tokens, onClick, onLong)
        }
    }
}

@Composable
private fun FolderEntries(
    state: ExplorerState,
    entries: List<Entry>,
    tokens: List<String>,
    onClick: (Entry) -> Unit,
    onLong: (Entry) -> Unit,
) {
    if (entries.isEmpty() && !state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                if (tokens.isEmpty()) "Pasta vazia" else "Nada nesta pasta com \"${state.folderFilter?.trim()}\"",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val key = state.dir.absolutePath
    if (state.grid) {
        val gs = remember(key) { LazyGridState(state.scrollMem[key] ?: 0) }
        DisposableEffect(gs) { onDispose { state.scrollMem[key] = gs.firstVisibleItemIndex } }
        LaunchedEffect(entries, state.pendingFocus) {
            val target = state.pendingFocus ?: return@LaunchedEffect
            val i = entries.indexOfFirst { it.path == target }
            if (i >= 0) {
                gs.scrollToItem(i)
                state.pendingFocus = null
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(GridMin[state.thumbSize].dp),
            state = gs,
            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = SearchSpace),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(entries.size, key = { entries[it].path }) { i ->
                val e = entries[i]
                GridItem(
                    e = e,
                    selected = state.isSel(e.path),
                    fav = state.isFav(e.path),
                    subtitle = null,
                    dim = false,
                    onClick = { onClick(e) },
                    onLong = { onLong(e) },
                    pinnedMark = e.kind == Kind.DIR && state.isPinned(e.path),
                    thumbPx = GridPx[state.thumbSize],
                )
            }
        }
    } else {
        val ls = remember(key) { LazyListState(state.scrollMem[key] ?: 0) }
        DisposableEffect(ls) { onDispose { state.scrollMem[key] = ls.firstVisibleItemIndex } }
        LaunchedEffect(entries, state.pendingFocus) {
            val target = state.pendingFocus ?: return@LaunchedEffect
            val i = entries.indexOfFirst { it.path == target }
            if (i >= 0) {
                ls.scrollToItem(i)
                state.pendingFocus = null
            }
        }
        if (state.viewMode == 2) {
            LazyVerticalGrid(columns = GridCells.Adaptive(ColumnWidth), contentPadding = PaddingValues(bottom = SearchSpace), modifier = Modifier.fillMaxSize()) {
                items(entries.size, key = { entries[it].path }) { i ->
                    val e = entries[i]
                    ListItemRow(e, null, state.isSel(e.path), state.isFav(e.path), { onClick(e) }, { onLong(e) }, state.thumbSize, highlight = tokens)
                }
            }
        } else {
            LazyColumn(state = ls, contentPadding = PaddingValues(bottom = SearchSpace), modifier = Modifier.fillMaxSize()) {
                items(entries, key = { it.path }) { e ->
                    ListItemRow(e, null, state.isSel(e.path), state.isFav(e.path), { onClick(e) }, { onLong(e) }, state.thumbSize, highlight = tokens)
                }
            }
        }
    }
}

/** Campo do filtro da pasta: filtra só o que já está na tela (não busca em outras pastas). */
@Composable
private fun FolderFilterField(state: ExplorerState) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    androidx.compose.material3.OutlinedTextField(
        value = state.folderFilter.orEmpty(),
        onValueChange = { state.folderFilter = it },
        singleLine = true,
        placeholder = { Text("Filtrar o que está nesta pasta…") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            IconButton(onClick = { state.folderFilter = null }) { Icon(Icons.Filled.Clear, "Fechar filtro") }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus),
    )
}

@Composable
private fun ResultsList(state: ExplorerState, lib: Library, onClick: (Entry) -> Unit, onLong: (Entry) -> Unit) {
    if (state.query.isBlank()) {
        RecentSearches(state)
        return
    }
    val tokens = remember(state.query) { Fs.norm(state.query).split(' ', '\t').filter { it.isNotBlank() } }
    val tokens2 = remember(state.query2) { Fs.norm(state.query2).split(' ', '\t').filter { it.isNotBlank() } }
    fun refine(l: List<Entry>): List<Entry> = if (tokens2.isEmpty()) l else l.filter { e ->
        val k = Fs.norm(state.shortFolder(e.file) + " " + e.name + " " + Album.searchText(e.path))
        tokens2.all { if (state.searchWhole) SearchIndex.hasWord(k, it) else k.contains(it) }
    }
    val list = remember(state.results, tokens2, state.searchWhole) { refine(state.results) }
    // Palavra inteira primeiro; as que só contêm a palavra dentro de outra vêm no fim, se pedir.
    val tail = remember(state.resultsPart, state.showPart, tokens2, state.searchWhole) {
        if (state.showPart && state.searchWhole) refine(state.resultsPart) else emptyList()
    }
    // Setlists pelo nome ou pela pasta. Fora quando se está escolhendo arquivos (trocar uma música, seleção).
    val sets = remember(lib.setlists, state.query, tokens2, state.searchWhole) {
        SearchIndex.setlists(lib.setlists, state.query + " " + state.query2, state.searchWhole)
    }.takeIf { state.replacing == null && state.selection.isEmpty() }.orEmpty()
    var allSets by remember(state.query) { mutableStateOf(false) }
    val inSets = LocalInSets.current?.let { InSets(it.map, rows = true, it.show) }
    androidx.compose.runtime.CompositionLocalProvider(LocalInSets provides inSets) { EntryRows(
        state = state,
        list = list,
        top = if (sets.isEmpty()) null else ({
            fun full(key: String, c: @Composable () -> Unit) = item(span = { GridItemSpan(maxLineSpan) }, key = key) { c() }
            full("s:") { SectionHeader("Setlists (${sets.size})") }
            (if (allSets || sets.size <= SetsShown + 1) sets else sets.take(SetsShown)).forEach { sl ->
                full("s:" + sl.id) {
                    SetlistResult(sl, tokens + tokens2) {
                        state.rememberSearch(state.query)
                        state.closeSearch()
                        state.openSet(sl.id)
                    }
                }
            }
            if (!allSets && sets.size > SetsShown + 1) full("s:mais") {
                androidx.compose.material3.TextButton(onClick = { allSets = true }) { Text("▸ Mais ${sets.size - SetsShown} setlists") }
            }
            if (list.isNotEmpty()) full("s:musicas") { SectionHeader("Partituras e pastas (${list.size})") }
        }),
        sub = { e ->
            val h = state.textHits[e.path]
            if (h != null) "p. ${h.page + 1}" + (if (h.more > 0) " e mais ${h.more}" else "") + (if (h.line.isNotEmpty()) ": \"${h.line}\"" else "") + " • " + state.shortFolder(e.file)
            else listOfNotNull(Album.of(e.path), state.shortFolder(e.file)).joinToString(" • ")
        },
        title = { it.title },
        highlight = tokens + tokens2,
        onClick = onClick,
        onLong = onLong,
        tail = tail,
        tailLabel = "Dentro de outra palavra",
        more = "No texto das páginas" to remember(state.textEntries, state.textHits, tokens2, tail) {
            val shown = tail.mapTo(HashSet()) { it.path }
            state.textEntries.filter { e ->
                e.path !in shown && (tokens2.isEmpty() || Fs.norm(state.shortFolder(e.file) + " " + e.name + " " + state.textHits[e.path]?.line.orEmpty()).let { k -> tokens2.all { k.contains(it) } })
            }
        },
    ) }
}

private const val SetsShown = 5

/** Um setlist no resultado da busca: nome, quantas músicas e em que pasta está. */
@Composable
internal fun SetlistResult(sl: Setlist, tokens: List<String>, onClick: () -> Unit) {
    val bg = MaterialTheme.colorScheme.tertiaryContainer
    val fg = MaterialTheme.colorScheme.onTertiaryContainer
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_setlist), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(highlighted(sl.name, tokens, bg, fg), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                highlighted("${sl.items.size} música${if (sl.items.size == 1) "" else "s"}" + (sl.folder?.let { " • $it" } ?: ""), tokens, bg, fg),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Lista de buscas recentes (aparece com o campo de busca vazio). */
@Composable
private fun RecentSearches(state: ExplorerState) {
    if (state.recents.isEmpty()) {
        HintText("As buscas que você fizer aparecem aqui para repetir com um toque.")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Buscas recentes",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.TextButton(onClick = { state.clearRecents() }) { Text("Limpar") }
            }
        }
        items(state.recents, key = { it }) { q ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { state.query = q }
                    .padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.outline)
                Text(q, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp).weight(1f))
                IconButton(onClick = { state.forgetSearch(q) }) {
                    Icon(Icons.Filled.Clear, "Remover das recentes", tint = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

/** Destaca no texto as palavras buscadas, ignorando acentos e maiúsculas. */
internal fun highlighted(text: String, tokens: List<String>, bg: Color, fg: Color): androidx.compose.ui.text.AnnotatedString {
    if (tokens.isEmpty()) return androidx.compose.ui.text.AnnotatedString(text)
    // Texto normalizado + mapa de cada posição normalizada para a posição original.
    val sb = StringBuilder()
    val map = ArrayList<Int>()
    text.forEachIndexed { i, c ->
        val n = Fs.norm(c.toString())
        for (ch in n) {
            sb.append(ch)
            map.add(i)
        }
    }
    val norm = sb.toString()
    val marks = BooleanArray(text.length)
    for (t in tokens) {
        var from = 0
        while (true) {
            val k = norm.indexOf(t, from)
            if (k < 0) break
            for (j in k until k + t.length) marks[map[j]] = true
            from = k + 1
        }
    }
    val style = androidx.compose.ui.text.SpanStyle(
        background = bg, color = fg, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
    )
    return androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        var i = 0
        while (i < text.length) {
            if (marks[i]) {
                var j = i
                while (j < text.length && marks[j]) j++
                addStyle(style, i, j)
                i = j
            } else {
                i++
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GridItem(
    e: Entry,
    selected: Boolean,
    fav: Boolean,
    subtitle: String?,
    dim: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
    label: String = e.title,
    icon: Int? = null,
    pinnedMark: Boolean = false,
    thumbPx: Int = 320,
    checked: Boolean? = null,
) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Column(
        Modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(6.dp)
            .alpha(if (dim) 0.4f else 1f),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val sel = LocalSelection.current
            val stars = if (icon == null && e.kind != Kind.DIR) Ratings.of(e.path) else 0
            if (icon != null) {
                Icon(painterResource(icon), null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            } else {
                KindVisual(e, thumbPx, Modifier.fillMaxSize(), iconSize = 56)
            }
            if (fav) {
                Icon(
                    Icons.Filled.Star, "Favorito",
                    Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp),
                    tint = FavColor,
                )
            }
            if (pinnedMark) {
                Icon(
                    Icons.Filled.Home, "No Início",
                    Modifier.align(Alignment.TopStart).padding(4.dp).size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            if (stars > 0) {
                Text(
                    "★".repeat(stars),
                    color = FavColor,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 4.dp),
                )
            }
            if (icon == null && e.kind != Kind.DIR && Played.key(e.path) in LocalPlayedToday.current) {
                TodayBadge(Modifier.align(Alignment.BottomEnd).padding(4.dp))
            }
            if (checked != null) {
                androidx.compose.material3.Checkbox(
                    checked = checked,
                    onCheckedChange = { onClick() },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), RoundedCornerShape(6.dp)),
                )
            } else if (sel != null && icon == null) {
                androidx.compose.material3.Checkbox(
                    checked = e.path in sel,
                    onCheckedChange = { onClick() },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), RoundedCornerShape(6.dp)),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (dim) "$label (não encontrado)" else label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (LocalInSets.current?.rows == true) InSetsLine(e.path)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ListItemRow(
    e: Entry,
    subtitle: String?,
    selected: Boolean,
    fav: Boolean,
    onClick: () -> Unit,
    onLong: () -> Unit,
    size: Int = 1,
    title: String = e.title,
    highlight: List<String> = emptyList(),
    checked: Boolean? = null,
) {
    val today = e.kind != Kind.DIR && Played.key(e.path) in LocalPlayedToday.current
    val bg = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        today -> TodayGreen.copy(alpha = 0.10f)
        else -> Color.Transparent
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(bg)
            .then(
                if (today) {
                    Modifier.drawBehind {
                        val h = this.size.height
                        drawRect(TodayGreen, size = androidx.compose.ui.geometry.Size(5.dp.toPx(), h))
                    }
                } else Modifier
            )
            .combinedClickable(onClick = onClick, onLongClick = onLong)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val sel = LocalSelection.current
        if (checked != null) {
            androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = { onClick() })
        } else if (sel != null) {
            androidx.compose.material3.Checkbox(checked = e.path in sel, onCheckedChange = { onClick() })
        }
        Box(
            Modifier
                .size(width = ListW[size].dp, height = (ListW[size] * 1.32f).dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            KindVisual(e, ListPx[size], Modifier.fillMaxSize(), iconSize = 26)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val hl = MaterialTheme.colorScheme.tertiaryContainer
            val hlText = MaterialTheme.colorScheme.onTertiaryContainer
            Text(
                highlighted(title, highlight, hl, hlText),
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val meta = subtitle ?: if (e.kind == Kind.DIR) "Pasta" else "${Fs.humanSize(e.size)} • ${Fs.humanDate(e.modified)}"
            Text(
                highlighted(meta, highlight, hl, hlText),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (LocalInSets.current?.rows == true) InSetsLine(e.path)
        }
        // Coluna de classificação: toque numa estrela para dar a nota (tocar na mesma nota apaga).
        // Durante a seleção múltipla as estrelas só aparecem (o toque marca/desmarca o item).
        if (e.kind != Kind.DIR) {
            if (today) TodayBadge(Modifier.padding(start = 6.dp))
            // Já tocada no período escolhido (cruzeiro / últimos dias)?
            LocalPlayed.current[Played.key(e.path)]?.let { n ->
                Text(
                    "▶ $n×",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (n >= 3) androidx.compose.ui.graphics.Color(0xFFE65100) else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            ListStars(Ratings.of(e.path), enabled = sel == null && checked == null) { n -> Ratings.set(listOf(e.path), n) }
        }
        if (fav) {
            Icon(Icons.Filled.Star, "Favorito", Modifier.padding(start = 8.dp).size(20.dp), tint = FavColor)
        }
    }
}

/** Cinco estrelas pequenas na linha da lista, cada uma com área de toque própria. */
@Composable
private fun ListStars(value: Int, enabled: Boolean, onSet: (Int) -> Unit) {
    Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        (1..5).forEach { n ->
            val on = n <= value
            Box(
                Modifier
                    .size(width = 25.dp, height = 40.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .then(
                        if (enabled) {
                            Modifier
                                .semantics { contentDescription = if (n == 1) "1 estrela" else "$n estrelas" }
                                .clickable { onSet(if (n == value) 0 else n) }
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (on) "★" else "☆",
                    color = if (on) FavColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                    fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp),
                )
            }
        }
    }
}

/** Seleção múltipla em andamento (null = modo normal): mostra as caixinhas nos itens. */
internal val LocalSelection = androidx.compose.runtime.compositionLocalOf<Set<String>?> { null }

/** Cinco estrelas tocáveis. Tocar na mesma nota apaga a classificação. */
@Composable
internal fun StarsRow(value: Int, onSet: (Int) -> Unit, size: Int = 32) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        (1..5).forEach { n ->
            Text(
                if (n <= value) "★" else "☆",
                color = if (n <= value) FavColor else MaterialTheme.colorScheme.outline,
                fontSize = androidx.compose.ui.unit.TextUnit(size * 0.75f, androidx.compose.ui.unit.TextUnitType.Sp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSet(if (n == value) 0 else n) }
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

/** Miniatura para PDF/imagem, ícone para pasta e outros arquivos. */
@Composable
internal fun KindVisual(e: Entry, thumbW: Int, modifier: Modifier, iconSize: Int) {
    when (e.kind) {
        Kind.DIR -> Icon(
            painterResource(R.drawable.ic_folder), null,
            Modifier.size(iconSize.dp), tint = MaterialTheme.colorScheme.primary,
        )
        Kind.OTHER -> Icon(
            painterResource(R.drawable.ic_file), null,
            Modifier.size(iconSize.dp), tint = MaterialTheme.colorScheme.outline,
        )
        Kind.PDF, Kind.IMAGE -> {
            val ctx = LocalContext.current
            val marks = if (e.kind == Kind.PDF) PdfMarks.version[e.path] ?: 0 else 0
            val bmp by produceState(Thumbs.cached(e, thumbW), e.path, e.modified, marks) {
                val c = Thumbs.cached(e, thumbW)
                if (c != null) value = c else if (e.file.exists()) value = Thumbs.load(ctx, e, thumbW)
            }
            val b = bmp
            if (b != null) {
                Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Fit)
            } else {
                Text(
                    if (e.kind == Kind.PDF) "PDF" else "IMG",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

/**
 * Pré-visualização: a página ocupa o máximo de espaço.
 * Toque na esquerda/direita da página ou deslize para trocar de página; toque no meio abre o leitor.
 */
@Composable
fun PreviewPane(
    entry: Entry?,
    crop: Boolean,
    favorite: Boolean,
    onToggleFav: (Entry) -> Unit,
    onAddToSetlist: (Entry) -> Unit,
    onOpen: (Entry) -> Unit,
    onShowFolder: ((File) -> Unit)?,
) {
    if (entry == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "Toque num arquivo para pré-visualizar.\nToque de novo para abrir.\nSegure o dedo para mais opções.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val viewable = entry.kind == Kind.PDF || entry.kind == Kind.IMAGE
    // Abrir o PDF (ou listar as imagens da pasta) fora da linha do toque.
    val docState by produceState<Pair<Boolean, Doc?>>(false to null, entry.path) {
        val v0 = PdfMarks.version[entry.path]
        var d = if (viewable) withContext(Dispatchers.IO) { openDoc(entry.file) } else null
        value = true to d
        try {
            // Anotações de outro app no PDF: troca pela cópia com elas quando ficar pronta.
            androidx.compose.runtime.snapshotFlow { PdfMarks.version[entry.path] }
                .collect { v ->
                    if (v == null || v == v0 || !viewable) return@collect
                    val nd = withContext(Dispatchers.IO) { openDoc(entry.file) } ?: return@collect
                    val old = d
                    d = nd
                    value = true to nd
                    old?.close()
                }
        } finally {
            d?.close()
        }
    }
    val docLoaded = docState.first
    val doc = docState.second
    var page by remember(entry.path) { mutableIntStateOf(0) }
    var started by remember(entry.path) { mutableStateOf(false) }
    LaunchedEffect(doc) {
        doc?.let {
            if (!started) {
                page = OpenAt.page(entry.file)?.takeIf { p -> it.pageFiles == null && p < it.pageCount } ?: it.startPage
                started = true
            } else if (page >= it.pageCount) {
                page = 0
            }
        }
    }
    var zoom by remember(entry.path, page) { mutableFloatStateOf(1f) }
    var pan0 by remember(entry.path, page) { mutableStateOf(Offset.Zero) }
    val pages = doc?.pageCount ?: 0
    val pageNow by rememberUpdatedState(page)
    val pagesNow by rememberUpdatedState(pages)
    val openNow by rememberUpdatedState {
        val f = doc?.pageFiles?.getOrNull(page)
        onOpen(if (f != null && f != entry.file) Fs.entry(f) else entry)
    }
    fun go(d: Int) {
        val t = (pageNow + d).coerceIn(0, (pagesNow - 1).coerceAtLeast(0))
        page = t
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp)) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .pointerInput(entry.path) {
                    // Pinça para ampliar a página; com zoom, um dedo arrasta.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val fingers = ev.changes.count { it.pressed }
                            if (fingers >= 2 || zoom > 1.01f) {
                                val z = ev.calculateZoom()
                                val pan = ev.calculatePan()
                                val c = ev.calculateCentroid(useCurrent = true)
                                var ns = (zoom * z).coerceIn(1f, 5f)
                                val center = Offset(size.width / 2f, size.height / 2f)
                                var t = pan0
                                if (c != Offset.Unspecified) {
                                    val g = c - center
                                    t = g - (g - t) * (ns / zoom)
                                }
                                t += pan
                                if (ns < 1.02f) {
                                    ns = 1f
                                    t = Offset.Zero
                                }
                                val mx = (ns - 1f) * size.width / 2f
                                val my = (ns - 1f) * size.height / 2f
                                pan0 = Offset(t.x.coerceIn(-mx, mx), t.y.coerceIn(-my, my))
                                zoom = ns
                                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                }
                .pointerInput(entry.path) {
                    detectTapGestures { p ->
                        val x = p.x / size.width
                        when {
                            zoom > 1.01f -> { zoom = 1f; pan0 = Offset.Zero }
                            x < 0.25f && pagesNow > 1 -> go(-1)
                            x > 0.75f && pagesNow > 1 -> go(1)
                            else -> openNow()
                        }
                    }
                }
                .pointerInput(entry.path) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (zoom <= 1.01f && abs(total) > 60f) go(if (total < 0) 1 else -1)
                        },
                    ) { change, amount ->
                        change.consume()
                        total += amount
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            when {
                doc != null -> {
                    val ctxP = LocalContext.current
                    val bmp by produceState<Bitmap?>(null, doc, page, w, h, crop) {
                        // Ajustes de imagem e recorte manual salvos para esta partitura (ou desta imagem da pasta).
                        val src = doc.pageFiles?.getOrNull(page)?.absolutePath ?: entry.path
                        val pg = if (doc.pageFiles != null) 0 else page
                        val nt = withContext(Dispatchers.IO) { AnnStore.load(ctxP, src) }
                        value = doc.render(page, (w * 1.5f).toInt(), (h * 1.5f).toInt(), crop, nt.look ?: Look(), nt.cropFor(pg))
                    }
                    val b = bmp
                    if (b != null) {
                        Image(
                            b.asImageBitmap(), null,
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan0.x
                                translationY = pan0.y
                            },
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
                viewable && !docLoaded -> CircularProgressIndicator()
                viewable -> Text("Não foi possível abrir este arquivo")
                else -> Icon(
                    painterResource(R.drawable.ic_file), null,
                    Modifier.size(72.dp), tint = MaterialTheme.colorScheme.outline,
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val oneRow = maxWidth >= 560.dp
            val pager: @Composable () -> Unit = {
                if (pages > 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            enabled = page > 0,
                            onClick = { go(-1) },
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Página anterior", Modifier.size(36.dp))
                        }
                        Text(
                            "${page + 1} / $pages",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                        FilledTonalIconButton(
                            enabled = page < pages - 1,
                            onClick = { go(1) },
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próxima página", Modifier.size(36.dp))
                        }
                    }
                }
            }
            val info: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    val shownTitle = doc?.pageFiles?.getOrNull(page)?.nameWithoutExtension ?: entry.title
                    Text(shownTitle, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val kindLabel = when (entry.kind) {
                        Kind.PDF -> "$pages ${if (pages == 1) "pág." else "págs."}"
                        Kind.IMAGE -> if (pages > 1) "imagem ${page + 1} de $pages da pasta" else "Imagem"
                        else -> entry.file.extension.uppercase().ifEmpty { "Arquivo" }
                    }
                    Text(
                        "${entry.file.parentFile?.name.orEmpty()} • $kindLabel • ${Fs.humanSize(entry.size)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    InSetsLine(entry.path)
                }
            }
            val actions: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StarsRow(Ratings.of(entry.path), { n -> Ratings.set(listOf(entry.path), n) }, size = 26)
                    if (favorite) {
                        FilledTonalIconButton(onClick = { onToggleFav(entry) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Star, "Remover dos favoritos", tint = FavColor)
                        }
                    } else {
                        OutlinedIconButton(onClick = { onToggleFav(entry) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Star, "Adicionar aos favoritos", tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                    OutlinedIconButton(onClick = { onAddToSetlist(entry) }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(R.drawable.ic_playlist_add), "Adicionar a setlist")
                    }
                    if (onShowFolder != null) {
                        OutlinedButton(onClick = { onShowFolder(entry.file) }) { Text("Pasta") }
                    }
                    Button(onClick = { openNow() }) {
                        Text(if (viewable) "Abrir" else "Abrir com…")
                    }
                }
            }
            if (oneRow) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    pager()
                    Spacer(Modifier.width(12.dp))
                    info(Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    actions()
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { pager() }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        info(Modifier.weight(1f))
                        actions()
                    }
                }
            }
        }
    }
}

/** Barra do modo "escolher pasta": entre na pasta desejada e toque em Adicionar. */
@Composable
private fun PickFolderBar(state: ExplorerState, volumes: List<Volume>, onAdd: () -> Unit, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                if (state.pickingLibrary) "Entre na pasta que quer na biblioteca (busca) e toque em Adicionar."
                else "Entre na pasta que quer no Início e toque em Adicionar.",
                style = MaterialTheme.typography.labelMedium,
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                volumes.forEach { v ->
                    androidx.compose.material3.TextButton(onClick = { state.navigate(v.dir) }) { Text(v.label) }
                }
            }
            ButtonRow(Modifier.fillMaxWidth()) {
                androidx.compose.material3.TextButton(onClick = onCancel) { Text("Cancelar") }
                Button(onClick = onAdd) {
                    Text("Adicionar \"${state.dir.name}\"", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Pinça na lista/grade: abrir os dedos aumenta as miniaturas, fechar diminui. Um dedo continua rolando. */
private fun Modifier.pinchSteps(onStep: (Int) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var acc = 1f
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            if (ev.changes.count { it.pressed } >= 2) {
                acc *= ev.calculateZoom()
                if (acc > 1.35f) {
                    onStep(1)
                    acc = 1f
                } else if (acc < 0.74f) {
                    onStep(-1)
                    acc = 1f
                }
                ev.changes.forEach { it.consume() }
            }
        } while (ev.changes.any { it.pressed })
    }
}

/** Barra de título durante a seleção múltipla. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    state: ExplorerState,
    visible: List<Entry>,
    onOptions: () -> Unit,
    onDelete: () -> Unit,
    onExclude: () -> Unit,
    onPin: () -> Unit,
) {
    val onlyDirs = state.selection.isNotEmpty() && state.selection.all { File(it).isDirectory }
    Column {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = { state.selection = emptySet() }) { Icon(Icons.Filled.Clear, "Sair da seleção") }
            },
            title = { Text("${state.selection.size} selecionado(s)") },
        )
        // Botões numa faixa que rola: o que não apaga nada vem primeiro; apagar por último.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (visible.isNotEmpty()) {
                androidx.compose.material3.TextButton(onClick = {
                    state.selection = if (state.selection.size == visible.size) emptySet() else visible.map { it.path }.toSet()
                }) { Text("Todos") }
            }
            Button(onClick = onOptions) { Text("Opções") }
            if (onlyDirs) androidx.compose.material3.TextButton(onClick = onPin) { Text("+ Início") }
            androidx.compose.material3.TextButton(onClick = onExclude) { Text("Tirar do app") }
            androidx.compose.material3.TextButton(onClick = onDelete) {
                Text("Apagar (lixeira)", color = MaterialTheme.colorScheme.error)
            }
        }
        HorizontalDivider()
    }
}

/** Barra "escolha o arquivo": trocando uma música de setlist por outro arquivo. */
@Composable
private fun ReplaceBar(rp: ExplorerState.Replacing, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Toque no arquivo que vai substituir \"${rp.label}\" no setlist \"${rp.setlist}\". " +
                    "Busque ou navegue pelas pastas.",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(onClick = onCancel) { Text("Cancelar") }
        }
    }
}

/** Barra "colar aqui": aparece depois de Copiar/Mover, enquanto você escolhe a pasta de destino. */
@Composable
private fun PasteBar(clip: ExplorerState.Clip, canPaste: Boolean, here: String, onPaste: () -> Unit, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                "${if (clip.move) "Mover" else "Copiar"} ${clip.paths.size} ${if (clip.paths.size == 1) "item" else "itens"}: " +
                    "abra a pasta de destino e toque em Colar.",
                style = MaterialTheme.typography.labelMedium,
            )
            ButtonRow(Modifier.fillMaxWidth()) {
                androidx.compose.material3.TextButton(onClick = onCancel) { Text("Cancelar") }
                Button(enabled = canPaste, onClick = onPaste) {
                    Text("Colar em \"$here\"", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

internal val ColumnWidth get() = ViewSizes.columns[ViewSizes.column.coerceIn(0, ViewSizes.columns.lastIndex)].dp

/**
 * Lista de resultados (busca, navegação por artista…): uma coluna ou lado a lado,
 * opcionalmente separada em "Memória interna" e "Cartão".
 */
@Composable
internal fun EntryRows(
    state: ExplorerState,
    list: List<Entry>,
    sub: (Entry) -> String?,
    title: (Entry) -> String,
    highlight: List<String>,
    onClick: (Entry) -> Unit,
    onLong: (Entry) -> Unit,
    tail: List<Entry> = emptyList(),
    tailLabel: String = "",
    more: Pair<String, List<Entry>>? = null,
    top: (androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val vols = remember { Fs.volumes(ctx) }
    androidx.compose.runtime.SideEffect { state.visible = list + tail + more?.second.orEmpty() }
    val groups: List<Pair<String?, List<Entry>>> = remember(list, tail, more, state.groupByVolume, state.groupByFolder) {
        groupEntries(state, list, vols) +
            // Menos relevantes, sempre depois de todos os outros (ex.: palavra dentro de outra palavra).
            (if (tail.isEmpty()) emptyList() else groupEntries(state, tail, vols).map { (l, items) ->
                (if (l == null) tailLabel else "$tailLabel — $l") to items
            }) +
            if (more == null || more.second.isEmpty()) emptyList() else listOf<Pair<String?, List<Entry>>>(more)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.FilterChip(
                selected = state.groupByFolder,
                onClick = { state.toggleGroupByFolder() },
                label = { Text("Agrupar por pasta") },
            )
            if (vols.size > 1 || state.groupByVolume) {
                androidx.compose.material3.FilterChip(
                    selected = state.groupByVolume,
                    onClick = { state.toggleGroupByVolume() },
                    label = { Text("Separar por local (memória / cartão)") },
                )
            }
        }
        LazyVerticalGrid(
            columns = when (state.viewMode) {
                0 -> GridCells.Adaptive(GridMin[state.thumbSize].dp)
                2 -> GridCells.Adaptive(ColumnWidth)
                else -> GridCells.Fixed(1)
            },
            contentPadding = (if (state.viewMode == 0) 6.dp else 0.dp).let { PaddingValues(start = it, end = it, top = it, bottom = SearchSpace) },
            modifier = Modifier.fillMaxSize(),
        ) {
            top?.invoke(this)
            groups.forEach { (label, items) ->
                if (label != null) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "h:$label") {
                        SectionHeader("$label (${items.size})")
                    }
                }
                items(items.size, key = { (label ?: "") + "|" + items[it].path }) { i ->
                    val e = items[i]
                    if (state.viewMode == 0) {
                        GridItem(
                            e = e,
                            selected = state.isSel(e.path),
                            fav = state.isFav(e.path),
                            subtitle = sub(e),
                            dim = false,
                            onClick = { onClick(e) },
                            onLong = { onLong(e) },
                            label = title(e),
                            thumbPx = GridPx[state.thumbSize],
                        )
                    } else {
                        ListItemRow(
                            e, sub(e), state.isSel(e.path), state.isFav(e.path),
                            { onClick(e) }, { onLong(e) }, state.thumbSize,
                            title = title(e),
                            highlight = highlight,
                        )
                    }
                }
            }
        }
    }
}

/** Agrupa por local (memória/cartão) e por pasta, conforme as opções da busca. */
private fun groupEntries(state: ExplorerState, list: List<Entry>, vols: List<Volume>): List<Pair<String?, List<Entry>>> {
    val byVol: List<Pair<String?, List<Entry>>> = if (!state.groupByVolume) {
        listOf(null to list)
    } else {
        val m = list.groupBy { Fs.volumeOf(it.file, vols) }
        vols.mapNotNull { v -> m[v]?.let { v.label to it } } +
            listOfNotNull(m[null]?.let { "Outros locais" to it })
    }
    return if (!state.groupByFolder) {
        byVol
    } else {
        // Dentro de cada local, um grupo por pasta (ex.: "Partituras › Casamentos").
        byVol.flatMap { (vol, items) ->
            items.groupBy { it.file.parent.orEmpty() }
                .map { (_, inFolder) ->
                    val folder = state.shortFolder(inFolder.first().file)
                    (if (vol != null) "$vol • $folder" else folder) to inFolder
                }
                .sortedWith(Comparator { a, b -> NaturalOrder.compare(a.first, b.first) })
        }
    }
}

/** Opções para vários arquivos selecionados. */
@Composable
private fun BulkDialog(
    count: Int,
    onDismiss: () -> Unit,
    onAddToSetlist: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onFav: () -> Unit,
    onStars: (Int) -> Unit,
    onPrepare: () -> Unit,
    onDelete: () -> Unit,
    onMerge: () -> Unit,
    onExclude: () -> Unit,
) {
    var stars by remember { mutableIntStateOf(0) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            val scroll = rememberScrollState()
            Column(Modifier.padding(vertical = 8.dp).fillMaxWidth().scrollBar(scroll).verticalScroll(scroll)) {
                Text(
                    "$count selecionados",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Dar estrelas a todos", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    StarsRow(stars, { n -> stars = n; onStars(n) })
                }
                ActionRow("Adicionar a setlist…") { onAddToSetlist() }
                ActionRow("Juntar em um PDF…") { onMerge() }
                ActionRow("Mover para…") { onMove() }
                ActionRow("Copiar para…") { onCopy() }
                ActionRow("Adicionar aos favoritos") { onFav() }
                ActionRow("Gravar ajustes de imagem no arquivo (modo legível)…") { onPrepare() }
                Text(
                    "Excluir",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().clickable { onDelete() }.padding(horizontal = 20.dp, vertical = 14.dp),
                )
                HorizontalDivider()
                ActionRow("Tirar do app (não apaga do aparelho)") { onExclude() }
            }
        }
    }
}

/** Arquivos com N estrelas (uma "lista" automática). */
@Composable
private fun RatingContent(state: ExplorerState, n: Int, onClick: (Entry) -> Unit, onLong: (Entry) -> Unit) {
    val paths = Ratings.map.filter { it.value == n && !Excluded.has(it.key) }.keys
    val list by produceState(emptyList<Entry>(), paths) {
        value = withContext(Dispatchers.IO) {
            paths.map { File(it) }.filter { it.exists() }.map { Fs.entry(it) }
                .sortedWith(Comparator { a, b -> NaturalOrder.compare(a.name, b.name) })
        }
    }
    EntryRows(
        state = state,
        list = list,
        sub = { state.shortFolder(it.file) },
        title = { it.title },
        highlight = emptyList(),
        onClick = onClick,
        onLong = onLong,
    )
}
