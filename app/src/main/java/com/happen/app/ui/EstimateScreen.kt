package com.happen.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.happen.app.R
import com.happen.app.data.*

fun EstimateProblem.message() = when (this) {
    EstimateProblem.BAD_KEY -> R.string.ai_bad_key
    EstimateProblem.NO_CREDIT -> R.string.ai_no_credit
    EstimateProblem.BUSY -> R.string.ai_busy
    EstimateProblem.REFUSED -> R.string.ai_refused
    EstimateProblem.UNREADABLE -> R.string.ai_unreadable
    EstimateProblem.FAILED -> R.string.ai_failed
    EstimateProblem.OFFLINE -> R.string.ai_offline
    EstimateProblem.MODEL_GONE -> R.string.ai_model_gone
}

@Composable
fun EstimateScreen(vm: HappenViewModel, onBack: () -> Unit, onSettings: () -> Unit, onDone: () -> Unit) {
    val settings = vm.settings.collectAsState().value ?: return
    val withKey by vm.providersWithKey.collectAsState()
    val lines = vm.estimate.collectAsState().value
    val provider = if (settings.provider in withKey) settings.provider else withKey.firstOrNull()
    var text by rememberSaveable { mutableStateOf("") }
    var toSettings by remember { mutableStateOf(false) }
    val input = rememberPhotoInput(vm) { toSettings }
    val busy by vm.estimating.collectAsState()
    val message by vm.estimateMessage.collectAsState()
    if (!lines.isNullOrEmpty()) return ReviewEstimate(vm, lines, { vm.estimate.value = null }, onDone)

    SubScreen(stringResource(R.string.ai_estimate), onBack, action = if (provider == null) null else { {
        MainButton(stringResource(if (busy) R.string.estimating else R.string.estimate_now), !busy && !input.loading && (text.isNotBlank() || input.photo != null)) {
            val shown = input.photo
            vm.requestEstimate(provider, text.trim()) { shown?.toJpegBase64() }
        }
    } }) {
        if (provider == null) {
            Text(stringResource(R.string.ai_no_key), Modifier.padding(horizontal = 6.dp))
            AiAccess(vm, settings)
            return@SubScreen
        }
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.describe_meal)) }, minLines = 3, shape = MaterialTheme.shapes.medium)
        PhotoChoice(input, stringResource(R.string.photo_ready))
        BusyBar(busy, stringResource(R.string.estimating))
        message?.let {
            Outcome(stringResource(it))
            if (it == R.string.ai_bad_key || it == R.string.ai_model_gone) OutlinedButton({ toSettings = true; onSettings() }) { Text(stringResource(R.string.open_settings)) }
        }
        Muted(stringResource(R.string.sent_to, provider.label()), Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun ReviewEstimate(vm: HappenViewModel, lines: List<EstimateLine>, onBack: () -> Unit, onDone: () -> Unit) {
    val initial = lines.map { editable(it.grams) }
    val texts = remember { vm.estimateTexts ?: initial.toMutableStateList().also { vm.estimateTexts = it } }
    BackHandler(onBack = onBack)
    var logged by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (logged) vm.estimate.value = null } } // earlier, the empty form would show while this screen closes
    val current = lines.mapIndexed { i, l -> l.copy(grams = parseNumber(texts.getOrElse(i) { "" }) ?: 0f) }
    SubScreen(stringResource(R.string.estimate), onBack, action = {
        MainButton(stringResource(R.string.log, energyText(current.map { it.per100.scaled(it.grams / 100f) })), current.all { it.grams > 0 }) {
            val place = Place(vm.day.value, vm.slot.value)
            vm.launch { vm.repo.logEstimate(current, place) }
            logged = true
            onDone()
        }
    }) {
        Muted(stringResource(R.string.review_hint), Modifier.padding(horizontal = 6.dp))
        current.forEachIndexed { i, l ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val name = if (isGerman()) l.seen.nameDe else l.seen.nameEn
                    Heading(name, Modifier.weight(1f))
                    Text("${energyText(listOf(l.per100.scaled(l.grams / 100f)))} kcal")
                    IconButton({ texts.removeAt(i); vm.estimate.value = lines.filterIndexed { j, _ -> j != i } }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.remove, name))
                    }
                }
                NumberField(texts.getOrElse(i) { "" }, { texts[i] = it }, stringResource(R.string.amount), unit = "g")
                Muted(if (l.useBls && l.bls != null) stringResource(R.string.nutrients_bls, l.bls.name()) else stringResource(R.string.nutrients_ai), Modifier.padding(top = 6.dp))
                if (l.bls != null) TextButton({ vm.estimate.value = lines.mapIndexed { j, x -> if (j == i) x.copy(useBls = !x.useBls) else x } }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(if (l.useBls) R.string.use_ai_values else R.string.use_bls_values))
                }
            }
        }
        SlotChoice(vm)
    }
}
