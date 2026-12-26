package com.happen.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.domain.*
import kotlinx.coroutines.flow.flowOf

@Composable
fun SlotChoice(vm: HappenViewModel) {
    val slot by vm.slot.collectAsState()
    val day by vm.day.collectAsState()
    if (day != today()) Text(stringResource(R.string.adds_to, dayLabel(day)), Modifier.padding(horizontal = 6.dp), fontWeight = FontWeight.Bold)
    Choices(MealSlot.entries, slot, { it.label() }) { vm.slot.value = it }
}

/** Amount, portions and nutrients of one Food. [onUse] logs it or adds it to a Saved Meal. */
@Composable
fun FoodScreen(vm: HappenViewModel, picked: Food, pick: Boolean, onBack: () -> Unit, onEdit: (Food) -> Unit, onUse: (Food, Float) -> Unit) {
    val food = (remember(picked.id) { if (picked.id == 0L) flowOf(picked) else vm.repo.dao.food(picked.id) }.collectAsState(picked).value) ?: picked
    val portions by remember(food.id) { vm.repo.dao.portions(food.id) }.collectAsState(emptyList())
    val base = if (food.liquid) "ml" else "g"
    val start = editable(food.lastAmount ?: food.packServing ?: 100f)
    var text by rememberSaveable { mutableStateOf(start) }
    var portionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val serving = stringResource(R.string.pack_serving)
    val all = listOfNotNull(food.packServing?.let { Portion(-1, food.id, serving, it) }) + portions
    val portion = all.find { it.id == portionId }
    val amount = (parseNumber(text) ?: 0f) * (if (portionId == null) 1f else portion?.amount ?: 0f) // 0 while Portions load
    val scaled = food.per100.scaled(amount / 100f)

    SubScreen(food.name(), onBack, action = {
        MainButton(
            if (pick) stringResource(R.string.add_ingredient) else stringResource(R.string.log, energyText(listOf(scaled))), amount > 0,
        ) { onUse(food, amount) }
    }) {
        listOfNotNull(food.brand, food.otherName()).takeIf { it.isNotEmpty() }?.let { Muted(it.joinToString(" · "), Modifier.padding(horizontal = 6.dp)) }
        Card {
            NumberField(text, { text = it }, stringResource(R.string.amount), unit = portion?.label ?: base)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(portionId == null, { if (portionId != null) { portionId = null; text = start } }, { Text(base) })
                all.forEach { p -> FilterChip(portionId == p.id, { portionId = p.id; text = "1" }, { Text("${p.label} · ${num(p.amount)} $base") }) }
                AssistChip({ adding = true }, { Text(stringResource(R.string.new_portion)) })
            }
            portion?.takeIf { it.id > 0 }?.let { p ->
                TextButton({ portionId = null; text = start; vm.launch { vm.repo.dao.delete(p) } }) { Text(stringResource(R.string.delete_portion, p.label)) }
            }
        }
        if (!pick) SlotChoice(vm)
        NutrientSummary(vm, scaled)
        if (food.source == Source.OPEN_FOOD_FACTS) Muted(stringResource(R.string.from_off), Modifier.padding(horizontal = 6.dp))
        if (food.searchNames.isNotBlank()) Muted(stringResource(R.string.search_names_now, food.searchNames), Modifier.padding(horizontal = 6.dp))
        TextButton({ naming = true }) { Text(stringResource(R.string.search_names)) }
        if (food.source == Source.OWN) TextButton({ onEdit(food) }) { Text(stringResource(R.string.edit)) }
    }
    if (naming) {
        var names by rememberSaveable { mutableStateOf(food.searchNames) }
        AlertDialog({ naming = false }, title = { Text(stringResource(R.string.search_names)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.search_names_hint))
                OutlinedTextField(names, { names = it }, label = { Text(stringResource(R.string.search_names_field)) }, shape = MaterialTheme.shapes.medium)
            }
        }, confirmButton = {
            TextButton({
                naming = false
                val tidy = names.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
                vm.launch { val kept = vm.repo.keep(food); vm.repo.dao.setSearchNames(kept.id, tidy); vm.selected.value = kept.copy(searchNames = tidy) }
            }) { Text(stringResource(R.string.save)) }
        }, dismissButton = { TextButton({ naming = false }) { Text(stringResource(R.string.cancel)) } })
    }
    if (adding) {
        var label by rememberSaveable { mutableStateOf("") }
        var size by rememberSaveable { mutableStateOf("") }
        AlertDialog({ adding = false }, title = { Text(stringResource(R.string.new_portion)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it }, label = { Text(stringResource(R.string.portion_name)) }, singleLine = true, shape = MaterialTheme.shapes.medium)
                NumberField(size, { size = it }, stringResource(R.string.amount), unit = base)
            }
        }, confirmButton = {
            TextButton({
                adding = false
                vm.launch { val kept = vm.repo.keep(food); vm.selected.value = kept; vm.repo.dao.insert(Portion(foodId = kept.id, label = label.trim(), amount = parseNumber(size)!!)) }
            }, enabled = label.isNotBlank() && (parseNumber(size) ?: 0f) > 0) { Text(stringResource(R.string.save)) }
        }, dismissButton = { TextButton({ adding = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

private val EDITABLE = listOf(
    R.string.energy to Nutrient.KCAL, R.string.fat to Nutrient.FAT, R.string.saturated to Nutrient.SATURATED, R.string.carbs to Nutrient.CARBS,
    R.string.sugar to Nutrient.SUGAR, R.string.fibre to Nutrient.FIBRE, R.string.protein to Nutrient.PROTEIN, R.string.salt to Nutrient.SALT,
)

/** Typed text per key that survives rotation and a language change. */
@Composable
private fun <K : Any> rememberTexts(initial: Map<K, String>): MutableMap<K, String> = rememberSaveable(
    saver = Saver({ HashMap(it) }, { saved: HashMap<K, String> -> mutableStateMapOf<K, String>().apply { putAll(saved) } }),
) { mutableStateMapOf<K, String>().apply { putAll(initial) } }

@Composable
private fun rememberValues(amounts: Amounts?) = rememberTexts(EDITABLE.associate { it.second to editable(amounts?.get(it.second)) })

private fun known(values: Map<Int, String>) = values.mapNotNull { (n, t) -> parseNumber(t)?.let { n to it } }.toMap()
private fun valid(values: Map<Int, String>) =
    parseNumber(values[Nutrient.KCAL].orEmpty()) != null && values.values.all { it.isBlank() || parseNumber(it) != null }

@Composable
private fun ValueFields(values: MutableMap<Int, String>, fields: List<Pair<Int, Int>> = EDITABLE) = fields.forEach { (label, n) ->
    NumberField(values[n].orEmpty(), { values[n] = it }, stringResource(label), unit = if (n == Nutrient.KCAL) "kcal" else "g", optional = n != Nutrient.KCAL)
}

@Composable
private fun NameField(name: String, onChange: (String) -> Unit, optional: Boolean = false) = OutlinedTextField(
    name, onChange, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true, shape = MaterialTheme.shapes.medium,
    supportingText = if (optional) { { Text(stringResource(R.string.optional)) } } else null,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
)

@Composable
fun FoodEditor(vm: HappenViewModel, food: Food?, barcode: String?, pick: Boolean, onBack: () -> Unit, onSaved: (Food) -> Unit, onDeleted: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(food?.nameDe.orEmpty()) }
    var liquid by rememberSaveable { mutableStateOf(food?.liquid ?: false) }
    var inUse by remember { mutableStateOf(false) }
    val values = rememberValues(food?.per100)
    var saving by remember { mutableStateOf(false) }
    SubScreen(stringResource(if (food == null) R.string.create_food else R.string.edit_food), onBack, action = {
        MainButton(stringResource(R.string.save), !saving && name.isNotBlank() && valid(values)) {
            saving = true
            val edited = (food ?: Food(source = Source.OWN, externalId = barcode, nameDe = "", nameEn = "", per100 = Amounts.of(emptyMap())))
                .copy(nameDe = name.trim(), nameEn = name.trim(), liquid = liquid, per100 = Amounts.of(known(values)))
            vm.launch { onSaved(if (edited.id == 0L) vm.repo.keep(edited) else edited.also { vm.repo.dao.update(it) }) }
        }
    }) {
        NameField(name, { name = it })
        Muted(stringResource(R.string.blank_unknown), Modifier.padding(horizontal = 6.dp))
        SwitchRow(stringResource(R.string.liquid), liquid) { liquid = it }
        Heading(stringResource(R.string.per_100, if (liquid) "ml" else "g"), Modifier.padding(start = 6.dp))
        ValueFields(values)
        if (food != null) {
            if (inUse) Text(stringResource(R.string.food_in_meal), color = MaterialTheme.colorScheme.error)
            DeleteButton(food.name()) {
                vm.launch {
                    val inDraft = pick && vm.draft.value?.items.orEmpty().any { it.first.id == food.id }
                    if (inDraft || vm.repo.dao.mealsUsing(food.id) > 0) inUse = true else { vm.repo.dao.delete(food); onDeleted() }
                }
            }
        }
    }
}

@Composable
fun QuickAddScreen(vm: HappenViewModel, entry: Entry?, onBack: () -> Unit, onDone: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(entry?.nameDe.orEmpty()) }
    val values = rememberValues(entry?.nutrients)
    val fields = EDITABLE.filter { it.second in listOf(Nutrient.KCAL, Nutrient.PROTEIN, Nutrient.CARBS, Nutrient.FAT) }
    SubScreen(stringResource(R.string.quick_add), onBack, action = {
        MainButton(if (entry != null) stringResource(R.string.save) else stringResource(R.string.log, kcal(parseNumber(values[Nutrient.KCAL].orEmpty()) ?: 0f)), valid(values)) {
            val slot = vm.slot.value
            vm.launch {
                if (entry == null) vm.repo.quickAdd(name.trim(), known(values), Place(vm.day.value, slot))
                else vm.repo.dao.save(entry.copy(nameDe = name.trim(), nameEn = name.trim(), slot = slot, nutrients = Amounts.of(known(values))))
            }
            onDone()
        }
    }) {
        if (entry == null) Muted(stringResource(R.string.quick_add_hint), Modifier.padding(horizontal = 6.dp))
        ValueFields(values, fields)
        NameField(name, { name = it }, optional = true)
        SlotChoice(vm)
        if (entry != null) DeleteEntry(vm, entry, onDone)
    }
}

@Composable
private fun DeleteEntry(vm: HappenViewModel, entry: Entry, onDone: () -> Unit) =
    DeleteButton(entry.name()) { vm.launch { vm.repo.dao.delete(entry) }; onDone() }

@Composable
fun EntryScreen(vm: HappenViewModel, entry: Entry, onBack: () -> Unit) {
    if (entry.kind == EntryKind.QUICK_ADD || entry.amount == null) return QuickAddScreen(vm, entry, onBack, onBack)
    val start = editable(entry.amount)
    var text by rememberSaveable { mutableStateOf(start) }
    val amount = if (text == start) entry.amount else parseNumber(text) ?: 0f
    val scaled = entry.nutrients.scaled(amount / entry.amount)
    SubScreen(entry.name(), onBack, action = {
        MainButton(stringResource(R.string.save), amount > 0) {
            val slot = vm.slot.value
            vm.launch { vm.repo.dao.save(entry.copy(amount = amount, nutrients = scaled, slot = slot)) }
            onBack()
        }
    }) {
        Card { NumberField(text, { text = it }, stringResource(R.string.amount), unit = if (entry.unit == "servings") stringResource(R.string.servings_unit) else entry.unit) }
        SlotChoice(vm)
        NutrientSummary(vm, scaled)
        DeleteEntry(vm, entry, onBack)
    }
}

@Composable
fun MealsScreen(vm: HappenViewModel, onBack: () -> Unit, onLog: (Long) -> Unit, onNew: () -> Unit) {
    val meals by vm.meals.collectAsState()
    SubScreen(stringResource(R.string.saved_meals), onBack, action = { MainButton(stringResource(R.string.new_meal), onClick = onNew) }) {
        if (meals.isEmpty()) Muted(stringResource(R.string.meals_empty), Modifier.padding(horizontal = 6.dp))
        meals.forEach { m ->
            Surface({ onLog(m.meal.id) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.padding(18.dp, 14.dp)) {
                    Heading(m.meal.name)
                    val names = m.items.map { it.food.name() }
                    Muted(names.joinToString())
                }
            }
        }
    }
}

@Composable
fun MealEditor(vm: HappenViewModel, draft: MealDraft, onBack: () -> Unit, onAddIngredient: () -> Unit, onSaved: () -> Unit) {
    var servings by rememberSaveable { mutableStateOf<String?>(null) }
    var weight by rememberSaveable { mutableStateOf<String?>(null) }
    val servingsText = servings ?: editable(draft.meal.servings)
    val weightText = weight ?: editable(draft.meal.cookedWeight)
    val ok = draft.meal.name.isNotBlank() && draft.items.isNotEmpty() && (parseNumber(servingsText) ?: 0f) > 0 && (weightText.isBlank() || (parseNumber(weightText) ?: 0f) > 0)
    var saving by remember { mutableStateOf(false) }
    SubScreen(stringResource(if (draft.meal.id == 0L) R.string.new_meal else R.string.edit_meal), onBack, action = {
        MainButton(stringResource(R.string.save), ok && !saving) {
            saving = true
            val meal = draft.meal.copy(name = draft.meal.name.trim(), servings = parseNumber(servingsText)!!, cookedWeight = parseNumber(weightText))
            vm.launch { vm.repo.saveMeal(meal, draft.items); onSaved() }
        }
    }) {
        NameField(draft.meal.name, { name -> vm.draft.value = draft.copy(meal = draft.meal.copy(name = name)) })
        NumberField(servingsText, { servings = it }, stringResource(R.string.servings))
        NumberField(weightText, { weight = it }, stringResource(R.string.cooked_weight), unit = "g")
        Muted(stringResource(R.string.cooked_weight_hint), Modifier.padding(horizontal = 6.dp))
        Card {
            Heading(stringResource(R.string.ingredients))
            draft.items.forEachIndexed { i, (food, amount) ->
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(food.name(), Modifier.weight(1f))
                    Text("${num(amount)} ${if (food.liquid) "ml" else "g"}", Modifier.padding(start = 8.dp))
                    IconButton({ vm.draft.value = draft.copy(items = draft.items.filterIndexed { j, _ -> j != i }) }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.remove, food.name()))
                    }
                }
            }
            TextButton(onAddIngredient, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.add_ingredient)) }
        }
        if (draft.meal.id != 0L) DeleteButton(draft.meal.name) { vm.launch { vm.repo.dao.delete(draft.meal); onSaved() } }
    }
}

@Composable
fun LogMealScreen(vm: HappenViewModel, meal: MealWithItems, onBack: () -> Unit, onEdit: () -> Unit, onDone: () -> Unit) {
    val cooked = meal.meal.cookedWeight
    var byWeight by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("1") }
    val amounts = rememberTexts(meal.items.associate { it.item.id to editable(it.item.amount) })
    val amount = parseNumber(text) ?: 0f
    val share = meal.meal.share(amount, byWeight)
    val parsed = amounts.mapValues { parseNumber(it.value) }
    val total = combine(meal.items.map { it.food.per100.scaled((parsed[it.item.id] ?: 0f) / 100f) }).scaled(share)
    SubScreen(meal.meal.name, onBack, action = {
        MainButton(stringResource(R.string.log, energyText(listOf(total))), amount > 0 && parsed.values.all { it != null }) {
            val place = Place(vm.day.value, vm.slot.value)
            vm.launch { vm.repo.logMeal(meal, parsed.mapValues { it.value!! }, share, amount, if (byWeight) "g" else "servings", place) }
            onDone()
        }
    }) {
        Card {
            if (cooked != null) Choices(listOf(false, true), byWeight, { stringResource(if (it) R.string.by_weight else R.string.by_servings) }) { w ->
                byWeight = w; text = if (w) "" else "1"
            }
            NumberField(text, { text = it }, stringResource(R.string.amount), unit = if (byWeight) "g" else if (meal.meal.servings == 1f) stringResource(R.string.serving_unit) else stringResource(R.string.serving_of, num(meal.meal.servings)))
        }
        SlotChoice(vm)
        Card {
            Heading(stringResource(R.string.adjust_this_time))
            Spacer(Modifier.height(8.dp))
            meal.items.forEach { i ->
                val name = i.food.name()
                Text(name, Modifier.padding(top = 8.dp)) // a long name does not fit into the field's label
                NumberField(
                    amounts[i.item.id].orEmpty(), { amounts[i.item.id] = it }, stringResource(R.string.amount),
                    Modifier.semantics { contentDescription = name }, unit = if (i.food.liquid) "ml" else "g",
                )
            }
        }
        NutrientSummary(vm, total)
        TextButton(onEdit) { Text(stringResource(R.string.edit)) }
    }
}
