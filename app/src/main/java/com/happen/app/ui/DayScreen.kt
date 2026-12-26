package com.happen.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.domain.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

@Composable
fun dayLabel(day: Long): String = when (day) {
    today() -> stringResource(R.string.today)
    today() - 1 -> stringResource(R.string.yesterday)
    else -> dateText(day)
}

/** For the middle of a sentence, where "Today" would not fit. */
@Composable
fun dateText(day: Long): String = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale()))

@Composable
fun DayScreen(vm: HappenViewModel, onAdd: (MealSlot) -> Unit, onEntry: (Long) -> Unit, onSettings: () -> Unit, onGoal: () -> Unit, onSupplements: () -> Unit = {}) {
    val state = vm.dayState.collectAsState().value ?: return
    val settings = vm.settings.collectAsState().value ?: return
    val day by vm.day.collectAsState()
    val unanswered by vm.unanswered.collectAsState()
    val incomplete by vm.incompleteDays.collectAsState()
    LazyColumn(contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ vm.day.value-- }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.previous_day)) }
                    Text(dayLabel(day), Modifier.weight(1f).semantics { heading() }, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    if (day < today() - 1) TextButton({ vm.day.value = today() }) { Text(stringResource(R.string.today)) }
                    IconButton({ vm.day.value++ }, enabled = day < today()) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.next_day)) }
                    IconButton(onSettings) { Icon(Icons.Rounded.Settings, stringResource(R.string.settings)) }
                }
                Reveal(unanswered?.takeIf { day == today() && it.entries.isNotEmpty() }) { u ->
                    Card(Modifier.padding(top = 10.dp)) {
                        Text("${dayLabel(u.day)}: ${energyText(u.entries.map { it.nutrients })} kcal")
                        Heading(stringResource(R.string.was_everything))
                        Muted(stringResource(R.string.was_everything_why), Modifier.padding(vertical = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ vm.mark(u.day, true) }) { Text(stringResource(R.string.yes)) }
                            OutlinedButton({ vm.mark(u.day, false) }) { Text(stringResource(R.string.something_missing)) }
                            TextButton({ vm.day.value = u.day }) { Text(stringResource(R.string.open_day)) }
                        }
                    }
                }
            }
        }
        item { Summary(state, if (day == today()) onGoal else null) }
        item {
            Choices(listOf(false, true), settings.listView, { stringResource(if (it) R.string.view_list else R.string.view_meals) }, Modifier.padding(start = 6.dp)) { list ->
                vm.update { it.copy(listView = list) }
            }
        }
        if (settings.listView) item {
            Card {
                if (state.entries.isEmpty()) Muted(stringResource(R.string.nothing_yet))
                state.entries.forEach { EntryRow(it, showTime = true) { onEntry(it.id) } }
            }
        } else items(MealSlot.entries) { slot ->
            val entries = state.entries.filter { it.slot == slot }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Heading(slot.label(), Modifier.weight(1f))
                    if (entries.isNotEmpty()) Text(energyText(entries.map { it.nutrients }), fontWeight = FontWeight.Bold)
                    IconButton({ onAdd(slot) }) { Icon(Icons.Rounded.Add, stringResource(R.string.add_to, slot.label()), tint = MaterialTheme.colorScheme.primary) }
                }
                entries.forEach { EntryRow(it, showTime = false) { onEntry(it.id) } }
            }
        }
        item { SupplementCard(vm, onSupplements) }
        if (day < today() && state.entries.isNotEmpty()) item {
            Card { SwitchRow(stringResource(R.string.day_incomplete), day in incomplete) { vm.mark(day, !it) } }
        }
    }
}

@Composable
fun EntryRow(entry: Entry, showTime: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically,
) {
    if (showTime) Muted("%02d:%02d".format(entry.minuteOfDay / 60, entry.minuteOfDay % 60), Modifier.widthIn(min = 48.dp).padding(end = 8.dp))
    Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
        Text(entry.name())
        val details = listOfNotNull(
            entry.nameDe.takeIf { isRomanian() && entry.nameRo.isNotBlank() && it != entry.nameRo },
            entry.amount?.let { a -> "${num(a)} ${if (entry.unit == "servings") stringResource(if (a == 1f) R.string.serving_unit else R.string.servings_unit) else entry.unit}" },
            if (entry.kind == EntryKind.ESTIMATE) stringResource(R.string.estimate) else null,
        )
        if (details.isNotEmpty()) Muted(details.joinToString(" · "))
    }
    Text(entry.nutrients[Nutrient.KCAL]?.let { kcal(it) } ?: "?", Modifier.padding(start = 12.dp))
}

@Composable
private fun Summary(state: DayState, onSetUp: (() -> Unit)?) = Card {
    val parts = state.entries.map { it.nutrients }
    val energy = total(parts, Nutrient.KCAL)
    val eaten = energy.known ?: 0f
    if (state.target == null) {
        Big(kcal(eaten), stringResource(R.string.kcal_eaten))
        if (onSetUp != null) {
            Text(stringResource(R.string.target_why), Modifier.padding(vertical = 8.dp))
            Button(onSetUp) { Text(stringResource(R.string.set_target)) }
        }
    } else {
        val left = state.target - eaten
        Big(kcal(abs(left)), stringResource(if (left >= 0) R.string.kcal_left else R.string.kcal_over))
        val line = stringResource(R.string.eaten_of, kcal(eaten), kcal(state.target.toFloat()))
        Muted(line)
        Spacer(Modifier.height(14.dp))
        BiteBar(state.entries.mapNotNull { it.nutrients[Nutrient.KCAL] }, state.target.toFloat(), Modifier.clearAndSetSemantics { contentDescription = line })
    }
    if (energy.unknownFoods > 0) Muted(stringResource(R.string.no_data_foods, energy.unknownFoods, energy.foods))
    Spacer(Modifier.height(14.dp))
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(36.dp), Arrangement.spacedBy(8.dp)) {
        listOf(R.string.protein to Nutrient.PROTEIN, R.string.carbs to Nutrient.CARBS, R.string.fat to Nutrient.FAT).forEach { (label, n) ->
            val t = total(parts, n)
            Column {
                Muted(stringResource(label))
                val value = t.known?.let { "${formatNumber(it, locale(), 0)} g" } ?: if (parts.isEmpty()) "0 g" else stringResource(R.string.unknown)
                Text(if (t.known != null && t.unknownFoods > 0) "≥ $value" else value, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Big(number: String, label: String) = Row {
    Text(number, Modifier.alignByBaseline(), fontSize = 50.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp)
    Text(label, Modifier.alignByBaseline().padding(start = 8.dp), fontWeight = FontWeight.Bold)
}

/**
 * The day as one bar. Each Entry has bitten off a segment, the solid part is what is left.
 * Past the Target the bar is rescaled and a line marks where the Target was.
 */
@Composable
fun BiteBar(entries: List<Float>, target: Float, modifier: Modifier = Modifier) {
    val eaten = entries.sum()
    val scale = maxOf(target, eaten)
    val share = if (scale > 0) eaten / scale else 0f
    var seen by rememberSaveable { mutableFloatStateOf(share) } // kept while another screen is open, so the new bite is taken on return
    val drawn = remember { Animatable(seen) }
    LaunchedEffect(share) { seen = share; drawn.animateTo(share, spring(stiffness = Spring.StiffnessLow)) }
    val solid = MaterialTheme.colorScheme.primary
    val well = MaterialTheme.colorScheme.surfaceContainerHighest
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxWidth().height(54.dp)) {
        val gap = 2.dp.toPx()
        val edge = size.width * drawn.value
        val shrink = if (eaten > 0) edge / eaten else 0f
        var x = 0f
        entries.forEach { e ->
            val w = e * shrink
            if (w > gap) drawRoundRect(well, Offset(x, 0f), Size(w - gap, size.height), CornerRadius(minOf(7.dp.toPx(), w / 2)))
            x += w
        }
        if (eaten < target) {
            val bar = Path().apply { addRoundRect(RoundRect(Rect(edge, 0f, size.width, size.height), CornerRadius(14.dp.toPx()))) }
            val r = size.height / 6
            val bites = Path().apply {
                if (eaten > 0) repeat(3) { addOval(Rect(Offset(edge, r + it * 2 * r), r * 1.12f)) }
            }
            drawPath(Path.combine(PathOperation.Difference, bar, bites), solid)
        } else if (eaten > target) {
            val mark = size.width * target / eaten
            drawLine(ink, Offset(mark, 0f), Offset(mark, size.height), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}
