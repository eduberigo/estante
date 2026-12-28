package com.eduberigo.estante

import java.text.Normalizer
import java.util.Locale

/** Uma linha da lista: "Título - Artista". */
data class ListSong(val raw: String, val title: String, val artist: String?)

/** Um bloco da lista: o nome do setlist e as músicas. */
data class ListBlock(val name: String, val songs: List<ListSong>)

enum class MatchLevel { SURE, CHECK, NONE }

/** [best] = partitura escolhida (null = não achou); [options] = outras possíveis, da melhor para a pior. */
data class ListMatchResult(val level: MatchLevel, val best: String?, val options: List<String>, val why: String = "")

/** Lê uma lista de músicas em texto. */
object ListParser {
    private val header = Regex("^(dia|day|set|setlist|bloco|parte|show|noite)\\b.*", RegexOption.IGNORE_CASE)
    private val number = Regex("^\\s*(\\d{1,4}\\s*[.)\\]]\\s+|\\d{1,4}\\s*[.)]|\\d{1,4}\\t|[-•*–▪]\\s+)")

    fun parse(text: String): List<ListBlock> {
        val lines = text.replace("\uFEFF", "").replace("\r", "").split('\n').map { it.trim() }
        // Blocos separados por linha em branco.
        val groups = ArrayList<MutableList<String>>()
        var cur = ArrayList<String>()
        for (l in lines) {
            val clean = l.replace(Regex("^\\d{1,4}\\t"), "").trim()
            if (clean.isEmpty()) {
                if (cur.isNotEmpty()) { groups.add(cur); cur = ArrayList() }
            } else cur.add(clean)
        }
        if (cur.isNotEmpty()) groups.add(cur)
        if (groups.isEmpty()) return emptyList()
        val multi = groups.size > 1
        val named = groups.count { isHeader(it[0]) }
        val out = ArrayList<ListBlock>()
        var name: String? = null
        var songs = ArrayList<ListSong>()
        fun flush() {
            if (songs.isNotEmpty()) out.add(ListBlock(name ?: if (out.isEmpty()) "" else "Parte ${out.size + 1}", songs))
            songs = ArrayList()
            name = null
        }
        for (g in groups) {
            if (multi && (named > 0 || g[0].let { !it.contains(" - ") })) flush()
            g.forEachIndexed { i, l ->
                // Título: "DIA 1 - SET 2…", linha terminada em ":", ou a primeira linha do bloco sem " - ".
                val head = isHeader(l) || (i == 0 && g.size > 1 && !l.contains(" - ") && !number.containsMatchIn(l) &&
                    g.drop(1).count { it.contains(" - ") } * 2 >= g.size - 1)
                if (head) {
                    flush()
                    name = l.trimEnd(':').trim().trim('#', '*').trim()
                } else song(l)?.let { songs.add(it) }
            }
        }
        flush()
        return out
    }

    private fun isHeader(l: String) = l.endsWith(":") || l.startsWith("#") || (header.matches(l) && l.any { it.isDigit() })

    fun song(line: String): ListSong? {
        val l = number.replace(line, "").trim()
        if (l.isEmpty()) return null
        val i = Regex("\\s[-–—]\\s").findAll(l).lastOrNull()
        val title = if (i != null) l.substring(0, i.range.first).trim() else l
        val artist = i?.let { l.substring(it.range.last + 1).trim() }?.ifEmpty { null }
        return ListSong(l, title, artist)
    }
}

/** Acha, no acervo, a partitura de cada música da lista, pelos nomes dos arquivos. */
class ListMatcher(paths: List<String>, private val bonus: (String) -> Int = { 0 }) {
    companion object {
        private val accents = Regex("\\p{Mn}+")
        private val paren = Regex("\\([^)]*\\)|\\[[^]]*]")
        private val split = Regex("\\s+[-–—]\\s+|\\s*_-_\\s*")
        private val leadingId = Regex("^\\d{5,}[-_ ]+|^\\d{1,3}\\s*[.)]\\s+")
        private val trailingCopy = Regex("(_\\d+|\\s*\\(\\d+\\))$")
        private val noise = Regex("^([a-g](#|b)?(m|min|maj|maior|menor)?|\\d{2,3}\\s?(bpm)?|\\d{4,}|x+)$")
        private val stop = setOf("the", "a", "an", "of", "in", "on", "to", "and", "o", "e", "de", "da", "do", "la", "le", "with", "for")
        private val genres = setOf(
            "jazz", "jazz ballad", "jazz vocal", "brasil", "bossa", "bossa nova", "samba", "mpb", "choro", "pop", "rock", "pop rock",
            "classico", "classical", "gospel", "latin", "blues", "funk", "soul", "r b", "country", "disco", "swing", "forro",
            "sertanejo", "tango", "bolero", "valsa", "waltz", "ballad", "soundtrack", "musical", "reggae",
        )
        private val noArtist = setOf("standard", "cancao napolitana", "tradicional", "traditional", "trad", "folk")

        fun key(s: String): String {
            val n = accents.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)
            val sb = StringBuilder(n.length)
            for (c in n) when {
                c == '\'' || c == '’' || c == '‘' || c == '`' || c == '´' -> {}
                c == '&' -> sb.append(" and ")
                c.isLetterOrDigit() -> sb.append(c)
                else -> sb.append(' ')
            }
            return sb.toString().split(' ').filter { it.isNotEmpty() }.joinToString(" ").removePrefix("the ")
        }

        private fun sq(k: String) = k.replace(" ", "")
        private fun has(text: String, words: String) = words.isNotEmpty() && " $text ".contains(" $words ")

        /** Grafias possíveis do título: inteiro, sem os parênteses, o que está nos parênteses, cada lado da barra. */
        fun titles(t: String): List<String> {
            val out = LinkedHashSet<String>()
            out.add(key(t))
            out.add(key(paren.replace(t, " ")))
            val halves = t.split(" / ")
            if (halves.size > 1) halves.forEach { out.add(key(it)) }
            Regex("\\(([^)]*)\\)").findAll(t).forEach { m -> key(m.groupValues[1]).let { if (it.split(' ').size >= 2) out.add(it) } }
            return out.filter { it.isNotEmpty() }
        }

        fun artists(a: String?): List<String> {
            if (a == null) return emptyList()
            val full = key(a)
            if (full in noArtist) return emptyList()
            val parts = paren.replace(a, " ").split(Regex("\\s*[/,&+]\\s*|\\s+(?:e|and|feat\\.?|ft\\.?|with|x)\\s+", RegexOption.IGNORE_CASE))
            return (listOf(full) + parts.map { key(it) }).filter { it.length >= 2 && it !in noArtist }.distinct()
        }

        /** Distância de edição, desistindo depois de [max]. */
        fun distance(a: String, b: String, max: Int): Int {
            if (kotlin.math.abs(a.length - b.length) > max) return max + 1
            var p = IntArray(b.length + 1) { it }
            var c = IntArray(b.length + 1)
            for (i in 1..a.length) {
                c[0] = i
                var low = i
                for (j in 1..b.length) {
                    c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                    if (c[j] < low) low = c[j]
                }
                if (low > max) return max + 1
                val t = p; p = c; c = t
            }
            return p[b.length]
        }
    }

    private class F(val path: String, val name: String, val segs: List<String>, val dirs: String)

    private val files = ArrayList<F>(paths.size)
    private val bySeg = HashMap<String, MutableList<Int>>()
    private val byWord = HashMap<String, MutableList<Int>>()

    init {
        for (p in paths) {
            if (p.contains("/Estante-Lixeira/") || p.contains("/Estante-Duplicadas/")) continue
            val file = p.substringAfterLast('/')
            val base = trailingCopy.replace(leadingId.replace(file.substringBeforeLast('.'), ""), "")
            val parts = base.split(split).filter { it.isNotBlank() }
            val segs = parts.map { key(it) }.filter { it.isNotEmpty() && !noise.matches(it) && it !in genres && !it.startsWith("brasil ") && !it.startsWith("jazz ") }
            val dir = p.substringBeforeLast('/', "").split('/').takeLast(3).joinToString(" | ") { key(it) }
            val i = files.size
            files.add(F(p, key(base), segs, dir))
            val alts = HashSet<String>()
            for (s in parts) {
                alts.add(sq(key(s)))
                alts.add(sq(key(paren.replace(s, " "))))
            }
            alts.filter { it.isNotEmpty() }.forEach { bySeg.getOrPut(it) { ArrayList(1) }.add(i) }
            files[i].name.split(' ').toSet().forEach { byWord.getOrPut(it) { ArrayList(1) }.add(i) }
        }
    }

    private fun isPdf(p: String) = p.endsWith(".pdf", ignoreCase = true)

    private fun artistIn(f: F, arts: List<String>): Boolean {
        val where = f.name + " | " + f.dirs
        if (arts.any { has(where, it) }) return true
        // Sobrenome ("Jobim" acha "Antonio Carlos Jobim").
        return arts.any { a -> a.split(' ').let { w -> w.size >= 2 && w.last().length >= 5 && f.segs.any { s -> has(s, w.last()) } } }
    }

    /** [rivals]: artistas de outras músicas da lista com o mesmo título (ex.: as duas "Just the Way You Are"). */
    fun find(song: ListSong, rivals: List<String> = emptyList()): ListMatchResult {
        val ts = titles(song.title)
        val arts = artists(song.artist)
        val rivalKeys = rivals.flatMap { artists(it) }.filter { it !in arts }
        val score = HashMap<Int, Int>()
        fun put(i: Int, s: Int) { if (s > (score[i] ?: 0)) score[i] = s }

        // 1) Título igual a um trecho do nome.
        ts.forEachIndexed { k, t -> bySeg[sq(t)]?.forEach { put(it, if (k == 0) 100 else 95) } }
        // 2) Título dentro do nome, com todas as palavras.
        for (t in ts) {
            val words = t.split(' ').distinct()
            val lists = words.map { byWord[it] ?: emptyList<Int>() }
            val rare = lists.minBy { it.size }
            if (rare.isEmpty()) continue
            val solid = words.count { it !in stop }
            for (i in rare) {
                if (i in score) continue
                val f = files[i]
                if (has(f.name, t)) put(i, if (words.size >= 3) 80 else 60)
                else if (solid >= 2) { val w = f.name.split(' ').toHashSet(); if (words.all { it in w }) put(i, 50) }
            }
        }
        // 3) Grafia parecida ("Staying" × "Stayin'"), só se nada bateu com o artista.
        if (score.none { (i, s) -> s >= 80 && (arts.isEmpty() || artistIn(files[i], arts)) }) {
            for (t in ts) {
                val q = sq(t)
                if (q.length < 6) continue
                val max = when { q.length < 9 -> 1; q.length < 16 -> 2; else -> 3 }
                for ((s, l) in bySeg) if (s != q && distance(q, s, max) <= max) l.forEach { put(it, 75) }
            }
        }
        if (score.isEmpty()) return ListMatchResult(MatchLevel.NONE, null, emptyList())

        val withArtist = score.keys.filter { artistIn(files[it], arts) }.toHashSet()
        val ranked = score.entries.map { (i, s) ->
            val f = files[i]
            var v = s * 10
            if (i in withArtist) v += 400
            else if (rivalKeys.any { has(f.name, it) }) v -= 600
            if (isPdf(f.path)) v += 30
            v += bonus(f.path).coerceIn(0, 25)
            i to v
        }.sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { files[it.first].path.length }.thenBy { files[it.first].path })
        val options = ranked.take(30).map { files[it.first].path }
        val top = ranked[0].first
        val s = score[top]!!
        val f = files[top]
        val rival = top !in withArtist && rivalKeys.any { has(f.name, it) }
        // Outros nomes (artistas) entre os arquivos com o título igual.
        fun others(i: Int) = files[i].segs.filter { g -> ts.none { sq(it) == sq(g) } }.take(1)
        val exact = score.filter { it.value >= 95 }.keys
        return when {
            rival -> ListMatchResult(MatchLevel.NONE, null, options)
            s >= 95 && top in withArtist -> ListMatchResult(MatchLevel.SURE, f.path, options)
            s >= 95 && (arts.isEmpty() || others(top).isEmpty()) ->
                if (exact.flatMap { others(it) }.distinct().size <= 1) ListMatchResult(MatchLevel.SURE, f.path, options)
                else ListMatchResult(MatchLevel.CHECK, f.path, options, "há mais de uma versão")
            s >= 95 -> ListMatchResult(MatchLevel.CHECK, f.path, options, "outro artista no nome")
            top in withArtist -> ListMatchResult(MatchLevel.CHECK, f.path, options, "título parecido")
            s >= 80 -> ListMatchResult(MatchLevel.CHECK, f.path, options, "título dentro do nome")
            s == 75 && sq(ts[0]).length >= 9 -> ListMatchResult(MatchLevel.CHECK, f.path, options, "título parecido")
            else -> ListMatchResult(MatchLevel.NONE, null, options)
        }
    }

    fun findAll(blocks: List<ListBlock>): Map<ListSong, ListMatchResult> {
        val songs = blocks.flatMap { it.songs }.distinct()
        val same = songs.groupBy { key(it.title) }
        return songs.associateWith { s -> find(s, same[key(s.title)].orEmpty().filter { it != s }.mapNotNull { it.artist }) }
    }
}
