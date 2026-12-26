package com.happen.app.domain

import kotlinx.serialization.Serializable

/** The units found on labels. [micrograms] is null where the amount depends on the substance. */
enum class LabelUnit(val symbol: String, val micrograms: Double?) { UG("µg", 1.0), MG("mg", 1e3), G("g", 1e6), IU("IU", null), BILLION("bn", null) }

private const val UG = 1.0
private const val MG = 1e-3
private const val G = 1e-6

/**
 * What a label can state. [into] gives the Nutrients it adds to, with the factor from µg to the unit BLS uses.
 * [iu] is the µg in one international unit. Amounts mean the substance itself, not the salt it is bound in.
 * Vitamin E in IU: natural 0.67 mg, synthetic 0.45 mg. Folic acid counts 1.7 times as folate equivalent.
 */
enum class Substance(val usual: LabelUnit, vararg val into: Pair<Int, Double>, val iu: Double? = null) {
    VITAMIN_A(LabelUnit.UG, Nutrient.VITAMIN_A to UG, 11 to UG, Nutrient.RETINOL to UG, iu = 0.3),
    BETA_CAROTENE(LabelUnit.MG, 13 to UG, Nutrient.VITAMIN_A to UG / 6, 11 to UG / 12),
    VITAMIN_B1(LabelUnit.MG, Nutrient.THIAMIN to MG),
    VITAMIN_B2(LabelUnit.MG, Nutrient.RIBOFLAVIN to MG),
    NICOTINAMIDE(LabelUnit.MG, Nutrient.NIACIN_EQ to MG, 30 to MG),
    NICOTINIC_ACID(LabelUnit.MG, Nutrient.NIACIN_EQ to MG, 30 to MG),
    PANTOTHENIC_ACID(LabelUnit.MG, Nutrient.PANTOTHENIC to MG),
    VITAMIN_B6(LabelUnit.MG, Nutrient.VITAMIN_B6 to UG),
    BIOTIN(LabelUnit.UG, Nutrient.BIOTIN to UG),
    FOLIC_ACID(LabelUnit.UG, Nutrient.FOLIC_ACID to UG, Nutrient.FOLATE to UG * 1.7),
    VITAMIN_B12(LabelUnit.UG, Nutrient.VITAMIN_B12 to UG),
    VITAMIN_C(LabelUnit.MG, Nutrient.VITAMIN_C to MG),
    VITAMIN_D3(LabelUnit.UG, Nutrient.VITAMIN_D to UG, 16 to UG, iu = 0.025),
    VITAMIN_D2(LabelUnit.UG, Nutrient.VITAMIN_D to UG, 17 to UG, iu = 0.025),
    VITAMIN_E(LabelUnit.MG, Nutrient.VITAMIN_E to MG, 19 to MG, iu = 670.0),
    VITAMIN_E_SYNTHETIC(LabelUnit.MG, Nutrient.VITAMIN_E to MG, 19 to MG, iu = 450.0),
    VITAMIN_K1(LabelUnit.UG, Nutrient.VITAMIN_K to UG, 25 to UG),
    VITAMIN_K2(LabelUnit.UG, Nutrient.VITAMIN_K to UG, 26 to UG),
    CALCIUM(LabelUnit.MG, Nutrient.CALCIUM to MG),
    CHLORIDE(LabelUnit.MG, 41 to MG),
    CHROMIUM(LabelUnit.UG, 53 to UG),
    COPPER(LabelUnit.MG, Nutrient.COPPER to UG),
    FLUORIDE(LabelUnit.MG, Nutrient.FLUORIDE to UG),
    IODINE(LabelUnit.UG, Nutrient.IODINE to UG),
    IRON(LabelUnit.MG, Nutrient.IRON to MG),
    MAGNESIUM(LabelUnit.MG, Nutrient.MAGNESIUM to MG),
    MANGANESE(LabelUnit.MG, Nutrient.MANGANESE to UG),
    MOLYBDENUM(LabelUnit.UG, Nutrient.MOLYBDENUM to UG),
    PHOSPHORUS(LabelUnit.MG, Nutrient.PHOSPHORUS to MG),
    POTASSIUM(LabelUnit.MG, Nutrient.POTASSIUM to MG),
    SODIUM(LabelUnit.MG, Nutrient.SODIUM to MG, Nutrient.SALT to G * 2.5),
    ZINC(LabelUnit.MG, Nutrient.ZINC to MG),
    EPA(LabelUnit.MG, Nutrient.EPA to G, 103 to G, 102 to G),
    DHA(LabelUnit.MG, Nutrient.DHA to G, 103 to G, 102 to G),
    ALA(LabelUnit.MG, Nutrient.ALA to G, 103 to G, 102 to G),
    FIBRE(LabelUnit.G, Nutrient.FIBRE to G),
    // BLS has no data for these, so they are known from Supplements only
    SELENIUM(LabelUnit.UG),
    BORON(LabelUnit.MG);

    val units get() = LabelUnit.entries.filter { it.micrograms != null || (it == LabelUnit.IU && iu != null) }
}

/** An amount as the label states it. Without a [substance] it goes by its [name], for example creatine. */
@Serializable
data class StatedAmount(val substance: Substance? = null, val name: String = "", val amount: Float, val unit: LabelUnit) {
    /** Null for units that cannot be converted, such as billions of bacteria. */
    val micrograms: Double? get() = (if (unit == LabelUnit.IU) substance?.iu else unit.micrograms)?.let { it * amount }

    fun scaled(factor: Float) = copy(amount = amount * factor)
}

/** What the stated amounts add to the Nutrients. Everything the label does not mention stays unknown. */
fun List<StatedAmount>.toAmounts(): Amounts {
    val sums = mutableMapOf<Int, Double>()
    forEach { s -> s.micrograms?.let { ug -> s.substance?.into?.forEach { (n, factor) -> sums.merge(n, ug * factor, Double::plus) } } }
    return Amounts.of(sums.mapValues { it.value.toFloat() })
}

/** One line per substance that no Nutrient covers, added up where the units allow it. */
fun List<StatedAmount>.withoutNutrient(): List<StatedAmount> =
    filter { it.substance == null || it.substance.into.isEmpty() || it.micrograms == null }
        .groupBy { Triple(it.substance, it.name.trim().lowercase(), if (it.micrograms != null) LabelUnit.UG else it.unit) }.values
        .map { same ->
            val first = same.first()
            val factor = first.unit.micrograms
            if (factor == null || first.micrograms == null) first.copy(amount = same.map { it.amount }.sum())
            else first.copy(amount = (same.sumOf { it.micrograms!! } / factor).toFloat())
        }

/**
 * Upper Limits for adults, in BLS units or, for a [substance], in µg. EFSA, Overview on Tolerable Upper Intake Levels, version 11 (2025).
 * With [addedOnly] the limit is for added forms, so only Supplements count. A [safeLevel] is softer: EFSA found too little
 * data for a limit, and being above it does not by itself mean a risk.
 */
enum class UpperLimit(val amount: Double, val nutrient: Int? = null, val substance: Substance? = null, val addedOnly: Boolean = false, val safeLevel: Boolean = false) {
    RETINOL(3000.0, Nutrient.RETINOL),
    VITAMIN_D(100.0, Nutrient.VITAMIN_D),
    VITAMIN_E(300.0, Nutrient.VITAMIN_E),
    VITAMIN_B6(12_000.0, Nutrient.VITAMIN_B6),
    FOLIC_ACID(1000.0, Nutrient.FOLIC_ACID, addedOnly = true),
    NICOTINAMIDE(900_000.0, substance = Substance.NICOTINAMIDE),
    NICOTINIC_ACID(10_000.0, substance = Substance.NICOTINIC_ACID),
    CALCIUM(2500.0, Nutrient.CALCIUM),
    MAGNESIUM(250.0, Nutrient.MAGNESIUM, addedOnly = true),
    ZINC(25.0, Nutrient.ZINC),
    IODINE(600.0, Nutrient.IODINE),
    COPPER(5000.0, Nutrient.COPPER),
    MOLYBDENUM(600.0, Nutrient.MOLYBDENUM),
    IRON(40.0, Nutrient.IRON, safeLevel = true),
    MANGANESE(8000.0, Nutrient.MANGANESE, safeLevel = true),
    FLUORIDE(3300.0, Nutrient.FLUORIDE, safeLevel = true),
    SELENIUM(255.0, substance = Substance.SELENIUM),
    BORON(10_000.0, substance = Substance.BORON),
}

data class OverLimit(val limit: UpperLimit, val average: Double)

/**
 * The limits that the daily average is above. [foods] come from [foodDays] complete Days, [stated] from [stateDays] Days.
 * Unknown amounts could only add to an average, so what is listed here is certain.
 */
fun overLimits(foods: List<Amounts>, foodDays: Int, stated: List<StatedAmount>, stateDays: Int): List<OverLimit> {
    val added = stated.toAmounts()
    return UpperLimit.entries.mapNotNull { l ->
        val fromSupplements = if (l.nutrient != null) (added[l.nutrient] ?: 0f).toDouble() else stated.filter { it.substance == l.substance }.sumOf { it.micrograms ?: 0.0 }
        val fromFood = if (l.nutrient == null || l.addedOnly || foodDays == 0) 0.0 else (total(foods, l.nutrient).known ?: 0f).toDouble() / foodDays
        val average = fromFood + if (stateDays == 0) 0.0 else fromSupplements / stateDays
        OverLimit(l, average).takeIf { average > l.amount * 1.0001 } // rounding must not turn exactly the limit into more
    }
}

/** Adds the part from Supplements to a total from Foods. */
fun NutrientTotal.plus(fromSupplements: Float?): NutrientTotal =
    if (fromSupplements == null) this else copy(known = (known ?: 0f) + fromSupplements)
