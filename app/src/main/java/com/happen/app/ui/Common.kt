package com.happen.app.ui

import android.animation.ValueAnimator
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.domain.Amounts
import com.happen.app.domain.Nutrient
import com.happen.app.domain.total
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

@Composable
fun locale(): Locale = LocalConfiguration.current.locales[0]

@Composable
fun isGerman() = locale().language == "de"

@Composable
fun isRomanian() = locale().language == "ro"

/** Foods without a Romanian name show the English one. */
@Composable
fun Food.name() = if (isGerman()) nameDe else if (isRomanian()) nameRo.ifBlank { nameEn } else nameEn

@Composable
fun Food.otherName() = (if (isGerman()) nameEn else nameDe).takeIf { it != name() }

@Composable
fun Entry.name() = (if (isGerman()) nameDe else if (isRomanian()) nameRo.ifBlank { nameEn } else nameEn).ifBlank { stringResource(R.string.quick_add) }

/** The usual names for the best-known nutrients, the exact BLS names for the rest. */
@Composable
fun NutrientInfo.name(): String {
    val short = when (position) {
        Nutrient.KCAL -> R.string.energy
        Nutrient.PROTEIN -> R.string.protein
        Nutrient.CARBS -> R.string.carbs
        Nutrient.SUGAR -> R.string.sugar
        Nutrient.FAT -> R.string.fat
        Nutrient.SATURATED -> R.string.saturated
        Nutrient.FIBRE -> R.string.fibre
        Nutrient.SALT -> R.string.salt
        else -> null
    }
    return if (short != null) stringResource(short) else if (isGerman()) nameDe else if (isRomanian()) nameRo.ifBlank { nameEn } else nameEn
}

@Composable
fun MealSlot.label() = stringResource(
    when (this) {
        MealSlot.BREAKFAST -> R.string.breakfast
        MealSlot.LUNCH -> R.string.lunch
        MealSlot.DINNER -> R.string.dinner
        MealSlot.SNACKS -> R.string.snacks
    },
)

fun formatNumber(value: Float, locale: Locale, decimals: Int = if (value >= 100) 0 else if (value >= 10) 1 else 2): String =
    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = decimals; roundingMode = RoundingMode.HALF_UP }.format(value)

@Composable
fun kcal(value: Float) = formatNumber(value, locale(), 0)

@Composable
fun num(value: Float) = formatNumber(value, locale())

/** More than anybody can mean. Without it, multiplying could reach infinity, which no backup can hold. */
private const val MOST = 10_000_000f

/** Accepts both decimal comma and decimal point. */
fun parseNumber(text: String): Float? = text.trim().replace(',', '.').toFloatOrNull()?.takeIf { it in 0f..MOST }

/** A plain number for a text field, without grouping. */
@Composable
fun editable(value: Float?): String = value?.let {
    NumberFormat.getNumberInstance(locale()).apply { isGroupingUsed = false; maximumFractionDigits = 2 }.format(it)
}.orEmpty()

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth(),
) { Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), content = content) }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

/** An outcome that appears later. Screen readers say it without being asked. */
@Composable
fun Outcome(text: String, modifier: Modifier = Modifier, fontWeight: FontWeight? = null) =
    Text(text, modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = fontWeight)

@Composable
fun NumberField(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, unit: String? = null, optional: Boolean = false,
    range: IntRange? = null,
) {
    val number = parseNumber(value)
    val outside = number != null && range != null && (number < range.first || number > range.last)
    val hint = if (outside) stringResource(R.string.valid_range, range.first.toString(), range.last.toString()) else if (optional) stringResource(R.string.optional) else null
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth().padding(vertical = 4.dp), label = { Text(label) }, singleLine = true,
        suffix = unit?.let { { Text(it, Modifier.widthIn(max = 160.dp), maxLines = 2, overflow = TextOverflow.Ellipsis) } }, isError = value.isNotBlank() && (number == null || outside),
        // A range always keeps its line: typing 74 passes through 7, and nothing should jump on the way
        supportingText = if (hint == null && range == null) null else { { Text(hint.orEmpty()) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = MaterialTheme.shapes.medium,
    )
}

/** Ignores taps once the screen is closing, so a double tap cannot log twice. */
@Composable
fun MainButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(dropUnlessResumed { onClick() }, modifier.fillMaxWidth().heightIn(min = 54.dp), enabled) { Text(text, style = MaterialTheme.typography.titleMedium) }

@Composable
fun <T> Choices(options: List<T>, selected: T, label: @Composable (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) =
    FlowRow(modifier.selectableGroup(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(2.dp)) {
        options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }, Modifier.semantics { role = Role.RadioButton }) }
    }

/** Always takes up its place, so nothing moves when work starts or ends. */
@Composable
fun BusyBar(busy: Boolean, label: String) = Box(Modifier.fillMaxWidth().height(4.dp)) {
    val bar = Modifier.fillMaxWidth().semantics { contentDescription = label }
    // with Android's animations off, the moving bar would stay empty
    if (busy) if (ValueAnimator.areAnimatorsEnabled()) LinearProgressIndicator(bar) else LinearProgressIndicator({ 1f }, bar)
}

/** Opens when [value] appears. When it goes, the last content closes, so what is below glides instead of jumping. */
@Composable
fun <T : Any> Reveal(value: T?, content: @Composable (T) -> Unit) = AnimatedContent(
    value, Modifier.fillMaxWidth(), contentKey = { it != null }, label = "reveal",
    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) using SizeTransform { _, _ -> tween(240) } },
) { shown -> Box(Modifier.fillMaxWidth()) { shown?.let { content(it) } } }

/** Asks before deleting. */
@Composable
fun DeleteDialog(what: String, onDismiss: () -> Unit, onDelete: () -> Unit) = AlertDialog(
    onDismiss, title = { Text(stringResource(R.string.delete_question)) }, text = { Text(what) },
    confirmButton = { TextButton({ onDismiss(); onDelete() }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)

@Composable
fun DeleteButton(what: String, label: String = stringResource(R.string.delete), onDelete: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    TextButton({ asking = true }) { Text(label, color = MaterialTheme.colorScheme.error) }
    if (asking) DeleteDialog(what, { asking = false }, onDelete)
}

/** The whole row switches, and screen readers read label and switch as one. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) { Text(label, Modifier.weight(1f)); Switch(checked, null) }

/** Energy as text: "?" if unknown, "≥" if part of it is unknown. */
@Composable
fun energyText(parts: List<Amounts>): String {
    val t = total(parts, Nutrient.KCAL)
    if (t.foods == 0) return kcal(0f)
    return (if (t.unknownFoods > 0) "≥ " else "") + kcal(t.known ?: return "?")
}

/** A sub-screen with a back button, scrolling content and an optional fixed action at the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(title: String, onBack: () -> Unit, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Scaffold(
    topBar = {
        val height = TopAppBarDefaults.TopAppBarExpandedHeight * LocalDensity.current.fontScale.coerceAtLeast(1f)
        TopAppBar({ Text(title, Modifier.semantics { heading() }, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) }, expandedHeight = height, navigationIcon = {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
        })
    },
    bottomBar = { if (action != null) Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(16.dp, 8.dp)) { action() } },
) { padding ->
    Column(
        Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        Arrangement.spacedBy(10.dp), Alignment.Start, content,
    )
}
