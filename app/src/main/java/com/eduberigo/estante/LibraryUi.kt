package com.eduberigo.estante

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Biblioteca: as pastas que o app indexa (busca, artistas, Unificar cópias, tocadas…). É separada das
 * pastas do Início, que são só atalhos. Pôr ou tirar pasta daqui nunca apaga nada do aparelho.
 */
@Composable
fun LibraryDialog(
    state: ExplorerState,
    volumes: List<Volume>,
    onAddFolder: () -> Unit,
    onShowExcluded: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Biblioteca") },
        text = {
            val sc = rememberScrollState()
            Column(Modifier.heightIn(max = 520.dp).scrollBar(sc).verticalScroll(sc)) {
                Text(
                    "Só as partituras destas pastas (e das pastas dentro delas) entram na busca, nos artistas e em " +
                        "Unificar cópias. Tirar uma pasta daqui não apaga nada do aparelho. As pastas do Início são só atalhos. " +
                        "Pôr um armazenamento inteiro inclui também fotos e downloads que estejam nele.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (state.library.isEmpty()) {
                    Text(
                        "Nenhuma pasta escolhida: a busca usa todo o aparelho e o cartão.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                state.library.sortedWith(Comparator { a, b -> NaturalOrder.compare(a, b) }).forEach { p ->
                    val f = java.io.File(p)
                    val vol = Fs.volumeOf(f, volumes)
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(if (vol != null && vol != volumes.firstOrNull()) R.drawable.ic_storage else R.drawable.ic_folder),
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(
                                if (vol != null && vol.dir.absolutePath == p) "Todo: ${vol.label}" else f.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                (vol?.label ?: "") + " › " + p.removePrefix(vol?.dir?.absolutePath ?: "").trim('/').replace("/", " › "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = { state.removeLibrary(p) }) { Text("Tirar") }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                TextButton(onClick = onAddFolder) { Text("+ Adicionar pasta…") }
                // Atalhos: um armazenamento inteiro de uma vez.
                volumes.forEach { v ->
                    if (!state.inLibrary(v.dir.absolutePath)) {
                        TextButton(onClick = { state.addLibrary(v.dir.absolutePath) }) { Text("+ Todo: ${v.label}") }
                    }
                }
                if (Excluded.set.isNotEmpty()) {
                    TextButton(onClick = onShowExcluded) { Text("Tirados do app (${Excluded.set.size})…") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
