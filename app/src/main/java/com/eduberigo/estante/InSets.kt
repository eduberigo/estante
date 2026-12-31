package com.eduberigo.estante

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Em quais setlists cada partitura está. [rows] = mostrar também nas linhas da lista (só na busca). */
class InSets(val map: Map<String, List<Setlist>>, val rows: Boolean, val show: (String) -> Unit) {
    companion object {
        fun map(all: List<Setlist>): Map<String, List<Setlist>> {
            val m = HashMap<String, MutableList<Setlist>>()
            // O mesmo setlist conta uma vez, mesmo com a música repetida nele.
            for (s in all.sortedWith { a, b -> NaturalOrder.compare(a.name, b.name) }) s.items.mapTo(HashSet()) { it.path }.forEach { m.getOrPut(it) { ArrayList() }.add(s) }
            return m
        }

        fun label(l: List<Setlist>) = (if (l.size == 1) "Em 1 setlist: " else "Em ${l.size} setlists: ") + l.joinToString(", ") { it.name }
    }
}

val LocalInSets = compositionLocalOf<InSets?> { null }

/** "Em 3 setlists: A, B, C". Tocar mostra todos. */
@Composable
fun InSetsLine(path: String, modifier: Modifier = Modifier) {
    val s = LocalInSets.current ?: return
    val l = s.map[path] ?: return
    Text(
        InSets.label(l),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.clickable { s.show(path) }.padding(vertical = 4.dp),
    )
}

/** Todos os setlists de uma partitura; tocar abre o setlist. */
@Composable
fun InSetsDialog(title: String, sets: List<Setlist>, onOpen: (String) -> Unit, onAdd: (() -> Unit)? = null, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (sets.isEmpty()) "Em nenhum setlist" else if (sets.size == 1) "Em 1 setlist" else "Em ${sets.size} setlists") },
        text = {
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sc = rememberScrollState()
                Column(Modifier.padding(top = 8.dp).heightIn(max = 460.dp).scrollBar(sc).verticalScroll(sc)) {
                    sets.forEach { sl -> SetlistResult(sl, emptyList()) { onDismiss(); onOpen(sl.id) } }
                }
            }
        },
        dismissButton = onAdd?.let { add -> { TextButton(onClick = { onDismiss(); add() }) { Text("+ Adicionar a setlist") } } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
