package com.eduberigo.estante

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Copiar, mover e mandar para a lixeira. Apagar nunca é definitivo: vai para a pasta Estante-Lixeira. */
object FileOps {
    /** Muda o nome ou a pasta. Só maiúsculas diferentes: o Android ignora a troca direta, então passa por um nome provisório. */
    fun rename(a: File, b: File): Boolean {
        if (a.path == b.path || !a.path.equals(b.path, ignoreCase = true)) return a.renameTo(b)
        val t = File(a.parentFile, ".estante-" + a.name)
        if (!a.renameTo(t)) return false
        if (t.renameTo(b)) return true
        t.renameTo(a)
        return false
    }

    data class Report(
        val done: Int,
        val failed: List<String>,
        val moved: Map<String, String>,
        /** Cópias criadas (para desfazer uma cópia). */
        val created: List<String> = emptyList(),
    )

    /** Item da lixeira: o arquivo lá dentro, de onde veio (se sabido) e quando foi apagado. */
    data class TrashItem(val file: File, val original: String?, val time: Long, val size: Long)

    private const val LOG = ".lixeira.tsv"

    /** Nome livre no destino: "x.pdf", "x (2).pdf", ... */
    private fun free(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var n = 2
        while (f.exists()) {
            f = File(dir, "$base ($n)$ext")
            n++
        }
        return f
    }

    suspend fun copy(paths: List<String>, dest: File): Report = withContext(Dispatchers.IO) {
        var ok = 0
        val fail = mutableListOf<String>()
        val created = mutableListOf<String>()
        for (p in paths) {
            val src = File(p)
            try {
                if (dest.absolutePath == src.absolutePath || dest.absolutePath.startsWith(src.absolutePath + "/")) {
                    fail.add(src.name)
                    continue
                }
                val dst = free(dest, src.name)
                if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst)
                created.add(dst.absolutePath)
                ok++
            } catch (e: Exception) {
                fail.add(src.name)
            }
        }
        Report(ok, fail, emptyMap(), created)
    }

    suspend fun move(paths: List<String>, dest: File): Report = withContext(Dispatchers.IO) {
        var ok = 0
        val fail = mutableListOf<String>()
        val moved = LinkedHashMap<String, String>()
        for (p in paths) {
            val src = File(p)
            try {
                if (src.parentFile?.absolutePath == dest.absolutePath) continue
                if (dest.absolutePath == src.absolutePath || dest.absolutePath.startsWith(src.absolutePath + "/")) {
                    fail.add(src.name)
                    continue
                }
                val dst = free(dest, src.name)
                // Mesmo armazenamento: renomeia (instantâneo). Entre memória e cartão: copia e apaga.
                if (!src.renameTo(dst)) {
                    if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst)
                    if (!src.deleteRecursively()) throw IllegalStateException("não apagou a origem")
                }
                moved[src.absolutePath] = dst.absolutePath
                ok++
            } catch (e: Exception) {
                fail.add(src.name)
            }
        }
        Report(ok, fail, moved)
    }

    /** Lixeira na raiz do mesmo armazenamento (memória ou cartão), para não copiar entre eles. */
    fun trashDir(f: File, volumes: List<Volume>): File {
        val root = Fs.volumeOf(f, volumes)?.dir ?: File("/storage/emulated/0")
        return File(root, "Estante-Lixeira")
    }

    suspend fun trash(paths: List<String>, volumes: List<Volume>): Report = withContext(Dispatchers.IO) {
        var ok = 0
        val fail = mutableListOf<String>()
        val moved = LinkedHashMap<String, String>()
        for (p in paths) {
            val src = File(p)
            try {
                val dir = trashDir(src, volumes).apply { mkdirs() }
                val dst = free(dir, src.name)
                if (!src.renameTo(dst)) {
                    if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst)
                    if (!src.deleteRecursively()) throw IllegalStateException("não apagou")
                }
                // Anota de onde veio, para poder restaurar.
                try {
                    File(dir, LOG).appendText("${dst.name}\t${src.absolutePath}\t${System.currentTimeMillis()}\n")
                } catch (_: Exception) {
                }
                moved[src.absolutePath] = dst.absolutePath
                ok++
            } catch (e: Exception) {
                fail.add(src.name)
            }
        }
        Report(ok, fail, moved)
    }

    private fun readLog(dir: File): Map<String, Pair<String, Long>> {
        val out = HashMap<String, Pair<String, Long>>()
        try {
            File(dir, LOG).takeIf { it.exists() }?.readLines()?.forEach { line ->
                val p = line.split('\t')
                if (p.size >= 3) out[p[0]] = p[1] to (p[2].toLongOrNull() ?: 0L)
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun writeLog(dir: File, keep: Map<String, Pair<String, Long>>) {
        try {
            val live = keep.filterKeys { File(dir, it).exists() }
            if (live.isEmpty()) File(dir, LOG).delete()
            else File(dir, LOG).writeText(live.entries.joinToString("") { (n, v) -> "$n\t${v.first}\t${v.second}\n" })
        } catch (_: Exception) {
        }
    }

    /** Uma lixeira só: junta a da memória do aparelho e a do cartão (cada arquivo fica no seu armazenamento). */
    suspend fun trashItems(volumes: List<Volume>): List<TrashItem> = withContext(Dispatchers.IO) {
        volumes.flatMap { v ->
            val dir = File(v.dir, "Estante-Lixeira")
            val log = readLog(dir)
            (dir.listFiles()?.toList() ?: emptyList()).filter { !it.name.startsWith(".") }.map { f ->
                val rec = log[f.name]
                val size = if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
                TrashItem(f, rec?.first, rec?.second ?: f.lastModified(), size)
            }
        }.sortedByDescending { it.time }
    }

    /**
     * Restaura para o lugar de onde veio (recria a pasta, se precisar). Se já existir um arquivo com o mesmo
     * nome lá, fica "nome (2)". Sem origem conhecida: vai para "Restaurados da lixeira" no mesmo armazenamento.
     */
    suspend fun restore(items: List<TrashItem>, volumes: List<Volume>): Report = withContext(Dispatchers.IO) {
        var ok = 0
        val fail = mutableListOf<String>()
        val moved = LinkedHashMap<String, String>()
        for (it in items) {
            val src = it.file
            try {
                val target = it.original?.let(::File)
                    ?: File(File(Fs.volumeOf(src, volumes)?.dir ?: src.parentFile!!.parentFile!!, "Restaurados da lixeira"), src.name)
                target.parentFile?.mkdirs()
                val dst = if (target.exists()) free(target.parentFile!!, target.name) else target
                if (!src.renameTo(dst)) {
                    if (src.isDirectory) src.copyRecursively(dst) else src.copyTo(dst)
                    src.deleteRecursively()
                }
                moved[src.absolutePath] = dst.absolutePath
                ok++
            } catch (e: Exception) {
                fail.add(src.name)
            }
        }
        items.map { it.file.parentFile }.distinct().forEach { d -> if (d != null) writeLog(d, readLog(d)) }
        Report(ok, fail, moved)
    }

    /** Apaga de vez (não dá para desfazer). */
    suspend fun deleteForever(items: List<TrashItem>): Report = withContext(Dispatchers.IO) {
        var ok = 0
        val fail = mutableListOf<String>()
        for (it in items) if (it.file.deleteRecursively()) ok++ else fail.add(it.file.name)
        items.map { it.file.parentFile }.distinct().forEach { d -> if (d != null) writeLog(d, readLog(d)) }
        Report(ok, fail, emptyMap())
    }
}
