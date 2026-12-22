package com.eduberigo.estante

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

/**
 * Calendário dos cruzeiros: um começa em [anchor] e os outros vêm em sequência, cada um com [days] dias
 * (para trás também). [once] > 0: só o que começa em [anchor] dura isso; depois volta para [days].
 */
data class CruisePlan(val anchor: LocalDate, val days: Int, val once: Int = 0) {
    /** Início do cruzeiro que contém [day] e quantos dias ele dura. */
    fun at(day: LocalDate): Pair<LocalDate, Int> {
        val d = days.coerceAtLeast(1).toLong()
        if (once > 0 && !day.isBefore(anchor) && day.isBefore(anchor.plusDays(once.toLong()))) return anchor to once
        val base = if (once > 0 && !day.isBefore(anchor)) anchor.plusDays(once.toLong()) else anchor
        val n = Math.floorDiv(day.toEpochDay() - base.toEpochDay(), d)
        return base.plusDays(n * d) to d.toInt()
    }

    /** Muda o começo para [start]. Um tamanho "só deste" que já acabou deixa de valer. */
    fun startingOn(start: LocalDate, today: LocalDate): CruisePlan =
        CruisePlan(start, days, if (once > 0 && today.isBefore(anchor.plusDays(once.toLong()))) once else 0)

    /** Muda o tamanho do cruzeiro atual ([onlyThis]) ou de todos daqui em diante. */
    fun lasting(n: Int, onlyThis: Boolean, today: LocalDate): CruisePlan {
        val from = if (anchor.isAfter(today)) anchor else at(today).first
        return if (onlyThis && n != days) CruisePlan(from, days, n)
        else CruisePlan(from, if (onlyThis) days else n, 0)
    }
}

const val MaxCruiseDays = 120

/** O calendário guardado. Padrão: começa no domingo e dura 7 dias. */
object Cruise {
    var plan by mutableStateOf(weekly(Calendar.SUNDAY))
        private set

    /** Um dia qualquer com esse dia da semana (1 = domingo): 04/01/1970 foi domingo. */
    private fun weekly(day: Int) = CruisePlan(LocalDate.of(1970, 1, 4).plusDays((day - 1).toLong()), 7)

    fun load(sp: SharedPreferences) {
        val a = sp.getLong("cruzeiroInicio", Long.MIN_VALUE)
        // Versões até a 0.1.75 guardavam só o dia da semana.
        plan = if (a == Long.MIN_VALUE) weekly(sp.getInt("cruzeiroDia", Calendar.SUNDAY).coerceIn(1, 7)) else CruisePlan(
            LocalDate.ofEpochDay(a),
            sp.getInt("cruzeiroDias", 7).coerceIn(1, MaxCruiseDays),
            sp.getInt("cruzeiroSoEste", 0).coerceIn(0, MaxCruiseDays),
        )
    }

    fun set(ctx: Context, p: CruisePlan) {
        plan = p
        ctx.getSharedPreferences("estante", Context.MODE_PRIVATE).edit()
            .putLong("cruzeiroInicio", p.anchor.toEpochDay())
            .putInt("cruzeiroDias", p.days)
            .putInt("cruzeiroSoEste", p.once)
            .apply()
    }

    /** O dia de trabalho: vira às 5 h (o show da madrugada conta no dia anterior). */
    fun today(now: Long = System.currentTimeMillis()): LocalDate =
        Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).minusHours(5).toLocalDate()

    fun startMs(now: Long = System.currentTimeMillis()): Long =
        plan.at(today(now)).first.atTime(5, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

private val DayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE dd/MM", Locale("pt", "BR"))
private fun LocalDate.short(): String = format(DayFmt).replace(".", "")
private val WeekDays = listOf("Domingo", "Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado")
private fun LocalDate.weekDay(): String = WeekDays[dayOfWeek.value % 7]
private fun dias(n: Int) = if (n == 1) "1 dia" else "$n dias"

/**
 * Em "Tocadas": quando o cruzeiro começa, quanto dura, zerar agora. Aparece sempre; se a contagem estiver
 * em outro período ([inUse] = false, usando [using]), avisa e oferece voltar para o cruzeiro.
 */
@Composable
fun CruiseBar(ctx: Context, inUse: Boolean, using: String) {
    var dayMenu by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var length by remember { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }
    val today = Cruise.today()
    val plan = Cruise.plan
    val (start, days) = plan.at(today)
    val next = start.plusDays(days.toLong())
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                TextButton(onClick = { dayMenu = true }) { Text("Começa: ${start.weekDay()} ▾") }
                DropdownMenu(expanded = dayMenu, onDismissRequest = { dayMenu = false }) {
                    WeekDays.forEachIndexed { i, d ->
                        DropdownMenuItem(
                            text = { Text((if (start.dayOfWeek.value % 7 == i) "● " else "○ ") + d) },
                            onClick = {
                                dayMenu = false
                                // O mais recente desses dias (hoje, se for hoje).
                                val back = Math.floorMod(today.dayOfWeek.value % 7 - i, 7)
                                Cruise.set(ctx, plan.startingOn(today.minusDays(back.toLong()), today))
                            },
                        )
                    }
                    DropdownMenuItem(text = { Text("Escolher a data…") }, onClick = { dayMenu = false; pickDate = true })
                }
            }
            TextButton(onClick = { length = true }) { Text("Dura: ${dias(days)} ▾") }
            TextButton(onClick = { askReset = true }) { Text("Zerar agora") }
            if (Played.resetAt > Played.cruiseStart()) {
                TextButton(onClick = { Played.resetNow(ctx, 0L) }) { Text("Desfazer zerar") }
            }
        }
        Text(
            "Este cruzeiro: ${start.short()} a ${next.minusDays(1).short()}. Zera sozinho em ${next.short()}." +
                if (days != plan.days) " Os próximos: ${dias(plan.days)}." else "",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 4.dp),
        )
        if (!inUse) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "A contagem agora está em \"$using\", que não zera a cada cruzeiro.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { Played.setActive(ctx, "semana") }) { Text("Contar por cruzeiro") }
            }
        }
    }
    if (length) CruiseLengthDialog(plan, today, onSave = { Cruise.set(ctx, it); length = false }, onDismiss = { length = false })
    if (pickDate) CruiseDateDialog(start, onPick = { Cruise.set(ctx, plan.startingOn(it, today)); pickDate = false }, onDismiss = { pickDate = false })
    if (askReset) {
        AlertDialog(
            onDismissRequest = { askReset = false },
            title = { Text("Zerar a contagem agora?") },
            text = {
                Text(
                    "O \"▶ N×\" das listas volta a contar a partir de agora. Nada é apagado: as vezes " +
                        "anteriores continuam em \"Últimos 7 dias\" e \"Últimos 30 dias\". " +
                        "Em ${next.short()} a contagem recomeça sozinha."
                )
            },
            confirmButton = { TextButton(onClick = { Played.resetNow(ctx); Played.setActive(ctx, "semana"); askReset = false }) { Text("Zerar") } },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun CruiseLengthDialog(plan: CruisePlan, today: LocalDate, onSave: (CruisePlan) -> Unit, onDismiss: () -> Unit) {
    val current = plan.at(today).second
    var text by remember { mutableStateOf(current.toString()) }
    var onlyThis by remember { mutableStateOf(true) }
    val n = text.toIntOrNull()?.takeIf { it in 1..MaxCruiseDays }
    val result = n?.let { plan.lasting(it, onlyThis, today) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quantos dias dura o cruzeiro?") },
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 4, 5, 7, 9, 10, 12, 14).forEach { d ->
                        FilterChip(selected = n == d, onClick = { text = d.toString() }, label = { Text("$d") })
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    label = { Text("Dias") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                    ),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                listOf(
                    true to "Só este cruzeiro (depois volta para ${dias(plan.days)})",
                    false to "Este e todos os próximos",
                ).forEach { (v, label) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onlyThis = v },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = onlyThis == v, onClick = { onlyThis = v })
                        Text(label)
                    }
                }
                Text(
                    if (result == null) "Escreva de 1 a $MaxCruiseDays dias." else result.at(today).let { (s, d) ->
                        "Cruzeiro atual: ${s.short()} a ${s.plusDays(d - 1L).short()}. Zera em ${s.plusDays(d.toLong()).short()}."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = result != null, onClick = { result?.let(onSave) }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CruiseDateDialog(start: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // O seletor trabalha em UTC: dia = milissegundos / 86.400.000.
    val ds = rememberDatePickerState(initialSelectedDateMillis = start.toEpochDay() * 86_400_000L)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                ds.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L))) }
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    ) { DatePicker(state = ds) }
}
