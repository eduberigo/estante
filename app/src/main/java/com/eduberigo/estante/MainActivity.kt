package com.eduberigo.estante

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import java.io.File

class MainActivity : ComponentActivity() {
    /** Pedais de virar página (Bluetooth) chegam como teclas; o leitor se registra aqui. */
    /** repeat = tecla/pedal segurado (o Android repete o toque enquanto está apertado). */
    var keyHandler: ((keyCode: Int, down: Boolean, repeat: Boolean) -> Boolean)? = null

    private val hasPermission = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(applicationContext)
        Excluded.init(applicationContext)
        SetlistRepair.init(applicationContext)
        PdfMarks.init(applicationContext)
        Played.init(applicationContext)
        Study.init(applicationContext)
        Unify.init(applicationContext)
        hasPermission.value = Environment.isExternalStorageManager()
        intent?.getStringExtra("selftest")?.let { SelfTest.run(this, it) }
        if (intent?.getBooleanExtra("semperda", false) == true) SelfTest.lossless(this)
        if (savedInstanceState == null) handleIncoming(intent)
        setContent {
            EstanteTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    App(hasPermission.value, ::requestPermission)
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Se outra janela (painel, aviso, sobreposição de outro app) pega o foco, os comandos vão para ela.
        KeyLog.note(if (hasFocus) "o app voltou a ter o foco" else "o app perdeu o foco (outra janela por cima)")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
        // Abrir uma partitura com o app já aberto (usado pelos testes e por atalhos).
        intent.getStringExtra("abrir")?.let { OpenRequest.file = File(it) }
    }

    /** Setlist vindo de outro aparelho: compartilhado para o Estante ou aberto com ele (.zip). */
    private fun handleIncoming(i: Intent?) {
        val uri: Uri? = when (i?.action) {
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            Intent.ACTION_VIEW -> i.data
            else -> null
        }
        // Lista de músicas em texto → "Setlists de uma lista".
        if (i?.type?.startsWith("text/") == true || (i?.action == Intent.ACTION_VIEW && uri?.path?.endsWith(".txt", true) == true)) {
            val name = uri?.let { u ->
                try {
                    contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                } catch (e: Exception) { null } ?: u.lastPathSegment?.substringAfterLast('/')
            }
            val t = uri?.let { ListImport.read(this, it) } ?: i?.getStringExtra(Intent.EXTRA_TEXT)
            if (t.isNullOrBlank()) android.widget.Toast.makeText(this, "Não consegui ler esse texto", android.widget.Toast.LENGTH_LONG).show()
            else if (OrganizePlan.isPlan(t)) PlanApply.show(this, t)
            else { ListImport.close(); ListImport.open(t, name) }
            return
        }
        if (uri != null) Incoming.receive(this, uri)
    }

    override fun onResume() {
        super.onResume()
        AppEvents.resumed.value = AppEvents.resumed.value + 1
        hasPermission.value = Environment.isExternalStorageManager()
    }

    /**
     * Pedal Bluetooth: depois de um toque na tela o Android fica em "modo toque", e a PRIMEIRA seta
     * que chega é usada pelo sistema para sair desse modo (o app nem recebe) — a não ser que uma
     * View simples (não um grupo) esteja com o foco. Por isso, com o leitor aberto, um receptor
     * invisível fica com o foco. Os toques na tela não são alterados.
     */
    private var keyCatcher: android.view.View? = null

    fun focusKeyCatcher(on: Boolean) {
        val content = findViewById<android.widget.FrameLayout>(android.R.id.content) ?: return
        val v = keyCatcher ?: android.view.View(this).also {
            it.isFocusable = true
            it.isFocusableInTouchMode = true
            it.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            it.defaultFocusHighlightEnabled = false
            content.addView(it, android.widget.FrameLayout.LayoutParams(1, 1))
            keyCatcher = it
        }
        if (on) v.requestFocus() else v.clearFocus()
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN || ev.actionMasked == android.view.MotionEvent.ACTION_UP) {
            android.util.Log.i("Estante", "toque ${if (ev.actionMasked == 0) "desce" else "sobe"} x=${ev.x.toInt()} foco=${currentFocus?.javaClass?.simpleName}")
        }
        val r = super.dispatchTouchEvent(ev)
        // Se um toque mudou o foco (ex.: campo de texto), devolve ao receptor quando o dedo sai.
        val a = ev.actionMasked
        if (keyHandler != null && a == android.view.MotionEvent.ACTION_UP) {
            val v = keyCatcher
            if (v != null && !v.isFocused && currentFocus !is android.widget.EditText) {
                window.decorView.post { if (keyHandler != null) v.requestFocus() }
            }
        }
        return r
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        KeyLog.add(event)
        val h = keyHandler
        if (h != null) {
            val down = event.action == KeyEvent.ACTION_DOWN
            if (h(event.keyCode, down, event.repeatCount > 0)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun requestPermission() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }
}

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("estante", Context.MODE_PRIVATE)

    private fun getList(k: String): List<String> =
        sp.getString(k, null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    private fun putList(k: String, v: List<String>) {
        sp.edit().putString(k, v.joinToString("\n")).apply()
    }

    /** Versão antiga tinha uma única pasta Início; mantida só para migrar. */
    var home: String?
        get() = sp.getString("home", null)
        set(v) { sp.edit().putString("home", v).apply() }

    var lastDir: String?
        get() = sp.getString("lastDir", null)
        set(v) { sp.edit().putString("lastDir", v).apply() }

    var grid: Boolean
        get() = sp.getBoolean("grid", true)
        set(v) { sp.edit().putBoolean("grid", v).apply() }

    /** 0 = grade de miniaturas, 1 = lista, 2 = lista lado a lado (colunas). */
    var viewMode: Int
        get() = sp.getInt("viewMode", if (grid) 0 else 1)
        set(v) { sp.edit().putInt("viewMode", v).apply() }

    /** Separar resultados em "memória interna" e "cartão". */
    /** Agrupar resultados pela pasta onde o arquivo está. */
    var groupByFolder: Boolean
        get() = sp.getBoolean("groupByFolder", false)
        set(v) { sp.edit().putBoolean("groupByFolder", v).apply() }

    var groupByVolume: Boolean
        get() = sp.getBoolean("groupByVolume", false)
        set(v) { sp.edit().putBoolean("groupByVolume", v).apply() }

    /** 0 pequenas, 1 médias, 2 grandes, 3 enormes. */
    var thumbSize: Int
        get() = sp.getInt("thumbSize", 1)
        set(v) { sp.edit().putInt("thumbSize", v).apply() }

    var enhance: Boolean
        get() = sp.getBoolean("enhance", false)
        set(v) { sp.edit().putBoolean("enhance", v).apply() }

    var textScale: Float
        get() = sp.getFloat("textScale", 1f)
        set(v) { sp.edit().putFloat("textScale", v).apply() }

    /** Escala da tela toda. */
    var uiScale: Float
        get() = sp.getFloat("uiScale", 1f)
        set(v) { sp.edit().putFloat("uiScale", v).apply() }

    /** Largura das colunas da lista lado a lado e tamanho da lupa (posições em [ViewSizes]). */
    var columnSize: Int
        get() = sp.getInt("columnSize", 2)
        set(v) { sp.edit().putInt("columnSize", v).apply() }

    var searchSize: Int
        get() = sp.getInt("searchSize", 2)
        set(v) { sp.edit().putInt("searchSize", v).apply() }

    /** Leitor em tela cheia (esconde as barras do sistema). */
    /**
     * Tela cheia do leitor: 0 desligada, 1 só some a barra de cima (padrão), 2 total.
     * Na total a barra de navegação também some, e aí os gestos de borda (voltar, One Hand Operation+)
     * podem não responder até as barras reaparecerem.
     */
    var readerFullscreenMode: Int
        get() = if (sp.contains("readerFullscreenMode")) sp.getInt("readerFullscreenMode", 1)
            else if (sp.getBoolean("readerFullscreen", true)) 1 else 0
        set(v) { sp.edit().putInt("readerFullscreenMode", v).apply() }

    // Unificar cópias: tela aberta, aba, busca e posição (para continuar de onde parou).
    var unifyOpen: Boolean
        get() = sp.getBoolean("unifyOpen", false)
        set(v) { sp.edit().putBoolean("unifyOpen", v).apply() }
    var unifyTab: Int
        get() = sp.getInt("unifyTab", 0)
        set(v) { sp.edit().putInt("unifyTab", v).apply() }
    var unifyFilter: String
        get() = sp.getString("unifyFilter", "") ?: ""
        set(v) { sp.edit().putString("unifyFilter", v).apply() }
    fun unifyKey(tab: Int): String? = sp.getString("unifyKey$tab", null)
    fun setUnifyKey(tab: Int, key: String) { sp.edit().putString("unifyKey$tab", key).apply() }

    /** Busca por palavra inteira (padrão ligado). */
    /** Buscar também no texto lido das páginas. */
    var searchText: Boolean
        get() = sp.getBoolean("searchText", false)
        set(v) { sp.edit().putBoolean("searchText", v).apply() }

    var searchWhole: Boolean
        get() = sp.getBoolean("searchWhole", true)
        set(v) { sp.edit().putBoolean("searchWhole", v).apply() }

    /** Animação da virada de página no leitor: 0 sem, 1 deslizar, 2 piscar. */
    var pageAnim: Int
        get() = sp.getInt("pageAnim", 1)
        set(v) { sp.edit().putInt("pageAnim", v).apply() }

    /** Botão "voltar" discreto sempre visível no leitor (para quando o gesto da borda não responde). */
    /** Lupa no leitor: buscar outra música sem voltar antes. */
    var readerSearchButton: Boolean
        get() = sp.getBoolean("readerSearchButton", true)
        set(v) { sp.edit().putBoolean("readerSearchButton", v).apply() }

    /** "+ setlist" no leitor: pôr a partitura aberta num setlist com dois toques. */
    var readerAddButton: Boolean
        get() = sp.getBoolean("readerAddButton", true)
        set(v) { sp.edit().putBoolean("readerAddButton", v).apply() }

    var readerBackButton: Boolean
        get() = sp.getBoolean("readerBackButton", true)
        set(v) { sp.edit().putBoolean("readerBackButton", v).apply() }

    var autoCrop: Boolean
        get() = sp.getBoolean("autoCrop", true)
        set(v) { sp.edit().putBoolean("autoCrop", v).apply() }

    /** null = automático (ligada no tablet, desligada no celular). */
    var showPreview: Boolean?
        get() = if (sp.contains("showPreview")) sp.getBoolean("showPreview", true) else null
        set(v) { if (v == null) sp.edit().remove("showPreview").apply() else sp.edit().putBoolean("showPreview", v).apply() }

    /** Fração da tela para a pré-visualização: em pé (em cima) e deitado (à direita). */
    var splitPortrait: Float
        get() = sp.getFloat("splitPortrait", 0.55f)
        set(v) { sp.edit().putFloat("splitPortrait", v).apply() }

    var splitLandscape: Float
        get() = sp.getFloat("splitLandscape", 0.45f)
        set(v) { sp.edit().putFloat("splitLandscape", v).apply() }

    /** Buscas recentes, da mais nova para a mais antiga. */
    var recentSearches: List<String>
        get() = getList("recentSearches")
        set(v) = putList("recentSearches", v)

    /** Pastas fixadas na tela Início, na ordem escolhida. */
    var pinned: List<String>
        get() = getList("pinned")
        set(v) = putList("pinned", v)

    /**
     * Biblioteca: pastas que o app indexa (busca, artistas, Unificar cópias…). Separada das pastas do Início.
     * null = ainda não definida (versões antigas indexavam as pastas do Início).
     */
    var library: List<String>?
        get() = if (sp.contains("library")) getList("library") else null
        set(v) {
            if (v == null) sp.edit().remove("library").apply() else putList("library", v)
        }

    /** Início: 0 = grade, 1 = lista compacta, 2 = lista lado a lado. */
    var homeView: Int
        get() = sp.getInt("homeView", 1)
        set(v) { sp.edit().putInt("homeView", v).apply() }

    /** Ordem das seções do Início e as que estão minimizadas. */
    var homeOrder: List<String>
        get() = getList("homeOrder")
        set(v) = putList("homeOrder", v)

    var homeCollapsed: List<String>
        get() = getList("homeCollapsed")
        set(v) = putList("homeCollapsed", v)

    /** Arquivos e pastas favoritos, do mais recente para o mais antigo. */
    var favorites: List<String>
        get() = getList("favorites")
        set(v) = putList("favorites", v)
}

@Composable
fun EstanteTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        if (dark) darkColorScheme() else lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(hasPermission: Boolean, requestPermission: () -> Unit) {
    if (!hasPermission) {
        PermissionScreen(requestPermission)
        return
    }
    val ctx = LocalContext.current
    val activity = LocalContext.current as MainActivity
    val prefs = remember {
        // Teste automático: começa sempre das configurações padrão.
        if (activity.intent?.getBooleanExtra("limpar", false) == true) {
            ctx.getSharedPreferences("estante", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        }
        Order.init(ctx)
        Prefs(ctx)
    }
    val explorer = remember {
        ViewSizes.column = prefs.columnSize
        ViewSizes.search = prefs.searchSize
        ExplorerState(prefs).also { st ->
            // Usados pelo teste automático: fixar pastas no Início e abrir uma pasta direto.
            // (testes) pasta no Início e na biblioteca
            activity.intent?.getStringExtra("fixar")?.split('|')?.forEach {
                if (it !in st.pinned) st.togglePin(it)
                st.addLibrary(it)
            }
            activity.intent?.getStringExtra("pasta")?.let { st.navigate(File(it)) }
            activity.intent?.getStringExtra("buscar")?.let { st.searching = true; st.query = it }
            // O Android fechou o app com "Unificar cópias" aberto: volta para lá.
            if (prefs.unifyOpen && activity.intent?.getStringExtra("pasta") == null) st.openDup()
        }
    }
    val lib = remember {
        Library(ctx).also { l ->
            Ratings.init(ctx)
            // Teste automático: garante N setlists para testar a lista rolável.
            val n = activity.intent?.getIntExtra("setlistsTeste", 0) ?: 0
            for (i in 1..n) if (l.setlists.none { it.name == "Teste $i" }) l.create("Teste $i")
            // Teste automático: setlist "Nome|caminho1|caminho2…".
            // Vários setlists separados por "§".
            activity.intent?.getStringExtra("setlistCom")?.split('§')?.forEach { one ->
                val parts = one.split('|')
                if (parts.size > 1 && l.setlists.none { it.name == parts[0] }) l.create(parts[0], parts.drop(1))
            }
        }
    }
    var reading by remember {
        // Usado pelo teste automático: abrir direto um arquivo no leitor.
        mutableStateOf(activity.intent?.getStringExtra("abrir")?.let { Reading(listOf(File(it)), 0, null) })
    }

    // Trocada no leitor: como estava antes, o nome da nova e como desfazer no setlist.
    var swapped by remember { mutableStateOf<Triple<Reading, String, () -> Unit>?>(null) }
    LaunchedEffect(swapped) { if (swapped != null) { kotlinx.coroutines.delay(10_000); swapped = null } }

    // Setlist recebido de outro aparelho.
    Incoming.pending?.let { (zip, pack) ->
        ImportSetlistDialog(lib, zip, pack) { id ->
            Incoming.clear()
            if (id != null) {
                reading = null
                explorer.openSet(id)
            }
        }
    }
    if (Incoming.reading) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Lendo o setlist recebido…") },
            text = { androidx.compose.material3.LinearProgressIndicator() },
        )
    }

    // Abrir no leitor um arquivo recém-criado (ex.: "PDF criado. Quer abrir agora?" → Abrir).
    val openReq = OpenRequest.file
    LaunchedEffect(openReq) {
        if (openReq != null) {
            reading = Reading(listOf(openReq), 0, null)
            OpenRequest.file = null
        }
    }

    val r = reading
    // A tela de arquivos continua montada por baixo do leitor: ao voltar, a lista está na mesma posição.
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxSize()
                .then(if (r != null) Modifier.clearAndSetSemantics { } else Modifier)
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * explorer.uiScale, d.fontScale * explorer.textScale),
            ) {
                ExplorerScreen(explorer, lib, onOpen = { files, i, title ->
                    val sl = explorer.openSetlist?.takeIf { !explorer.searching }?.let { lib.get(it) }?.takeIf { it.name == title }
                    reading = Reading(files, i, title, setId = sl?.id)
                }, onReplaced = { old, new, back ->
                    val cur = reading
                    if (cur != null && cur.files[cur.index].absolutePath == old) {
                        reading = cur.copy(files = cur.files.toMutableList().also { it[cur.index] = File(new) }, startAtEnd = false)
                        swapped = Triple(cur, songTitle(File(new)), back)
                    }
                }, onLeaveReader = { reading = null })
            }
        }
        if (r != null) {
            BackHandler {
                KeyLog.note("voltar → fecha o leitor")
                reading = null
            }
            androidx.compose.foundation.layout.Box(
                Modifier
                    .fillMaxSize()
                    // Nenhum toque atravessa o leitor até a lista de baixo. Basta o leitor "receber" o toque
                    // (a lista fica por baixo e não é atingida). NÃO consumir aqui: consumir no passo final
                    // cancelava os botões do leitor sempre que o dedo mexia um tiquinho durante o toque.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) awaitPointerEvent(PointerEventPass.Final)
                        }
                    }
            ) {
                androidx.compose.runtime.key(r.files[r.index].absolutePath, r.index) {
                    ReaderScreen(
                        file = r.files[r.index],
                        setlistName = r.title,
                        position = if (r.files.size > 1) r.index to r.files.size else null,
                        startAtEnd = r.startAtEnd,
                        onNextSong = if (r.index < r.files.lastIndex) ({ reading = r.copy(index = r.index + 1, startAtEnd = false) }) else null,
                        onPrevSong = if (r.index > 0) ({ atEnd: Boolean -> reading = r.copy(index = r.index - 1, startAtEnd = atEnd) }) else null,
                        nextTitle = r.files.getOrNull(r.index + 1)?.let { songTitle(it) },
                        prevTitle = r.files.getOrNull(r.index - 1)?.let { songTitle(it) },
                        // Modo estudo: não conta como tocada.
                        onPlayed = { f, secs -> if (!Study.on) lib.recordPlay(f.absolutePath, secs) },
                        lib = lib,
                        autoCrop = explorer.autoCrop,
                        onAutoCrop = { explorer.updateAutoCrop(it) },
                        onClose = { reading = null },
                        onSearch = { reading = null; explorer.newSearch() },
                        onOpenSetlist = { id ->
                            reading = null
                            if (explorer.searching) explorer.closeSearch()
                            explorer.openSet(id)
                        },
                        onReplace = r.setId?.let { lib.get(it) }?.let { s ->
                            val p = r.files[r.index].absolutePath
                            // A mesma música pode estar mais de uma vez: vale a vez que está tocando.
                            val nth = r.files.take(r.index).count { it.absolutePath == p }
                            val i = s.items.withIndex().filter { it.value.path == p }.let { l -> (l.getOrNull(nth) ?: l.firstOrNull())?.index }
                            if (i == null) null else ({
                                explorer.replacing = ExplorerState.Replacing(s.id, i, p, s.items[i].label(), s.name, reader = true)
                            })
                        },
                    )
                }
                swapped?.let { (was, name, back) ->
                    NoticeBar(
                        "✓ Trocada por \"$name\"",
                        Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = 84.dp, start = 12.dp, end = 12.dp),
                    ) {
                        back()
                        if (reading?.setId == was.setId) reading = was
                        swapped = null
                    }
                }
            }
        }
    }
}

/** O que está aberto no leitor: um arquivo só ou um setlist inteiro. */
data class Reading(
    val files: List<File>,
    val index: Int,
    val title: String?,
    val startAtEnd: Boolean = false,
    /** Setlist que está tocando (para trocar uma música dele sem sair da partitura). */
    val setId: String? = null,
)

@Composable
fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Estante", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Text(
            "Para mostrar suas pastas de partituras como elas estão no aparelho, " +
                "o app precisa da permissão \"Acesso a todos os arquivos\".\n\n" +
                "O app só lê seus arquivos. Nada é movido, renomeado ou apagado.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text("Dar permissão") }
    }
}

/** Eventos do app observados pelas telas (ex.: voltou ao app → atualizar o índice). */
object AppEvents {
    val resumed = kotlinx.coroutines.flow.MutableStateFlow(0)
}

/** Registro das últimas teclas recebidas (para testar o pedal Bluetooth). */
object KeyLog {
    val events = androidx.compose.runtime.mutableStateListOf<String>()
    private val fmt = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)

    fun add(e: KeyEvent) {
        if (e.action != KeyEvent.ACTION_DOWN) return
        val dev = e.device?.name ?: "?"
        val name = KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")
        events.add(0, "${fmt.format(java.util.Date())}  ${if (name == "BACK") "VOLTAR (gesto ou botão)" else name}" +
            (if (e.repeatCount > 0) " (repetição)" else "") + "  • $dev")
        while (events.size > 60) events.removeAt(events.lastIndex)
    }

    /** Outros acontecimentos úteis para entender um "não respondeu" (foco da janela, barras do sistema…). */
    fun note(text: String) {
        events.add(0, "${fmt.format(java.util.Date())}  · $text")
        while (events.size > 60) events.removeAt(events.lastIndex)
    }
}

/** Título curto de uma partitura para botões: "Perfect - Ed Sheeran - …" → "Perfect". */
fun songTitle(f: File): String = f.nameWithoutExtension.substringBefore(" - ").trim().ifEmpty { f.nameWithoutExtension }
