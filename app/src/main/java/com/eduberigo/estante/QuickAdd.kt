package com.eduberigo.estante

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** O que acabou de entrar num setlist pelo leitor (para o "Desfazer"). */
data class JustAdded(val setId: String, val setName: String, val path: String)

/** Os setlists que a pessoa usou por último (aberto, ou que recebeu música); sem uso, os criados por último. */
fun recentSets(lib: Library, n: Int): List<Setlist> {
    Order.version
    return lib.setlists.withIndex()
        .sortedWith(compareByDescending<IndexedValue<Setlist>> { Order.usedAt(Order.SETS, it.value.id) }.thenByDescending { it.index })
        .take(n).map { it.value }
}

/** Tira a música que acabou de entrar (a última vez que ela aparece no setlist). */
fun undoAdded(lib: Library, a: JustAdded): Boolean {
    val i = lib.get(a.setId)?.items?.indexOfLast { it.path == a.path } ?: -1
    if (i < 0) return false
    lib.removeIndices(a.setId, setOf(i))
    return true
}

/**
 * Adicionar a partitura aberta a um setlist, para usar tocando ao vivo: botões altos com os setlists usados
 * por último, um toque adiciona e fecha. "Outro setlist…" abre a lista completa, com pastas e "Novo setlist".
 */
@Composable
fun QuickAddDialog(lib: Library, path: String, onAdded: (JustAdded) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var all by remember { mutableStateOf(false) }
    val done = { s: Setlist ->
        Order.markUsed(Order.SETS, s.id)
        onAdded(JustAdded(s.id, s.name, path))
    }
    if (all) {
        SetlistPicker(lib, listOf(SetItem(path)), quiet = true, onAdded = done, onDismiss = onDismiss)
        return
    }
    val recent = remember { recentSets(lib, 5) }
    Dialog(onDismissRequest = onDismiss, scroll = true) {
        Surface(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Adicionar a setlist", style = MaterialTheme.typography.titleLarge)
                Text(
                    SetItem(path).label(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                recent.forEachIndexed { i, s ->
                    val here = s.items.any { it.path == path }
                    BigRow(
                        name = s.name,
                        detail = if (here) "✓ já está neste setlist" else "${s.items.size} música${if (s.items.size == 1) "" else "s"}" + (s.folder?.let { " • $it" } ?: ""),
                        icon = if (here) R.drawable.ic_setlist else R.drawable.ic_playlist_add,
                        strong = i == 0 && !here,
                        dim = here,
                    ) {
                        if (here) {
                            Toast.makeText(ctx, "Já está em \"${s.name}\"", Toast.LENGTH_SHORT).show()
                        } else {
                            lib.addItems(s.id, listOf(SetItem(path)))
                            done(s)
                            onDismiss()
                        }
                    }
                }
                BigRow("Outro setlist ou novo…", null, R.drawable.ic_folder, strong = false, dim = false) { all = true }
            }
        }
    }
}

@Composable
private fun BigRow(name: String, detail: String?, icon: Int, strong: Boolean, dim: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val bg = if (strong) c.primary else if (dim) c.surfaceVariant.copy(alpha = 0.4f) else c.secondaryContainer
    val fg = if (strong) c.onPrimary else if (dim) c.onSurfaceVariant else c.onSecondaryContainer
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(30.dp), tint = fg)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(name, color = fg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, color = fg.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "✓ Adicionada a X   DESFAZER", por cima da partitura, por alguns segundos. */
@Composable
fun AddedBar(a: JustAdded, modifier: Modifier, onUndo: () -> Unit) = NoticeBar("✓ Adicionada a \"${a.setName}\"", modifier, onUndo)

/** Aviso verde com "Desfazer", por cima da partitura. */
@Composable
fun NoticeBar(text: String, modifier: Modifier, onUndo: () -> Unit) {
    Row(
        modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF1E5E3A)).padding(start = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, color = Color.White, style = MaterialTheme.typography.titleSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            "Desfazer", color = Color(0xFFB9F6CA), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onUndo).padding(horizontal = 18.dp, vertical = 14.dp),
        )
    }
}
