package com.eduberigo.estante

/** Caminho novo de [p] depois de mover arquivos ou pastas. Sobe pelas pastas: rápido mesmo com dezenas de milhares de mudanças. */
fun relinked(moved: Map<String, String>, p: String): String {
    var q = p
    while (q.length > 1) {
        moved[q]?.let { return it + p.substring(q.length) }
        q = q.substringBeforeLast('/', "")
    }
    return p
}
