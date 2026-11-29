package com.eduberigo.estante

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.io.File

/** "Receber setlist": mostra o que veio e cria o setlist neste aparelho. */
@Composable
fun ImportSetlistDialog(lib: Library, zip: File, pack: SetlistShare.Pack, onDone: (String?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reuse by remember { mutableStateOf(true) }
    var withNotes by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<SetlistShare.Done?>(null) }
    Dialog(onDismissRequest = { if (!busy) onDone(done?.setlistId) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.92f), shape = RoundedCornerShape(16.dp)) {
            val outer = rememberScrollState()
            Column(Modifier.padding(20.dp).scrollBar(outer).verticalScroll(outer)) {
                val d = done
                if (d != null) {
                    Text("Setlist recebido", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "\"${d.name}\": ${d.copied + d.reused} música(s)." +
                            (if (d.reused > 0) "\n${d.reused} já estavam no seu acervo (usei as suas, sem duplicar)." else "") +
                            (if (d.copied > 0) "\n${d.copied} copiada(s) para Documentos/Estante/Setlists recebidos." else "") +
                            (if (d.notes > 0) "\nAnotações trazidas em ${d.notes}." else "") +
                            (if (d.keptNotes > 0) "\n${d.keptNotes} já tinham anotações aqui: mantive as daqui." else "") +
                            (if (d.skipped.isNotEmpty()) "\nNão vieram: ${d.skipped.joinToString()}" else ""),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                        Button(onClick = { onDone(d.setlistId) }) { Text("Abrir o setlist") }
                    }
                    return@Column
                }
                Text("Receber setlist", style = MaterialTheme.typography.titleLarge)
                Text(
                    "\"${pack.name}\" • ${pack.items.size} música(s)" + if (pack.from.isNotBlank()) " • de ${pack.from}" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                val inner = rememberScrollState()
                Column(Modifier.heightIn(max = 240.dp).scrollBar(inner).verticalScroll(inner)) {
                    pack.items.forEachIndexed { i, it ->
                        Text(
                            "${i + 1}. ${it.name ?: File(it.fileName).nameWithoutExtension}" +
                                (if (it.notes != null) "  ✎" else "") + (if (it.stars > 0) "  " + "★".repeat(it.stars) else ""),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 2.dp, horizontal = 4.dp),
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                ShareCheck("Se a mesma partitura (mesmo nome e tamanho) já existe no meu acervo, usar a minha em vez de copiar", reuse) { reuse = it }
                ShareCheck("Trazer anotações, âncoras, recortes e estrelas (não substitui as que já existem aqui)", withNotes) { withNotes = it }
                Text(
                    "As que não existirem aqui vão para Documentos/Estante/Setlists recebidos/${Export.safe(pack.name)}.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (busy) CircularProgressIndicator(Modifier.padding(end = 8.dp))
                    TextButton(enabled = !busy, onClick = { onDone(null) }) { Text("Cancelar") }
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                done = SetlistShare.import(ctx, lib, zip, pack, reuse, withNotes)
                            } catch (e: Throwable) {
                                Toast.makeText(ctx, "Não foi possível receber: ${e.message}", Toast.LENGTH_LONG).show()
                            } finally {
                                busy = false
                            }
                        }
                    }) { Text("Receber") }
                }
            }
        }
    }
}

@Composable
private fun ShareCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
