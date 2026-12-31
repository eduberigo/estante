package com.eduberigo.estante

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Uma música no setlist: o arquivo e, se quiser, um nome só para o setlist (o arquivo não muda). */
data class SetItem(val path: String, val name: String? = null) {
    fun label(): String = name ?: File(path).nameWithoutExtension
}

/** Setlist: só uma lista ordenada de caminhos. Nenhum arquivo é copiado. */
data class Setlist(val id: String, val name: String, val items: List<SetItem>, val folder: String? = null)

/** Uma vez que a partitura ficou aberta tempo suficiente para contar como "tocada". */
data class Play(val time: Long, val path: String, val seconds: Int)

/** Partitura aberta no leitor (para "Recentes"). */
data class Opened(val time: Long, val path: String)

/** Quantas aberturas os Recentes guardam (cada uma é uma linha curta; 50 mil ≈ alguns MB). */
private const val MaxOpened = 50_000

/** Setlists automáticos, calculados a partir do histórico. */
data class AutoSetlist(val id: String, val name: String, val items: List<String>)

class Library(ctx: Context) {
    private val setFile = File(ctx.filesDir, "setlists.json")
    private val histFile = File(ctx.filesDir, "historico.tsv")

    var setlists by mutableStateOf(loadSetlists())
        private set

    init {
        Order.init(ctx)
    }

    /** Pastas que estão logo dentro de [parent] (null = as de fora), na ordem escolhida (mesmo modo dos setlists). */
    fun sortedFoldersIn(parent: String?): List<String> = Order.sort(
        Order.SET_FOLDERS, folders().filter { SetFolder.parent(it) == parent }, { it }, { SetFolder.leaf(it) }, Order.mode(Order.SETS),
        used = { f -> setlists.filter { SetFolder.inside(it.folder, f) }.maxOfOrNull { Order.usedAt(Order.SETS, it.id) } ?: 0L },
    )

    /** Todas as pastas, cada uma seguida das que estão dentro dela. */
    fun sortedFolders(): List<String> {
        fun walk(p: String?): List<String> = sortedFoldersIn(p).flatMap { listOf(it) + walk(it) }
        return walk(null)
    }

    /** Quantos setlists há numa pasta, contando as pastas de dentro. */
    fun countIn(folder: String, except: String? = null): Int = setlists.count { it.id != except && SetFolder.inside(it.folder, folder) }

    /** Setlists de uma pasta (null = sem pasta), na ordem escolhida. */
    fun sortedIn(folder: String?): List<Setlist> =
        Order.sort(Order.SETS, setlists.filter { it.folder == folder }, { it.id }, { it.name })

    // ---------- pastas de setlists (só organização; nenhum arquivo muda) ----------
    private val folderFile = File(ctx.filesDir, "setlist-pastas.json")

    /** Pastas criadas, na ordem em que foram criadas (podem estar vazias). */
    var setFolders by mutableStateOf(loadFolders())
        private set

    /** Pastas existentes: as criadas + as que algum setlist usa (ex.: vindas de um backup) + as de fora de cada uma. */
    fun folders(): List<String> = (setFolders + setlists.mapNotNull { it.folder }).distinct().flatMap { SetFolder.chain(it) }.distinct()

    /** Cria a pasta (e as de fora dela, se faltarem). Se já existe com outra caixa, usa a que existe. */
    fun createFolder(name: String): String? {
        var at: String? = null
        for (p in SetFolder.parts(name)) {
            val want = SetFolder.join(at, p)
            at = folders().firstOrNull { it.equals(want, ignoreCase = true) } ?: want.also { setFolders = setFolders + it }
        }
        if (at != null) saveFolders()
        return at
    }

    /** Pasta com esse caminho ou, se não houver, a única que tem esse nome dentro de outra (planos feitos antes de ela mudar de lugar). */
    fun findFolder(name: String): String =
        if (name.isEmpty() || folders().any { it == name }) name
        else folders().filter { it.endsWith(SetFolder.SEP + name) }.singleOrNull() ?: name

    private fun taken(path: String, except: String) = folders().any { it != except && it.equals(path, ignoreCase = true) }

    /** Troca o nome (só da última pasta do caminho). Devolve o que mudou, ou null se já existe outra com esse nome ali. */
    fun renameFolder(old: String, new: String): Map<String, String>? {
        val n = SetFolder.clean(new)
        if (n.isEmpty()) return emptyMap()
        return relocate(old, SetFolder.join(SetFolder.parent(old), n))
    }

    /** Põe a pasta, com tudo o que há nela, dentro de [into] (null = fora das pastas). Null se não dá. */
    fun moveFolder(folder: String, into: String?): Map<String, String>? =
        if (SetFolder.inside(into, folder)) null else relocate(folder, SetFolder.join(into, SetFolder.leaf(folder)))

    private fun relocate(from: String, to: String): Map<String, String>? {
        if (from == to) return emptyMap()
        if (taken(to, from)) return null
        return SetFolder.moved(folders(), from, to).also { remap(it, null) }
    }

    /** Apaga só a pasta: os setlists e as pastas de dentro continuam, um nível acima. */
    fun deleteFolder(name: String): Map<String, String> = SetFolder.lifted(folders(), name).also { remap(it, name) }

    private fun remap(map: Map<String, String>, gone: String?) {
        setFolders = (setFolders.filter { it != gone }.map { map[it] ?: it } + map.values).distinct()
        saveFolders()
        map.forEach { (a, b) -> Order.rename(Order.SET_FOLDERS, a, b) }
        if (setlists.any { it.folder != null && (it.folder == gone || it.folder in map) }) {
            setlists = setlists.map { s ->
                when {
                    s.folder == null -> s
                    s.folder == gone -> s.copy(folder = SetFolder.parent(s.folder))
                    else -> map[s.folder]?.let { s.copy(folder = it) } ?: s
                }
            }
            saveSetlists()
        }
    }

    fun moveToFolder(ids: Collection<String>, folder: String?) {
        setlists = setlists.map { if (it.id in ids) it.copy(folder = folder) else it }
        saveSetlists()
    }

    private fun loadFolders(): List<String> = try {
        if (!folderFile.exists()) emptyList() else JSONArray(folderFile.readText()).let { a -> (0 until a.length()).map { a.getString(it) } }
    } catch (e: Exception) {
        emptyList()
    }

    private fun saveFolders() {
        try {
            folderFile.writeText(JSONArray(setFolders).toString())
        } catch (_: Exception) {
        }
    }
    var history by mutableStateOf(loadHistory())
        private set

    private val openFile = File(ctx.filesDir, "abertos.tsv")

    /** Tudo o que foi aberto no leitor, do mais antigo para o mais novo (até 50 mil aberturas). */
    var opened by mutableStateOf(loadOpened())
        private set

    fun recordOpen(path: String) {
        val o = Opened(System.currentTimeMillis(), path)
        opened = (opened + o).takeLast(MaxOpened)
        try {
            if (opened.size >= MaxOpened && openFile.length() > MaxOpened * 130L) saveOpened() else openFile.appendText("${o.time}\t${o.path}\n")
        } catch (_: Exception) {
        }
    }

    private fun saveOpened() {
        try {
            openFile.writeText(opened.joinToString("") { "${it.time}\t${it.path}\n" })
        } catch (_: Exception) {
        }
    }

    private fun loadOpened(): List<Opened> = try {
        if (!openFile.exists()) emptyList() else openFile.readLines().mapNotNull { line ->
            val p = line.split('\t', limit = 2)
            if (p.size < 2) null else p[0].toLongOrNull()?.let { Opened(it, p[1]) }
        }.takeLast(MaxOpened)
    } catch (e: Exception) {
        emptyList()
    }

    // ---------- setlists ----------

    fun get(id: String): Setlist? = setlists.firstOrNull { it.id == id }

    fun createWith(name: String, items: List<SetItem>): Setlist {
        val s = Setlist(UUID.randomUUID().toString(), name.trim().ifEmpty { "Novo setlist" }, items)
        setlists = setlists + s
        saveSetlists()
        return s
    }

    fun create(name: String, paths: List<String> = emptyList()): Setlist {
        val s = Setlist(UUID.randomUUID().toString(), name.trim().ifEmpty { "Novo setlist" }, paths.map { SetItem(it) })
        setlists = setlists + s
        saveSetlists()
        return s
    }

    /**
     * Cria vários setlists de uma vez, na pasta [folder] (grava uma vez só). Se já houver um com o mesmo nome
     * nessa pasta, as músicas dele são trocadas. Devolve quantos.
     */
    fun importLists(lists: List<Pair<String, List<SetItem>>>, folder: String?): Int {
        val f = folder?.let { createFolder(it) }
        val all = setlists.toMutableList()
        for ((name, items) in lists) {
            val i = all.indexOfFirst { it.name == name && it.folder == f }
            if (i >= 0) all[i] = all[i].copy(items = items)
            else all.add(Setlist(UUID.randomUUID().toString(), name, items, f))
        }
        setlists = all
        saveSetlists()
        return lists.size
    }

    fun rename(id: String, name: String) = update(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun delete(id: String) {
        setlists = setlists.filter { it.id != id }
        saveSetlists()
    }

    fun add(id: String, path: String) = update(id) { it.copy(items = it.items + SetItem(path)) }

    /** Várias de uma vez (grava uma vez só). Mantém o nome dado no setlist de origem, se houver. */
    fun addItems(id: String, items: List<SetItem>) {
        if (items.isEmpty()) return
        update(id) { it.copy(items = it.items + items) }
    }

    /** Remove várias posições do setlist (as posições são do setlist como está agora). */
    fun removeIndices(id: String, indices: Set<Int>) {
        if (indices.isEmpty()) return
        update(id) { s -> s.copy(items = s.items.filterIndexed { i, _ -> i !in indices }) }
    }

    /** Cria uma cópia de cada setlist, na mesma pasta: "Nome (cópia)". */
    fun duplicate(ids: Collection<String>): List<Setlist> {
        val made = setlists.filter { it.id in ids }.map { s ->
            var n = "${s.name} (cópia)"
            var k = 2
            while (setlists.any { it.name == n }) n = "${s.name} (cópia ${k++})"
            Setlist(UUID.randomUUID().toString(), n, s.items, s.folder)
        }
        setlists = setlists + made
        saveSetlists()
        return made
    }

    fun deleteMany(ids: Collection<String>) {
        setlists = setlists.filter { it.id !in ids }
        saveSetlists()
    }

    /**
     * Junta setlists, na ordem em que aparecem. [into] = id de um deles (recebe os outros) ou null = setlist novo
     * chamado [newName]. [noRepeat]: a mesma partitura entra uma vez só. [deleteOthers]: apaga os que foram juntados.
     */
    fun merge(ids: List<String>, into: String?, newName: String, noRepeat: Boolean, deleteOthers: Boolean): Setlist? {
        val src = ids.mapNotNull { get(it) }
        if (src.isEmpty()) return null
        val ordered = if (into != null) src.sortedBy { if (it.id == into) 0 else 1 } else src
        val seen = HashSet<String>()
        val items = ordered.flatMap { it.items }.filter { !noRepeat || seen.add(it.path) }
        val target = if (into != null && get(into) != null) {
            update(into) { it.copy(items = items) }
            get(into)!!
        } else {
            Setlist(UUID.randomUUID().toString(), newName.trim().ifEmpty { "Setlist juntado" }, items, src.first().folder).also {
                setlists = setlists + it
                saveSetlists()
            }
        }
        if (deleteOthers) deleteMany(src.map { it.id }.filter { it != target.id })
        return target
    }

    fun renameItem(id: String, index: Int, name: String?) = update(id) {
        if (index !in it.items.indices) {
            it
        } else {
            val m = it.items.toMutableList()
            m[index] = m[index].copy(name = name?.trim()?.ifEmpty { null })
            it.copy(items = m)
        }
    }

    fun removeAt(id: String, index: Int) = update(id) {
        if (index !in it.items.indices) it else it.copy(items = it.items.toMutableList().also { m -> m.removeAt(index) })
    }

    fun move(id: String, index: Int, delta: Int) = update(id) {
        val j = index + delta
        if (index !in it.items.indices || j !in it.items.indices) {
            it
        } else {
            val m = it.items.toMutableList()
            val x = m.removeAt(index)
            m.add(j, x)
            it.copy(items = m)
        }
    }

    private fun update(id: String, f: (Setlist) -> Setlist) {
        setlists = setlists.map { if (it.id == id) f(it) else it }
        saveSetlists()
    }

    private fun loadSetlists(): List<Setlist> = try {
        if (!setFile.exists()) {
            emptyList()
        } else {
            fromJson(setFile.readText())
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun fromJson(t: String): List<Setlist> {
            val arr = JSONArray(t)
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val items = o.getJSONArray("items")
                Setlist(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    folder = o.optString("folder").ifEmpty { null },
                    items = (0 until items.length()).map { k ->
                        val x = items.get(k)
                        if (x is JSONObject) {
                            SetItem(x.getString("path"), x.optString("name").ifEmpty { null })
                        } else {
                            SetItem(x.toString())
                        }
                    },
                )
            }
    }

    /** Troca vários setlists de uma vez: saem os de [remove], entram os de [add] (no lugar dos que saíram, no fim). */
    fun swap(remove: Set<String>, add: List<Setlist>) {
        add.mapNotNull { it.folder }.distinct().forEach { createFolder(it) }
        setlists = setlists.filter { it.id !in remove } + add.filter { a -> a.id in remove || setlists.none { it.id == a.id } }
        saveSetlists()
    }

    /** Pastas de setlists que ficaram vazias (só entre [names]) somem. */
    fun dropEmpty(names: Collection<String>) = names.filter { n -> n.isNotEmpty() && countIn(n) == 0 && folders().none { it != n && SetFolder.inside(it, n) } }.forEach { deleteFolder(it) }

    fun toJson(l: List<Setlist>): String {
            val arr = JSONArray()
            for (s in l) {
                arr.put(
                    JSONObject()
                        .put("id", s.id)
                        .put("name", s.name)
                        .apply { if (s.folder != null) put("folder", s.folder) }
                        .put(
                            "items",
                            JSONArray().also { a ->
                                s.items.forEach { it2 ->
                                    val o = JSONObject().put("path", it2.path)
                                    if (it2.name != null) o.put("name", it2.name)
                                    a.put(o)
                                }
                            },
                        )
                )
            }
            return arr.toString(1)
    }

    private fun saveSetlists() {
        try {
            val tmp = File(setFile.path + ".tmp")
            tmp.writeText(toJson(setlists))
            tmp.renameTo(setFile)
        } catch (_: Exception) {
        }
    }

    /** Depois de mover arquivos/pastas, aponta os setlists para os caminhos novos. */
    fun relink(moved: Map<String, String>) {
        if (moved.isEmpty()) return
        fun map(p: String) = relinked(moved, p)
        setlists = setlists.map { sl -> sl.copy(items = sl.items.map { it.copy(path = map(it.path)) }) }
        saveSetlists()
        Ratings.relink(moved)
        if (opened.any { o -> map(o.path) != o.path }) {
            opened = opened.map { it.copy(path = map(it.path)) }
            saveOpened()
        }
        // As vezes tocadas acompanham o arquivo.
        if (history.any { map(it.path) != it.path }) {
            history = history.map { it.copy(path = map(it.path)) }
            try {
                histFile.writeText(history.joinToString("") { "${it.time}\t${it.seconds}\t${it.path}\n" })
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Arquivo apagado fora do app, trocado por outra cópia: setlists e histórico apontam para a cópia
     * (só os caminhos exatos; nome próprio no setlist é mantido).
     */
    fun replaceMissing(map: Map<String, String>) {
        if (map.isEmpty()) return
        setlists = setlists.map { sl -> sl.copy(items = sl.items.map { map[it.path]?.let { n -> it.copy(path = n) } ?: it }) }
        saveSetlists()
        if (opened.any { it.path in map }) {
            opened = opened.map { o -> map[o.path]?.let { o.copy(path = it) } ?: o }
            saveOpened()
        }
        if (history.any { it.path in map }) {
            history = history.map { p -> map[p.path]?.let { p.copy(path = it) } ?: p }
            try {
                histFile.writeText(history.joinToString("") { "${it.time}\t${it.seconds}\t${it.path}\n" })
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Troca a música [index] do setlist por outro arquivo. O nome dado no setlist fica se for a mesma música;
     * numa música diferente ele sai (senão mostraria o nome da antiga). Devolve posição e o que havia lá (para desfazer).
     */
    fun replaceItem(id: String, index: Int, old: String, path: String): Pair<Int, SetItem>? {
        val s = get(id) ?: return null
        val i = if (s.items.getOrNull(index)?.path == old) index else s.items.indexOfFirst { x -> x.path == old }
        val was = s.items.getOrNull(i) ?: return null
        val name = was.name?.takeIf { ReplaceSearch.sameTitle(it, File(path).nameWithoutExtension) }
        putItem(id, i, SetItem(path, name))
        return i to was
    }

    fun putItem(id: String, index: Int, item: SetItem) = update(id) {
        if (index !in it.items.indices) it else it.copy(items = it.items.toMutableList().also { m -> m[index] = item })
    }

    // ---------- histórico ----------

    fun recordPlay(path: String, seconds: Int) {
        val p = Play(System.currentTimeMillis(), path, seconds)
        history = history + p
        try {
            histFile.appendText("${p.time}\t${p.seconds}\t${p.path}\n")
        } catch (_: Exception) {
        }
    }

    private fun loadHistory(): List<Play> = try {
        if (!histFile.exists()) {
            emptyList()
        } else {
            histFile.readLines().mapNotNull { line ->
                val parts = line.split('\t', limit = 3)
                if (parts.size < 3) null else Play(parts[0].toLongOrNull() ?: 0L, parts[2], parts[1].toIntOrNull() ?: 0)
            }
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun playCount(path: String): Int = history.count { it.path == path }

    // ---------- automáticos ----------

    fun autoSetlists(): List<AutoSetlist> {
        if (history.isEmpty()) return emptyList()
        val counts = history.groupingBy { it.path }.eachCount()
        val top = counts.entries.sortedByDescending { it.value }.map { it.key }
        val out = mutableListOf(AutoSetlist("auto:top", "Mais tocadas", top.take(40)))
        val byArtist = top.mapNotNull { p ->
            val artist = Meta.guess(File(p).nameWithoutExtension).artist ?: return@mapNotNull null
            artist to p
        }.groupBy({ it.first }, { it.second })
        byArtist.entries
            .filter { it.value.size >= 2 }
            .sortedByDescending { e -> e.value.sumOf { counts[it] ?: 0 } }
            .take(12)
            .forEach { e -> out.add(AutoSetlist("auto:artist:${e.key}", e.key, e.value)) }
        return out
    }
}

/**
 * Palpite de artista e título a partir do nome do arquivo. É aproximado:
 * - "Título - Artista - Código - Gênero - Tom - BPM" (padrão renomeado) → título primeiro;
 * - "artista - música" (nomes curtos) → decide pela frequência na biblioteca: quem se repete é o artista.
 */
object Meta {
    data class Guess(val artist: String?, val title: String)

    private val keyRe = Regex("^[A-Ga-g](#|b|♯|♭)?(m|min|maj|M|maior|menor)?$")
    private val bpmRe = Regex("^\\d{2,3}\\s?(bpm)?$", RegexOption.IGNORE_CASE)
    private val longNum = Regex("^\\d{5,}$")
    private val leadingId = Regex("^\\d{5,}[-_ ]+")
    private val trailingCopy = Regex("(_\\d+|\\s*\\(\\d+\\))$")
    private val genres = setOf(
        "jazz", "jazz ballad", "jazz vocal", "brasil", "bossa", "samba", "mpb", "choro", "pop", "rock",
        "pop rock", "classico", "clássico", "gospel", "latin", "blues", "funk", "soul", "r&b", "country",
        "forro", "forró", "sertanejo", "tango", "bolero", "valsa", "waltz", "ballad",
    )

    fun isKey(p: String) = keyRe.matches(p.trim())

    data class Info(val artist: String?, val title: String, val genre: String?, val key: String?, val bpm: Int?)

    private fun normKey(p: String): String {
        val t = p.trim().replace("♯", "#").replace("♭", "b")
        val k = t.substring(0, 1).uppercase() + t.substring(1)
        return k.replace("menor", "m").replace("min", "m").replace("maior", "").replace("maj", "")
    }

    /** Artista, título, gênero, tom e BPM tirados do nome do arquivo (estimativa). */
    fun info(name: String): Info {
        val n = name.replace(leadingId, "").replace(trailingCopy, "").trim()
        val raw = if (n.contains(" - ")) n.split(" - ").map { it.trim() }.filter { it.isNotEmpty() } else listOf(n)
        val key = raw.firstOrNull { keyRe.matches(it) }?.let { normKey(it) }
        val bpm = bpmOf(n)
        val genre = raw.firstOrNull { p ->
            val low = p.lowercase()
            low in genres || low.startsWith("brasil ") || low.startsWith("jazz ")
        }?.lowercase() ?: raw.drop(2).firstOrNull { Album.full(it) == null && Album.isGenre(it) }?.lowercase()
        val g = guess(name)
        return Info(g.artist, g.title, genre, key, bpm)
    }

    /** BPM escrito no nome do arquivo (ex.: "... - 95.pdf" ou "95 bpm"), se houver. */
    fun bpmOf(name: String): Int? =
        name.split(" - ").map { it.trim() }.firstNotNullOfOrNull { p ->
            if (bpmRe.matches(p)) p.filter(Char::isDigit).toIntOrNull()?.takeIf { it in 30..300 } else null
        }

    /** Frequência de cada trecho na biblioteca (preenchida a partir do índice de busca). */
    @Volatile var partFreq: Map<String, Int> = emptyMap()

    fun parts(name: String): Pair<List<String>, Int> {
        val n = name.replace(leadingId, "").replace(trailingCopy, "").trim()
        val raw = if (n.contains(" - ")) n.split(" - ") else listOf(n.replace('_', ' '))
        val all = raw.map { it.trim() }.filter { it.isNotEmpty() }
        val album = if (raw.size >= 3) Album.inName(n) else null
        // Depois do álbum só vêm gênero, tom e andamento: "Alimony - 19100 - antiga" não tem artista.
        val at = if (album == null) -1 else all.indexOfFirst { it == album || Album.full(it) != null }
        val useful = all.filterIndexed { i, p ->
            val low = p.lowercase()
            !(i > 0 && album != null && (p == album || Album.full(p) != null)) && !(at in 1 until i) && !keyRe.matches(p) && !bpmRe.matches(p) && !longNum.matches(p) &&
                low !in genres && !low.startsWith("brasil ") && !low.startsWith("jazz ")
        }
        return useful to all.size
    }

    fun guess(name: String): Guess {
        val (ps, total) = parts(name)
        if (ps.isEmpty()) return Guess(null, name)
        if (ps.size == 1) return Guess(null, ps[0])
        val a = ps[0]
        val b = ps[1]
        // Padrão completo (com código, gênero, tom, BPM): Título - Artista.
        if (total >= 4 || Album.inName(name) != null) return Guess(b, a)
        val fa = artistScore(a)
        val fb = artistScore(b)
        return when {
            fb > fa -> Guess(b, a)
            else -> Guess(a, b)
        }
    }

    /**
     * Só o título. O acervo está em "Título - Artista": na dúvida, vale a primeira parte; a segunda só quando
     * a primeira é claramente o artista (aparece mais vezes no acervo).
     */
    fun titleOf(name: String): String {
        val (ps, total) = parts(name)
        if (ps.isEmpty()) return name
        if (ps.size == 1 || total >= 4 || Album.inName(name) != null) return ps[0]
        return if (artistScore(ps[0]) > artistScore(ps[1])) ps[1] else ps[0]
    }

    /** Conta quantas vezes cada trecho aparece nos nomes da biblioteca (inteiro e separado em participações). */
    fun buildFreq(names: Sequence<String>) {
        val m = HashMap<String, Int>()
        val solo = HashMap<String, Int>()
        for (nm in names) {
            val (ps, _) = parts(nm)
            for (p in ps.take(2)) {
                val feat = (listOf(p) + featSplit(p)).map { key(it) }.filter { it.isNotEmpty() }.toSet()
                for (k in feat) solo[k] = (solo[k] ?: 0) + 1
                val pieces = feat + featSplit(p).flatMap { listSplit(it) }.map { key(it) }.filter { it.isNotEmpty() }
                for (k in pieces) m[k] = (m[k] ?: 0) + 1
            }
        }
        partFreq = m
        soloFreq = solo
    }

    /** Quantas vezes um nome aparece sozinho (sem ser pedaço de "A & B"). */
    @Volatile var soloFreq: Map<String, Int> = emptyMap()

    /** Chave de comparação: sem acento, minúsculas, espaços simples. */
    fun key(s: String): String = Fs.norm(s).replace(Regex("[\\s.]+"), " ").trim()

    private val featRe = Regex(
        "\\s*[(\\[]?\\s*\\b(feat\\.?|ft\\.?|featuring|part\\.?|participa[cç][aã]o(\\s+especial)?(\\s+de)?|with|com)\\s+",
        RegexOption.IGNORE_CASE,
    )
    private val listRe = Regex("\\s+(&|e|and|x|y)\\s+|\\s*,\\s*|\\s*/\\s*", RegexOption.IGNORE_CASE)

    /** "Elton John feat. Kiki Dee" → [Elton John, Kiki Dee]. */
    private fun featSplit(a: String): List<String> =
        a.split(featRe).map { it.trim().trim('(', ')', '[', ']').trim() }.filter { it.isNotEmpty() }

    private fun listSplit(a: String): List<String> =
        a.split(listRe).map { it.trim() }.filter { it.isNotEmpty() }

    private fun artistScore(p: String): Int {
        val whole = partFreq[key(p)] ?: 0
        val pieces = featSplit(p).flatMap { listOf(it) + listSplit(it) }.maxOfOrNull { partFreq[key(it)] ?: 0 } ?: 0
        return maxOf(whole, pieces)
    }

    /**
     * Todos os artistas de um trecho, para agrupar:
     * participações sempre separam; "&", "e", "x", "," só separam se cada nome existir sozinho na biblioteca
     * (assim "Simon & Garfunkel" continua junto).
     */
    fun artistsOf(a: String): List<String> {
        val out = mutableListOf<String>()
        for (piece in featSplit(a)) {
            val sub = listSplit(piece)
            if (sub.size > 1 && sub.all { (soloFreq[key(it)] ?: 0) >= 1 }) {
                out.addAll(sub)
            } else {
                out.add(piece)
            }
        }
        return out.ifEmpty { listOf(a) }
    }
}

/**
 * Classificação com estrelas (1 a 5) por arquivo. Fica num JSON do app (o arquivo não muda).
 * Lida em tempo real pela tela (estado observável).
 */
object Ratings {
    private var file: File? = null
    var map by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "classificacao.json")
        file = f
        map = try {
            if (!f.exists()) emptyMap() else JSONObject(f.readText()).let { o ->
                o.keys().asSequence().associateWith { o.getInt(it) }
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun of(path: String): Int = map[path] ?: 0

    /** n = 0 remove a classificação. */
    fun set(paths: Collection<String>, n: Int) {
        val m = map.toMutableMap()
        paths.forEach { if (n in 1..5) m[it] = n else m.remove(it) }
        map = m
        save()
    }

    fun relink(moved: Map<String, String>) {
        if (moved.isEmpty()) return
        fun mapP(p: String) = relinked(moved, p)
        map = map.entries.associate { mapP(it.key) to it.value }
        save()
    }

    fun count(n: Int) = map.count { it.value == n && !Excluded.has(it.key) }

    private fun save() {
        val f = file ?: return
        try {
            val o = JSONObject()
            map.forEach { (k, v) -> o.put(k, v) }
            f.writeText(o.toString())
        } catch (_: Exception) {
        }
    }
}
