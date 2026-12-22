package com.eduberigo.estante

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Espaço no fim das listas, para a lupa grande não cobrir o último item. */
val SearchSpace = 112.dp

/** Lupa grande, embaixo à direita da lista. */
@Composable
fun BigSearchButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    FloatingActionButton(onClick = onClick, shape = CircleShape, modifier = modifier.padding(16.dp).size(88.dp)) {
        Icon(Icons.Filled.Search, "Buscar", Modifier.size(48.dp))
    }
}

/** Uma linha das Configurações. [checked] != null: liga/desliga. [hint]: explicação curta. */
class SettingItem(val label: String, val hint: String? = null, val checked: Boolean? = null, val onClick: () -> Unit)

class SettingSection(val title: String, val items: List<SettingItem>)

/** Tela de Configurações (tela cheia). Os liga/desliga ficam na tela; o resto abre a sua janela. */
@Composable
fun SettingsScreen(sections: List<SettingSection>, version: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Fechar configurações")
                    }
                    Text("Configurações", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
                }
                HorizontalDivider()
                val scroll = rememberScrollState()
                Column(Modifier.weight(1f).scrollBar(scroll).verticalScroll(scroll).padding(bottom = 24.dp)) {
                    sections.filter { it.items.isNotEmpty() }.forEach { sec ->
                        Text(
                            sec.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(PaddingValues(start = 20.dp, top = 20.dp, bottom = 4.dp)),
                        )
                        sec.items.forEach { SettingRow(it) }
                    }
                    Text(
                        "Versão $version",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingRow(it: SettingItem) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = it.onClick).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(it.label, style = MaterialTheme.typography.bodyLarge)
            if (it.hint != null) {
                Text(it.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // O toque vale na linha inteira.
        if (it.checked != null) Switch(checked = it.checked, onCheckedChange = { _ -> it.onClick() })
    }
}
