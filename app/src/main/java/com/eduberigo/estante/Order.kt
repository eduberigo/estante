package com.eduberigo.estante

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Como ordenar uma lista do Início (setlists, pastas de setlists, pastas do Início). */
enum class SortMode(val key: String, val label: String) {
    FREE("livre", "Ordem livre (você arruma)"),
    AZ("az", "Nome (A–Z)"),
    ZA("za", "Nome (Z–A)"),
    USED("usados", "Usados por último"),
    NEW("novos", "Adicionados por último"),
    OLD("antigos", "Adicionados primeiro");

    companion object {
        fun of(k: String?): SortMode = entries.firstOrNull { it.key == k } ?: FREE
    }
}

/** Como ordenar o que há dentro de uma pasta do aparelho (vale para todas as pastas). Pastas vêm sempre antes. */
enum class FileSort(val key: String, val label: String) {
    AZ("az", "Nome (A–Z)"),
    ZA("za", "Nome (Z–A)"),
    NEW("novos", "Mais novos primeiro (data do arquivo)"),
    OLD("antigos", "Mais antigos primeiro (data do arquivo)"),
    OPENED("abertos", "Abertos por último"),
    FREE("livre", "Ordem livre (você arruma em cada pasta)");

    companion object {
        fun of(k: String?): FileSort = entries.firstOrNull { it.key == k } ?: AZ
    }
}

/**
 * Ordem das listas do Início. Guarda, por lista: o modo escolhido, a ordem livre, quando cada item
 * apareceu (adicionado) e quando foi usado por último. Só organização: nenhum arquivo muda.
 * Listas: "sets" (setlists), "setFolders" (pastas de setlists), "pinned" (pastas do Início).
 */
object Order {
    const val SETS = "sets"
    const val SET_FOLDERS = "setFolders"
    const val PINNED = "pinned"
    /** Modo de ordenar as pastas do aparelho; a ordem livre de cada pasta fica em "dir:<caminho>". */
    const val FILES = "files"

    fun dirKey(dir: java.io.File) = "dir:" + dir.absolutePath

    private class L {
        var mode: String? = null
        var free: List<String> = emptyList()
        val added = mutableMapOf<String, Long>()
        val used = mutableMapOf<String, Long>()
    }

    private var file: File? = null
    private val lists = mutableMapOf<String, L>()

    /** Muda quando o modo, a ordem livre ou um "usado" muda (quem mostra a lista se redesenha). */
    var version by mutableIntStateOf(0)
        private set

    fun init(ctx: Context) {
        if (file != null) return
        file = File(ctx.filesDir, "ordens.json")
        load()
    }

    private fun l(list: String) = lists.getOrPut(list) { L() }

    fun mode(list: String): SortMode {
        version // lido para redesenhar quando mudar
        return SortMode.of(l(list).mode)
    }

    fun setMode(list: String, m: SortMode) {
        l(list).mode = m.key
        save(); version++
    }

    fun fileSort(): FileSort {
        version
        return FileSort.of(l(FILES).mode)
    }

    fun setFileSort(m: FileSort) {
        l(FILES).mode = m.key
        save(); version++
    }

    /** Posições da ordem livre de uma lista (para quem ordena por conta própria). */
    fun freePositions(list: String): Map<String, Int> {
        version
        return lists[list]?.free?.withIndex()?.associate { it.value to it.index } ?: emptyMap()
    }

    fun markUsed(list: String, id: String) {
        l(list).used[id] = System.currentTimeMillis()
        save(); version++
    }

    fun usedAt(list: String, id: String): Long = l(list).used[id] ?: 0L

    fun setFree(list: String, ids: List<String>) {
        l(list).free = ids.distinct()
        save(); version++
    }

    /** Nome trocado (pasta de setlists renomeada): leva junto a posição e as datas. */
    fun rename(list: String, old: String, new: String) {
        val x = l(list)
        x.free = x.free.map { if (it == old) new else it }
        x.added.remove(old)?.let { x.added[new] = it }
        x.used.remove(old)?.let { x.used[new] = it }
        save(); version++
    }

    /**
     * Ordena [items] pelo modo da lista. Itens nunca vistos ganham "adicionado agora";
     * empates (ex.: tudo o que já existia antes desta versão) ficam na ordem original.
     */
    fun <T> sort(
        list: String,
        items: List<T>,
        id: (T) -> String,
        name: (T) -> String,
        mode: SortMode = mode(list),
        used: ((T) -> Long)? = null,
    ): List<T> {
        val x = l(list)
        val now = System.currentTimeMillis()
        var fresh = false
        items.forEach { val k = id(it); if (k !in x.added) { x.added[k] = now; fresh = true } }
        if (fresh) save()
        val idx = items.withIndex().associate { id(it.value) to it.index }
        fun ix(t: T) = idx[id(t)] ?: 0
        return when (mode) {
            SortMode.FREE -> {
                val pos = x.free.withIndex().associate { it.value to it.index }
                items.sortedWith(compareBy<T>({ pos[id(it)] ?: Int.MAX_VALUE }, { ix(it) }))
            }
            SortMode.AZ -> items.sortedWith { a, b -> NaturalOrder.compare(name(a), name(b)) }
            SortMode.ZA -> items.sortedWith { a, b -> NaturalOrder.compare(name(b), name(a)) }
            SortMode.USED -> {
                val u: (T) -> Long = used ?: { t -> x.used[id(t)] ?: 0L }
                items.sortedWith(compareByDescending<T> { u(it) }.thenBy { ix(it) })
            }
            SortMode.NEW -> items.sortedWith(compareByDescending<T> { x.added[id(it)] ?: 0L }.thenByDescending { ix(it) })
            SortMode.OLD -> items.sortedWith(compareBy<T>({ x.added[id(it)] ?: 0L }, { ix(it) }))
        }
    }

    private fun load() {
        val f = file ?: return
        try {
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            o.keys().forEach { k ->
                val j = o.getJSONObject(k)
                val x = l(k)
                x.mode = if (j.has("modo")) j.optString("modo") else null
                j.optJSONArray("livre")?.let { a -> x.free = (0 until a.length()).map { a.getString(it) } }
                j.optJSONObject("adicionados")?.let { m -> m.keys().forEach { x.added[it] = m.getLong(it) } }
                j.optJSONObject("usados")?.let { m -> m.keys().forEach { x.used[it] = m.getLong(it) } }
            }
        } catch (_: Exception) {
        }
    }

    private fun save() {
        val f = file ?: return
        try {
            val o = JSONObject()
            lists.forEach { (k, x) ->
                o.put(
                    k,
                    JSONObject()
                        .apply { x.mode?.let { put("modo", it) } }
                        .put("livre", JSONArray(x.free))
                        .put("adicionados", JSONObject(x.added as Map<*, *>))
                        .put("usados", JSONObject(x.used as Map<*, *>)),
                )
            }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(o.toString())
            if (!tmp.renameTo(f)) {
                f.writeText(o.toString()); tmp.delete()
            }
        } catch (_: Exception) {
        }
    }
}
