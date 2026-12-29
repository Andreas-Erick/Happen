package com.happen.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.happen.app.R
import com.happen.app.data.Weight
import com.happen.app.data.today
import com.happen.app.domain.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private const val CHART_DAYS = 90

@Composable
private fun kg(value: Float) = formatNumber(value, locale(), 1)

@Composable
fun TrendScreen(vm: HappenViewModel, onGoal: () -> Unit, onWayBack: () -> Unit) {
    val state = vm.trend.collectAsState().value ?: return
    val settings = vm.settings.collectAsState().value ?: return
    var text by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Weight?>(null) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    deleting?.let { w -> DeleteDialog("${dayLabel(w.day)}: ${kg(w.kg)} kg", { deleting = null }) { vm.launch { vm.repo.dao.delete(w) } } }
    var allTime by rememberSaveable { mutableStateOf(false) }
    val trend = remember(state.weights) { weightTrend(state.weights.map { WeighIn(it.day, it.kg) }) }
    val recent = remember(state.weights) { state.weights.filter { it.day > today() - CHART_DAYS } }
    val canSwitch = recent.size in 2 until state.weights.size
    val shown = if (canSwitch && !allTime) recent else state.weights
    val shownTrend = remember(trend, shown) { trend.filter { it.day >= (shown.firstOrNull()?.day ?: 0) } }
    val months = remember(state.weights) { state.weights.asReversed().groupBy { YearMonth.from(LocalDate.ofEpochDay(it.day)) }.toList() }
    LazyColumn(contentPadding = PaddingValues(12.dp, 14.dp, 12.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column {
                Text(stringResource(R.string.tab_trend), Modifier.padding(start = 6.dp).semantics { heading() }, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Reveal(state.proposal) { Box(Modifier.padding(top = 10.dp)) { ProposalCard(vm, it) } }
            }
        }
        state.regained?.let { above ->
            item {
                Card {
                    Heading(stringResource(R.string.regained))
                    Text(stringResource(R.string.regained_text, kg(above), kg(settings.keptWeight ?: return@Card)), Modifier.padding(vertical = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onWayBack) { Text(stringResource(R.string.plan_way_back)) }
                        OutlinedButton({ vm.keepWeight(trend.last().kg) }) { Text(stringResource(R.string.keep_new_weight)) }
                    }
                }
            }
        }
        state.signal?.let { signal ->
            item {
                Card {
                    val plateau = signal == WeightSignal.PLATEAU
                    Heading(stringResource(if (plateau) R.string.plateau else R.string.water))
                    Text(stringResource(if (plateau) R.string.plateau_text else R.string.water_text), Modifier.padding(top = 8.dp))
                }
            }
        }
        item {
            Card {
                Heading(stringResource(R.string.trend_weight))
                if (trend.isEmpty()) Muted(stringResource(R.string.weight_empty), Modifier.padding(vertical = 6.dp))
                else {
                    Text(stringResource(R.string.trend_now, kg(trend.last().kg)))
                    if (canSwitch) Choices(listOf(false, true), allTime, { stringResource(if (it) R.string.chart_all else R.string.chart_90_days) }) { allTime = it }
                    if (shownTrend.size > 1) WeightChart(shown, shownTrend)
                }
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    NumberField(text, { text = it }, stringResource(R.string.weight_today), Modifier.weight(1f), unit = "kg", range = 20..400)
                    val value = parseNumber(text)
                    Button({ vm.launch { vm.repo.dao.save(Weight(today(), value!!)) }; text = "" }, Modifier.padding(top = 20.dp), enabled = value != null && value in 20f..400f) { Text(stringResource(R.string.save)) }
                }
            }
        }
        item {
            Card {
                Heading(stringResource(R.string.profile_goal))
                val goal = settings.goal.weight
                if (goal != null && !settings.coachingOff) {
                    Text(stringResource(R.string.goal_line, kg(goal.kg), dateText(goal.date)), Modifier.padding(vertical = 4.dp))
                    state.expected?.let { r -> Text(expectedText(r)) }
                }
                if (state.profile == null) Muted(stringResource(R.string.profile_hint), Modifier.padding(vertical = 6.dp))
                else if (settings.coachingOff) Muted(stringResource(R.string.coaching_is_off), Modifier.padding(vertical = 6.dp))
                else if (!state.enoughData) Muted(stringResource(R.string.coaching_waiting), Modifier.padding(vertical = 6.dp))
                OutlinedButton(onGoal) { Text(stringResource(if (state.target == null) R.string.set_target else R.string.edit)) }
            }
        }
        if (showAll) items(months, key = { it.first.toString() }) { (month, list) ->
            Card {
                Heading(month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale())))
                list.forEach { w -> WeightRow(w) { deleting = w } }
            }
        } else if (state.weights.isNotEmpty()) item {
            Card {
                Heading(stringResource(R.string.all_weights))
                state.weights.takeLast(5).asReversed().forEach { w -> WeightRow(w) { deleting = w } }
                if (state.weights.size > 5) TextButton({ showAll = true }) { Text(stringResource(R.string.all_weights)) }
            }
        }
    }
}

@Composable
private fun WeightRow(w: Weight, onDelete: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val date = dayLabel(w.day)
    Text(date, Modifier.weight(1f)); Text("${kg(w.kg)} kg")
    IconButton(onDelete) { Icon(Icons.Rounded.Close, stringResource(R.string.delete_weight, date)) }
}

/** Months only, since a day would promise more than the data can. */
@Composable
private fun expectedText(range: LongRange): String {
    val months = DateTimeFormatter.ofPattern("LLLL yyyy", locale())
    val (first, last) = listOf(range.first, range.last).map { LocalDate.ofEpochDay(it).format(months) }
    return if (first == last) stringResource(R.string.expected_in, first) else stringResource(R.string.expected_between, first, last)
}

@Composable
private fun ProposalCard(vm: HappenViewModel, p: Proposal) = Card {
    val maintenance = kcal((p.maintenance / 10f).roundToInt() * 10f)
    when (p) {
        is TargetAdjustment -> {
            Heading(stringResource(R.string.suggestion, kcal(p.newTarget.toFloat())))
            Text(stringResource(R.string.suggestion_reason, maintenance, kcal(p.oldTarget.toFloat())), Modifier.padding(vertical = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ vm.accept(p) }) { Text(stringResource(R.string.accept)) }
                OutlinedButton({ vm.keepTarget() }) { Text(stringResource(R.string.keep_current)) }
            }
        }
        is DateAdjustment -> {
            Heading(stringResource(R.string.off_plan))
            Text(stringResource(R.string.off_plan_reason, maintenance), Modifier.padding(vertical = 8.dp))
            p.options.forEach { o -> OutlinedButton({ vm.accept(o) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.plan_option, kcal(o.target.toFloat()), dateText(o.date))) } }
            TextButton({ vm.keepTarget() }) { Text(stringResource(R.string.keep_current)) }
        }
        is GoalReached -> {
            Heading(stringResource(R.string.goal_reached))
            Text(stringResource(R.string.goal_reached_text, maintenance), Modifier.padding(vertical = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ vm.accept(p) }) { Text(stringResource(R.string.maintain_now)) }
                OutlinedButton({ vm.keepTarget() }) { Text(stringResource(R.string.not_yet)) }
            }
        }
    }
}

/** The line is the trend, the dots are the weigh-ins. Tapping shows the nearest weigh-in. */
@Composable
private fun WeightChart(weights: List<Weight>, trend: List<WeighIn>) {
    var selected by remember(weights) { mutableStateOf<Int?>(null) }
    val low = floor(minOf(weights.minOf { it.kg }, trend.minOf { it.kg }) - 0.2f)
    val high = ceil(maxOf(weights.maxOf { it.kg }, trend.maxOf { it.kg }) + 0.2f)
    val first = weights.first().day
    val span = (weights.last().day - first).coerceAtLeast(1)
    val line = MaterialTheme.colorScheme.primary
    val dot = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val description = stringResource(R.string.chart_description, kg(trend.first().kg), kg(trend.last().kg), dateText(first), dateText(weights.last().day))
    Muted(selected?.let { "${dayLabel(weights[it].day)}: ${kg(weights[it].kg)} kg" }.orEmpty())
    Row(Modifier.height(170.dp)) {
        Canvas(
            Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = description }.pointerInput(weights) {
                detectTapGestures { tap ->
                    val day = first + tap.x / size.width * span
                    selected = weights.indices.minByOrNull { abs(weights[it].day - day) }
                }
            },
        ) {
            val pad = 6.dp.toPx()
            fun at(day: Long, kg: Float) = Offset(
                pad + (size.width - 2 * pad) * (day - first) / span, pad + (size.height - 2 * pad) * (high - kg) / (high - low),
            )
            listOf(low, high).forEach { drawLine(grid, Offset(0f, at(first, it).y), Offset(size.width, at(first, it).y), 1.dp.toPx()) }
            val radius = (size.width / weights.size).coerceIn(1.dp.toPx(), 3.dp.toPx()) // years of dots would hide the line
            weights.forEach { drawCircle(dot, radius, at(it.day, it.kg)) }
            val path = Path().apply { trend.forEachIndexed { i, t -> at(t.day, t.kg).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            drawPath(path, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            selected?.let { val p = at(weights[it].day, weights[it].kg); drawCircle(surface, 7.dp.toPx(), p); drawCircle(line, 5.dp.toPx(), p) }
        }
        Column(Modifier.fillMaxHeight().padding(start = 6.dp), Arrangement.SpaceBetween) { Muted(kg(high)); Muted(kg(low)) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Muted(dayLabel(first)); Muted(dayLabel(weights.last().day)) }
}
