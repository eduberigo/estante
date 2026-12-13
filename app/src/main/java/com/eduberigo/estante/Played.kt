package com.eduberigo.estante

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** Um período (ex.: um cruzeiro): de [start] até [end] (fim do último dia). */
data class Period(val id: String, val name: String, val start: Long, val end: Long)

/** Uma música no período: todas as cópias dela (mesmo nome em pastas diferentes) contam juntas. */
data class PlayedSong(val key: String, val title: String, val paths: List<String>, val times: List<Long>) {
    val count get() = times.size
}

private val PT = Locale("pt", "BR")
private const val DAY = 86_400_000L

/**
 * Tocadas por período. "Tocada" = partitura aberta no leitor por 30 segundos ou mais; abrir de novo a mesma
 * música em menos de 30 minutos conta como a mesma vez (ex.: fechou e reabriu durante a música).
 */
object Played {
    private var file: File? = null
    var periods by mutableStateOf<List<Period>>(emptyList())
        private set

    /** Período escolhido: id de um período salvo, ou "7d" / "30d". */
    var active by mutableStateOf("auto")

    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "periodos.json")
        file = f
        periods = try {
            if (!f.exists()) emptyList() else JSONArray(f.readText()).let { a ->
                (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    Period(o.getString("id"), o.getString("nome"), o.getLong("inicio"), o.getLong("fim"))
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
        val sp = ctx.getSharedPreferences("estante", Context.MODE_PRIVATE)
        active = sp.getString("periodoAtivo", "auto") ?: "auto"
        startDay = sp.getInt("cruzeiroDia", Calendar.SUNDAY)
        resetAt = sp.getLong("zeradoEm", 0L)
    }

    /** Dia da semana em que o cruzeiro começa (padrão: domingo). A contagem "▶ N×" recomeça nesse dia. */
    var startDay by mutableStateOf(Calendar.SUNDAY)
        private set

    /** Zerado à mão: conta só a partir daqui (vale para o cruzeiro desta semana). 0 = nunca. */
    var resetAt by mutableStateOf(0L)
        private set

    fun setStartDay(ctx: Context, day: Int) {
        startDay = day
        ctx.getSharedPreferences("estante", Context.MODE_PRIVATE).edit().putInt("cruzeiroDia", day).apply()
    }

    fun resetNow(ctx: Context, at: Long = System.currentTimeMillis()) {
        resetAt = at
        ctx.getSharedPreferences("estante", Context.MODE_PRIVATE).edit().putLong("zeradoEm", at).apply()
    }

    /** Início do cruzeiro desta semana: o último [startDay] às 5 h (o show da madrugada conta no dia anterior). */
    fun cruiseStart(now: Long = System.currentTimeMillis()): Long {
        var s = nightStart(now)
        val c = Calendar.getInstance()
        for (i in 0..7) {
            c.timeInMillis = s
            if (c.get(Calendar.DAY_OF_WEEK) == startDay) return s
            s -= DAY
        }
        return nightStart(now)
    }

    /** Cruzeiro desta semana, respeitando o "zerar agora". */
    fun weekRange(now: Long = System.currentTimeMillis()): Triple<String, Long, Long> {
        val cs = cruiseStart(now)
        return if (resetAt > cs && resetAt <= now) {
            Triple("Desde ${dayTimeText(resetAt)} (zerado)", resetAt, now)
        } else {
            Triple("Cruzeiro desta semana", cs, now)
        }
    }

    fun setActive(ctx: Context, id: String) {
        active = id
        ctx.getSharedPreferences("estante", Context.MODE_PRIVATE).edit().putString("periodoAtivo", id).apply()
    }

    private fun save() {
        val f = file ?: return
        try {
            val a = JSONArray()
            periods.forEach { a.put(JSONObject().put("id", it.id).put("nome", it.name).put("inicio", it.start).put("fim", it.end)) }
            f.writeText(a.toString())
        } catch (_: Exception) {
        }
    }

    fun upsert(p: Period) {
        periods = (periods.filter { it.id != p.id } + p).sortedByDescending { it.start }
        save()
    }

    fun delete(id: String) {
        periods = periods.filter { it.id != id }
        save()
    }

    /** O período em vigor agora (se houver), senão o mais recente. */
    fun current(): Period? {
        val now = System.currentTimeMillis()
        return periods.firstOrNull { now in it.start..it.end } ?: periods.maxByOrNull { it.start }
    }

    /** Início/fim do período escolhido; "auto" = cruzeiro salvo em vigor, ou o cruzeiro desta semana (desde o domingo). */
    fun range(id: String = active): Triple<String, Long, Long> {
        val now = System.currentTimeMillis()
        val today = startOfDay(now)
        periods.firstOrNull { it.id == id }?.let { return Triple(it.name, it.start, it.end) }
        return when (id) {
            "30d" -> Triple("Últimos 30 dias", today - 29 * DAY, now)
            "7d" -> Triple("Últimos 7 dias", today - 6 * DAY, now)
            "semana" -> weekRange(now)
            else -> periods.firstOrNull { now in it.start..it.end }?.let { Triple(it.name, it.start, it.end) }
                ?: weekRange(now)
        }
    }

    fun key(path: String): String = Fs.norm(path.substringAfterLast('/').substringBeforeLast('.'))

    /** Músicas tocadas entre [from] e [to], juntando as cópias e as reaberturas em menos de 30 min. */
    fun songs(history: List<Play>, from: Long, to: Long): List<PlayedSong> {
        val byKey = LinkedHashMap<String, MutableList<Play>>()
        history.asSequence().filter { it.time in from..to }.sortedBy { it.time }.forEach { p ->
            byKey.getOrPut(key(p.path)) { mutableListOf() }.add(p)
        }
        return byKey.map { (k, plays) ->
            val times = mutableListOf<Long>()
            plays.forEach { p -> if (times.isEmpty() || p.time - times.last() > 30 * 60_000L) times.add(p.time) }
            val paths = plays.map { it.path }.distinct()
            PlayedSong(k, File(paths.last()).nameWithoutExtension, paths, times)
        }
    }

    /** Quantas vezes cada música (por nome) foi tocada no período escolhido — para a marca "▶ 2×" nas listas. */
    fun counts(history: List<Play>): Map<String, Int> {
        val (_, a, b) = range()
        return songs(history, a, b).associate { it.key to it.count }
    }

    /**
     * Início da "noite de trabalho": 5 h da manhã. Um show que passa da meia-noite conta como o mesmo dia
     * (o que foi tocado à 1 h ainda aparece como "hoje" até as 5 h).
     */
    fun nightStart(now: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val five = startOfDay(now) + 5 * 3_600_000L
        return if (c.get(Calendar.HOUR_OF_DAY) < 5) five - DAY else five
    }

    /** Músicas (por nome, juntando as cópias) já tocadas hoje. */
    fun today(history: List<Play>): Set<String> {
        val from = nightStart()
        return history.asSequence().filter { it.time >= from }.map { key(it.path) }.toHashSet()
    }

    fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun dayText(ms: Long): String = SimpleDateFormat("dd/MM", PT).format(Date(ms))
    fun dayTimeText(ms: Long): String = SimpleDateFormat("EEE dd/MM HH:mm", PT).format(Date(ms))
}

/**
 * Modo estudo: enquanto ligado, abrir partituras não conta como tocada (nem no "▶ N×", nem em
 * "Tocadas por período", nem nas mais tocadas). Os Recentes continuam registrando. Fica ligado até desligar.
 */
object Study {
    var on by mutableStateOf(false)
        private set

    fun init(ctx: Context) {
        on = ctx.getSharedPreferences("estante", Context.MODE_PRIVATE).getBoolean("modoEstudo", false)
    }

    fun set(ctx: Context, v: Boolean) {
        on = v
        ctx.getSharedPreferences("estante", Context.MODE_PRIVATE).edit().putBoolean("modoEstudo", v).apply()
    }
}

/** Faixa de aviso: modo estudo ligado (tocar desliga). */
@Composable
fun StudyBanner(onOff: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(StudyColor)
            .clickable(onClick = onOff)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Modo estudo: o que você abrir não conta como tocada",
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        Text("Desligar", color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** Cor do modo estudo (roxo, para não confundir com o verde de "tocada hoje"). */
val StudyColor = Color(0xFF6A1B9A)

private val WeekDays = listOf("Domingo", "Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado")

/** Marca nas listas: quantas vezes cada música (por nome) foi tocada no período escolhido. */
val LocalPlayed = androidx.compose.runtime.staticCompositionLocalOf<Map<String, Int>> { emptyMap() }

/** Marca "tocada hoje" nas listas (por nome da música). */
val LocalPlayedToday = androidx.compose.runtime.staticCompositionLocalOf<Set<String>> { emptySet() }

/** Verde da marca "tocada hoje". */
val TodayGreen = androidx.compose.ui.graphics.Color(0xFF2E7D32)

/** Selo "✓ hoje" (verde). */
@androidx.compose.runtime.Composable
fun TodayBadge(modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    Text(
        "✓ hoje",
        color = androidx.compose.ui.graphics.Color.White,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        modifier = modifier
            .background(TodayGreen, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Tela "Tocadas": escolhe o período, mostra cada música com quantas vezes e quando, e as repetidas. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlayedContent(
    state: ExplorerState,
    lib: Library,
    ctx: Context,
    onClick: (Entry) -> Unit,
    onLong: (Entry) -> Unit,
    onSaveSetlist: (String, List<String>) -> Unit,
) {
    val (name, from, to) = Played.range()
    val songs = remember(lib.history, Played.active, Played.periods, Played.resetAt, Played.startDay) { Played.songs(lib.history, from, to) }
    var sort by remember { mutableStateOf(0) } // 0 = mais repetidas, 1 = A–Z, 2 = mais recentes
    var filter by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Period?>(null) }
    var confirmDelete by remember { mutableStateOf<Period?>(null) }
    val tokens = Fs.norm(filter).split(' ').filter { it.isNotBlank() }
    val shown = songs
        .filter { s -> tokens.all { s.key.contains(it) } }
        .let { l ->
            when (sort) {
                0 -> l.sortedWith(compareByDescending<PlayedSong> { it.count }.thenBy(NaturalOrder) { it.title })
                1 -> l.sortedWith(compareBy(NaturalOrder) { it.title })
                else -> l.sortedByDescending { it.times.last() }
            }
        }
    androidx.compose.runtime.SideEffect { state.visible = shown.map { Fs.entryOrMissing(File(it.paths.last())) } }

    Column(Modifier.fillMaxSize()) {
        // Períodos
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Played.periods.forEach { p ->
                FilterChip(
                    selected = Played.active == p.id || (Played.active == "auto" && Played.range("auto").first == p.name),
                    onClick = { Played.setActive(ctx, p.id) },
                    label = { Text(p.name) },
                )
            }
            FilterChip(
                selected = Played.active == "semana" || (Played.active == "auto" && Played.periods.none { System.currentTimeMillis() in it.start..it.end }),
                onClick = { Played.setActive(ctx, "semana") },
                label = { Text("Cruzeiro desta semana") },
            )
            FilterChip(selected = Played.active == "7d", onClick = { Played.setActive(ctx, "7d") }, label = { Text("Últimos 7 dias") })
            FilterChip(selected = Played.active == "30d", onClick = { Played.setActive(ctx, "30d") }, label = { Text("Últimos 30 dias") })
            TextButton(onClick = {
                val s = Played.startOfDay(System.currentTimeMillis())
                editing = Period("", "Cruzeiro ${Played.dayText(s)}", s, s + 7 * DAY - 1)
            }) { Text("+ Novo cruzeiro") }
        }
        // Resumo
        val total = songs.sumOf { it.count }
        val repeated = songs.count { it.count > 1 }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${Played.dayText(from)} a ${Played.dayText(to)} • ${songs.size} música(s), tocadas $total vez(es)" +
                        if (repeated > 0) " • $repeated repetida(s)" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Played.periods.firstOrNull { it.name == name }?.let { p ->
                TextButton(onClick = { editing = p }) { Text("Editar") }
            }
        }
        // Contagem do cruzeiro: recomeça sozinha no dia de início; "Zerar agora" recomeça na hora.
        val weekMode = Played.active == "semana" || (Played.active == "auto" && Played.periods.none { System.currentTimeMillis() in it.start..it.end })
        if (weekMode) {
            var dayMenu by remember { mutableStateOf(false) }
            var askReset by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    TextButton(onClick = { dayMenu = true }) { Text("Começa: ${WeekDays[Played.startDay - 1]} ▾") }
                    androidx.compose.material3.DropdownMenu(expanded = dayMenu, onDismissRequest = { dayMenu = false }) {
                        WeekDays.forEachIndexed { i, d ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text((if (Played.startDay == i + 1) "● " else "○ ") + d) },
                                onClick = { Played.setStartDay(ctx, i + 1); dayMenu = false },
                            )
                        }
                    }
                }
                TextButton(onClick = { askReset = true }) { Text("Zerar agora") }
                if (Played.resetAt > Played.cruiseStart()) {
                    TextButton(onClick = { Played.resetNow(ctx, 0L) }) { Text("Desfazer zerar") }
                }
            }
            if (askReset) {
                AlertDialog(
                    onDismissRequest = { askReset = false },
                    title = { Text("Zerar a contagem agora?") },
                    text = {
                        Text(
                            "O \"▶ N×\" das listas volta a contar a partir de agora. Nada é apagado: as vezes " +
                                "anteriores continuam em \"Últimos 7 dias\" e \"Últimos 30 dias\". " +
                                "Toda ${WeekDays[Played.startDay - 1].lowercase()} a contagem recomeça sozinha."
                        )
                    },
                    confirmButton = { TextButton(onClick = { Played.resetNow(ctx); askReset = false }) { Text("Zerar") } },
                    dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancelar") } },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("Mais repetidas", "A–Z", "Mais recentes").forEachIndexed { i, l ->
                FilterChip(selected = sort == i, onClick = { sort = i }, label = { Text(l) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = filter, onValueChange = { filter = it }, singleLine = true,
                placeholder = { Text("Já toquei…? (digite o nome)") },
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
            TextButton(enabled = songs.isNotEmpty(), onClick = {
                onSaveSetlist("Tocadas — $name", shown.map { it.paths.last() })
            }) { Text("Salvar como setlist") }
            TextButton(enabled = songs.isNotEmpty(), onClick = {
                val txt = buildString {
                    append("$name (${Played.dayText(from)} a ${Played.dayText(to)})\n")
                    append("${songs.size} músicas, tocadas $total vezes\n\n")
                    shown.forEach { s -> append("${s.count}×  ${s.title}  (${s.times.joinToString(", ") { Played.dayText(it) }})\n") }
                }
                Export.shareText(ctx, "Tocadas — $name", txt)
            }) { Text("Enviar a lista") }
        }
        HorizontalDivider()
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (filter.isNotBlank()) "Não tocada neste período." else
                        "Nada tocado neste período.\n(Conta como tocada a partitura aberta no leitor por 30 segundos ou mais.)",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.key }) { s ->
                    val e = Fs.entryOrMissing(File(s.paths.last()))
                    val sel = LocalSelection.current
                    val marked = state.isSel(e.path)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (marked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .combinedClickable(onClick = { onClick(e) }, onLongClick = { onLong(e) })
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Seleção de vários: caixinha marcada/desmarcada em cada música.
                        if (sel != null) {
                            androidx.compose.material3.Checkbox(checked = e.path in sel, onCheckedChange = { onClick(e) })
                        }
                        Text(
                            "${s.count}×",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                s.count >= 3 -> Color(0xFFE65100)
                                s.count == 2 -> Color(0xFFF9A825)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.width(48.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                s.times.asReversed().joinToString("  •  ") { Played.dayTimeText(it) },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { p ->
        PeriodDialog(p, onSave = {
            val np = if (it.id.isEmpty()) it.copy(id = UUID.randomUUID().toString()) else it
            Played.upsert(np)
            Played.setActive(ctx, np.id)
            editing = null
        }, onDelete = if (p.id.isNotEmpty()) ({ editing = null; confirmDelete = p }) else null, onDismiss = { editing = null })
    }
    confirmDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Apagar o período \"${p.name}\"?") },
            text = { Text("Só o período sai da lista. O histórico do que você tocou continua.") },
            confirmButton = {
                TextButton(onClick = { Played.delete(p.id); Played.setActive(ctx, "auto"); confirmDelete = null }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancelar") } },
        )
    }
}

/** Criar/editar um período: nome, dia de início e quantos dias dura. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodDialog(p: Period, onSave: (Period) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var start by remember { mutableStateOf(p.start) }
    var days by remember { mutableStateOf((((p.end - p.start) / DAY) + 1).coerceAtLeast(1).toString()) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (p.id.isEmpty()) "Novo cruzeiro / período" else "Editar período") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nome") })
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Começa em ${SimpleDateFormat("EEE, dd/MM/yyyy", PT).format(Date(start))}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { picking = true }) { Text("Mudar") }
                }
                OutlinedTextField(
                    value = days,
                    onValueChange = { v -> days = v.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    label = { Text("Dura quantos dias") },
                    modifier = Modifier.padding(top = 4.dp),
                )
                val d = days.toIntOrNull()?.coerceAtLeast(1) ?: 1
                Text(
                    "Termina em ${SimpleDateFormat("EEE, dd/MM/yyyy", PT).format(Date(start + (d - 1) * DAY))}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Apagar este período", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val d = days.toIntOrNull()?.coerceAtLeast(1) ?: 1
                onSave(p.copy(name = name.trim(), start = start, end = start + d * DAY - 1))
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
    if (picking) {
        // O seletor de data trabalha em UTC: converte para o dia local.
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            val c = Calendar.getInstance().apply { timeInMillis = start }
            clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val ds = rememberDatePickerState(initialSelectedDateMillis = utc)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { ms ->
                        val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = ms }
                        start = Calendar.getInstance().apply {
                            clear(); set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH))
                        }.timeInMillis
                    }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancelar") } },
        ) { DatePicker(state = ds) }
    }
}
