package com.happen.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.dropUnlessResumed
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.LocalDate
import kotlin.math.roundToInt
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val DAY_MS = 86_400_000L

fun Provider.label() = when (this) { Provider.CLAUDE -> "Claude"; Provider.OPENAI -> "OpenAI"; Provider.GEMINI -> "Gemini" }

@Composable
fun SettingsScreen(vm: HappenViewModel, onBack: () -> Unit, onGoal: () -> Unit) {
    val s = vm.settings.collectAsState().value ?: return
    val context = LocalContext.current
    val links = LocalUriHandler.current
    var message by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<Backup?>(null) }

    suspend fun fileWork(event: String, done: Int, work: suspend () -> Unit) {
        message = try {
            withContext(Dispatchers.IO) { work() }; done
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // file providers can throw almost anything
            ErrorLog.add(event, e)
            R.string.file_failed
        }
    }
    fun write(event: String, uri: Uri?, work: suspend (OutputStream) -> Unit) {
        if (uri == null) return
        vm.launch {
            fileWork(event, R.string.saved_ok) {
                (context.contentResolver.openOutputStream(uri, "wt") ?: error("No stream")).use { work(it) }
            }
        }
    }
    val saveBackup = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri -> write("backup.export", uri) { vm.repo.db.export(s).encodeTo(it) } }
    val saveCsv = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
        write("csv.export", uri) { out ->
            val text = out.bufferedWriter()
            text.append('\uFEFF') // makes Excel read umlauts correctly
            writeCsv(text, vm.repo.dao.allEntries(), vm.repo.bls.nutrients(), vm.repo.dao.allSupplementEntries())
            text.flush()
        }
    }
    val openBackup = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) vm.launch {
            fileWork("backup.open", R.string.not_a_backup) {
                pending = (context.contentResolver.openInputStream(uri) ?: error("No stream")).use { Backup.decode(it) }
            }
            if (pending != null) message = null
        }
    }

    SubScreen(stringResource(R.string.settings), onBack) {
        Card {
            Heading(stringResource(R.string.profile_goal))
            Muted(stringResource(R.string.profile_hint), Modifier.padding(vertical = 6.dp))
            OutlinedButton(onGoal) { Text(stringResource(R.string.edit)) }
        }
        Card {
            Heading(stringResource(R.string.colour))
            val dark = isSystemInDarkTheme()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Accent.entries.forEach { a ->
                    FilterChip(s.accent == a.name, { vm.update { it.copy(accent = a.name) } }, { Text(stringResource(a.label)) }, leadingIcon = {
                        Box(Modifier.size(16.dp).background(Color(if (dark) a.dark else a.light), CircleShape))
                    })
                }
            }
        }
        Card {
            Heading(stringResource(R.string.language))
            val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().take(2)
            Choices(listOf("", "de", "en", "ro"), current, { when (it) { "de" -> "Deutsch"; "en" -> "English"; "ro" -> "Română"; else -> stringResource(R.string.language_system) } }) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it))
            }
        }
        AiAccess(vm, s)
        Card {
            Heading(stringResource(R.string.your_data))
            Muted(stringResource(R.string.data_hint), Modifier.padding(vertical = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ saveBackup.launch("sitos-${LocalDate.now()}.json") }) { Text(stringResource(R.string.export_backup)) }
                OutlinedButton({ openBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }) { Text(stringResource(R.string.import_backup)) }
                OutlinedButton({ saveCsv.launch("sitos-${LocalDate.now()}.csv") }) { Text(stringResource(R.string.export_csv)) }
                OutlinedButton({
                    val log = runCatching { ErrorLog.shareIntent(context) }.onFailure { ErrorLog.add("log.share", it) }.getOrNull()
                    if (log == null) message = R.string.no_errors else context.startActivity(log)
                }) { Text(stringResource(R.string.share_errors)) }
            }
            message?.let { Outcome(stringResource(it), Modifier.padding(top = 6.dp)) }
        }
        Card {
            Heading(stringResource(R.string.sources))
            Muted(stringResource(R.string.sources_text), Modifier.padding(vertical = 6.dp))
            FlowRow {
                listOf(
                    "BLS" to "https://doi.org/10.25826/Data20251217-134202-0", "CC BY 4.0" to "https://creativecommons.org/licenses/by/4.0/",
                    "Open Food Facts" to "https://world.openfoodfacts.org", "ODbL" to "https://opendatacommons.org/licenses/odbl/1-0/", "Wikidata" to "https://www.wikidata.org",
                ).forEach { (name, url) -> TextButton({ links.openUri(url) }) { Text(name) } }
            }
            Muted(stringResource(R.string.not_medical))
        }
    }
    pending?.let { b ->
        AlertDialog({ pending = null }, title = { Text(stringResource(R.string.restore_question)) }, text = { Text(stringResource(R.string.restore_text)) }, confirmButton = {
            TextButton({
                pending = null
                vm.launch { fileWork("backup.restore", R.string.restored_ok) {
                    vm.repo.db.restore(b) { vm.repo.store.update { b.settings } }
                    // the diary is back by now, and the next start tries the names again
                    runCatching { vm.repo.addRomanianNames() }.onFailure { ErrorLog.add("names.romanian", it) }
                } }
            }) { Text(stringResource(R.string.restore)) }
        }, dismissButton = { TextButton({ pending = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

private val Provider.keyPage get() = when (this) {
    Provider.CLAUDE -> "https://platform.claude.com/settings/keys"
    Provider.OPENAI -> "https://platform.openai.com/api-keys"
    Provider.GEMINI -> "https://aistudio.google.com/apikey"
}

/** Provider, API key and model. Also shown on the estimate screen while there is no key. */
@Composable
fun AiAccess(vm: HappenViewModel, s: Settings) = Card {
    val withKey by vm.providersWithKey.collectAsState()
    val links = LocalUriHandler.current
    var key by remember(s.provider) { mutableStateOf("") }
    Heading(stringResource(R.string.ai_provider))
    Choices(Provider.entries, s.provider, { it.label() }) { p -> vm.update { it.copy(provider = p) } }
    val saved = s.provider in withKey
    if (saved) Text(stringResource(R.string.key_saved), Modifier.padding(vertical = 4.dp))
    else {
        Text(stringResource(R.string.key_steps), Modifier.padding(vertical = 4.dp))
        OutlinedButton({ links.openUri(s.provider.keyPage) }) { Text(stringResource(R.string.get_key, s.provider.label())) }
    }
    OutlinedTextField(
        key, { key = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.api_key)) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(), shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    )
    Muted(stringResource(R.string.key_hint), Modifier.padding(vertical = 6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ val k = key; vm.launch { vm.repo.store.setApiKey(s.provider, k) }; key = "" }, enabled = key.isNotBlank()) { Text(stringResource(R.string.save)) }
        if (saved) DeleteButton(s.provider.label(), stringResource(R.string.delete_key)) { vm.launch { vm.repo.store.setApiKey(s.provider, null) } }
    }
    if (saved) ModelChoice(vm, s)
}

@Composable
private fun ModelChoice(vm: HappenViewModel, s: Settings) {
    val provider = s.provider
    val current = s.model(provider)
    val list = s.modelLists[provider].orEmpty()
    val scanning by vm.scanning.collectAsState()
    val outcome = vm.scan.collectAsState().value?.takeIf { it.provider == provider }
    var choosing by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.model, current.name), Modifier.padding(top = 10.dp))
    current.endsOn?.let { Muted(stringResource(R.string.model_ends, date(it))) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ vm.scanModels(provider) }, enabled = !scanning) { Text(stringResource(if (scanning) R.string.scanning else R.string.scan_models)) }
        if (list.isNotEmpty()) OutlinedButton({ choosing = true }) { Text(stringResource(R.string.choose_model)) }
    }
    when (outcome) {
        null -> Unit
        is ScanOutcome.Failed -> Outcome(stringResource(outcome.problem.message()))
        is ScanOutcome.Done -> {
            val r = outcome.result
            val lines = listOfNotNull(
                if (outcome.first) stringResource(R.string.models_found, outcome.count) else null,
                r.added.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.models_added, it.joinToString { m -> m.name }) },
                r.removed.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.models_removed, it.joinToString { m -> m.name }) },
                r.replaced?.let { stringResource(R.string.model_replaced, it.name, r.settings.model(provider).name) },
                if (r.chosenIsGone) stringResource(R.string.model_gone_choose, r.settings.model(provider).name) else null,
            )
            Outcome(lines.ifEmpty { listOf(stringResource(R.string.models_same)) }.joinToString("\n"))
        }
    }
    if (choosing) AlertDialog({ choosing = false }, title = { Text(stringResource(R.string.choose_model)) }, text = {
        LazyColumn {
            if (provider != Provider.CLAUDE) item { Muted(stringResource(R.string.models_by_name), Modifier.padding(bottom = 8.dp)) }
            items(list, key = { it.id }) { m ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(m.id == current.id, role = Role.RadioButton) {
                        choosing = false
                        vm.scan.value = null
                        vm.update { it.copy(models = it.models + (provider to m)) }
                    },
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    RadioButton(m.id == current.id, null)
                    Column {
                        Text(m.name)
                        val details = listOfNotNull(m.id.takeIf { it != m.name }, m.endsOn?.let { stringResource(R.string.model_ends, date(it)) })
                        if (details.isNotEmpty()) Muted(details.joinToString(" · "))
                    }
                }
            }
        }
    }, confirmButton = { TextButton({ choosing = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun date(iso: String) = LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale()))

@Composable
private fun UseTarget(target: Int, onUse: () -> Unit) {
    MainButton(stringResource(R.string.use_target, kcal(target.toFloat())), onClick = onUse)
    Muted(stringResource(R.string.use_saves), Modifier.padding(top = 8.dp))
}

/** With [wayBack] the form starts with the plan to return to the Kept Weight. Only the date is left to choose. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalScreen(vm: HappenViewModel, wayBack: Boolean = false, onBack: () -> Unit) {
    val s = vm.settings.collectAsState().value ?: return
    val trend = vm.trend.collectAsState().value ?: return
    val year = LocalDate.now().year
    val storedWeight = weightTrend(trend.weights.map { WeighIn(it.day, it.kg) }).lastOrNull()?.kg
    val birthStart = s.birthYear?.toString().orEmpty()
    val heightStart = editable(s.heightCm)
    val weightStart = editable(storedWeight?.let { Math.round(it * 10) / 10f })
    val paceStart = editable(s.kgPerWeek.takeIf { it > 0 } ?: 0.4f)
    var birth by rememberSaveable { mutableStateOf(birthStart) }
    var height by rememberSaveable { mutableStateOf(heightStart) }
    var weight by rememberSaveable { mutableStateOf(weightStart) }
    var pace by rememberSaveable { mutableStateOf(paceStart) }
    val manualStart = editable(trend.target?.toFloat()) // so its Save can keep the Target and only change the profile
    var manual by rememberSaveable { mutableStateOf(manualStart) }
    var sex by rememberSaveable { mutableStateOf(s.sex) }
    var postmenopausal by rememberSaveable { mutableStateOf(s.postmenopausal) }
    var activity by rememberSaveable { mutableStateOf(s.activity) }
    var training by rememberSaveable { mutableStateOf(s.strengthTraining) }
    var direction by rememberSaveable { mutableStateOf(if (wayBack) Direction.LOSE else s.direction) }
    var byDate by rememberSaveable { mutableStateOf(wayBack || s.goalWeight != null) }
    val goalStart = editable(if (wayBack) s.keptWeight?.let { Math.round(it * 10) / 10f } else s.goalWeight)
    var goalKg by rememberSaveable { mutableStateOf(goalStart) }
    var goalDate by rememberSaveable { mutableStateOf(s.goalDate.takeUnless { wayBack }) }
    var coachingOff by rememberSaveable { mutableStateOf(s.coachingOff) }
    var choosingDate by rememberSaveable { mutableStateOf(false) }

    val birthYear = birth.toIntOrNull()?.takeIf { it in year - 120..year }
    val kg = parseNumber(weight)?.takeIf { it in 20f..400f }
    val edited = s.copy(sex = sex, postmenopausal = postmenopausal, activity = activity, direction = direction, birthYear = birthYear, heightCm = parseNumber(height)?.takeIf { it in 80f..260f }, kgPerWeek = parseNumber(pace) ?: 0f, coachingOff = coachingOff, strengthTraining = training,
        goalWeight = if (byDate) parseNumber(goalKg)?.takeIf { it in 20f..400f } else null, goalDate = if (byDate) goalDate else null)
    val waiting = direction != Direction.MAINTAIN && if (byDate) edited.goal.weight == null else edited.kgPerWeek <= 0
    val profile = edited.profile(kg, year)
    val refusal = profile?.let { checkGoal(it, edited.goal) }
    val maintenance = trend.observed ?: profile?.let(::maintenanceEstimate) ?: 0
    val minor = birthYear != null && year - birthYear < 18

    /** Without a [target] only the profile is saved. */
    fun use(target: Int?) {
        val since = if (edited.goal == s.goal) s.goalSince else today()
        vm.launch {
            vm.repo.store.update { edited.copy(ownTargets = it.ownTargets, accent = it.accent, goalSince = since).keeping(kg) }
            if (kg != null && weight != weightStart) vm.repo.dao.save(Weight(today(), kg))
        }
        if (target != null) vm.setTarget(target)
        onBack()
    }

    SubScreen(stringResource(R.string.profile_goal), onBack) {
        Text(stringResource(R.string.goal_intro), Modifier.padding(horizontal = 6.dp))
        Card {
            Heading(stringResource(R.string.sex)); Muted(stringResource(R.string.sex_hint))
            Choices(Sex.entries, sex, { stringResource(if (it == Sex.MALE) R.string.male else R.string.female) }) { sex = it }
            NumberField(birth, { birth = it }, stringResource(R.string.birth_year), range = year - 120..year)
            NumberField(height, { height = it }, stringResource(R.string.height), range = 80..260)
            NumberField(weight, { weight = it }, stringResource(R.string.weight_kg), range = 20..400)
            if (sex == Sex.FEMALE) SwitchRow(stringResource(R.string.postmenopausal), postmenopausal) { postmenopausal = it }
            SwitchRow(stringResource(R.string.coaching_off_question), coachingOff) { coachingOff = it }
        }
        Card {
            Heading(stringResource(R.string.activity))
            Choices(Activity.entries, activity, {
                stringResource(when (it) {
                    Activity.LOW -> R.string.activity_low; Activity.MODERATE -> R.string.activity_moderate
                    Activity.ACTIVE -> R.string.activity_active; Activity.VERY_ACTIVE -> R.string.activity_very
                })
            }) { activity = it }
            if (!coachingOff) {
                SwitchRow(stringResource(R.string.strength_training), training) { training = it }
                Muted(stringResource(R.string.strength_training_hint))
            }
        }
        if (coachingOff) Card {
            Text(stringResource(R.string.coaching_off_text), Modifier.padding(bottom = 10.dp))
            MainButton(stringResource(R.string.save)) { use(null) }
        } else Card {
            Heading(stringResource(R.string.goal))
            Choices(Direction.entries, direction, {
                stringResource(when (it) { Direction.LOSE -> R.string.lose; Direction.MAINTAIN -> R.string.maintain; Direction.GAIN -> R.string.gain })
            }) { direction = it }
            if (direction != Direction.MAINTAIN) {
                Choices(listOf(false, true), byDate, { stringResource(if (it) R.string.goal_by_date else R.string.goal_by_pace) }) { byDate = it }
                if (byDate) {
                    NumberField(goalKg, { goalKg = it }, stringResource(R.string.goal_weight), unit = "kg", range = 20..400)
                    OutlinedButton({ choosingDate = true }) { Text(goalDate?.let { stringResource(R.string.goal_date, dateText(it)) } ?: stringResource(R.string.choose_goal_date)) }
                } else NumberField(pace, { pace = it }, stringResource(R.string.pace), unit = "kg")
            }
            Spacer(Modifier.height(10.dp))
            when {
                minor || refusal == Refusal.UNDER_18 -> Text(stringResource(R.string.refuse_under18))
                profile == null -> Muted(stringResource(R.string.fill_profile))
                refusal == Refusal.UNDERWEIGHT -> Text(stringResource(R.string.refuse_underweight))
                waiting -> Muted(stringResource(if (byDate) R.string.fill_goal else R.string.fill_profile))
                refusal == Refusal.TOO_FAST -> Text(stringResource(R.string.refuse_fast, formatNumber(kotlin.math.floor(fastestPace(profile.weightKg, direction) * 100) / 100, locale(), 2)))
                refusal == Refusal.GOAL_UNDERWEIGHT -> Text(stringResource(R.string.refuse_goal_underweight, formatNumber(kotlin.math.ceil(lowestGoalWeight(profile.heightCm) * 10) / 10, locale(), 1)))
                refusal == Refusal.WRONG_SIDE -> Text(stringResource(if (direction == Direction.LOSE) R.string.goal_not_below else R.string.goal_not_above))
                edited.goal.weight != null -> {
                    val plan = datePlan(profile, edited.goal.weight!!, today(), maintenance)
                    val earliest = plan.earliest
                    if (plan.target != null) UseTarget(plan.target) { use(plan.target) }
                    else if (earliest == null) Text(stringResource(R.string.goal_out_of_reach))
                    else {
                        Text(stringResource(R.string.date_too_soon, dateText(earliest)), Modifier.padding(bottom = 8.dp))
                        OutlinedButton({ goalDate = earliest }) { Text(stringResource(R.string.use_date, dateText(earliest))) }
                    }
                }
                else -> {
                    val target = startingTarget(profile, edited.goal, maintenance)
                    if (target.limited) Text(stringResource(R.string.target_limited), Modifier.padding(bottom = 8.dp))
                    UseTarget(target.kcal) { use(target.kcal) }
                }
            }
            if (trend.observed != null && refusal == null && !waiting) Muted(stringResource(R.string.measured_basis, kcal((trend.observed / 10f).roundToInt() * 10f)), Modifier.padding(top = 8.dp))
        }
        if (!minor) Card {
            Heading(stringResource(if (coachingOff) R.string.manual_target_only else R.string.manual_target))
            val floor = lowestTarget(sex ?: Sex.FEMALE)
            val value = parseNumber(manual)?.toInt()
            NumberField(manual, { manual = it }, stringResource(R.string.calories_per_day), unit = "kcal")
            if (value != null && value < floor) Text(stringResource(R.string.target_too_low, kcal(floor.toFloat())), color = MaterialTheme.colorScheme.error)
            Button(dropUnlessResumed { use(value!!) }, enabled = value != null && value in floor..10000 && (birth.isBlank() || birthYear != null) && (height.isBlank() || edited.heightCm != null) && (weight.isBlank() || kg != null)) { Text(stringResource(R.string.save)) }
        }
    }
    if (choosingDate) {
        val dates = rememberDatePickerState(
            (goalDate ?: (today() + 90)) * DAY_MS,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / DAY_MS > today()
                override fun isSelectableYear(year: Int) = year in LocalDate.now().year..LocalDate.now().year + 5
            },
        )
        DatePickerDialog({ choosingDate = false }, {
            TextButton({ choosingDate = false; goalDate = dates.selectedDateMillis?.div(DAY_MS) }, enabled = dates.selectedDateMillis != null) { Text(stringResource(android.R.string.ok)) }
        }, dismissButton = { TextButton({ choosingDate = false }) { Text(stringResource(R.string.cancel)) } }) { DatePicker(dates) }
    }
}
