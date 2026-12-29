package com.eduberigo.estante

/**
 * Pasta de setlists dentro de outra. A pasta é guardada pelo caminho inteiro ("Arquivos › Casamentos"),
 * no mesmo campo de texto de antes: quem não usa subpastas não vê diferença, e o backup antigo continua valendo.
 */
object SetFolder {
    const val SEP = " › "

    fun parts(f: String): List<String> = f.split(SEP).map { it.trim() }.filter { it.isNotEmpty() }
    fun parent(f: String): String? = f.substringBeforeLast(SEP, "").ifEmpty { null }
    fun leaf(f: String): String = f.substringAfterLast(SEP)
    fun depth(f: String): Int = f.split(SEP).size - 1
    fun join(parent: String?, name: String): String = if (parent == null) name else parent + SEP + name

    /** Um nome só, sem o sinal que separa as pastas. */
    fun clean(name: String): String = name.replace("›", ">").trim()

    /** [f] é a pasta [root] ou está em algum lugar dentro dela. */
    fun inside(f: String?, root: String): Boolean = f != null && (f == root || f.startsWith(root + SEP))

    /** As pastas de fora para dentro: "A › B" dá "A" e "A › B". */
    fun chain(f: String): List<String> = f.split(SEP).let { p -> p.indices.map { p.subList(0, it + 1).joinToString(SEP) } }

    /** Para onde vai cada pasta de [all] quando [from] passa a ser [to]. */
    fun moved(all: List<String>, from: String, to: String): Map<String, String> =
        all.filter { inside(it, from) }.associateWith { to + it.removePrefix(from) }

    /** Para onde vai cada pasta de dentro de [f] quando só [f] é apagada (sobem um nível). */
    fun lifted(all: List<String>, f: String): Map<String, String> =
        all.filter { it != f && inside(it, f) }.associateWith { join(parent(f), it.removePrefix(f + SEP)) }
}
