package com.eduberigo.estante

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Índice de nomes de arquivo para a busca, cobrindo todas as pastas do Início.
 * A chave inclui o nome da pasta do Início e as subpastas, então
 * "casamento perfect" acha "Casamentos/Perfect - Ed Sheeran ...pdf".
 */
object SearchIndex {
    class Item(val path: String, val key: String)

    @Volatile private var sig: String? = null
    @Volatile private var items: List<Item> = emptyList()

    val size: Int get() = items.size

    private fun signature(roots: List<File>) = roots.map { it.absolutePath }.sorted().joinToString("|")

    private fun make(roots: List<File>, path: String): Item {
        val root = roots
            .filter { path.startsWith(it.absolutePath + "/") }
            .maxByOrNull { it.absolutePath.length }
        val rel = if (root != null) {
            root.name + "/" + path.removePrefix(root.absolutePath).trimStart('/')
        } else {
            path
        }
        return Item(path, Fs.norm(rel + " " + Album.searchText(path)))
    }

    @Volatile private var freqSig: String? = null

    suspend fun ensure(ctx: Context, roots: List<File>, force: Boolean, onProgress: (Int) -> Unit) {
        ensureIndex(ctx, roots, force, onProgress)
        withContext(Dispatchers.Default) {
            val s = sig
            if (s != null && s != freqSig) {
                Meta.buildFreq(items.asSequence().map { File(it.path).nameWithoutExtension })
                freqSig = s
            }
        }
    }

    /**
     * O índice fica guardado por pasta do Início (index2.txt). Ao abrir o app, cada pasta que já está
     * guardada carrega na hora; só uma pasta nova (nunca indexada) é lida do zero. Assim, se o cartão de
     * memória demorar a aparecer, ou a ordem das pastas mudar, o índice não recomeça.
     */
    private suspend fun ensureIndex(ctx: Context, roots: List<File>, force: Boolean, onProgress: (Int) -> Unit) {
        withContext(Dispatchers.IO) {
            val s = signature(roots)
            if (!force && sig == s && items.isNotEmpty()) return@withContext
            val cacheFile = File(ctx.filesDir, "index2.txt")
            val cached = if (force) LinkedHashMap() else readCache(cacheFile)
            if (!force && cached.isEmpty()) {
                // Índice do formato antigo (uma lista só): aproveita, se for das mesmas pastas.
                val old = File(ctx.filesDir, "index.txt")
                try {
                    if (old.exists()) {
                        val lines = old.readLines()
                        if (lines.isNotEmpty() && lines[0].split("|").sorted().joinToString("|") == s) {
                            val paths = lines.drop(1).filter { it.isNotBlank() }
                            for (r in roots) cached[r.absolutePath] = paths.filter { it.startsWith(r.absolutePath + "/") }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            val all = if (force) readCache(cacheFile) else cached
            val per = LinkedHashMap<String, List<String>>()
            var counted = 0
            // Guardado a cada pasta lida: se o app fechar no meio, as pastas já lidas não são lidas de novo.
            val saving = LinkedHashMap<String, List<String>>(all)
            for (root in roots) {
                val key = root.absolutePath
                val have = cached[key]
                if (have != null) {
                    per[key] = have
                    continue
                }
                val list = ArrayList<String>()
                if (!Excluded.has(key)) {
                    walkFast(root, list) {
                        ensureActive()
                        counted++
                        if (counted % 250 == 0) onProgress(counted)
                    }
                }
                per[key] = list
                saving[key] = list
                if (roots.size > 1) writeCache(cacheFile, saving)
            }
            val seen = HashSet<String>()
            val out = ArrayList<Item>()
            for ((_, list) in per) for (p in list) {
                if (!Excluded.has(p) && seen.add(p)) out.add(make(roots, p))
            }
            items = out
            sig = s
            lastFull = if (force) System.currentTimeMillis() else lastFull
            val walked = per.keys.count { it !in cached }
            android.util.Log.i(
                "Estante",
                "índice: ${per.size - walked} pasta(s) do índice guardado, $walked lida(s) agora, ${out.size} arquivos" +
                    if (force) " (releitura)" else "",
            )
            // Guarda as pastas atuais e também as que só estão indisponíveis agora (cartão fora),
            // para não ler tudo de novo quando voltarem. Pastas que existem mas saíram do Início caem fora.
            val keep = LinkedHashMap<String, List<String>>(per)
            for ((k, v) in all) if (k !in keep && !File(k).isDirectory) keep[k] = v
            // Também grava quando o índice veio do formato antigo (senão ele seria relido a cada abertura).
            if (keep != all || per.keys.any { it !in cached } || !cacheFile.exists()) writeCache(cacheFile, keep)
        }
    }

    /**
     * Lê a árvore de pastas pelos nomes: arquivos com extensão de partitura (pdf, imagens) entram sem
     * consultar o arquivo um por um (no cartão de memória isso é o que mais demora); só nomes sem essa
     * extensão são conferidos para saber se são pastas.
     */
    private fun walkFast(dir: File, out: MutableList<String>, tick: () -> Unit) {
        val names = dir.list() ?: return
        val base = dir.absolutePath
        for (n in names) {
            if (n.startsWith(".")) continue
            val p = "$base/$n"
            val ext = n.substringAfterLast('.', "").lowercase()
            if (ext == "pdf" || ext in imageExt) {
                if (!Excluded.has(p)) {
                    out.add(p)
                    tick()
                }
                continue
            }
            if (n == "Estante-Lixeira" || n == Copies.FOLDER || Excluded.has(p)) continue
            val f = File(p)
            if (f.isDirectory) walkFast(f, out, tick)
        }
    }

    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif")

    /** Hora da última leitura completa das pastas (para não repetir a cada volta ao app). */
    @Volatile var lastFull = 0L
        private set

    private fun readCache(f: File): LinkedHashMap<String, List<String>> {
        val m = LinkedHashMap<String, List<String>>()
        try {
            if (!f.exists()) return m
            var cur: ArrayList<String>? = null
            var ok = false
            f.forEachLine { line ->
                when {
                    line == "#fim" -> ok = true
                    line.startsWith("#pasta\t") -> {
                        cur = ArrayList<String>().also { m[line.removePrefix("#pasta\t")] = it }
                    }
                    line.isNotBlank() -> cur?.add(line)
                }
            }
            // Arquivo cortado no meio (app fechado enquanto gravava): não confia.
            if (!ok) m.clear()
        } catch (_: Exception) {
            m.clear()
        }
        return m
    }

    @Synchronized
    private fun writeCache(f: File, m: Map<String, List<String>>) {
        try {
            val tmp = File(f.path + ".tmp")
            tmp.bufferedWriter().use { w ->
                for ((root, list) in m) {
                    w.write("#pasta\t$root")
                    w.newLine()
                    for (p in list) {
                        w.write(p)
                        w.newLine()
                    }
                }
                w.write("#fim")
                w.newLine()
            }
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
        } catch (_: Exception) {
        }
    }

    @Volatile private var dirsSig: String? = null
    @Volatile private var dirs: Map<String, List<String>> = emptyMap()

    /**
     * Pastas (dentro das pastas do Início) cujo nome bate com algum dos nomes dados, sem acento
     * e sem diferença de maiúsculas. Usado para achar a pasta do artista.
     */
    fun dirsNamed(names: Collection<String>): List<File> {
        val s = sig ?: return emptyList()
        if (dirsSig != s) {
            val m = HashMap<String, MutableList<String>>()
            val seen = HashSet<String>()
            for (it in items) {
                var p = File(it.path).parentFile
                while (p != null && seen.add(p.absolutePath)) {
                    m.getOrPut(Fs.norm(p.name)) { mutableListOf() }.add(p.absolutePath)
                    p = p.parentFile
                }
            }
            dirs = m
            dirsSig = s
        }
        return names.map { Fs.norm(it.trim()) }.filter { it.length >= 2 }.distinct()
            .flatMap { dirs[it].orEmpty() }.distinct().map { File(it) }
    }

    @Volatile private var namesFor: List<Item>? = null
    @Volatile private var names: Map<String, List<String>> = emptyMap()

    /** Arquivos com este nome (sem diferença de acento/maiúsculas), em qualquer pasta do acervo. */
    fun byName(fileName: String): List<String> {
        val cur = items
        if (namesFor !== cur) {
            names = cur.groupBy({ Fs.norm(it.path.substringAfterLast('/')) }, { it.path })
            namesFor = cur
        }
        return names[Fs.norm(fileName)].orEmpty()
    }

    /** Todos os caminhos indexados (para navegar por artista, título, gênero, tom). */
    fun allPaths(): List<String> = items.asSequence().map { it.path }.filter { !Excluded.has(it) }.toList()

    /**
     * A palavra [t] aparece inteira em [key]? ("ship" acha "Ship of Fools", não acha "Friendship").
     * Espaço, hífen, barra, ponto, parênteses etc. separam as palavras.
     */
    fun hasWord(key: String, t: String): Boolean {
        var i = key.indexOf(t)
        while (i >= 0) {
            val e = i + t.length
            if ((i == 0 || !key[i - 1].isLetterOrDigit()) && (e >= key.length || !key[e].isLetterOrDigit())) return true
            i = key.indexOf(t, i + 1)
        }
        return false
    }

    /** [t] começa alguma palavra de [key] ("cruz" acha "Cruzeiro", "ship" não acha "Friendship"). */
    private fun startsWord(key: String, t: String): Boolean {
        var i = key.indexOf(t)
        while (i >= 0) {
            if (i == 0 || !key[i - 1].isLetterOrDigit()) return true
            i = key.indexOf(t, i + 1)
        }
        return false
    }

    /** Setlists com todas as palavras no nome ou na pasta; os que têm tudo no nome vêm antes. */
    fun setlists(all: List<Setlist>, query: String, wholeWords: Boolean): List<Setlist> {
        val tokens = Fs.norm(query).split(' ', '\t').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()
        fun has(s: String) = Fs.norm(s).let { k -> tokens.all { if (wholeWords) startsWord(k, it) else k.contains(it) } }
        val (name, folder) = all.filter { has(it.folder.orEmpty() + " " + it.name) }.partition { has(it.name) }
        val order = Comparator<Setlist> { a, b -> NaturalOrder.compare(a.name, b.name) }
        return name.sortedWith(order) + folder.sortedWith(order)
    }

    /** [whole] = todas as palavras inteiras; [part] = só aparecem dentro de outras palavras (menos relevantes). */
    data class Found(val whole: List<Entry>, val part: List<Entry>)

    /**
     * Todas as palavras precisam aparecer no caminho (pasta + nome), sem acento.
     * Com [wholeWords], o que só bate dentro de outra palavra vai para [Found.part].
     */
    fun search(query: String, wholeWords: Boolean, limit: Int = 400): Found {
        val tokens = Fs.norm(query).split(' ', '\t').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return Found(emptyList(), emptyList())
        val missing = HashSet<String>()
        val whole = ArrayList<Item>()
        val part = ArrayList<Item>()
        // "New Real Book 2" ou "NRBK2": só as partituras desse livro; o resto que tenha essas palavras vem depois.
        val album = Album.query(query)
        val max = if (album != null) 2000 else limit
        for (item in items) {
            if (whole.size >= max && (part.size >= limit || !wholeWords)) break
            if (!tokens.all { item.key.contains(it) }) continue
            if (Excluded.has(item.path)) continue
            // Arquivo apagado ou movido fora do app: some da busca (e do índice).
            if (!File(item.path).exists()) {
                missing.add(item.path)
                continue
            }
            if (if (album != null) Album.of(item.path) == album else !wholeWords || tokens.all { hasWord(item.key, it) }) {
                if (whole.size < max) whole.add(item)
            } else if (part.size < limit) {
                part.add(item)
            }
        }
        if (missing.isNotEmpty()) forget(missing)
        fun ent(l: List<Item>) = l.map { Fs.entry(File(it.path)) }.sortedWith(Comparator { a, b -> NaturalOrder.compare(a.name, b.name) })
        return Found(ent(whole), ent(part))
    }

    /** Arquivos que mudaram de pasta ou de nome: o índice acompanha na hora, sem esperar a releitura das pastas. */
    fun moved(roots: List<File>, map: Map<String, String>) {
        if (map.isEmpty() || items.isEmpty()) return
        val seen = HashSet<String>()
        items = items.mapNotNull { i ->
            val n = relinked(map, i.path)
            val x = if (n == i.path) i else if (roots.any { n.startsWith(it.absolutePath + "/") }) make(roots, n) else null
            x?.takeIf { seen.add(it.path) }
        }
        dirsSig = null
        freqSig = null
    }

    /** Tira caminhos do índice na hora (depois de apagar/mover pelo app ou ao achar arquivo sumido). */
    fun forget(paths: Collection<String>) {
        if (paths.isEmpty()) return
        val set = paths.toHashSet()
        // Sobe pelas pastas de cada arquivo: rápido mesmo tirando dezenas de milhares de uma vez.
        fun gone(p: String): Boolean {
            var q = p
            while (q.length > 1) {
                if (q in set) return true
                q = q.substringBeforeLast('/', "")
            }
            return false
        }
        items = items.filter { !gone(it.path) }
    }
}
