package com.eduberigo.estante

import java.text.Normalizer
import java.util.Locale

/** Um arquivo encontrado: caminho e tamanho. */
data class ScanFile(val path: String, val size: Long)

/** Um livro (várias páginas em imagem) ou uma música: os arquivos de mesmo nome-base numa pasta. */
class Book(val dir: String, val name: String, val family: String, val marked: Boolean, val pages: Map<String, ScanFile>) {
    val bytes get() = pages.values.sumOf { it.size }

    /** Números de página que faltam no meio da sequência (só para livros com páginas numeradas). */
    fun gaps(): List<Int> {
        val n = pages.keys.mapNotNull { it.substringBefore('.').toIntOrNull() }.sorted()
        if (n.size < 5) return emptyList()
        val have = n.toHashSet()
        return (n.first()..n.last()).filter { it !in have }
    }
}

/** [extra] é cópia de [keep]: todas as páginas de [extra] existem iguais em [keep]. [redone] = PDF regravado (OCR…): páginas iguais, bytes não. */
class CopyPair(val extra: Book, val keep: Book, val redone: Boolean = false)

class CopiesPlanResult(val books: List<Book>, val copies: List<CopyPair>, val partial: List<CopyPair>)

/**
 * Acha livros e músicas repetidos. Uma cópia só entra em [CopiesPlanResult.copies] se TODAS as páginas dela existirem,
 * com o mesmo nome e o mesmo conteúdo, em UM outro livro que fica. Se só uma parte for igual, vai para [CopiesPlanResult.partial]
 * e nada é mexido: assim um livro nunca fica dividido entre duas pastas.
 */
object CopiesPlan {
    // "(1)", "(2)", " - Cópia", " - Copy (2)", "Cópia de "
    private val mark = Regex("\\s*[-_ ]\\s*(?:c[oó]pia|copy)(?:\\s*\\(\\d{1,2}\\))?(?=$|[ _-]*page)|^(?:c[oó]pia de|copy of)\\s+|[ _]*\\(\\d{1,2}\\)(?=$|[ _-]*(?:page|p[aá]g))", RegexOption.IGNORE_CASE)
    private val page = Regex("^(.*?)[ _.-]*(?:page|p[aá]gina|p[aá]g)?[ _.-]*(\\d{1,4})$", RegexOption.IGNORE_CASE)
    private val siteId = Regex("^\\d{6,}[-_ ]+")
    private val accents = Regex("\\p{Mn}+")
    private val messy = Regex("(organizar|nova pasta|new folder|novos?$|download|c[oó]pia|copy|backup|temp|desorgan|repetid|duplicad|outros$|sem nome)", RegexOption.IGNORE_CASE)

    private fun norm(s: String) =
        accents.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").trim()

    fun books(files: List<ScanFile>): List<Book> {
        class B(val dir: String, val name: String, val family: String, val marked: Boolean) { val pages = LinkedHashMap<String, ScanFile>() }
        val map = LinkedHashMap<String, B>()
        for (f in files) {
            val dir = f.path.substringBeforeLast('/')
            val file = f.path.substringAfterLast('/')
            val ext = file.substringAfterLast('.', "").lowercase()
            val raw = file.substringBeforeLast('.')
            val clean = mark.replace(raw, "")
            val marks = mark.findAll(raw).joinToString("") { it.value.trim().lowercase() }
            // PDFs são músicas ou livros inteiros: número no fim faz parte do nome.
            val m = if (ext == "pdf") null else page.matchEntire(clean)
            val base = (m?.groupValues?.get(1) ?: clean).trim().ifEmpty { "(sem nome)" }
            val num = m?.groupValues?.get(2)?.toInt()
            // Arquivos que são só o número ("001.jpg"): o livro é a pasta.
            val fam = if (base == "(sem nome)") "pasta " + norm(dir.substringAfterLast('/')) else norm(siteId.replace(base, "")).ifEmpty { norm(base) }
            val key = "$dir\u0000$fam\u0000${norm(base)}\u0000$marks\u0000${if (ext == "pdf") file else ""}"
            val b = map.getOrPut(key) { B(dir, (if (base == "(sem nome)") dir.substringAfterLast('/') else base) + if (marks.isNotEmpty()) " $marks" else "", fam, marks.isNotEmpty()) }
            // Duas grafias da mesma página na mesma pasta ("_01" e "_1"): cada uma vira uma entrada.
            var k = "${num ?: ""}.$ext"
            while (k in b.pages) k += "+"
            b.pages[k] = f
        }
        return map.values.map { Book(it.dir, it.name, it.family, it.marked, it.pages) }
    }

    /** 0 = memória interna, 1 = cartão; fora do app vai para o fim (senão a música sumiria do app). */
    private fun place(b: Book, hidden: (String) -> Boolean) =
        (if (b.dir.startsWith("/storage/") && !b.dir.startsWith("/storage/emulated")) 1 else 0) + (if (hidden(b.dir)) 2 else 0)

    // Pastas de contexto (evento, repertório, tema): a música fica na pasta do artista ou do gênero.
    /** Pasta de repertório ou evento (ou dentro de uma): vale guardar como setlist. Pasta de artista, gênero ou método não. */
    fun isContext(dir: String) = dir.split('/').any { context.containsMatchIn(it) }

    private val context = Regex("(^sets?\\b|fich[aá]rio|casamento|^naty e|sele[cç]|^romanticas|^brahma$|^gala$|cantoras|repert[oó]rio|^emotions|^tirar$|para gringos)", RegexOption.IGNORE_CASE)

    /** PDF com quase o mesmo tamanho: pode ser o mesmo, regravado. */
    private fun close(a: ScanFile, b: ScanFile) =
        a.path.endsWith(".pdf", true) && b.path.endsWith(".pdf", true) && kotlin.math.abs(a.size - b.size) <= maxOf(200L, minOf(a.size, b.size) / 500)

    /** Qual fica (depois de [place]): o mais completo; depois sem "(1)"; depois fora de pastas de bagunça; depois o de caminho mais curto. */
    private val best = compareByDescending<Book> { it.pages.size }
        .thenBy { it.marked }
        .thenBy { b -> b.dir.split('/').count { messy.containsMatchIn(it) } }
        .thenBy { b -> b.dir.split('/').count { context.containsMatchIn(it) } }
        .thenByDescending { "/A to Z songs/" in it.dir }
        .thenBy { it.dir.count { c -> c == '/' } }
        .thenBy { it.dir }.thenBy { it.name }

    /** [hash] = impressão digital do conteúdo; só é pedida quando nome e tamanho já batem. */
    fun plan(
        files: List<ScanFile>,
        hash: (ScanFile) -> String?,
        hidden: (String) -> Boolean = { false },
        look: (ScanFile, ScanFile) -> Boolean = { _, _ -> false },
        progress: (Int, Int) -> Unit = { _, _ -> },
    ): CopiesPlanResult {
        val order = compareBy<Book> { place(it, hidden) }.then(best)
        val books = books(files)
        val copies = ArrayList<CopyPair>()
        val partial = ArrayList<CopyPair>()
        val fams = books.groupBy { it.family }.values.filter { it.size > 1 }
        fams.forEachIndexed { i, fam ->
            progress(i, fams.size)
            val kept = ArrayList<Book>()
            for (b in fam.sortedWith(order)) {
                var match: Book? = null
                var near: Book? = null
                var redone = false
                for (k in kept) {
                    redone = false
                    val sameSize = b.pages.count { (n, f) -> k.pages[n]?.let { it.size == f.size || close(it, f) } == true }
                    if (sameSize == 0) continue
                    fun same(e: Map.Entry<String, ScanFile>): Boolean {
                        val o = k.pages[e.key] ?: return false
                        if (o.size == e.value.size) {
                            val a = hash(e.value) ?: return false
                            if (a == hash(o)) return true
                        }
                        if (!close(o, e.value) || !look(e.value, o)) return false
                        redone = true
                        return true
                    }
                    if (sameSize == b.pages.size && b.pages.entries.all { same(it) }) { match = k; break }
                    if (near == null && sameSize * 2 >= b.pages.size && same(b.pages.entries.first { (n, f) -> k.pages[n]?.let { it.size == f.size || close(it, f) } == true })) near = k
                }
                if (match != null) copies.add(CopyPair(b, match, redone))
                else {
                    if (near != null) partial.add(CopyPair(b, near))
                    kept.add(b)
                }
            }
        }
        progress(fams.size, fams.size)
        return CopiesPlanResult(books, copies, partial)
    }
}
