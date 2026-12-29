package com.eduberigo.estante

/** Uma mudança: o arquivo ou a pasta [from] passa a ser [to]. */
data class PlanMove(val from: String, val to: String, val noExt: Boolean = false)

/** Uma música de um setlist montado pelo plano. [path] pode vir sem a extensão. */
data class PlanSong(val list: String, val folder: String, val path: String)

/**
 * Setlists que saem ([into] = null) ou que viram um só, chamado [into], na pasta [toFolder].
 * [from]: pasta e nome de cada um; "nome" pega também "nome (2)", "nome (3)", que o app cria quando o nome já existe.
 */
data class PlanSetEdit(val from: List<Pair<String, String>>, val into: String? = null, val toFolder: String = "") {
    companion object {
        private val copy = Regex(" \\(\\d{1,2}\\)$")
        fun same(real: String, name: String) = real == name || (real.startsWith(name) && copy.replace(real, "") == name)
    }
}

/** Setlist feito com as músicas de uma pasta, antes de mexer nela. */
data class PlanSet(val name: String, val dir: String, val folder: String)

/**
 * Plano de organização em texto (uma mudança por linha, campos separados por tabulação):
 *   ESTANTE-PLANO  1  nome do plano
 *   raiz     pasta            → os caminhos seguintes que não começam com "/" são dentro dela
 *   setlist  nome  pasta  pasta-de-setlists
 *   mover    de    para
 *   fora     caminho          → sai do app, continua no aparelho
 *   apagar-setlist  pasta-de-setlists  nome  nome…
 *   juntar-setlist  pasta-de-setlists  nome-novo  pasta-nova  nome  nome…   ("pasta::nome" = de outra pasta)
 *   musica   setlist  pasta-de-setlists  caminho  → põe a música no setlist (com o nome de antes das mudanças)
 *   arquivo / fora-arquivo    → o mesmo, com o nome do arquivo sem a extensão (o app acha qual é)
 */
class OrganizePlan(val name: String, val sets: List<PlanSet>, val moves: List<PlanMove>, val out: List<String>, val outNoExt: List<String>, val bad: Int, val songs: List<PlanSong> = emptyList(), val setEdits: List<PlanSetEdit> = emptyList()) {
    companion object {
        const val HEAD = "ESTANTE-PLANO"

        fun isPlan(t: String) = t.trimStart('\uFEFF', ' ', '\n', '\r').startsWith(HEAD)

        fun parse(text: String): OrganizePlan {
            var name = "Plano"
            var root = ""
            var bad = 0
            val sets = ArrayList<PlanSet>()
            val moves = ArrayList<PlanMove>()
            val out = ArrayList<String>()
            val outNoExt = ArrayList<String>()
            val songs = ArrayList<PlanSong>()
            val edits = ArrayList<PlanSetEdit>()
            fun names(folder: String, l: List<String>) = l.filter { it.isNotBlank() }.map { if ("::" in it) it.substringBefore("::") to it.substringAfter("::") else folder to it }
            // Caminho completo e sem ".." (nada de sair do armazenamento).
            fun path(s: String): String? {
                val p = (if (s.startsWith("/")) s else "$root/$s").trimEnd('/')
                return p.takeIf { (it.startsWith("/storage/") || it.startsWith("/sdcard/")) && it.split('/').drop(1).none { x -> x == ".." || x == "." || x.isBlank() } }
            }
            for (raw in text.lineSequence()) {
                val l = raw.trim('\uFEFF', '\r', '\n')
                if (l.isBlank() || l.startsWith("#")) continue
                val f = l.split('\t')
                when (f[0]) {
                    HEAD -> name = f.getOrNull(2)?.trim().orEmpty().ifEmpty { name }
                    "raiz" -> root = f.getOrNull(1).orEmpty().trimEnd('/')
                    "mover", "arquivo" -> {
                        val a = f.getOrNull(1)?.let(::path)
                        val b = f.getOrNull(2)?.let(::path)
                        if (a == null || b == null || b.startsWith("$a/")) bad++ else if (a != b) moves.add(PlanMove(a, b, f[0] == "arquivo"))
                    }
                    "fora" -> f.getOrNull(1)?.let(::path)?.let { out.add(it) } ?: bad++
                    "fora-arquivo" -> f.getOrNull(1)?.let(::path)?.let { outNoExt.add(it) } ?: bad++
                    "apagar-setlist" -> names(f.getOrNull(1).orEmpty(), f.drop(2)).let { if (it.isEmpty()) bad++ else edits.add(PlanSetEdit(it)) }
                    "juntar-setlist" -> names(f.getOrNull(1).orEmpty(), f.drop(4)).let { if (it.isEmpty() || f[2].isBlank()) bad++ else edits.add(PlanSetEdit(it, f[2].trim(), f[3].trim())) }
                    "musica" -> {
                        val p = f.getOrNull(3)?.let(::path)
                        if (p == null || f[1].isBlank()) bad++ else songs.add(PlanSong(f[1].trim(), f[2].trim(), p))
                    }
                    "setlist" -> {
                        val d = f.getOrNull(2)?.let(::path)
                        if (d == null || f[1].isBlank()) bad++ else sets.add(PlanSet(f[1].trim(), d, f.getOrNull(3)?.trim().orEmpty()))
                    }
                    else -> bad++
                }
            }
            return OrganizePlan(name, sets, moves, out, outNoExt, bad, songs, edits)
        }

        /** Raiz do armazenamento: mover só troca de pasta, nunca copia de um armazenamento para outro. */
        fun storage(p: String): String = when {
            p.startsWith("/sdcard/") -> "/sdcard"
            p.startsWith("/storage/emulated/") -> p.split('/').take(4).joinToString("/")
            else -> p.split('/').take(3).joinToString("/")
        }
    }
}
