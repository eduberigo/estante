package com.eduberigo.estante

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.Zip64Mode
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Setlist para o Estante de outro aparelho: um .zip com a lista (ordem e nomes dados no setlist),
 * as partituras e, de cada uma, anotações/âncoras/saltos/recortes/metrônomo/ajustes e estrelas.
 */
object SetlistShare {
    const val MANIFEST = "estante-setlist.json"

    data class Item(
        val entry: String,
        val fileName: String,
        val name: String?,
        val size: Long,
        val stars: Int,
        val notes: String?,
    )

    data class Pack(val name: String, val items: List<Item>, val created: Long, val from: String, val missing: List<String>)

    /** Gera "Setlist Estante - <nome>.zip" em Documentos/Estante/<nome>. */
    suspend fun export(ctx: Context, s: Setlist): Export.Result = withContext(Dispatchers.IO) {
        val out = Export.unique(Export.exportDir(s.name), "Setlist Estante - ${s.name}", "zip")
        val skipped = mutableListOf<String>()
        val arr = JSONArray()
        ZipArchiveOutputStream(out).use { z ->
            z.setUseZip64(Zip64Mode.AsNeeded)
            s.items.forEachIndexed { i, it ->
                val f = File(it.path)
                if (!f.isFile) {
                    skipped.add(it.label())
                    return@forEachIndexed
                }
                val n = "%02d".format(i + 1)
                val entry = "musicas/$n - ${f.name}"
                z.setMethod(ZipArchiveOutputStream.STORED) // PDFs e imagens já são comprimidos
                z.putArchiveEntry(ZipArchiveEntry(f, entry))
                f.inputStream().use { inp -> inp.copyTo(z, 256 * 1024) }
                z.closeArchiveEntry()
                var notesEntry: String? = null
                AnnStore.exportJson(ctx, f.absolutePath)?.let { js ->
                    notesEntry = "anotacoes/$n.json"
                    putText(z, notesEntry!!, js)
                }
                arr.put(
                    JSONObject()
                        .put("arquivo", entry)
                        .put("nomeArquivo", f.name)
                        .put("nome", it.name ?: JSONObject.NULL)
                        .put("tamanho", f.length())
                        .put("estrelas", Ratings.of(f.absolutePath))
                        .put("anotacoes", notesEntry ?: JSONObject.NULL)
                )
            }
            val man = JSONObject()
                .put("formato", 1)
                .put("nome", s.name)
                .put("criado", System.currentTimeMillis())
                .put("de", "${Build.MANUFACTURER} ${Build.MODEL}")
                .put("itens", arr)
                .put("faltando", JSONArray(skipped))
            putText(z, MANIFEST, man.toString(2))
        }
        Export.Result(listOf(out), skipped)
    }

    private fun putText(z: ZipArchiveOutputStream, name: String, text: String) {
        val bytes = text.toByteArray()
        z.setMethod(ZipArchiveOutputStream.DEFLATED)
        val e = ZipArchiveEntry(name)
        e.size = bytes.size.toLong()
        z.putArchiveEntry(e)
        z.write(bytes)
        z.closeArchiveEntry()
    }

    /** Lê a lista de um pacote; null se o arquivo não for um setlist do Estante. */
    fun read(zip: File): Pack? = try {
        ZipFile.Builder().setFile(zip).get().use { zf ->
            val m = zf.getEntry(MANIFEST) ?: return null
            val o = JSONObject(zf.getInputStream(m).use { it.readBytes().decodeToString() })
            val a = o.getJSONArray("itens")
            val items = (0 until a.length()).map { i ->
                val x = a.getJSONObject(i)
                Item(
                    x.getString("arquivo"),
                    x.getString("nomeArquivo"),
                    if (x.isNull("nome")) null else x.optString("nome"),
                    x.optLong("tamanho", -1),
                    x.optInt("estrelas", 0),
                    if (x.isNull("anotacoes")) null else x.optString("anotacoes"),
                )
            }
            val miss = o.optJSONArray("faltando")?.let { f -> (0 until f.length()).map { f.getString(it) } }.orEmpty()
            Pack(o.optString("nome", "Setlist"), items, o.optLong("criado"), o.optString("de"), miss)
        }
    } catch (e: Exception) {
        null
    }

    data class Done(val setlistId: String, val name: String, val copied: Int, val reused: Int, val notes: Int, val keptNotes: Int, val skipped: List<String>)

    fun receivedDir(name: String): File =
        File(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Estante/Setlists recebidos"), Export.safe(name))

    /**
     * Recebe o pacote: copia as partituras para Documentos/Estante/Setlists recebidos/<nome>
     * (ou usa a que já existe no acervo com o mesmo nome e tamanho), traz anotações e estrelas
     * (sem substituir as que já existem) e cria o setlist.
     */
    suspend fun import(ctx: Context, lib: Library, zip: File, pack: Pack, reuse: Boolean, withNotes: Boolean): Done {
        data class Got(val path: String, val item: Item, val reused: Boolean)
        val got = mutableListOf<Got>()
        val skipped = mutableListOf<String>()
        var notes = 0
        var kept = 0
        withContext(Dispatchers.IO) {
            val dir = receivedDir(pack.name)
            ZipFile.Builder().setFile(zip).get().use { zf ->
                for (it in pack.items) {
                    try {
                        val existing = if (reuse) {
                            SearchIndex.byName(it.fileName).firstOrNull { p ->
                                val f = File(p)
                                f.isFile && f.length() == it.size && !p.contains("/Estante-Lixeira/") && !p.contains("/Estante-Duplicadas/") && !Excluded.has(p)
                            }
                        } else null
                        val path = if (existing != null) {
                            existing
                        } else {
                            dir.mkdirs()
                            val plain = File(dir, it.fileName)
                            if (plain.isFile && plain.length() == it.size) {
                                plain.absolutePath // já recebido antes
                            } else {
                                val e = zf.getEntry(it.entry) ?: throw IllegalStateException("faltando no pacote")
                                val dst = if (plain.exists()) Export.unique(dir, plain.nameWithoutExtension, plain.extension) else plain
                                zf.getInputStream(e).use { inp -> dst.outputStream().use { o -> inp.copyTo(o, 256 * 1024) } }
                                dst.absolutePath
                            }
                        }
                        if (withNotes && it.notes != null) {
                            val ne = zf.getEntry(it.notes)
                            if (ne != null) {
                                if (AnnStore.load(ctx, path).isEmpty()) {
                                    AnnStore.importJson(ctx, path, zf.getInputStream(ne).use { s -> s.readBytes().decodeToString() })
                                    notes++
                                } else {
                                    kept++ // a cópia daqui já tem anotações próprias: não mexe
                                }
                            }
                        }
                        got.add(Got(path, it, existing != null))
                    } catch (e: Exception) {
                        skipped.add(it.name ?: it.fileName)
                    }
                }
            }
        }
        // Estrelas: só onde ainda não há nota.
        got.forEach { g -> if (g.item.stars > 0 && Ratings.of(g.path) == 0) Ratings.set(listOf(g.path), g.item.stars) }
        var name = pack.name
        if (lib.setlists.any { it.name == name }) {
            name = "${pack.name} (recebido)"
            var n = 2
            while (lib.setlists.any { it.name == name }) name = "${pack.name} (recebido $n)".also { n++ }
        }
        val sl = lib.createWith(name, got.map { SetItem(it.path, it.item.name) })
        return Done(sl.id, name, got.count { !it.reused }, got.count { it.reused }, notes, kept, skipped + pack.missing)
    }
}

/** Setlist recebido (compartilhado de outro app ou escolhido no "Receber setlist…"), esperando confirmação. */
object Incoming {
    var pending by mutableStateOf<Pair<File, SetlistShare.Pack>?>(null)
    var reading by mutableStateOf(false)

    fun receive(ctx: Context, uri: Uri) {
        val app = ctx.applicationContext
        reading = true
        AppScope.launch {
            val tmp = File(app.cacheDir, "recebido-${System.currentTimeMillis()}.zip")
            val pack = try {
                app.contentResolver.openInputStream(uri)?.use { inp -> tmp.outputStream().use { inp.copyTo(it, 256 * 1024) } }
                SetlistShare.read(tmp)
            } catch (e: Exception) {
                null
            }
            withContext(Dispatchers.Main) {
                reading = false
                if (pack == null) {
                    tmp.delete()
                    Toast.makeText(app, "Esse arquivo não é um setlist do Estante", Toast.LENGTH_LONG).show()
                } else {
                    pending = tmp to pack
                }
            }
        }
    }

    fun clear() {
        pending?.first?.delete()
        pending = null
    }
}
