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
    // "Yes - ter - day" e "a-mor": a letra vem separada em sílabas embaixo das notas.
    private val hyphen = Regex("(?<=\\p{L})\\s*[-‐–—_]+\\s*(?=\\p{L})")

    fun joined(s: String) = hyphen.replace(s, "")

    fun words(q: String): List<String> = Fs.norm(q).split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.isNotBlank() }

    private fun has(k: String, w: List<String>, whole: Boolean) = w.all { if (whole) SearchIndex.hasWord(k, it) else k.contains(it) }

    /** Linhas de uma página que combinam com a busca: primeiro as que têm tudo; se nenhuma tiver, as que têm alguma palavra. */
    fun lines(l: List<TextLine>, q: String): List<Int> {
        val w = words(q)
        if (w.isEmpty()) return emptyList()
        val k = l.map { Fs.norm(it.text) + " \u0001 " + Fs.norm(joined(it.text)) }
        val phrase = w.joinToString(" ")
        val exact = k.indices.filter { k[it].replace(Regex("[^\\p{L}\\p{Nd}\u0001]+"), " ").contains(phrase) }
        if (exact.isNotEmpty()) return exact
        val all = k.indices.filter { has(k[it], w, false) }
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
            d.execSQL("CREATE TABLE pg(id INTEGER PRIMARY KEY, doc INTEGER, pagina INTEGER, lugares TEXT, UNIQUE(doc, pagina))")
            d.execSQL("CREATE VIRTUAL TABLE txt USING fts4(corpo, junto, tokenize=unicode61)")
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
                    put("lugares", lines.joinToString(";") { l -> listOf(l.box.left, l.box.top, l.box.right, l.box.bottom).joinToString(",") { "${(it * 1000).toInt()}" } })
                })
                val body = lines.joinToString("\n") { it.text.replace('\n', ' ') }
                val join = TextMatch.joined(body.replace('\n', ' '))
                d.insert("txt", null, ContentValues().apply { put("docid", id); put("corpo", body); put("junto", if (join == body.replace('\n', ' ')) "" else join) })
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
        class R(val path: String, val page: Int, val lines: List<TextLine>)
        val by = LinkedHashMap<String, MutableList<R>>()
        val phrase = w.joinToString(" ")
        open(ctx).rawQuery(
            "SELECT caminho, pagina, lugares, corpo FROM (SELECT docid AS i, corpo FROM txt WHERE txt MATCH ?) JOIN pg ON pg.id=i JOIN doc ON doc.id=pg.doc ORDER BY caminho, pagina LIMIT 3000", arrayOf(m),
        ).use { c -> while (c.moveToNext()) by.getOrPut(c.getString(0)) { ArrayList() }.add(R(c.getString(0), c.getInt(1), build(c.getString(2), c.getString(3)))) }
        val out = ArrayList<Pair<Int, Hit>>()
        for ((p, l) in by) {
            if (Excluded.has(p) || !File(p).exists()) continue
            fun flat(r: R) = r.lines.joinToString(" ") { it.text }.let { Fs.norm(it) + " \u0001 " + Fs.norm(TextMatch.joined(it)) }.replace(Regex("[^\\p{L}\\p{Nd}\u0001]+"), " ")
            // Quem tem a frase como foi escrita vem antes de quem só tem as palavras soltas.
            val best = if (w.size == 1) l.first() else l.firstOrNull { flat(it).contains(phrase) } ?: l.first()
            val rank = if (w.size > 1 && !flat(best).contains(phrase)) 1 else 0
            val i = TextMatch.lines(best.lines, q).firstOrNull()
            out.add(rank to Hit(p, best.page, l.size - 1, i?.let { best.lines[it].text }.orEmpty().take(120)))
        }
        return out.sortedBy { it.first }.map { it.second }.take(limit)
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
