package com.eduberigo.estante

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/*
 * Janelas do app. As do Compose voltam ao tamanho de letra do aparelho; estas guardam o tamanho
 * escolhido em "Tamanho e visualização". Mesmo nome das originais: basta não importar as do Compose.
 */

private fun scaled(d: Density, content: (@Composable () -> Unit)?): (@Composable () -> Unit)? =
    content?.let { c -> @Composable { CompositionLocalProvider(LocalDensity provides d, content = c) } }

private fun lightBars(w: android.view.Window, view: android.view.View, light: Boolean) {
    WindowCompat.getInsetsController(w, view).apply {
        isAppearanceLightStatusBars = light
        isAppearanceLightNavigationBars = light
    }
}

/** Altura livre entre as barras do sistema: nenhuma janela passa disso (senão o fim dela sai da tela). */
@Composable
private fun freeHeight(): androidx.compose.ui.unit.Dp {
    androidx.compose.ui.platform.LocalConfiguration.current   // refaz a conta ao girar ou dividir a tela
    val wm = LocalView.current.context.getSystemService(WindowManager::class.java).currentWindowMetrics
    val bars = wm.windowInsets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
    return with(LocalDensity.current) { (wm.bounds.height() - bars.top - bars.bottom).coerceAtLeast(200).toDp() }
}

/** [scroll]: numa tela baixa ou com letra grande, a janela inteira rola (nada fica fora da tela). */
@Composable
fun Dialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    scroll: Boolean = false,
    content: @Composable () -> Unit,
) {
    val d = LocalDensity.current
    val max = freeHeight()
    androidx.compose.ui.window.Dialog(onDismissRequest, properties) {
        CompositionLocalProvider(LocalDensity provides d) {
            Box(Modifier.heightIn(max = max).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) { content() }
        }
    }
}

/** Tela cheia: ocupa tudo, mas o conteúdo fica fora das barras do sistema, da barra de tarefas e do teclado. */
@Composable
fun FullDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    val dark = isSystemInDarkTheme()
    androidx.compose.ui.window.Dialog(
        onDismissRequest,
        DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        val w = (view.parent as? DialogWindowProvider)?.window
        if (w != null) SideEffect {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            // No Android 15 a janela começava abaixo da barra de status, mas com a altura da tela inteira:
            // o rodapé saía por baixo. Sem isto (fitInsetsTypes = 0) ela não ocupa a tela toda.
            w.attributes = w.attributes.apply {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            w.setDimAmount(0f)
            lightBars(w, view, !dark)
        }
        CompositionLocalProvider(LocalDensity provides d) {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { content() }
            }
        }
    }
}

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val d = LocalDensity.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = scaled(d, confirmButton)!!,
        modifier = modifier.heightIn(max = with(d) { freeHeight() }),
        dismissButton = scaled(d, dismissButton),
        title = scaled(d, title),
        text = scaled(d, text),
    )
}

/** O menu guarda o tamanho que tinha ao abrir: os botões A− / A+ não fogem do dedo. */
@Composable
fun DropdownMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val now = LocalDensity.current
    val d = remember(expanded) { now }
    androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier) {
        CompositionLocalProvider(LocalDensity provides d) { content() }
    }
}

/** Botões do rodapé, à direita. Se não couberem numa linha, o próximo desce (nenhum é cortado). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { content() }
}

/** Tamanhos que valem no app inteiro e não dependem da pasta aberta. */
object ViewSizes {
    /** Lupa grande, em dp. */
    val searchSizes = listOf(56, 72, 88, 112)
    val searchNames = listOf("Pequena", "Média", "Grande", "Enorme")
    var search by mutableIntStateOf(2)

    /** Largura mínima de cada coluna na lista lado a lado, em dp. */
    val columns = listOf(240, 300, 360, 480, 600)
    val columnNames = listOf("Muito estreitas", "Estreitas", "Médias", "Largas", "Muito largas")
    var column by mutableIntStateOf(2)

    val searchDp get() = searchSizes[search.coerceIn(0, searchSizes.lastIndex)]
}

/**
 * "Tamanho e visualização": painel embaixo, sem escurecer a tela, para ver o resultado na hora.
 * O painel mesmo não muda de tamanho (os botões não fogem do dedo).
 */
@Composable
fun ViewPanel(state: ExplorerState, bigScreen: Boolean, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        val dark = isSystemInDarkTheme()
        val w = (view.parent as? DialogWindowProvider)?.window
        if (w != null) SideEffect {
            w.setGravity(Gravity.BOTTOM)
            w.setDimAmount(0f)
            lightBars(w, view, !dark)
        }
        val screen = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
        Surface(
            Modifier.padding(12.dp).widthIn(max = 720.dp).heightIn(max = (screen * 0.6f).dp),
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 12.dp,
            tonalElevation = 3.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tamanho e visualização", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { state.resetLook() }) { Text("Padrão") }
                    TextButton(onClick = onDismiss) { Text("Fechar") }
                }
                HorizontalDivider()
                val scroll = rememberScrollState()
                Column(Modifier.scrollBar(scroll).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Stepper("Tela toda", "Texto, botões e espaços", "${Math.round(state.uiScale * 100)}%",
                        state.uiScale > UiMin + 0.01f, state.uiScale < UiMax - 0.01f) { state.updateUiScale(state.uiScale + it * 0.05f) }
                    Stepper("Texto", "Só as letras", "${Math.round(state.textScale * 100)}%",
                        state.textScale > TextMin + 0.01f, state.textScale < TextMax - 0.01f) { state.updateTextScale(state.textScale + it * 0.1f) }
                    Stepper("Miniaturas", "Na grade e nas listas", ThumbNames[state.thumbSize],
                        state.thumbSize > 0, state.thumbSize < ThumbNames.lastIndex) { state.updateThumbSize(state.thumbSize + it) }
                    Stepper("Colunas", "Na lista lado a lado", ViewSizes.columnNames[ViewSizes.column],
                        ViewSizes.column > 0, ViewSizes.column < ViewSizes.columns.lastIndex) { state.updateColumn(ViewSizes.column + it) }
                    Stepper("Lupa da lista", null, ViewSizes.searchNames[ViewSizes.search],
                        ViewSizes.search > 0, ViewSizes.search < ViewSizes.searchSizes.lastIndex) { state.updateSearchSize(ViewSizes.search + it) }
                    Modes("Início", state.homeView) { state.pickHomeView(it) }
                    Modes("Pastas, setlists e busca", state.viewMode) { state.pickViewMode(it) }
                    val on = state.showPreviewPref ?: bigScreen
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Pré-visualização ao lado", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = on, onCheckedChange = { state.setShowPreview(it) })
                    }
                }
            }
        }
    }
}

/** Atalho para o painel nas telas cheias. */
@Composable
fun LookButton(state: ExplorerState) {
    TextButton(onClick = { state.viewPanel = true }, modifier = Modifier.semantics { contentDescription = "Tamanho e visualização" }) {
        Text("Aa", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun Stepper(name: String, hint: String?, value: String, less: Boolean, more: Boolean, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(enabled = less, onClick = { onStep(-1) }, modifier = Modifier.semantics { contentDescription = "Diminuir: $name" }) { Text("−") }
        Text(value, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 92.dp).padding(horizontal = 6.dp))
        OutlinedButton(enabled = more, onClick = { onStep(1) }, modifier = Modifier.semantics { contentDescription = "Aumentar: $name" }) { Text("+") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Modes(name: String, value: Int, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Grade", 1 to "Lista", 2 to "Lado a lado").forEach { (k, l) ->
                FilterChip(selected = value == k, onClick = { onPick(k) }, label = { Text(l) }, modifier = Modifier.semantics { contentDescription = "$name: $l" })
            }
        }
    }
}
