package com.happen.app.data

import androidx.room.withTransaction
import com.happen.app.domain.Amounts
import com.happen.app.domain.Nutrient
import com.happen.app.domain.StatedAmount
import com.happen.app.domain.withoutNutrient
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.Base64
import java.util.Locale

object AmountsSerializer : KSerializer<Amounts> {
    override val descriptor = PrimitiveSerialDescriptor("Amounts", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Amounts) = encoder.encodeString(Base64.getEncoder().encodeToString(value.toBytes()))
    override fun deserialize(decoder: Decoder) = Amounts.fromBytes(Base64.getDecoder().decode(decoder.decodeString()))
}

/** API keys are left out on purpose. */
@Serializable
data class Backup(
    val app: String = APP,
    val format: Int = FORMAT,
    val settings: Settings,
    val foods: List<Food>,
    val portions: List<Portion>,
    val entries: List<Entry>,
    val meals: List<SavedMeal>,
    val mealItems: List<SavedMealItem>,
    val weights: List<Weight>,
    val targets: List<Target>,
    // since format 2
    val supplements: List<Supplement> = emptyList(),
    val supplementEntries: List<SupplementEntry> = emptyList(),
    val dayMarks: List<DayMark> = emptyList(),
) {
    /** Written piece by piece, since years of Entries do not fit into memory as one text. */
    @OptIn(ExperimentalSerializationApi::class)
    fun encodeTo(out: OutputStream) = Json { encodeDefaults = true }.encodeToStream(this, out)

    fun encode(): String = ByteArrayOutputStream().also(::encodeTo).toByteArray().decodeToString()

    companion object {
        const val APP = "happen" // the old app name, kept so that older backups can be restored
        const val FORMAT = 2

        /** Null if the text is not a Sitos backup this version can read. */
        @OptIn(ExperimentalSerializationApi::class)
        fun decode(input: InputStream): Backup? {
            val backup = try {
                lenientJson.decodeFromStream<Backup>(input)
            } catch (e: RuntimeException) { // not JSON, cut off, or other fields
                ErrorLog.add("backup.decode", e)
                return null
            }
            if (backup.app == APP && backup.format <= FORMAT) {
                if (backup.canBeShown()) return backup.copy(settings = backup.settings.cleaned())
                ErrorLog.add("backup.decode impossible_values")
                return null
            }
            ErrorLog.add("backup.decode app_matches=${backup.app == APP} format=${backup.format} supported=$FORMAT")
            return null
        }

        fun decode(text: String): Backup? = decode(text.byteInputStream())
    }
}

suspend fun HappenDatabase.export(settings: Settings): Backup = withTransaction {
    dao().run {
        Backup(
            settings = settings, foods = allFoods(), portions = allPortions(), entries = allEntries(), meals = allMeals(), mealItems = allItems(), weights = allWeights(), targets = allTargets(),
            supplements = allSupplements(), supplementEntries = allSupplementEntries(), dayMarks = allDayMarks(),
        )
    }
}

/** 1900 to 2199. */
private val DAYS = LocalDate.of(1900, 1, 1).toEpochDay() until LocalDate.of(2200, 1, 1).toEpochDay()

/** A damaged or tampered backup must be refused as a whole, because one impossible day crashes the app on every start. */
private fun Backup.canBeShown() =
    entries.all { it.day in DAYS && it.minuteOfDay in 0 until 24 * 60 } && weights.all { it.day in DAYS && it.kg > 0 } &&
        targets.all { it.fromDay in DAYS && it.kcal > 0 } && meals.all { it.servings > 0 } &&
        supplements.all { it.dose.isAmount() && it.per.isAmount() && it.amounts.areAmounts() } && dayMarks.all { it.day in DAYS } &&
        supplementEntries.all { it.day in DAYS && it.minuteOfDay in 0 until 24 * 60 && it.dose.isAmount() && it.amounts.areAmounts() }

private fun Float.isAmount() = this > 0 && isFinite()
private fun List<StatedAmount>.areAmounts() = all { it.amount >= 0 && it.amount.isFinite() }

/** Settings are easy to enter again, so impossible ones are dropped instead. */
private fun Settings.cleaned() = copy(
    models = models.filterValues { it.hasValidDate },
    modelLists = modelLists.mapValues { (_, list) -> list.filter { it.hasValidDate } },
    birthYear = birthYear?.takeIf { it in 1900..2199 },
    heightCm = heightCm?.takeIf { it in 80f..260f },
    goalWeight = goalWeight?.takeIf { it in 20f..400f },
    goalDate = goalDate?.takeIf { it in DAYS },
    keptWeight = keptWeight?.takeIf { it in 20f..400f },
    ownTargets = ownTargets.filter { (n, value) -> (n in 0 until Nutrient.COUNT || n == Nutrient.EPA_DHA) && value >= 0 },
)

/** Replaces everything, or changes nothing if any part fails, [saveSettings] included. */
suspend fun HappenDatabase.restore(backup: Backup, saveSettings: suspend () -> Unit = {}) = withTransaction {
    dao().run {
        clearEntries(); clearMeals(); clearFoods(); clearWeights(); clearTargets(); clearSupplements(); clearSupplementEntries(); clearDayMarks()
        insertFoods(backup.foods); insertPortions(backup.portions); insertMeals(backup.meals); insertItems(backup.mealItems)
        insertEntries(backup.entries); insertWeights(backup.weights); insertTargets(backup.targets)
        insertSupplements(backup.supplements); insertSupplementEntries(backup.supplementEntries); insertDayMarks(backup.dayMarks)
    }
    saveSettings()
}

/** Unknown amounts are left blank, never written as 0. Supplement Entries follow as rows of their own. */
fun csv(entries: List<Entry>, nutrients: List<NutrientInfo>, supplements: List<SupplementEntry> = emptyList()): String =
    buildString { writeCsv(this, entries, nutrients, supplements) }

fun writeCsv(out: Appendable, entries: List<Entry>, nutrients: List<NutrientInfo>, supplements: List<SupplementEntry> = emptyList()) {
    fun cell(text: String): String {
        val safe = if (text.firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r', '\n')) "'$text" else text
        return if (safe.any { it in ",\"\n\r" }) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }
    val header = listOf("date", "time", "meal_slot", "kind", "name_de", "name_en", "amount", "unit") + nutrients.map { "${it.nameEn} [${it.unit}]" }
    val others = supplements.isNotEmpty() // substances that are not among the nutrients
    (if (others) header + "other" else header).map(::cell).joinTo(out, ",")
    fun time(minuteOfDay: Int) = "%02d:%02d".format(Locale.ROOT, minuteOfDay / 60, minuteOfDay % 60)
    entries.forEach { e ->
        out.append("\r\n")
        val cells = listOf(
            LocalDate.ofEpochDay(e.day).toString(), time(e.minuteOfDay),
            e.slot.name.lowercase(), e.kind.name.lowercase(), cell(e.nameDe), cell(e.nameEn), e.amount?.toString().orEmpty(), cell(e.unit.orEmpty()),
        ) + nutrients.map { e.nutrients[it.position]?.toString().orEmpty() }
        (if (others) cells + "" else cells).joinTo(out, ",")
    }
    supplements.forEach { s ->
        out.append("\r\n")
        val rest = s.amounts.withoutNutrient().joinToString("; ") { "${it.substance?.name?.lowercase() ?: it.name} ${it.amount} ${it.unit.symbol}" }
        val cells = listOf(LocalDate.ofEpochDay(s.day).toString(), time(s.minuteOfDay), "", "supplement", cell(s.name), cell(s.name), s.dose.toString(), s.unit.name.lowercase()) +
            nutrients.map { s.nutrients[it.position]?.toString().orEmpty() } + cell(rest)
        cells.joinTo(out, ",")
    }
}
