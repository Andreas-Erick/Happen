package com.happen.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.common.MlKitException
import com.happen.app.R
import com.happen.app.data.*
import com.happen.app.domain.Nutrient
import kotlinx.coroutines.launch

private val BARCODE = Regex("\\d{8,14}")

/** With [pick], a chosen Food becomes an ingredient instead of an Entry. */
@Composable
fun AddScreen(
    vm: HappenViewModel, pick: Boolean, onBack: () -> Unit, onFood: (Food) -> Unit, onCreate: (barcode: String?) -> Unit,
    onQuickAdd: () -> Unit, onEstimate: () -> Unit, onMeals: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var local by remember { mutableStateOf(vm.local?.takeIf { it.first == query }?.second) } // there at once, or going back loses the place in the list
    var online by remember { mutableStateOf<Lookup<List<Food>>?>(vm.online?.takeIf { it.first == query }?.second) }
    val scope = rememberCoroutineScope() // a late answer must not open anything after leaving this screen
    val keyboard = LocalSoftwareKeyboardController.current
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var missing by remember { mutableStateOf<String?>(null) }
    val recent by vm.recent.collectAsState()
    val usual by vm.usual.collectAsState()
    val slot by vm.slot.collectAsState()
    val context = LocalContext.current
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { vm.repo.bls.names() } // ready before the first letter
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    LaunchedEffect(query) {
        online = vm.online?.takeIf { it.first == query }?.second; message = null; missing = null
        local = if (query.isBlank()) null else vm.repo.search(query).also { vm.local = query to it }
    }

    fun lookUp(code: String) {
        busy = true; message = null
        val asked = query
        scope.launch {
            val result = vm.repo.byBarcode(code)
            busy = false
            if (asked != query) return@launch
            if (result is Lookup.Found) onFood(result.value) else { message = result.message(); missing = code }
        }
    }
    fun searchOnline() {
        busy = true
        val asked = query
        scope.launch {
            val result = vm.repo.off.search(asked)
            busy = false
            if (result is Lookup.Found) vm.online = asked to result
            if (asked == query) online = result
        }
    }

    Column(Modifier.background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.padding(end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
            TextField(
                query, { query = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true,
                placeholder = { Text(stringResource(R.string.search_food)) }, shape = MaterialTheme.shapes.large,
                trailingIcon = if (query.isEmpty()) null else { { IconButton({ query = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear)) } } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
        BusyBar(busy, stringResource(R.string.searching))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 12.dp)) {
            val gap = Modifier.padding(bottom = 10.dp) // not spacedBy, which would split the food lists
            item {
                // Two per row with large text, so words are not broken
                val perRow = if (LocalDensity.current.fontScale > 1.15f) 2 else 4
                FlowRow(gap.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), maxItemsInEachRow = perRow) {
                    Shortcut(Icons.Rounded.QrCodeScanner, R.string.barcode) {
                        message = null
                        val options = GmsBarcodeScannerOptions.Builder()
                            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build()
                        GmsBarcodeScanning.getClient(context, options).startScan()
                            .addOnSuccessListener { it.rawValue?.let(::lookUp) }
                            .addOnFailureListener {
                                val code = (it as? MlKitException)?.errorCode
                                if (code != MlKitException.INTERNAL) { // INTERNAL: it opened and was closed with Back
                                    ErrorLog.add("barcode.scanner code=$code", it)
                                    message = R.string.scanner_failed
                                }
                            }
                    }
                    if (!pick) {
                        Shortcut(Icons.Rounded.AutoAwesome, R.string.ai_estimate, onEstimate)
                        Shortcut(Icons.Rounded.Bookmark, R.string.saved_meals, onMeals)
                        Shortcut(Icons.Rounded.Bolt, R.string.quick_add, onQuickAdd)
                    }
                }
            }
            message?.let { m -> item { Outcome(stringResource(m), gap) } }
            val foods = local
            if (foods == null) { // also until the first letter has an answer
                val often = if (pick) emptyList() else usual
                if (often.isNotEmpty()) {
                    item { Heading(stringResource(R.string.usual_for, slot.label()), gap.padding(start = 6.dp, top = 6.dp)) }
                    foodRows(often, onFood)
                }
                val others = recent.filter { r -> often.none { it.id == r.id } }
                item { Heading(stringResource(R.string.recent), gap.padding(start = 6.dp, top = 6.dp)) }
                if (recent.isEmpty()) item { Muted(stringResource(R.string.recent_empty), gap.padding(horizontal = 6.dp)) }
                else foodRows(others, onFood)
            } else {
                if (BARCODE.matches(query.trim())) item {
                    OutlinedButton({ lookUp(query.trim()) }, gap, enabled = !busy) { Text(stringResource(R.string.lookup_barcode, query.trim())) }
                }
                if (foods.isEmpty()) item { Muted(stringResource(R.string.no_local_match), gap.padding(horizontal = 6.dp)) }
                else foodRows(foods, onFood)
                when (val o = online) {
                    null -> Unit
                    is Lookup.Found -> { item { Heading(stringResource(R.string.from_off), gap.padding(start = 6.dp)) }; foodRows(o.value, onFood) }
                    else -> item { Outcome(stringResource(o.message()), gap) }
                }
                if (online !is Lookup.Found && query.trim().length >= 2) item {
                    OutlinedButton(::searchOnline, gap, enabled = !busy) { Text(stringResource(if (busy) R.string.searching else R.string.search_online)) }
                }
            }
            item { TextButton({ onCreate(missing) }) { Text(stringResource(R.string.create_food)) } }
        }
    }
}

private fun Lookup<*>.message() = when (this) {
    Lookup.Busy -> R.string.off_busy
    Lookup.Offline -> R.string.offline
    Lookup.NotFound -> R.string.not_found
    else -> R.string.off_failed
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun FlowRowScope.Shortcut(icon: ImageVector, label: Int, onClick: () -> Unit) = Surface(
    onClick, Modifier.weight(1f).fillMaxRowHeight().heightIn(min = 76.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Column(Modifier.padding(4.dp, 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(label), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Looks like one card, but only the visible rows are built. */
private fun LazyListScope.foodRows(foods: List<Food>, onFood: (Food) -> Unit) = itemsIndexed(foods) { i, food ->
    val first = i == 0; val last = i == foods.lastIndex
    val none = CornerSize(0.dp)
    val card = MaterialTheme.shapes.large
    val shape = card.copy(if (first) card.topStart else none, if (first) card.topEnd else none, if (last) card.bottomEnd else none, if (last) card.bottomStart else none)
    Surface(Modifier.fillMaxWidth().padding(bottom = if (last) 10.dp else 0.dp), shape, MaterialTheme.colorScheme.surfaceContainer) {
        Box(Modifier.padding(18.dp, if (first) 14.dp else 0.dp, 18.dp, if (last) 14.dp else 0.dp)) { FoodRow(food) { onFood(food) } }
    }
}

@Composable
private fun FoodRow(food: Food, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically,
) {
    val unit = if (food.liquid) "ml" else "g"
    Column(Modifier.weight(1f).padding(vertical = 5.dp)) {
        Text(food.name())
        val details = listOfNotNull(food.brand, food.otherName(), food.lastAmount?.let { stringResource(R.string.last_amount, "${num(it)} $unit") })
        if (details.isNotEmpty()) Muted(details.joinToString(" · "))
    }
    Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
        Text(food.per100[Nutrient.KCAL]?.let { "${kcal(it)} kcal" } ?: "?")
        Muted(stringResource(R.string.per_100, unit))
    }
}
