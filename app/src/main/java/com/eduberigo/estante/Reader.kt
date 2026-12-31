package com.eduberigo.estante

import android.graphics.Bitmap
import android.graphics.RectF
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Animações da virada com duração normal, ignorando a escala de animação do sistema. */
private object FullMotion : androidx.compose.ui.MotionDurationScale {
    override val scaleFactor: Float get() = 1f
}

private const val FlashAlpha = 0.38f

private val nextKeys = setOf(
    KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_NEXT,
)
private val prevKeys = setOf(
    KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP,
    KeyEvent.KEYCODE_MEDIA_PREVIOUS,
)

private val PenColors = listOf(0xFF000000, 0xFFD32F2F, 0xFF1565C0, 0xFF2E7D32).map { it.toInt() }
private val HlColors = listOf(0xFFFFEB3B, 0xFF76FF03, 0xFFFF4081, 0xFF40C4FF).map { it.toInt() }

/** Ferramentas de anotação. null = modo leitura. */
private enum class Tool(val label: String) {
    PEN("Caneta"), HL("Marca-texto"), CIRCLE("Círculo"), TEXT("Texto"), FINGER("Dedilhado"),
    ANCHOR("Âncora"), JUMP("Salto"), ERASER("Borracha"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    file: File,
    setlistName: String?,
    position: Pair<Int, Int>?,
    startAtEnd: Boolean,
    onNextSong: (() -> Unit)?,
    onPrevSong: ((atEnd: Boolean) -> Unit)?,
    nextTitle: String? = null,
    prevTitle: String? = null,
    onPlayed: (File, Int) -> Unit,
    lib: Library,
    autoCrop: Boolean,
    onAutoCrop: (Boolean) -> Unit,
    onClose: () -> Unit,
    onSearch: () -> Unit,
    onOpenSetlist: (String) -> Unit,
    /** Tocando um setlist: trocar esta música por outra versão (ou outra música). */
    onReplace: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val activity = ctx as MainActivity
    val searchButton = remember { Prefs(ctx).readerSearchButton }
    val backButton = remember { Prefs(ctx).readerBackButton }
    val addButton = remember { Prefs(ctx).readerAddButton }
    val nextSong by rememberUpdatedState(onNextSong)
    val prevSong by rememberUpdatedState(onPrevSong)
    val played by rememberUpdatedState(onPlayed)

    // "Recentes": tudo o que é aberto no leitor.
    LaunchedEffect(file) { lib.recordOpen(file.absolutePath) }

    // Conta como "tocada" se a partitura ficou aberta pelo menos 30 segundos.
    DisposableEffect(file) {
        val start = System.currentTimeMillis()
        onDispose {
            val secs = ((System.currentTimeMillis() - start) / 1000).toInt()
            if (secs >= 30) played(file, secs)
        }
    }
    var reloadKey by remember { mutableStateOf(0) }
    // Abre o arquivo fora da linha do toque (PDF grande ou pasta com muitas imagens não travam a tela).
    val docState by produceState<Pair<Boolean, Doc?>>(false to null, file, reloadKey) {
        val v0 = PdfMarks.version[file.absolutePath]
        var d = withContext(Dispatchers.IO) { openDoc(file) }
        value = true to d
        try {
            // PDF com anotações de outro app: quando a cópia com elas fica pronta, troca sem perder a página.
            androidx.compose.runtime.snapshotFlow { PdfMarks.version[file.absolutePath] }
                .collect { v ->
                    if (v == null || v == v0) return@collect
                    val nd = withContext(Dispatchers.IO) { openDoc(file) } ?: return@collect
                    val old = d
                    d = nd
                    value = true to nd
                    old?.close()
                }
        } finally {
            d?.close()
        }
    }
    val doc = docState.second

    // Tela cheia (opcional) e tela sempre ligada enquanto lê.
    // Padrão: some só a barra de cima. A barra de navegação fica, porque com ela escondida os gestos de
    // borda (voltar, One Hand Operation+) podem não chegar ao app.
    val fsMode = remember { Prefs(ctx).readerFullscreenMode }
    DisposableEffect(Unit) {
        val window = activity.window
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        if (fsMode != 0) {
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(if (fsMode == 2) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.statusBars())
        }
        KeyLog.note("leitor aberto (tela cheia: ${listOf("desligada", "só barra de cima", "total")[fsMode.coerceIn(0, 2)]})")
        onDispose {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    if (!docState.first) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.DarkGray)
        }
        return
    }
    if (doc == null) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Não foi possível abrir este arquivo.", color = Color.White)
            Text(file.name, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onClose) { Text("Voltar") }
        }
        return
    }

    val count = doc.pageCount.coerceAtLeast(1)
    val openPage = remember(file) { OpenAt.page(file).takeIf { doc.pageFiles == null } }
    val find = remember(file) { FindInDoc(ctx, file, doc.pageFiles, OpenAt.words(file).orEmpty()) }
    LaunchedEffect(find, find.query) { find.run(count) }
    val pager = rememberPagerState(
        initialPage = if (startAtEnd) count - 1 else (openPage ?: doc.startPage).coerceIn(0, count - 1),
        pageCount = { count },
    )
    val scope = rememberCoroutineScope()
    var showBars by remember { mutableStateOf(false) }
    var savePdf by remember { mutableStateOf(false) }
    val imageFiles = doc.pageFiles
    // Em quais setlists esta partitura está. Páginas em imagem: vale qualquer página ou a pasta delas.
    var setsOpen by remember { mutableStateOf(false) }
    // Adicionar a setlist sem sair da partitura (a página em imagem que está na tela, ou o arquivo).
    var addPath by remember { mutableStateOf<String?>(null) }
    var added by remember { mutableStateOf<JustAdded?>(null) }
    LaunchedEffect(added) { if (added != null) { kotlinx.coroutines.delay(10_000); added = null } }
    val inSets = remember(lib.setlists, imageFiles) {
        val paths = HashSet<String>().apply { add(file.absolutePath); imageFiles?.let { l -> l.mapTo(this) { it.absolutePath }; file.parent?.let(::add) } }
        lib.setlists.filter { s -> s.items.any { it.path in paths } }.sortedWith { a, b -> NaturalOrder.compare(a.name, b.name) }
    }

    // ---------- anotações ----------
    fun openAdd() { addPath = imageFiles?.getOrNull(pager.currentPage)?.absolutePath ?: file.absolutePath }

    /** Para cada página do leitor: em que arquivo e em que página desse arquivo ficam as anotações. */
    fun keyOf(i: Int): Pair<String, Int> =
        if (imageFiles != null) (imageFiles.getOrNull(i)?.absolutePath ?: file.absolutePath) to 0 else file.absolutePath to i

    val notes = remember(file) { mutableStateMapOf<String, FileNotes>() }
    val undo = remember(file) { mutableStateListOf<Pair<String, FileNotes>>() }
    LaunchedEffect(file, reloadKey) {
        val paths = imageFiles?.map { it.absolutePath } ?: listOf(file.absolutePath)
        val loaded = withContext(Dispatchers.IO) { paths.associateWith { AnnStore.load(ctx, it) } }
        notes.putAll(loaded)
    }

    fun update(path: String, f: (FileNotes) -> FileNotes) {
        val old = notes[path] ?: FileNotes()
        val new = f(old)
        undo.add(path to old)
        if (undo.size > 60) undo.removeAt(0)
        notes[path] = new
        scope.launch(Dispatchers.IO) { AnnStore.save(ctx, path, new) }
    }

    /** Âncoras de todo o documento, com a página do leitor onde estão. */
    val anchors: List<Pair<Int, Anchor>> = if (imageFiles != null) {
        imageFiles.flatMapIndexed { j, f -> notes[f.absolutePath]?.anchors.orEmpty().map { j to it } }
    } else {
        notes[file.absolutePath]?.anchors.orEmpty().map { it.page to it }
    }.sortedWith(compareBy({ it.first }, { it.second.y }))

    var tool by remember { mutableStateOf<Tool?>(null) }
    var penColor by remember { mutableIntStateOf(PenColors[1]) }
    var hlColor by remember { mutableIntStateOf(HlColors[0]) }
    var finger by remember { mutableIntStateOf(1) }
    var textSize by remember { mutableIntStateOf(1) }
    var pendingText by remember { mutableStateOf<Triple<Int, Offset, String?>?>(null) }
    var pendingAnchor by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    var pendingJump by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    var anchorList by remember { mutableStateOf(false) }
    var cropEdit by remember { mutableStateOf(false) }
    var cropFiles by remember { mutableStateOf<Pair<List<File>, (File, Int) -> RectF?>?>(null) }
    val volumes = remember { Fs.volumes(ctx) }
    val metro = remember { Metronome() }
    DisposableEffect(Unit) { onDispose { metro.stop() } }
    var metroPanel by remember { mutableStateOf(false) }
    var imagePanel by remember { mutableStateOf(false) }
    var applyFile by remember { mutableStateOf<String?>(null) }

    // Animação da virada (0 sem, 1 deslizar, 2 piscar). Roda mesmo com as animações do sistema
    // desligadas ("Remover animações" da Samsung), porque foi pedida para este app.
    val pageAnim = remember { Prefs(ctx).pageAnim }
    // Escurecimento rápido por cima da página: "piscada" da virada e de quando a partitura abre.
    val flash = remember { Animatable(if (pageAnim != 0) FlashAlpha else 0f) }
    LaunchedEffect(Unit) {
        if (flash.value > 0f) withContext(FullMotion) { flash.animateTo(0f, tween(220)) }
    }
    // Destino da virada em andamento (para toques/pedal rápidos em sequência não se perderem).
    var aim by remember { mutableIntStateOf(-1) }
    var animJob by remember { mutableStateOf<Job?>(null) }

    fun animateTo(target: Int, jump: Boolean) {
        aim = target
        animJob?.cancel()
        animJob = scope.launch(FullMotion) {
            val t0 = System.nanoTime()
            val how = when {
                pageAnim == 0 -> "sem animação"
                pageAnim == 1 && !jump -> "deslizar"
                else -> "piscar"
            }
            try {
                when (how) {
                    "sem animação" -> pager.scrollToPage(target)
                    // Deslize curto e discreto, para perceber que a página trocou.
                    "deslizar" -> {
                        if (flash.value != 0f) flash.snapTo(0f)
                        pager.animateScrollToPage(target, animationSpec = tween(200))
                    }
                    else -> {
                        flash.animateTo(FlashAlpha, tween(60))
                        pager.scrollToPage(target)
                        flash.animateTo(0f, tween(170))
                    }
                }
                android.util.Log.i("Estante", "virada → página ${target + 1} ($how) em ${(System.nanoTime() - t0) / 1_000_000} ms")
            } finally {
                if (aim == target) aim = -1
            }
        }
    }

    fun goTo(page: Int) {
        val t = page.coerceIn(0, count - 1)
        if (t != pager.currentPage) animateTo(t, jump = true)
    }

    fun jumpTo(label: String) {
        val a = anchors.firstOrNull { it.second.label.equals(label, ignoreCase = true) }
        if (a != null) goTo(a.first)
    }

    // Virada rápida (pedal segurado): troca na hora, sem deslizar nem piscar.
    val turnFast: (Int) -> Unit = remember(pager, count) {
        { delta ->
            val base = if (aim >= 0 && animJob?.isActive == true) aim else pager.currentPage
            val target = (base + delta).coerceIn(0, count - 1)
            if (target != base) {
                aim = target
                animJob?.cancel()
                animJob = scope.launch {
                    try {
                        if (flash.value != 0f) flash.snapTo(0f)
                        pager.scrollToPage(target)
                        android.util.Log.i("Estante", "virada → página ${target + 1} (pedal segurado)")
                    } finally {
                        if (aim == target) aim = -1
                    }
                }
            }
        }
    }

    val turn: (Int) -> Unit = remember(pager, count) {
        { delta ->
            val base = if (aim >= 0 && animJob?.isActive == true) aim else pager.currentPage
            // O pedal e os toques nunca passam para outra música: param na primeira/última página
            // (segurar o pedal leva até lá sem pular de música). A troca de música é sempre manual.
            val target = (base + delta).coerceIn(0, count - 1)
            if (target != base) animateTo(target, jump = false)
        }
    }

    DisposableEffect(turn) {
        // Foco num receptor de teclas invisível: a primeira pisada do pedal não se perde.
        activity.window.decorView.post { activity.focusKeyCatcher(true) }
        activity.keyHandler = { code, down, repeat ->
            // Pedal segurado = seta do teclado segurada: vira página atrás de página (sem animação, para
            // correr rápido por songbooks longos) até o fim do arquivo. Nunca passa para outra música.
            when (code) {
                in nextKeys -> { if (down) { if (repeat) turnFast(1) else turn(1) }; true }
                in prevKeys -> { if (down) { if (repeat) turnFast(-1) else turn(-1) }; true }
                else -> false
            }
        }
        onDispose {
            activity.keyHandler = null
            activity.focusKeyCatcher(false)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            userScrollEnabled = tool == null,
            // Um deslize curto (18% da tela) já vira a página.
            flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                state = pager,
                snapPositionalThreshold = 0.18f,
            ),
            key = { it },
        ) { index ->
            val (path, pg) = keyOf(index)
            val n = notes[path]
            PageView(
                doc = doc,
                index = index,
                crop = autoCrop,
                look = n?.look ?: Look(),
                manual = n?.cropFor(pg),
                anns = n?.pages?.get(pg).orEmpty(),
                marks = find.marks(index),
                anchors = n?.anchors.orEmpty().filter { it.page == pg },
                jumps = n?.jumps.orEmpty().filter { it.page == pg },
                tool = tool,
                drawColor = if (tool == Tool.HL) hlColor else penColor,
                onTap = { frac ->
                    when {
                        frac < 0.3f -> turn(-1)
                        frac > 0.7f -> turn(1)
                        else -> showBars = !showBars
                    }
                },
                onJump = { jumpTo(it) },
                onCommit = { a -> update(path) { it.add(pg, a) } },
                onToolTap = { pt, view, map ->
                    when (tool) {
                        Tool.TEXT -> pendingText = Triple(index, pt, null)
                        Tool.FINGER -> update(path) {
                            it.add(pg, Ann("finger", penColor, FingerSizes[textSize], listOf(pt.x, pt.y), finger.toString()))
                        }
                        Tool.ANCHOR -> pendingAnchor = index to pt
                        Tool.JUMP -> pendingJump = index to pt
                        Tool.ERASER -> {
                            // Apaga tudo o que estiver sob o dedo: traços, marca-texto, círculos, textos, dedilhados, âncoras, saltos.
                            val cur = notes[path] ?: FileNotes()
                            val radius = 28f
                            val list = cur.pages[pg].orEmpty()
                            val keep = list.filter { AnnDraw.distance(map, it, view) > radius }
                            val tagNear = { x: Float, y: Float -> map.toView(x, y).let { hypot(it.x - view.x, it.y - view.y) } }
                            val ancKeep = cur.anchors.filter { it.page != pg || tagNear(it.x, it.y) > 55f }
                            val jmpKeep = cur.jumps.filter { it.page != pg || tagNear(it.x, it.y) > 55f }
                            if (keep.size != list.size || ancKeep.size != cur.anchors.size || jmpKeep.size != cur.jumps.size) {
                                update(path) { it.copy(pages = it.pages + (pg to keep), anchors = ancKeep, jumps = jmpKeep) }
                            }
                        }
                        else -> Unit
                    }
                },
            )
        }

        val clock by produceState(nowText()) {
            while (true) {
                value = nowText()
                kotlinx.coroutines.delay(1000L * (60 - java.util.Calendar.getInstance().get(java.util.Calendar.SECOND)).coerceAtLeast(1))
            }
        }

        // Piscada da virada (desenhada por cima da página; não pega toques).
        Box(Modifier.fillMaxSize().drawBehind { if (flash.value > 0f) drawRect(Color.Black, alpha = flash.value) })

        // Troca de música do setlist, só tocando: na última página aparece "Próxima", na primeira "Anterior".
        if (!showBars && tool == null && !cropEdit) {
            if (nextSong != null && pager.currentPage == count - 1) {
                SongJump("Próxima: ${nextTitle ?: ""} ›", Modifier.align(Alignment.BottomEnd)) { nextSong?.invoke() }
            }
            if (prevSong != null && pager.currentPage == 0) {
                SongJump("‹ Anterior: ${prevTitle ?: ""}", Modifier.align(Alignment.BottomStart)) { prevSong?.invoke(false) }
            }
        }

        // Atalhos para as âncoras (Intro, S, Coda…), discretos no canto de baixo.
        if (!showBars && tool == null && anchors.isNotEmpty()) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
                anchors.forEach { (pg, a) ->
                    Text(
                        a.label,
                        color = Color.White.copy(alpha = 0.95f),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(AnnDraw.AnchorColor.copy(alpha = if (pg == pager.currentPage) 0.75f else 0.5f))
                            .clickable { goTo(pg) }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
            }
        }

        if (showBars && tool == null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.8f))
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fechar", tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            imageFiles?.getOrNull(pager.currentPage)?.nameWithoutExtension ?: file.nameWithoutExtension,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (position != null) {
                            Text(
                                "${setlistName ?: "Setlist"} • música ${position.first + 1} de ${position.second}",
                                color = Color.LightGray,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }
                        // Classificação desta partitura, sempre à vista no topo.
                        val starPath = imageFiles?.getOrNull(pager.currentPage)?.absolutePath ?: file.absolutePath
                        StarsRow(Ratings.of(starPath), { n -> Ratings.set(listOf(starPath), n) }, size = 30)
                    }
                    if (position != null) {
                        IconButton(enabled = onPrevSong != null, onClick = { onPrevSong?.invoke(false) }) {
                            Text("⏮", color = if (onPrevSong != null) Color.White else Color.DarkGray, style = MaterialTheme.typography.titleLarge)
                        }
                        IconButton(enabled = onNextSong != null, onClick = { onNextSong?.invoke() }) {
                            Text("⏭", color = if (onNextSong != null) Color.White else Color.DarkGray, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    IconButton(onClick = onSearch, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Filled.Search, "Buscar outra música", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                    // Modo estudo: liga/desliga aqui mesmo (não conta como tocada).
                    androidx.compose.material3.FilterChip(
                        selected = Study.on,
                        onClick = { Study.set(ctx, !Study.on) },
                        label = { Text("Estudo", color = Color.White) },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(selectedContainerColor = StudyColor),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Text(clock, color = Color.White, modifier = Modifier.padding(horizontal = 8.dp))
                    Text(
                        "${pager.currentPage + 1} / $count",
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarButton("＋ Setlist", true) { openAdd() }
                    if (onReplace != null) BarButton("⇄ Substituir", true) { showBars = false; onReplace() }
                    BarButton("✎ Anotar", true) { tool = Tool.PEN; showBars = false }
                    BarButton("🔎 Buscar no texto", true) { find.asking = true }
                    BarButton("☰ Setlists (${inSets.size})", true) { setsOpen = true }
                    BarButton("⚓ Âncoras${if (anchors.isNotEmpty()) " (${anchors.size})" else ""}", true) { anchorList = true }
                    BarButton("◐ Imagem", true) { imagePanel = true; showBars = false }
                    BarButton("✂ Recortar", true) { cropEdit = true; showBars = false }
                    BarButton("♩ Metrônomo", true) {
                        val n = notes[file.absolutePath]
                        if (!metro.running.value) {
                            metro.bpm = n?.bpm ?: Meta.bpmOf(file.nameWithoutExtension) ?: metro.bpm
                            metro.beats = n?.beats ?: metro.beats
                        }
                        metroPanel = true
                        showBars = false
                    }
                    IconButton(onClick = { onAutoCrop(!autoCrop) }) {
                        Icon(
                            painterResource(R.drawable.ic_crop),
                            if (autoCrop) "Desligar recorte automático" else "Ligar recorte automático",
                            tint = if (autoCrop) Color(0xFF8AB4F8) else Color.Gray,
                        )
                    }
                    if (imageFiles != null) BarButton("Salvar PDF", true) { savePdf = true }
                }
            }
            if (count > 1) {
                var pos by remember(pager.currentPage) { mutableFloatStateOf(pager.currentPage.toFloat()) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color.Black.copy(alpha = 0.75f))
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                ) {
                    EasySlider(
                        value = pos,
                        range = 0f..(count - 1).toFloat(),
                        onChange = { pos = it },
                        onDone = { goTo(pos.roundToInt()) },
                    )
                }
            }
        }

        if (setsOpen) InSetsDialog(file.nameWithoutExtension, inSets, onOpenSetlist, onAdd = { openAdd() }) { setsOpen = false }
        addPath?.let { p -> QuickAddDialog(lib, p, onAdded = { added = it; showBars = false }) { addPath = null } }

        val t = tool
        if (t != null) {
            AnnotToolbar(
                tool = t,
                onTool = { tool = it },
                penColor = penColor,
                onPenColor = { penColor = it },
                hlColor = hlColor,
                onHlColor = { hlColor = it },
                finger = finger,
                onFinger = { finger = it },
                textSize = textSize,
                onTextSize = { textSize = it },
                canUndo = undo.isNotEmpty(),
                onUndo = {
                    val (p, old) = undo.removeAt(undo.lastIndex)
                    notes[p] = old
                    scope.launch(Dispatchers.IO) { AnnStore.save(ctx, p, old) }
                },
                page = "${pager.currentPage + 1}/$count",
                onPrevPage = { goTo(pager.currentPage - 1) },
                onNextPage = { goTo(pager.currentPage + 1) },
                onDone = { tool = null },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        MetroIndicator(metro, Modifier.align(Alignment.TopStart))

        if (imagePanel) {
            val (ipath, _) = keyOf(pager.currentPage)
            ImagePanel(
                look = notes[ipath]?.look ?: Look(),
                onLook = { lk ->
                    android.util.Log.i("Estante", "ajuste de imagem: $lk")
                    update(ipath) { it.copy(look = if (lk.isDefault) null else lk) }
                },
                onApplyFile = { applyFile = ipath },
                onClose = { imagePanel = false },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        applyFile?.let { p ->
            PrepareFilesDialog(listOf(p), volumes, lib, autoCrop, onRelink = { }) {
                applyFile = null
                notes.clear()
                reloadKey++
            }
        }

        if (metroPanel) {
            MetronomePanel(
                metro = metro,
                modifier = Modifier.align(Alignment.BottomCenter),
                onClose = {
                    metroPanel = false
                    val bpm = metro.bpm
                    val beats = metro.beats
                    update(file.absolutePath) { it.copy(bpm = bpm, beats = beats) }
                },
            )
        }

        if (cropEdit) {
            val cur = pager.currentPage
            val (cpath, cpg) = keyOf(cur)
            CropEditor(
                doc = doc,
                index = cur,
                initial = notes[cpath]?.cropFor(cpg),
                onCancel = { cropEdit = false },
            ) { rect, all, toFile ->
                cropEdit = false
                val targets: List<String> = if (imageFiles != null && all) imageFiles.map { it.absolutePath } else listOf(cpath)
                fun clearCrops(p: String) = update(p) { it.copy(crops = emptyMap()) }
                if (!toFile) {
                    targets.forEach { p ->
                        update(p) { nn ->
                            val key = if (imageFiles != null) 0 else if (all) -1 else cpg
                            val base = if (all) emptyMap() else nn.crops
                            nn.copy(crops = if (rect == null) base - key else base + (key to listOf(rect.left, rect.top, rect.right, rect.bottom)))
                        }
                    }
                } else if (rect != null) {
                    targets.forEach { clearCrops(it) }
                    val files = targets.map { File(it) }
                    val one = RectF(rect)
                    cropFiles = files to { f: File, i: Int ->
                        if (all || imageFiles != null) one else if (f.absolutePath == file.absolutePath && i == cpg) one else null
                    }
                }
            }
        }

        cropFiles?.let { (fs, rf) ->
            CropFileDialog(fs, rf, volumes, lib) { _ ->
                cropFiles = null
                notes.clear()
                reloadKey++
            }
        }

        if (savePdf && imageFiles != null) {
            SaveImagesPdfDialog(imageFiles, pager.currentPage, lib) { savePdf = false }
        }

        pendingText?.let { (idx, pt, _) ->
            TextInputDialog("Texto na partitura", "", onDismiss = { pendingText = null }) { txt ->
                val (path, pg) = keyOf(idx)
                update(path) { it.add(pg, Ann("text", penColor, TextSizes[textSize], listOf(pt.x, pt.y), txt)) }
                pendingText = null
            }
        }

        pendingAnchor?.let { (idx, pt) ->
            AnchorLabelDialog(
                existing = anchors.map { it.second.label },
                onDismiss = { pendingAnchor = null },
            ) { label ->
                val (path, pg) = keyOf(idx)
                // O mesmo rótulo só pode existir uma vez: a nova posição substitui a antiga.
                anchors.filter { it.second.label.equals(label, true) }.forEach { (p, a) ->
                    val (op, _) = keyOf(p)
                    update(op) { it.copy(anchors = it.anchors - a) }
                }
                update(path) { it.copy(anchors = it.anchors + Anchor(label, pg, pt.x, pt.y)) }
                pendingAnchor = null
            }
        }

        pendingJump?.let { (idx, pt) ->
            JumpTargetDialog(
                labels = anchors.map { it.second.label },
                onDismiss = { pendingJump = null },
            ) { target ->
                val (path, pg) = keyOf(idx)
                update(path) { it.copy(jumps = it.jumps + Jump(target, pg, pt.x, pt.y)) }
                pendingJump = null
            }
        }

        if (anchorList) {
            AlertDialog(
                onDismissRequest = { anchorList = false },
                title = { Text("Âncoras") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        if (anchors.isEmpty()) {
                            Text(
                                "Nenhuma âncora ainda. Em ✎ Anotar, use a ferramenta Âncora e toque no ponto da partitura " +
                                    "(Intro, S, Coda…). Depois, com a ferramenta Salto, toque no sinal \"To Coda\" e escolha o destino: " +
                                    "na hora de tocar, um toque no sinal leva direto até lá."
                            )
                        }
                        anchors.forEach { (pg, a) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { anchorList = false; goTo(pg) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(a.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text("página ${pg + 1}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { anchorList = false }) { Text("Fechar") } },
            )
        }

        if (find.asking) FindDialog(find, count, pager.currentPage) { p -> find.asking = false; showBars = false; goTo(p) }
        // O que está sendo procurado: pula de um lugar para o outro.
        if (find.query.isNotBlank() && !find.asking && tool == null && !cropEdit) {
            FindBar(find, pager.currentPage, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp)) { goTo(it) }
        }

        // Voltar e lupa discretos, sempre à mão (o gesto da borda às vezes não chega ao app).
        if ((backButton || searchButton || addButton) && !showBars && tool == null && !cropEdit) {
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (backButton) {
                    RoundReaderButton(48, 26, Icons.AutoMirrored.Filled.ArrowBack, "Voltar (leitor)") {
                        KeyLog.note("botão voltar do leitor"); onClose()
                    }
                }
                if (searchButton) RoundReaderButton(64, 38, Icons.Filled.Search, "Buscar outra música", onSearch)
                if (addButton) RoundReaderButton(64, 36, androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.ic_playlist_add), "Adicionar a setlist") { openAdd() }
            }
        }

        added?.let { a ->
            AddedBar(a, Modifier.align(Alignment.TopCenter).statusBarsPadding().displayCutoutPadding().padding(top = 84.dp, start = 12.dp, end = 12.dp)) {
                undoAdded(lib, a)
                added = null
            }
        }

        // Relógio sempre visível, por cima de tudo (anotação, painéis, recorte).
        // Com a barra de cima aberta, o relógio aparece dentro dela.
        if (!showBars || tool != null || cropEdit) {
            Text(
                (if (Study.on) "Estudo • " else "") + if (position != null) "${position.first + 1}/${position.second} • $clock" else clock,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(8.dp)
                    .background(if (Study.on) StudyColor else Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun BarButton(label: String, on: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(label, color = if (on) Color(0xFF8AB4F8) else Color.Gray)
    }
}

/** Barra de ferramentas de anotação, embaixo da tela. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnnotToolbar(
    tool: Tool,
    onTool: (Tool) -> Unit,
    penColor: Int,
    onPenColor: (Int) -> Unit,
    hlColor: Int,
    onHlColor: (Int) -> Unit,
    finger: Int,
    onFinger: (Int) -> Unit,
    textSize: Int,
    onTextSize: (Int) -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    page: String,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier,
) {
    Surface(
        modifier.fillMaxWidth().navigationBarsPadding(),
        color = Color(0xF0202124),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Tool.entries.forEach { t ->
                    val sel = t == tool
                    Text(
                        t.label,
                        color = if (sel) Color.Black else Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (sel) Color(0xFF8AB4F8) else Color(0xFF3C4043))
                            .clickable { onTool(t) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    when (tool) {
                        Tool.HL -> HlColors.forEach { c -> ColorDot(c, c == hlColor) { onHlColor(c) } }
                        Tool.ANCHOR -> Hint("Toque no ponto: Intro, S, Coda…")
                        Tool.JUMP -> Hint("Toque no sinal (ex.: To Coda) e escolha a âncora de destino")
                        Tool.ERASER -> Hint("Toque ou arraste o dedo sobre qualquer anotação para apagar")
                        else -> {
                            PenColors.forEach { c -> ColorDot(c, c == penColor) { onPenColor(c) } }
                            if (tool == Tool.FINGER) {
                                Spacer(Modifier.width(8.dp))
                                (1..5).forEach { n ->
                                    Text(
                                        n.toString(),
                                        color = if (n == finger) Color.Black else Color.White,
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier
                                            .padding(2.dp)
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(if (n == finger) Color(0xFF8AB4F8) else Color(0xFF3C4043))
                                            .clickable { onFinger(n) }
                                            .padding(top = 8.dp),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                            if (tool == Tool.TEXT || tool == Tool.FINGER) {
                                Spacer(Modifier.width(8.dp))
                                Text("Tamanho:", color = Color.LightGray, style = MaterialTheme.typography.labelMedium)
                                listOf("P", "M", "G", "GG").forEachIndexed { i, l ->
                                    Text(
                                        l,
                                        color = if (i == textSize) Color.Black else Color.White,
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier
                                            .padding(2.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (i == textSize) Color(0xFF8AB4F8) else Color(0xFF3C4043))
                                            .clickable { onTextSize(i) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            if (tool == Tool.TEXT) Hint("Toque onde o texto vai ficar")
                        }
                    }
                }
                TextButton(onClick = onPrevPage) { Text("◀", color = Color.White) }
                Text(page, color = Color.White, style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = onNextPage) { Text("▶", color = Color.White) }
                TextButton(enabled = canUndo, onClick = onUndo) { Text("Desfazer", color = if (canUndo) Color.White else Color.Gray) }
                Button(onClick = onDone) { Text("Concluir") }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Color.LightGray, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp))
}

@Composable
private fun ColorDot(c: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(4.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(c))
            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.Gray, CircleShape)
            .clickable(onClick = onClick)
    )
}

@Composable
private fun TextInputDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("Ex.: rit., 2ª vez, pedal") })
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onOk(text.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnchorLabelDialog(existing: List<String>, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var custom by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nome da âncora") },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnchorPresets.forEach { l ->
                        val used = existing.any { it.equals(l, true) }
                        Text(
                            if (used) "$l ↺" else l,
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .clickable { onOk(l) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = custom, onValueChange = { custom = it },
                    label = { Text("Outro nome") }, singleLine = true,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    "↺ = já existe; a nova posição substitui a anterior.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(enabled = custom.isNotBlank(), onClick = { onOk(custom.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun JumpTargetDialog(labels: List<String>, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Este sinal leva para…") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                if (labels.isEmpty()) {
                    Text("Ainda não há âncoras neste arquivo. Crie primeiro o destino (ex.: Coda) com a ferramenta Âncora.")
                }
                labels.forEach { l ->
                    Text(
                        "→ $l",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth().clickable { onOk(l) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/**
 * Uma página: desenhada no tamanho da tela, com as anotações por cima.
 * Leitura: pinça amplia, toque nas bordas vira, toque num salto (→ Coda) pula.
 * Anotação: um dedo (ou a S Pen) desenha.
 */
@Composable
private fun PageView(
    doc: Doc,
    index: Int,
    crop: Boolean,
    look: Look,
    manual: RectF?,
    anns: List<Ann>,
    marks: List<RectF>,
    anchors: List<Anchor>,
    jumps: List<Jump>,
    tool: Tool?,
    drawColor: Int,
    onTap: (Float) -> Unit,
    onJump: (String) -> Unit,
    onCommit: (Ann) -> Unit,
    onToolTap: (page: Offset, view: Offset, map: PageMap) -> Unit,
) {
    val tapHandler by rememberUpdatedState(onTap)
    val jumpHandler by rememberUpdatedState(onJump)
    val commit by rememberUpdatedState(onCommit)
    val toolTap by rememberUpdatedState(onToolTap)
    val jumpsNow by rememberUpdatedState(jumps)
    val tm = rememberTextMeasurer()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth
        val hPx = constraints.maxHeight
        val rendered by produceState<Pair<Bitmap, RectF>?>(null, doc, index, wPx, hPx, crop, look, manual) {
            // Um pouco acima do tamanho da tela, para o zoom não borrar tanto.
            val b = doc.render(index, (wPx * 1.3f).toInt(), (hPx * 1.3f).toInt(), crop, look, manual)
            value = b?.let { it to RectF(doc.shownRect(index)) }
        }
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(tool) { if (tool != null) { scale = 1f; offset = Offset.Zero } }

        val r = rendered
        val map = remember(r, wPx, hPx) {
            r?.let { PageMap(Size(wPx.toFloat(), hPx.toFloat()), it.first.width, it.first.height, it.second) }
        }
        val mapNow by rememberUpdatedState(map)

        // Traço em andamento (coordenadas da página).
        val live = remember { mutableStateListOf<Float>() }

        /** Toque na tela → ponto sem o zoom aplicado. */
        fun unzoom(p: Offset): Offset {
            val c = Offset(wPx / 2f, hPx / 2f)
            return c + (p - c - offset) / scale
        }

        val gestures = if (tool == null) {
            Modifier
                .pointerInput(Unit) {
                    // Toque tolerante: conta como toque mesmo se o dedo escorregar um pouco (até ~3x a folga padrão).
                    val slop = viewConfiguration.touchSlop * 3f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val t0 = down.uptimeMillis
                        var moved = 0f
                        var multi = false
                        var up: androidx.compose.ui.input.pointer.PointerInputChange? = null
                        while (true) {
                            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            if (ev.changes.size > 1) multi = true
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            moved = maxOf(moved, (c.position - down.position).getDistance())
                            if (!c.pressed) { up = c; break }
                        }
                        val u = up ?: return@awaitEachGesture
                        if (multi || moved > slop || u.uptimeMillis - t0 > 600 || scale > 1.01f && moved > viewConfiguration.touchSlop) {
                            return@awaitEachGesture
                        }
                        val p = u.position
                        android.util.Log.i("Estante", "toque no leitor x=${p.x.toInt()} de ${size.width}")
                        val m = mapNow
                        if (m != null) {
                            val q = unzoom(p)
                            val hit = jumpsNow.firstOrNull { j ->
                                val v = m.toView(j.x, j.y)
                                hypot(v.x - q.x, v.y - q.y) < 60f
                            }
                            if (hit != null) {
                                jumpHandler(hit.target)
                                return@awaitEachGesture
                            }
                        }
                        tapHandler(p.x / size.width)
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            if (fingers >= 2 || scale > 1.01f) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                var newScale = (scale * zoom).coerceIn(1f, 5f)
                                val center = Offset(size.width / 2f, size.height / 2f)
                                var t = offset
                                if (centroid != Offset.Unspecified) {
                                    val g = centroid - center
                                    t = g - (g - t) * (newScale / scale)
                                }
                                t += pan
                                if (newScale < 1.02f) {
                                    newScale = 1f
                                    t = Offset.Zero
                                }
                                val maxX = (newScale - 1f) * size.width / 2f
                                val maxY = (newScale - 1f) * size.height / 2f
                                offset = Offset(t.x.coerceIn(-maxX, maxX), t.y.coerceIn(-maxY, maxY))
                                scale = newScale
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        } else if (tool == Tool.ERASER) {
            Modifier
                .pointerInput(tool) {
                    detectTapGestures(onTap = { p -> mapNow?.let { m -> toolTap(m.toPage(p), p, m) } })
                }
                .pointerInput(tool) {
                    detectDragGestures(onDragStart = { p -> mapNow?.let { m -> toolTap(m.toPage(p), p, m) } }) { change, _ ->
                        change.consume()
                        mapNow?.let { m -> toolTap(m.toPage(change.position), change.position, m) }
                    }
                }
        } else if (tool == Tool.PEN || tool == Tool.HL || tool == Tool.CIRCLE) {
            Modifier.pointerInput(tool, drawColor) {
                detectDragGestures(
                    onDragStart = { p ->
                        val m = mapNow ?: return@detectDragGestures
                        val q = m.toPage(p)
                        live.clear()
                        live.add(q.x); live.add(q.y)
                        if (tool == Tool.CIRCLE) { live.add(q.x); live.add(q.y) }
                    },
                    onDragEnd = {
                        if (live.size >= 2) {
                            val pts = live.toList()
                            val a = when (tool) {
                                Tool.PEN -> Ann("pen", drawColor, 0.0035f, pts)
                                Tool.HL -> Ann("hl", drawColor, 0.02f, pts)
                                else -> Ann("circle", drawColor, 0.003f, pts.take(4))
                            }
                            commit(a)
                        }
                        live.clear()
                    },
                    onDragCancel = { live.clear() },
                ) { change, _ ->
                    val m = mapNow ?: return@detectDragGestures
                    change.consume()
                    val q = m.toPage(change.position)
                    if (tool == Tool.CIRCLE) {
                        if (live.size >= 4) { live[2] = q.x; live[3] = q.y }
                    } else {
                        live.add(q.x); live.add(q.y)
                    }
                }
            }
        } else {
            Modifier.pointerInput(tool) {
                detectTapGestures(onTap = { p ->
                    val m = mapNow ?: return@detectTapGestures
                    toolTap(m.toPage(p), p, m)
                })
            }
        }

        Box(Modifier.fillMaxSize().then(gestures), contentAlignment = Alignment.Center) {
            if (r != null && map != null) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                ) {
                    Image(
                        bitmap = r.first.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Canvas(Modifier.fillMaxSize()) {
                        marks.forEach { b ->
                            val a = map.toView(b.left, b.top)
                            val z = map.toView(b.right, b.bottom)
                            drawRect(Color(0xFFFFC107), Offset(a.x - 6f, a.y - 4f), Size(z.x - a.x + 12f, z.y - a.y + 8f), alpha = 0.38f)
                        }
                        AnnDraw.draw(this, map, anns, tm)
                        if (live.size >= 2) {
                            val preview = when (tool) {
                                Tool.HL -> Ann("hl", drawColor, 0.02f, live.toList())
                                Tool.CIRCLE -> if (live.size >= 4) Ann("circle", drawColor, 0.003f, live.take(4)) else null
                                else -> Ann("pen", drawColor, 0.0035f, live.toList())
                            }
                            if (preview != null) AnnDraw.draw(this, map, listOf(preview), tm)
                        }
                        anchors.forEach { AnnDraw.tag(this, map, it.x, it.y, "⚓ " + it.label, AnnDraw.AnchorColor, tm) }
                        jumps.forEach { AnnDraw.tag(this, map, it.x, it.y, "→ " + it.target, AnnDraw.JumpColor, tm) }
                    }
                }
            } else {
                CircularProgressIndicator(color = Color.DarkGray)
            }
        }
    }
}

private val clockFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale("pt", "BR"))
private fun nowText(): String = clockFmt.format(java.util.Date())


/** Indicador discreto no canto: pisca a cada tempo (maior e laranja no 1). Toque para parar. */
@Composable
private fun MetroIndicator(metro: Metronome, modifier: Modifier) {
    val beat by metro.beat.collectAsState()
    val running by metro.running.collectAsState()
    val tick by metro.tick.collectAsState()
    var flash by remember { mutableStateOf(false) }
    // Pisca a cada batida: acende e apaga antes da próxima.
    LaunchedEffect(tick) {
        if (!running) return@LaunchedEffect
        flash = true
        kotlinx.coroutines.delay((30000L / metro.bpm.coerceAtLeast(30)).coerceAtMost(180L))
        flash = false
    }
    if (!running) return
    val first = beat == 0
    Box(
        modifier
            .displayCutoutPadding()
            .statusBarsPadding()
            .padding(10.dp)
            .size(36.dp)
            .clickable { metro.stop() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(if (first) 30.dp else 24.dp)
                .clip(CircleShape)
                .background(
                    when {
                        flash && first -> Color(0xFFFF9800)
                        flash -> Color.White
                        else -> Color.White.copy(alpha = 0.12f)
                    }
                )
                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
        )
        if (beat >= 0) {
            Text(
                (beat + 1).toString(),
                color = if (flash) Color.Black else Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/** Painel do metrônomo: BPM, compasso, som, tocar, contagem de 2 compassos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetronomePanel(metro: Metronome, modifier: Modifier, onClose: () -> Unit) {
    val running by metro.running.collectAsState()
    var bpm by remember { mutableIntStateOf(metro.bpm) }
    var beats by remember { mutableIntStateOf(metro.beats) }
    var sound by remember { mutableStateOf(metro.sound) }
    val taps = remember { mutableStateListOf<Long>() }
    fun setBpm(v: Int) {
        bpm = v.coerceIn(30, 300)
        metro.bpm = bpm
    }
    Surface(modifier.fillMaxWidth().navigationBarsPadding(), color = Color(0xF0202124)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("♩ = $bpm", color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                listOf(-5, -1, 1, 5).forEach { d ->
                    TextButton(onClick = { setBpm(bpm + d) }) { Text(if (d > 0) "+$d" else "$d", color = Color.White) }
                }
                OutlinedButtonDark("Tap") {
                    val now = System.currentTimeMillis()
                    if (taps.isNotEmpty() && now - taps.last() > 2000) taps.clear()
                    taps.add(now)
                    if (taps.size > 5) taps.removeAt(0)
                    if (taps.size >= 2) {
                        val avg = (taps.last() - taps.first()).toDouble() / (taps.size - 1)
                        setBpm((60000.0 / avg).roundToInt())
                    }
                }
            }
            EasySlider(value = bpm.toFloat(), range = 30f..260f, onChange = { setBpm(it.roundToInt()) }, onDone = {})
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Text("Compasso:", color = Color.LightGray, modifier = Modifier.padding(end = 6.dp))
                listOf(2, 3, 4, 6).forEach { b ->
                    Text(
                        "$b/${if (b == 6) 8 else 4}",
                        color = if (b == beats) Color.Black else Color.White,
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (b == beats) Color(0xFF8AB4F8) else Color(0xFF3C4043))
                            .clickable { beats = b; metro.beats = b }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Text(
                    if (sound) "Som: ligado" else "Som: desligado (só visual)",
                    color = Color.White,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF3C4043))
                        .clickable { sound = !sound; metro.sound = sound }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = { if (running) metro.stop() else metro.start() }) {
                    Text(if (running) "■ Parar" else "▶ Tocar")
                }
                OutlinedButtonDark("Contagem: 2 compassos") { metro.start(countInBars = 2) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Fechar", color = Color.White) }
            }
            Text(
                "A contagem toca 2 compassos e para sozinha. O indicador fica no canto de cima; toque nele para parar.",
                color = Color.Gray,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun OutlinedButtonDark(label: String, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(onClick = onClick) { Text(label, color = Color.White) }
}


/**
 * Ajustes de imagem desta partitura. Ficam salvos por arquivo: ao voltar, a partitura aparece igual.
 * "Gravar no arquivo" deixa tudo pronto antes do show.
 */
@Composable
private fun ImagePanel(
    look: Look,
    onLook: (Look) -> Unit,
    onApplyFile: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    // Valores locais enquanto arrasta; salva ao soltar (cada render custa).
    var paper by remember(look) { mutableFloatStateOf(look.paper) }
    var ink by remember(look) { mutableFloatStateOf(look.ink) }
    var sharp by remember(look) { mutableFloatStateOf(look.sharp) }
    Surface(modifier.fillMaxWidth().navigationBarsPadding(), color = Color(0xF0202124)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ajustes de imagem desta partitura", color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Fechar", color = Color.White) }
            }
            Row(
                Modifier.fillMaxWidth().clickable { onLook(look.copy(deskew = !look.deskew)) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Switch(checked = look.deskew, onCheckedChange = { onLook(look.copy(deskew = it)) })
                Text(
                    "  Endireitar página torta" + if (look.deskew) " (ligado)" else " (desligado)",
                    color = Color.White,
                )
            }
            SliderRow("Fundo", "normal", "mais branco", paper, 0f..1f, { paper = it }) { onLook(look.copy(paper = paper)) }
            SliderRow("Preto", "mais claro", "mais escuro", ink, -1f..1f, { ink = it }) { onLook(look.copy(ink = ink)) }
            SliderRow("Nitidez", "mais suave", "mais nítida", sharp, -1f..1f, { sharp = it }) { onLook(look.copy(sharp = sharp)) }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButtonDark("Atalho: Legível") { onLook(Look.LEGIVEL.copy(deskew = look.deskew)) }
                OutlinedButtonDark("Restaurar") { onLook(Look(deskew = look.deskew)) }
                Button(onClick = onApplyFile) { Text("Gravar no arquivo…") }
            }
            Text(
                "Os ajustes ficam salvos só para esta partitura. Curvatura de página (livro aberto) não é corrigida.",
                color = Color.Gray,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun SliderRow(
    label: String, left: String, right: String, value: Float, range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit, onDone: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, modifier = Modifier.width(64.dp))
        Text(left, color = Color.Gray, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(70.dp))
        EasySlider(value = value, range = range, onChange = onChange, onDone = onDone, modifier = Modifier.weight(1f))
        Text(right, color = Color.Gray, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(78.dp).padding(start = 6.dp))
    }
}


/**
 * Barra deslizante simples e confiável: tocar em qualquer ponto já leva o valor até ali;
 * arrastar ajusta; área de toque alta (48 dp).
 */
@Composable
internal fun EasySlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val frac = ((value - range.start) / span).coerceIn(0f, 1f)
    val thumbR = 11.dp
    Canvas(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(range) {
                val pad = thumbR.toPx()
                fun toValue(x: Float): Float {
                    val f = ((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                    return range.start + f * span
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    change(toValue(down.position.x))
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        if (c.positionChanged()) {
                            c.consume()
                            change(toValue(c.position.x))
                        }
                    }
                    done()
                }
            }
    ) {
        val pad = thumbR.toPx()
        val y = size.height / 2f
        val w = size.width - 2 * pad
        drawLine(Color(0xFF5F6368), Offset(pad, y), Offset(pad + w, y), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(Color(0xFF8AB4F8), Offset(pad, y), Offset(pad + w * frac, y), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(Color(0xFF8AB4F8), pad, Offset(pad + w * frac, y))
    }
}


/** Botão discreto para trocar de música no setlist (a troca nunca acontece sozinha pelo pedal). */
@Composable
private fun SongJump(text: String, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 10.dp, bottom = 56.dp)
            .widthIn(max = 320.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** Botão redondo e translúcido por cima da partitura. */
@Composable
private fun RoundReaderButton(
    size: Int,
    icon: Int,
    image: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(size.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(image, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(icon.dp))
    }
}
