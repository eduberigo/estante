package com.eduberigo.estante

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.File

/** Nome de arquivo a partir dos detalhes: "Título - Artista - Álbum - gênero - tom - BPM" (o fim vazio não aparece). */
fun detailsName(title: String, artist: String, album: String, genre: String, key: String, bpm: String): String {
    fun c(s: String) = s.replace(" - ", " ").trim()
    val f = listOf(title, artist, album, genre, key, bpm).map(::c)
    var last = f.indexOfLast { it.isNotEmpty() }.coerceAtLeast(0)
    // Álbum que o app não conhece: precisa do lugar do gênero e do tom para ser reconhecido como álbum.
    if (f[2].isNotEmpty() && Album.full(f[2]) == null) last = maxOf(last, 4)
    return f.take(last + 1).joinToString(" - ").trimEnd()
}

/** Artista, álbum/songbook, gênero, tom e andamento: ficam no nome do arquivo (vão junto ao copiar ou exportar). */
@Composable
fun DetailsDialog(f: File, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    val name = f.nameWithoutExtension
    val info = remember(f) { Meta.info(name) }
    var title by remember { mutableStateOf(info.title) }
    var artist by remember { mutableStateOf(info.artist.orEmpty()) }
    var album by remember { mutableStateOf(Album.of(f.path).orEmpty()) }
    var genre by remember { mutableStateOf(info.genre.orEmpty()) }
    var key by remember { mutableStateOf(info.key.orEmpty()) }
    var bpm by remember { mutableStateOf(info.bpm?.toString().orEmpty()) }
    val new = detailsName(title, artist, album, genre, key, bpm)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Detalhes da música") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Música") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(artist, { artist = it }, label = { Text("Artista") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(album, { album = it }, label = { Text("Álbum ou songbook") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val typed = Fs.norm(album.trim())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Album.names.filter { typed.isEmpty() || (Fs.norm(it).contains(typed) && Fs.norm(it) != typed) }.forEach { n ->
                        AssistChip(onClick = { album = n }, label = { Text(n) })
                    }
                }
                OutlinedTextField(genre, { genre = it }, label = { Text("Gênero") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(key, { key = it }, label = { Text("Tom") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(bpm, { v -> bpm = v.filter(Char::isDigit).take(3) }, label = { Text("BPM") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Nome do arquivo: $new", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank() && new != name, onClick = { onRename(new) }) { Text("Gravar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
