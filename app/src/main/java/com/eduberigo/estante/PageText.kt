package com.eduberigo.estante

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.RectF
import java.io.File

/** Uma linha lida na página, com o lugar dela (frações 0..1 da página). */
class TextLine(val text: String, val box: RectF)

/** Onde abrir a próxima partitura: vem da busca pelo texto. */
object OpenAt {
    private var path = ""
    private var page = 0
    private var words = ""

    fun set(p: String, pg: Int, w: String) { path = p; page = pg; words = w }
    fun clear() { path = "" }
    fun page(f: File): Int? = page.takeIf { path == f.absolutePath }
    fun words(f: File): String? = words.takeIf { path == f.absolutePath && it.isNotBlank() }
}

/** Regras de comparação do texto lido. */
object TextMatch {
    /**
     * A letra vem separada em sílabas embaixo das notas ("Yes - ter - day", e o leitor às vezes engole os hífens):
     * tudo colado, sem espaço nem sinal, para a palavra aparecer inteira.
     */
    fun glued(s: String) = Regex("[^\\p{L}\\p{Nd}]+").replace(Fs.norm(s), "")

    /** Curto demais colado acharia coisa que não existe ("the art" tem "heart"). */
    const val GLUE = 6

    fun words(q: String): List<String> = Fs.norm(q).split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.isNotBlank() }

    /** Linhas de uma página que combinam com a busca: primeiro as que têm tudo; se nenhuma tiver, as que têm alguma palavra. */
    fun lines(l: List<TextLine>, q: String): List<Int> {
        val w = words(q)
        if (w.isEmpty()) return emptyList()
        val k = l.map { Fs.norm(it.text) }
        val phrase = w.joinToString(" ")
        val g = w.joinToString("")
        val exact = k.indices.filter { k[it].replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").contains(phrase) || (g.length >= GLUE && glued(k[it]).contains(g)) }
        if (exact.isNotEmpty()) return exact
        val all = k.indices.filter { i -> w.all { k[i].contains(it) } }
        if (all.isNotEmpty() || w.size == 1) return all
        // Frase quebrada em duas linhas: vale se a página tem todas as palavras.
        val long = w.filter { it.length >= 3 }.ifEmpty { w }
        return if (w.all { x -> k.any { it.contains(x) } }) k.indices.filter { i -> long.any { k[i].contains(it) } } else emptyList()
    }
}

/**
 * Texto das páginas já lidas, para a busca. Guardado por tamanho e data do arquivo (vale depois de mudar de pasta ou
 * de nome); o caminho atual é atualizado a cada leitura e a cada mudança feita pelo app.
 */
object PageText {
    class Hit(val path: String, val page: Int, val more: Int, val line: String)

    private var db: SQLiteDatabase? = null

    @Synchronized
    private fun open(ctx: Context): SQLiteDatabase = db ?: object : SQLiteOpenHelper(ctx.applicationContext, "textos.db", null, 1) {
        override fun onConfigure(d: SQLiteDatabase) { d.enableWriteAheadLogging() }
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE doc(id INTEGER PRIMARY KEY, chave TEXT UNIQUE, caminho TEXT, paginas INTEGER)")
            d.execSQL("CREATE TABLE pg(id INTEGER PRIMARY KEY, doc INTEGER, pagina INTEGER, lugares TEXT, junto TEXT, UNIQUE(doc, pagina))")
            d.execSQL("CREATE VIRTUAL TABLE txt USING fts4(corpo, tokenize=unicode61)")
        }
        override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) {}
    }.writableDatabase.also { db = it }

    private fun docId(d: SQLiteDatabase, key: String): Long? =
        d.rawQuery("SELECT id FROM doc WHERE chave=?", arrayOf(key)).use { if (it.moveToFirst()) it.getLong(0) else null }

    /** Diz onde o arquivo está agora. */
    @Synchronized
    fun touch(ctx: Context, key: String, path: String, pages: Int): Long {
        val d = open(ctx)
        val id = docId(d, key)
        val v = ContentValues().apply { put("caminho", path); if (pages > 0) put("paginas", pages) }
        return if (id != null) { d.update("doc", v, "id=?", arrayOf("$id")); id } else { v.put("chave", key); d.insert("doc", null, v) }
    }

    /** Atualiza os caminhos de muitos arquivos de uma vez. */
    @Synchronized
    fun touchAll(ctx: Context, l: List<Pair<String, String>>) {
        val d = open(ctx)
        d.beginTransaction()
        try {
            val st = d.compileStatement("UPDATE doc SET caminho=? WHERE chave=? AND caminho<>?")
            for ((k, p) in l) { st.bindString(1, p); st.bindString(2, k); st.bindString(3, p); st.executeUpdateDelete() }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    @Synchronized
    fun put(ctx: Context, key: String, path: String, pages: Int, page: Int, lines: List<TextLine>) {
        val d = open(ctx)
        d.beginTransaction()
        try {
            val doc = touch(ctx, key, path, pages)
            val old = d.rawQuery("SELECT id FROM pg WHERE doc=? AND pagina=?", arrayOf("$doc", "$page")).use { if (it.moveToFirst()) it.getLong(0) else null }
            if (old == null) {
                val id = d.insert("pg", null, ContentValues().apply {
                    put("doc", doc); put("pagina", page)
                    put("junto", lines.joinToString("\n") { TextMatch.glued(it.text) })
                    put("lugares", lines.joinToString(";") { l -> listOf(l.box.left, l.box.top, l.box.right, l.box.bottom).joinToString(",") { "${(it * 1000).toInt()}" } })
                })
                d.insert("txt", null, ContentValues().apply { put("docid", id); put("corpo", lines.joinToString("\n") { it.text.replace('\n', ' ') }) })
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    /** Páginas deste arquivo já lidas. */
    fun pages(ctx: Context, key: String): Set<Int> = open(ctx).rawQuery("SELECT pagina FROM pg JOIN doc ON doc.id=pg.doc WHERE chave=?", arrayOf(key)).use { c ->
        HashSet<Int>().apply { while (c.moveToNext()) add(c.getInt(0)) }
    }

    fun lines(ctx: Context, key: String, page: Int): List<TextLine>? = open(ctx).rawQuery(
        "SELECT lugares, corpo FROM pg JOIN doc ON doc.id=pg.doc JOIN txt ON txt.docid=pg.id WHERE chave=? AND pagina=?", arrayOf(key, "$page"),
    ).use { c -> if (c.moveToFirst()) build(c.getString(0), c.getString(1)) else null }

    private fun build(places: String?, body: String?): List<TextLine> {
        val t = body.orEmpty().split('\n')
        val p = places.orEmpty().split(';')
        return t.mapIndexedNotNull { i, s ->
            val n = p.getOrNull(i)?.split(',')?.mapNotNull { it.toIntOrNull() }
            if (s.isBlank() || n?.size != 4) null else TextLine(s, RectF(n[0] / 1000f, n[1] / 1000f, n[2] / 1000f, n[3] / 1000f))
        }
    }

    /** Quantos arquivos têm texto guardado. */
    fun count(ctx: Context): Int = open(ctx).rawQuery("SELECT COUNT(DISTINCT doc) FROM pg", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** Procura no texto das páginas; um resultado por arquivo, na primeira página em que aparece. */
    fun search(ctx: Context, q: String, whole: Boolean, limit: Int = 300): List<Hit> {
        val w = TextMatch.words(q)
        if (w.isEmpty() || w.all { it.length < 2 }) return emptyList()
        val m = w.joinToString(" ") { if (whole) it else "$it*" }
        val g = w.joinToString("")
        class R(val page: Int, val lines: List<TextLine>, val rank: Int)
        val by = LinkedHashMap<String, LinkedHashMap<Int, R>>()
        val phrase = w.joinToString(" ")
        fun run(where: String, arg: String, rank: (List<TextLine>) -> Int) {
            open(ctx).rawQuery(
                "SELECT caminho, pagina, lugares, corpo FROM ($where) JOIN pg ON pg.id=i JOIN doc ON doc.id=pg.doc JOIN txt ON txt.docid=i ORDER BY (caminho LIKE '/storage/emulated/%' OR caminho LIKE '/sdcard/%') DESC, caminho, pagina LIMIT 3000", arrayOf(arg),
            ).use { c ->
                while (c.moveToNext()) {
                    val l = build(c.getString(2), c.getString(3))
                    by.getOrPut(c.getString(0)) { LinkedHashMap() }.getOrPut(c.getInt(1)) { R(c.getInt(1), l, rank(l)) }
                }
            }
        }
        // 0 = a frase como foi escrita; 1 = as palavras soltas na página; 2 = só juntando as sílabas.
        run("SELECT docid AS i FROM txt WHERE txt MATCH ?", m) { l ->
            if (w.size == 1 || l.joinToString(" ") { Fs.norm(it.text) }.replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").contains(phrase)) 0 else 1
        }
        if (g.length >= TextMatch.GLUE) run("SELECT id AS i FROM pg WHERE junto LIKE ?", "%$g%") { 2 }
        val out = ArrayList<Pair<Int, Hit>>()
        for ((p, pages) in by) {
            if (Excluded.has(p) || !File(p).exists()) continue
            val best = pages.values.minWith(compareBy({ it.rank }, { it.page }))
            val i = TextMatch.lines(best.lines, q).firstOrNull()
            out.add(best.rank to Hit(p, best.page, pages.size - 1, i?.let { best.lines[it].text }.orEmpty().take(120)))
        }
        // As páginas soltas do cartão são muitas: vêm depois das músicas da memória interna.
        return out.sortedWith(compareBy({ it.first }, { CardRead.onCard(it.second.path) })).map { it.second }.take(limit)
    }

    /** Acompanha arquivos e pastas que mudaram de lugar ou de nome. */
    @Synchronized
    fun relink(ctx: Context, moved: Map<String, String>) {
        if (moved.isEmpty()) return
        val d = open(ctx)
        val ch = ArrayList<Pair<Long, String>>()
        d.rawQuery("SELECT id, caminho FROM doc", null).use { c -> while (c.moveToNext()) { val p = c.getString(1) ?: continue; val n = relinked(moved, p); if (n != p) ch.add(c.getLong(0) to n) } }
        if (ch.isEmpty()) return
        d.beginTransaction()
        try {
            val st = d.compileStatement("UPDATE doc SET caminho=? WHERE id=?")
            for ((i, p) in ch) { st.bindString(1, p); st.bindLong(2, i); st.executeUpdateDelete() }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }
}
