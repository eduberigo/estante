package com.eduberigo.estante

/**
 * De que álbum ou songbook vem a partitura (a edição). Primeiro o que está no nome do arquivo
 * ("Autumn Leaves - Joseph Kosma - NRBK2 - jazz - Gm - 120"); senão, a pasta, se for a de uma coleção conhecida.
 */
object Album {
    /** Como você abrevia → nome por extenso. A busca acha pelos dois. */
    private val known: List<Pair<String, List<String>>> = listOf(
        "Real Book 1" to listOf("rbk1", "rb1", "rb 1"),
        "Real Book 2" to listOf("rbk2", "rb2", "rb 2"),
        "Real Book 3" to listOf("rbk3", "rb3", "rb 3"),
        "New Real Book 1" to listOf("nrbk1", "nrb1", "nrb 1"),
        "New Real Book 2" to listOf("nrbk2", "nrb2", "nrb 2"),
        "New Real Book 3" to listOf("nrbk3", "nrb3", "nrb 3"),
        "Latin Real Book" to listOf("latinrb"),
        "Brazilian Jazz Real Book" to listOf("brajazz", "brazilian jazz"),
        "557 Standards" to listOf("557"),
        "The Book" to listOf("thebook"),
        "Ultimate Pop Rock" to listOf("ultpoprock"),
        "Slick 1" to listOf("slick1"),
        "Slick 2" to listOf("slick2"),
        "DV (Lead)" to listOf("dv"),
        "19100 Scanned Songs" to listOf("19100", "19,100 scanned songs", "19.100 scanned songs", "19 100 scanned songs", "19100 scanned"),
        "The Frank Sinatra Anthology" to listOf("frank sinatra anthology", "sinatra anthology"),
        "100 Italian Evergreens" to listOf("italian evergreen extraidas"),
        "100 Éxitos" to listOf("100exitos"),
        "Songbook Pop (Lead)" to emptyList(),
        "Songbook Chediak" to listOf("chediak", "books chediak", "101 melhores chediak"),
    )

    private val byKey: Map<String, String> =
        known.flatMap { (full, short) -> (short + full).map { Meta.key(it) to full } }.toMap()
    private val aliases: Map<String, String> = known.associate { (full, short) -> full to (listOf(full) + short).joinToString(" ") }

    private val genreWords = setOf(
        "jazz", "pop", "rock", "ballad", "standard", "brasil", "bossa", "samba", "mpb", "choro", "gospel", "latin", "blues", "funk",
        "soul", "country", "forro", "sertanejo", "tango", "bolero", "valsa", "waltz", "classico", "erudito", "franca", "italia",
        "broadway", "disney", "natal", "infantil", "folk", "havai", "bebop", "fusion", "rnb", "swing", "romantica", "filme", "musical", "antiga", "classical", "trilha", "folclore", "caribe", "alemanha", "portugal",
    )

    /** É gênero (e não álbum)? "jazz vocal", "brasil bossa", "pop"… */
    fun isGenre(p: String): Boolean = Meta.key(p).split(' ').any { it in genreWords }

    /** Nome por extenso de um código ("NRBK2" → "New Real Book 2"); null se não for conhecido. */
    fun full(code: String): String? = byKey[Meta.key(code)]

    /** Álbum escrito no nome do arquivo (sem extensão). */
    fun inName(name: String): String? {
        val parts = name.split(" - ", " -").map { it.trim() }
        if (parts.size < 3) return null
        for (p in parts.drop(1)) full(p)?.let { return it }
        // Padrão completo: Título - Artista - Álbum - gênero - tom - BPM.
        if (parts.size < 5) return null
        val p = parts[2]
        return p.takeIf { it.length > 1 && !isGenre(it) && !Meta.isKey(it) && Meta.bpmOf(it) == null }
    }

    fun of(path: String): String? {
        inName(path.substringAfterLast('/').substringBeforeLast('.'))?.let { return it }
        return ofDir(path.substringBeforeLast('/', "")).ifEmpty { null }
    }

    // Uma pasta tem centenas de arquivos: guarda a resposta de cada uma ("" = nenhuma).
    private val dirs = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun ofDir(d: String): String =
        if (d.length <= 1) "" else dirs[d] ?: (byKey[Meta.key(d.substringAfterLast('/'))] ?: ofDir(d.substringBeforeLast('/', ""))).also { dirs[d] = it }

    /** Nomes conhecidos, para escolher na tela de detalhes. */
    val names: List<String> get() = known.map { it.first }

    /** Palavras a mais para a busca: nome por extenso e abreviações. */
    fun searchText(path: String): String = of(path)?.let { aliases[it] ?: it }.orEmpty()

    /** A busca é exatamente o nome (ou a abreviação) de um álbum conhecido? */
    fun query(q: String): String? = byKey[Meta.key(q)]
}
