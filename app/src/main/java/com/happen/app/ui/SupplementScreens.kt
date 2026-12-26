package com.happen.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.domain.*
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.format.TextStyle

@Composable
fun Substance.label() = stringResource(
    when (this) {
        Substance.VITAMIN_A -> R.string.s_vitamin_a
        Substance.BETA_CAROTENE -> R.string.s_beta_carotene
        Substance.VITAMIN_B1 -> R.string.s_vitamin_b1
        Substance.VITAMIN_B2 -> R.string.s_vitamin_b2
        Substance.NICOTINAMIDE -> R.string.s_nicotinamide
        Substance.NICOTINIC_ACID -> R.string.s_nicotinic_acid
        Substance.PANTOTHENIC_ACID -> R.string.s_pantothenic_acid
        Substance.VITAMIN_B6 -> R.string.s_vitamin_b6
        Substance.BIOTIN -> R.string.s_biotin
        Substance.FOLIC_ACID -> R.string.s_folic_acid
        Substance.VITAMIN_B12 -> R.string.s_vitamin_b12
        Substance.VITAMIN_C -> R.string.s_vitamin_c
        Substance.VITAMIN_D3 -> R.string.s_vitamin_d3
        Substance.VITAMIN_D2 -> R.string.s_vitamin_d2
        Substance.VITAMIN_E -> R.string.s_vitamin_e
        Substance.VITAMIN_E_SYNTHETIC -> R.string.s_vitamin_e_synthetic
        Substance.VITAMIN_K1 -> R.string.s_vitamin_k1
        Substance.VITAMIN_K2 -> R.string.s_vitamin_k2
        Substance.CALCIUM -> R.string.s_calcium
        Substance.CHLORIDE -> R.string.s_chloride
        Substance.CHROMIUM -> R.string.s_chromium
        Substance.COPPER -> R.string.s_copper
        Substance.FLUORIDE -> R.string.s_fluoride
        Substance.IODINE -> R.string.s_iodine
        Substance.IRON -> R.string.s_iron
        Substance.MAGNESIUM -> R.string.s_magnesium
        Substance.MANGANESE -> R.string.s_manganese
        Substance.MOLYBDENUM -> R.string.s_molybdenum
        Substance.PHOSPHORUS -> R.string.s_phosphorus
        Substance.POTASSIUM -> R.string.s_potassium
        Substance.SODIUM -> R.string.s_sodium
        Substance.ZINC -> R.string.s_zinc
        Substance.EPA -> R.string.s_epa
        Substance.DHA -> R.string.s_dha
        Substance.ALA -> R.string.s_ala
        Substance.FIBRE -> R.string.s_fibre
        Substance.SELENIUM -> R.string.s_selenium
        Substance.BORON -> R.string.s_boron
    },
)

@Composable
fun StatedAmount.label() = substance?.label() ?: name

@Composable
fun LabelUnit.label() = when (this) {
    LabelUnit.IU -> stringResource(R.string.unit_iu)
    LabelUnit.BILLION -> stringResource(R.string.unit_billion)
    else -> symbol
}

private val DoseUnit.words get() = when (this) {
    DoseUnit.CAPSULE -> R.plurals.capsules
    DoseUnit.TABLET -> R.plurals.tablets
    DoseUnit.DROP -> R.plurals.drops
    DoseUnit.ML -> R.plurals.millilitres
    DoseUnit.GRAM -> R.plurals.grams
    DoseUnit.SCOOP -> R.plurals.scoops
    DoseUnit.SACHET -> R.plurals.sachets
    DoseUnit.PIECE -> R.plurals.pieces
}

/** The unit alone, in the form that goes with [amount]. Half a capsule counts as several, as "0.5 capsules" does. */
@Composable
private fun DoseUnit.label(amount: Float) = pluralStringResource(words, if (amount == 1f) 1 else amount.toInt().coerceAtLeast(2))

@Composable
private fun doseText(amount: Float, unit: DoseUnit) = "${num(amount)} ${unit.label(amount)}"

@Composable
private fun scheduleText(weekdays: Int): String = when (weekdays) {
    Supplement.EVERY_DAY -> stringResource(R.string.every_day)
    0 -> stringResource(R.string.when_needed)
    else -> locale().let { l -> DayOfWeek.entries.filter { weekdays shr it.ordinal and 1 == 1 }.joinToString { it.getDisplayName(TextStyle.SHORT, l) } }
}

/** What is due on this Day. One tap marks a Dose as taken, another takes it back. */
@Composable
fun SupplementCard(vm: HappenViewModel, onAll: () -> Unit) {
    val rows by vm.supplementRows.collectAsState()
    val all by vm.supplements.collectAsState()
    var editing by remember { mutableStateOf<SupplementEntry?>(null) }
    var removing by remember { mutableStateOf<SupplementEntry?>(null) }
    Card {
        Heading(stringResource(R.string.supplements))
        if (all.isEmpty() && rows.isEmpty()) Muted(stringResource(R.string.supplements_hint), Modifier.padding(vertical = 6.dp))
        rows.forEach { row ->
            val last = row.taken.lastOrNull()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 52.dp).toggleable(last != null, role = Role.Checkbox) {
                        // a deleted Supplement could not be ticked again
                        if (last == null) row.supplement?.let(vm::take) else if (row.supplement == null) removing = last else vm.launch { vm.repo.dao.delete(last) }
                    },
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Checkbox(last != null, null)
                    Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                        Text(row.name)
                        Muted(if (last != null) doseText(row.taken.map { it.dose }.sum(), last.unit) else row.supplement?.let { doseText(it.dose, it.unit) }.orEmpty())
                    }
                }
                if (last != null) IconButton({ editing = last }) { Icon(Icons.Rounded.Edit, stringResource(R.string.change_dose, row.name)) }
            }
        }
        TextButton(onAll, contentPadding = PaddingValues(0.dp)) { Text(stringResource(if (all.isEmpty()) R.string.add_supplement else R.string.all_supplements)) }
    }
    editing?.let { e ->
        val start = editable(e.dose)
        var text by rememberSaveable(e.id) { mutableStateOf(start) }
        val dose = parseNumber(text) ?: 0f
        AlertDialog({ editing = null }, title = { Text(e.name) }, text = { NumberField(text, { text = it }, stringResource(R.string.amount_taken), unit = e.unit.label(dose)) }, confirmButton = {
            TextButton({ editing = null; vm.launch { vm.repo.changeDose(e, dose) } }, enabled = dose > 0) { Text(stringResource(R.string.save)) }
        }, dismissButton = { TextButton({ editing = null }) { Text(stringResource(R.string.cancel)) } })
    }
    removing?.let { e -> DeleteDialog(e.name, { removing = null }) { vm.launch { vm.repo.dao.delete(e) } } }
}

@Composable
fun SupplementsScreen(vm: HappenViewModel, onBack: () -> Unit, onEdit: (Long) -> Unit) {
    val all by vm.supplements.collectAsState()
    val day by vm.day.collectAsState()
    SubScreen(stringResource(R.string.supplements), onBack, action = { MainButton(stringResource(R.string.add_supplement)) { onEdit(0) } }) {
        if (all.isEmpty()) Muted(stringResource(R.string.supplements_hint), Modifier.padding(horizontal = 6.dp))
        else if (day != today()) Text(stringResource(R.string.adds_to, dayLabel(day)), Modifier.padding(horizontal = 6.dp), fontWeight = FontWeight.Bold)
        all.forEach { s ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = stringResource(R.string.edit)) { onEdit(s.id) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(s.name, fontWeight = FontWeight.Bold)
                            Muted("${doseText(s.dose, s.unit)} · ${scheduleText(s.weekdays)}")
                        }
                    }
                    OutlinedButton(dropUnlessResumed { vm.take(s); onBack() }) { Text(stringResource(R.string.take)) }
                }
            }
        }
        Muted(stringResource(R.string.supplements_not), Modifier.padding(horizontal = 6.dp))
    }
}

/** One stated amount while it is being typed. */
private data class AmountDraft(val substance: Substance?, val name: String, val text: String, val unit: LabelUnit)

private val draftSaver = listSaver<List<AmountDraft>, String>(
    { list -> list.map { Json.encodeToString(listOf(it.substance?.name.orEmpty(), it.name, it.text, it.unit.name)) } },
    { saved -> saved.map { Json.decodeFromString<List<String>>(it).let { (s, n, t, u) -> AmountDraft(Substance.entries.find { x -> x.name == s }, n, t, LabelUnit.valueOf(u)) } } },
)

@Composable
fun SupplementEditor(vm: HappenViewModel, supplement: Supplement?, onBack: () -> Unit, onSettings: () -> Unit, onDone: () -> Unit) {
    val locale = locale()
    fun text(value: Float) = java.text.NumberFormat.getNumberInstance(locale).apply { isGroupingUsed = false; maximumFractionDigits = 4 }.format(value)
    fun drafts(s: Supplement?) = s?.amounts.orEmpty().map { AmountDraft(it.substance, it.name, text(it.amount), it.unit) }
    var name by rememberSaveable { mutableStateOf(supplement?.name.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(supplement?.unit ?: DoseUnit.CAPSULE) }
    var per by rememberSaveable { mutableStateOf(text(supplement?.per ?: 1f)) }
    var dose by rememberSaveable { mutableStateOf(text(supplement?.dose ?: 1f)) }
    var weekdays by rememberSaveable { mutableIntStateOf(supplement?.weekdays ?: Supplement.EVERY_DAY) }
    var certainDays by rememberSaveable { mutableStateOf(weekdays != 0 && weekdays != Supplement.EVERY_DAY) }
    var amounts by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(drafts(supplement)) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var fromLabel by rememberSaveable { mutableStateOf(false) }

    val read by vm.readLabel.collectAsState()
    LaunchedEffect(read) {
        read?.let { r ->
            if (r.name.isNotBlank()) name = r.name
            unit = r.unit; per = text(r.per); dose = text(r.dose); amounts = drafts(r); fromLabel = true
            vm.readLabel.value = null
        }
    }

    val perValue = parseNumber(per) ?: 0f
    val doseValue = parseNumber(dose) ?: 0f
    val stated = amounts.map { a -> parseNumber(a.text)?.takeIf { it > 0 }?.let { StatedAmount(a.substance, a.name, it, a.unit) } }
    val ok = name.isNotBlank() && perValue > 0 && doseValue > 0 && stated.isNotEmpty() && stated.none { it == null } && !(certainDays && weekdays == 0)

    SubScreen(stringResource(if (supplement == null) R.string.add_supplement else R.string.edit_supplement), onBack, action = {
        MainButton(stringResource(R.string.save), ok && !saving) {
            saving = true
            val edited = Supplement(supplement?.id ?: 0, name.trim(), unit, doseValue, perValue, stated.filterNotNull(), weekdays)
            vm.launch { vm.repo.dao.save(edited); onDone() }
        }
    }) {
        if (supplement == null) Muted(stringResource(R.string.supplements_not), Modifier.padding(horizontal = 6.dp))
        LabelReader(vm, onSettings)
        if (fromLabel) Outcome(stringResource(R.string.check_label), Modifier.padding(horizontal = 6.dp), fontWeight = FontWeight.Bold)
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true, shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Card {
            Heading(stringResource(R.string.dose_unit))
            Choices(DoseUnit.entries, unit, { it.label(1f) }) { unit = it }
            NumberField(dose, { dose = it }, stringResource(R.string.usual_dose), unit = unit.label(doseValue))
            Heading(stringResource(R.string.schedule), Modifier.padding(top = 8.dp))
            Choices(listOf(0, 1, 2), if (certainDays) 1 else if (weekdays == 0) 2 else 0, {
                stringResource(when (it) { 0 -> R.string.every_day; 1 -> R.string.certain_days; else -> R.string.when_needed })
            }) {
                certainDays = it == 1
                weekdays = if (it == 0) Supplement.EVERY_DAY else 0
            }
            if (certainDays) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DayOfWeek.entries.forEach { d ->
                    val bit = 1 shl d.ordinal
                    FilterChip(weekdays and bit != 0, { weekdays = weekdays xor bit }, { Text(d.getDisplayName(TextStyle.SHORT, locale)) },
                        leadingIcon = if (weekdays and bit != 0) { { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) } } else null)
                }
            }
        }
        Card {
            Heading(stringResource(R.string.on_the_label))
            NumberField(per, { per = it }, stringResource(R.string.stated_for), unit = unit.label(perValue))
            Muted(stringResource(R.string.elemental_hint))
        }
        if (amounts.isNotEmpty()) Card {
            amounts.forEachIndexed { i, a ->
                fun change(to: AmountDraft) { amounts = amounts.mapIndexed { j, x -> if (j == i) to else x } }
                val label = a.substance?.label() ?: a.name
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Heading(label, Modifier.weight(1f))
                    IconButton({ amounts = amounts.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove, label)) }
                }
                Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    NumberField(a.text, { change(a.copy(text = it)) }, stringResource(R.string.amount), Modifier.weight(1f).semantics { contentDescription = label })
                    UnitChoice(a.substance?.units ?: LabelUnit.entries, a.unit) { change(a.copy(unit = it)) }
                }
            }
        }
        OutlinedButton({ picking = true }) { Text(stringResource(R.string.add_substance)) }
        if (stated.isEmpty() || stated.any { it == null }) Muted(stringResource(R.string.supplement_needs), Modifier.padding(horizontal = 6.dp))
        if (supplement != null) DeleteButton(supplement.name) { vm.launch { vm.repo.dao.delete(supplement); onDone() } }
    }
    if (picking) SubstancePicker({ picking = false }) { substance, custom ->
        picking = false
        amounts = amounts + AmountDraft(substance, custom, "", substance?.usual ?: LabelUnit.MG)
    }
}

/** One button instead of a row of choices, so that a label with twenty substances stays easy to compare. */
@Composable
private fun UnitChoice(units: List<LabelUnit>, unit: LabelUnit, onChoose: (LabelUnit) -> Unit) = Box(Modifier.padding(top = 8.dp)) { // level with the field, whose label sticks out above
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, contentPadding = PaddingValues(start = 16.dp, end = 8.dp)) {
        Text(unit.label()); Icon(Icons.Rounded.ArrowDropDown, stringResource(R.string.change_unit))
    }
    DropdownMenu(open, { open = false }) {
        units.forEach { u -> DropdownMenuItem({ Text(u.label()) }, { open = false; onChoose(u) }) }
    }
}

@Composable
private fun SubstancePicker(onDismiss: () -> Unit, onPick: (Substance?, String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val locale = locale()
    val all = Substance.entries.map { it to it.label() }
    val shown = remember(text, all) {
        val typed = fold(text.trim())
        all.filter { typed in fold(it.second) }.sortedWith(compareBy(java.text.Collator.getInstance(locale)) { it.second })
    }
    AlertDialog(onDismiss, title = { Text(stringResource(R.string.add_substance)) }, text = {
        Column {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.substance_name)) }, singleLine = true, shape = MaterialTheme.shapes.medium)
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(shown, key = { it.first }) { (s, label) ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(s, "") }, Alignment.CenterStart) { Text(label) }
                }
                if (text.isNotBlank() && all.none { fold(it.second) == fold(text.trim()) }) item {
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onPick(null, text.trim()) }, Alignment.CenterStart) {
                        Text(stringResource(R.string.use_name, text.trim()), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } })
}

/** Fills the form from a photo of the label. Works only with the person's own AI access. */
@Composable
private fun LabelReader(vm: HappenViewModel, onSettings: () -> Unit) = Card {
    val settings = vm.settings.collectAsState().value ?: return@Card
    val withKey by vm.providersWithKey.collectAsState()
    val provider = if (settings.provider in withKey) settings.provider else withKey.firstOrNull()
    Heading(stringResource(R.string.read_label))
    if (provider == null) {
        Muted(stringResource(R.string.read_label_no_key), Modifier.padding(vertical = 6.dp))
        OutlinedButton(onSettings) { Text(stringResource(R.string.open_settings)) }
        return@Card
    }
    val input = rememberPhotoInput(vm, LABEL_PHOTOS, LABEL_EDGE)
    val busy by vm.estimating.collectAsState()
    val message by vm.estimateMessage.collectAsState()
    Muted(stringResource(R.string.label_photos_hint, LABEL_PHOTOS), Modifier.padding(vertical = 6.dp))
    PhotoStrip(input)
    val photos = input.photos
    if (photos.isNotEmpty()) {
        Button({ vm.requestLabel(provider) { photos.map { it.toJpegBase64() } } }, Modifier.padding(top = 8.dp), enabled = !busy && !input.loading) {
            Text(stringResource(if (busy) R.string.reading_label else R.string.read_label_now))
        }
    }
    BusyBar(busy, stringResource(R.string.reading_label))
    message?.let { Outcome(stringResource(it)) }
    Muted(stringResource(R.string.label_sent_to, provider.label()), Modifier.padding(top = 6.dp))
}
