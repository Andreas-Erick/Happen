package com.happen.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.domain.*
import kotlin.math.roundToInt

private val MAIN = listOf(
    Nutrient.KCAL, Nutrient.PROTEIN, Nutrient.CARBS, Nutrient.SUGAR, Nutrient.FAT, Nutrient.SATURATED, Nutrient.FIBRE, Nutrient.SALT,
    Nutrient.EPA_DHA, Nutrient.VITAMIN_A, Nutrient.VITAMIN_C, Nutrient.VITAMIN_D, Nutrient.VITAMIN_E, Nutrient.VITAMIN_K, Nutrient.THIAMIN,
    Nutrient.RIBOFLAVIN, Nutrient.NIACIN_EQ, Nutrient.VITAMIN_B6, Nutrient.FOLATE, Nutrient.VITAMIN_B12, Nutrient.CALCIUM, Nutrient.IRON,
    Nutrient.MAGNESIUM, Nutrient.ZINC, Nutrient.IODINE, Nutrient.POTASSIUM,
)
private val EPA_DHA_INFO = NutrientInfo(Nutrient.EPA_DHA, "EPA + DHA (Omega-3)", "EPA + DHA (omega-3)", "g", "", "", "EPA + DHA (omega-3)")

@Composable
private fun NutrientInfo.group() = (if (isGerman()) groupDe else if (isRomanian()) groupRo.ifBlank { groupEn } else groupEn).substringAfterLast("; ")

@Composable
fun NutrientsScreen(vm: HappenViewModel, onGoal: () -> Unit) {
    val info by vm.nutrientInfo.collectAsState()
    val day by vm.day.collectAsState()
    val state = vm.dayState.collectAsState().value ?: return
    val settings = vm.settings.collectAsState().value ?: return
    val trend = vm.trend.collectAsState().value ?: return
    val week = vm.week.collectAsState().value ?: return
    val gaps by vm.gaps.collectAsState()
    var average by rememberSaveable { mutableStateOf(false) }
    var editingPosition by rememberSaveable { mutableStateOf<Int?>(null) }
    val open = remember { mutableStateMapOf<String, Boolean>() }

    val parts = (if (average) week.days.values.flatten() else state.entries).map { it.nutrients }
    val days = if (average) week.days.size.coerceAtLeast(1) else 1
    val taken = if (average) week.supplements else week.supplements.filter { it.day == day }
    val takenDays = if (average) week.supplementDays.coerceAtLeast(1) else 1
    val added = taken.map { it.nutrients }
    val others = taken.flatMap { it.amounts }.withoutNutrient()
    /** Averages: Foods over the complete Days, Supplements over all Days with anything logged. */
    fun sum(n: Int): Pair<NutrientTotal, Float?> {
        val food = total(parts, n)
        val supplements = total(added, n).known?.div(takenDays)
        return food.copy(known = food.known?.div(days)).plus(supplements) to supplements
    }
    val reference = trend.profile?.let { references(it, state.target ?: maintenanceEstimate(it), settings.losing, settings.training) }.orEmpty()
    fun target(n: Int) = settings.ownTargets[n] ?: if (n == Nutrient.KCAL) state.target?.toFloat() else reference[n]
    val byPosition = info.associateBy { it.position } + (Nutrient.EPA_DHA to EPA_DHA_INFO)
    val editing = editingPosition?.let { byPosition[it] }
    val groups = info.groupBy { it.group() }

    LazyColumn(contentPadding = PaddingValues(12.dp, 14.dp, 12.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.tab_nutrients), Modifier.padding(start = 6.dp).semantics { heading() }, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item {
            Column(Modifier.padding(start = 6.dp)) {
                Choices(listOf(false, true), average, { stringResource(if (it) R.string.seven_days else R.string.one_day) }) { average = it }
                Muted(if (average) stringResource(R.string.days_logged, week.days.size) else dayLabel(day))
            }
        }
        if (parts.isEmpty() && taken.isEmpty()) item { Text(stringResource(R.string.nutrients_empty), Modifier.padding(horizontal = 6.dp)) }
        if (week.over.isNotEmpty()) item { LimitCard(week.over, byPosition) }
        if (average && gaps.isNotEmpty()) item {
            Card {
                Heading(stringResource(R.string.gaps))
                Muted(stringResource(R.string.gaps_hint), Modifier.padding(vertical = 6.dp))
                gaps.forEach { g ->
                    val info = byPosition[g.gap.nutrient] ?: return@forEach
                    Text(stringResource(R.string.gap_line, info.name(), "${(g.gap.share * 100).roundToInt()}\u00A0%"), Modifier.padding(top = 6.dp))
                    val foods = g.foods.map { it.name() }
                    if (foods.isNotEmpty()) Muted(stringResource(R.string.gap_foods, foods.joinToString()))
                }
            }
        }
        if (trend.profile == null) item {
            Card {
                Text(stringResource(R.string.nutrients_profile), Modifier.padding(bottom = 8.dp))
                OutlinedButton(onGoal) { Text(stringResource(R.string.fill_in_profile)) }
            }
        }
        item {
            Card {
                Heading(stringResource(R.string.main_nutrients))
                Muted(stringResource(R.string.nutrients_tap))
                MAIN.mapNotNull { byPosition[it] }.forEach { i -> NutrientRow(i, sum(i.position), target(i.position), if (i.position == Nutrient.KCAL) null else { { editingPosition = i.position } }) }
            }
        }
        if (others.isNotEmpty()) item {
            Card {
                Heading(stringResource(R.string.only_supplements))
                Muted(stringResource(R.string.only_supplements_hint))
                others.forEach { o -> NameAndAmount(o.label(), "${num(o.amount / takenDays)} ${o.unit.label()}", Modifier.padding(vertical = 5.dp)) }
            }
        }
        items(groups.entries.toList(), key = { it.key }) { (group, list) ->
            val expanded = open[group] == true
            val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(240), label = "arrow")
            val expandedText = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
            Card {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open[group] = !expanded }.semantics { stateDescription = expandedText }, verticalAlignment = Alignment.CenterVertically) {
                    Heading(group, Modifier.weight(1f))
                    Icon(Icons.Rounded.ExpandMore, null, Modifier.graphicsLayer { rotationZ = turn })
                }
                AnimatedVisibility(expanded, enter = expandVertically(tween(240), Alignment.Top) + fadeIn(tween(180)), exit = shrinkVertically(tween(180), Alignment.Top) + fadeOut(tween(120))) {
                    Column { list.forEach { i -> NutrientRow(i, sum(i.position), target(i.position), if (i.position == Nutrient.KCAL) null else { { editingPosition = i.position } }) } }
                }
            }
        }
    }
    editing?.let { i ->
        val initial = editable(settings.ownTargets[i.position])
        var text by rememberSaveable(i.position) { mutableStateOf(initial) }
        AlertDialog({ editingPosition = null }, title = { Text(i.name()) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.own_target_hint))
                if (i.position == Nutrient.PROTEIN && (settings.training || settings.losing)) Muted(stringResource(if (settings.training) R.string.protein_training else R.string.protein_losing))
                NumberField(text, { text = it }, stringResource(R.string.own_target), unit = i.unit)
            }
        }, confirmButton = {
            TextButton({
                val value = parseNumber(text)?.takeIf { it > 0 }
                vm.update { s -> s.copy(ownTargets = if (value == null) s.ownTargets - i.position else s.ownTargets + (i.position to value)) }
                editingPosition = null
            }, enabled = text.isBlank() || (parseNumber(text) ?: 0f) > 0) { Text(stringResource(R.string.save)) }
        }, dismissButton = { TextButton({ editingPosition = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** The amount as text. Never shows a missing value as zero. */
@Composable
private fun amountText(t: NutrientTotal, unit: String): String {
    if (t.foods == 0 && t.known == null) return "0 $unit"
    val value = "${num(t.known ?: return stringResource(R.string.unknown))} $unit"
    return if (t.unknownFoods > 0) stringResource(R.string.at_least, value) else value
}

@Composable
private fun NutrientRow(info: NutrientInfo, sum: Pair<NutrientTotal, Float?>, target: Float?, onClick: (() -> Unit)?) {
    val (t, supplements) = sum
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier.semantics(mergeDescendants = true) {}).padding(vertical = 7.dp), Arrangement.Center) {
        NameAndAmount(info.name(), amountText(t, info.unit))
        if (t.unknownFoods > 0 || target != null) Row {
            Muted(if (t.unknownFoods > 0) stringResource(R.string.no_data_foods, t.unknownFoods, t.foods) else "", Modifier.weight(1f))
            if (target != null) Muted(stringResource(R.string.of_target, "${num(target)} ${info.unit}"))
        }
        if (target != null) Meter((t.known ?: 0f) / target, t.unknownFoods > 0)
        if (supplements != null) Muted(stringResource(R.string.from_supplements, "${num(supplements)} ${info.unit}"))
    }
}

/** States what is above a limit, without advice on doses. */
@Composable
private fun LimitCard(over: List<OverLimit>, info: Map<Int, NutrientInfo>) = Card {
    Heading(stringResource(R.string.over_limit))
    over.forEach { o ->
        val n = o.limit.nutrient?.let { info[it] }
        // limits for a substance are kept in µg
        val mg = n == null && o.limit.amount >= 1000
        val scale = if (mg) 1000 else 1
        val unit = n?.unit ?: if (mg) "mg" else "µg"
        val name = n?.name() ?: o.limit.substance?.label() ?: return@forEach
        val text = if (o.limit.addedOnly || n == null) R.string.over_limit_supplements else if (o.limit.safeLevel) R.string.over_safe_level else R.string.over_limit_line
        Text(stringResource(text, name, "${num((o.average / scale).toFloat())} $unit", "${num((o.limit.amount / scale).toFloat())} $unit"), Modifier.padding(top = 6.dp))
    }
    Muted(stringResource(R.string.over_limit_note), Modifier.padding(top = 8.dp))
}

/** The amount moves to its own line when both do not fit. */
@Composable
private fun NameAndAmount(name: String, amount: String, modifier: Modifier = Modifier) = FlowRow(modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    Text(name, Modifier.padding(end = 12.dp))
    Text(amount, fontWeight = FontWeight.Bold)
}

/** Solid up to the known share. The rest is striped if Foods without data could have added more. */
@Composable
private fun Meter(share: Float, uncertain: Boolean) {
    val fill = MaterialTheme.colorScheme.primary
    val well = MaterialTheme.colorScheme.surfaceContainerHighest
    val stripe = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().padding(top = 5.dp).height(8.dp)) {
        val r = CornerRadius(size.height / 2)
        val pill = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), r)) }
        clipPath(pill) {
            drawRect(well)
            val edge = size.width * share.coerceIn(0f, 1f)
            if (uncertain) {
                var x = edge
                while (x < size.width + size.height) { drawLine(stripe, Offset(x, size.height), Offset(x + size.height, 0f), 1.dp.toPx()); x += 6.dp.toPx() }
            }
            drawRect(fill, size = Size(edge, size.height))
        }
    }
}

/** Main nutrients of one Food or Entry, with everything else behind a button. */
@Composable
fun NutrientSummary(vm: HappenViewModel, amounts: Amounts) {
    val info by vm.nutrientInfo.collectAsState()
    var all by rememberSaveable { mutableStateOf(false) }
    val short = listOf(Nutrient.KCAL, Nutrient.PROTEIN, Nutrient.CARBS, Nutrient.SUGAR, Nutrient.FAT, Nutrient.SATURATED, Nutrient.FIBRE, Nutrient.SALT)
    val shown = if (all) info else short.mapNotNull { n -> info.find { it.position == n } }
    Card {
        shown.forEach { i ->
            NameAndAmount(i.name(), amountText(total(listOf(amounts), i.position), i.unit), Modifier.padding(vertical = 5.dp))
        }
        if (!all) TextButton({ all = true }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.all_nutrients)) }
    }
}
