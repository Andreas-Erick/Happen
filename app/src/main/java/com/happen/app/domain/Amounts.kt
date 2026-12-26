package com.happen.app.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.BitSet

/** Positions follow the component order of BLS 4.0, which is also the order in bls.db. */
object Nutrient {
    const val COUNT = 138
    const val KJ = 0
    const val KCAL = 1
    const val WATER = 2
    const val PROTEIN = 3
    const val FAT = 4
    const val CARBS = 5
    const val FIBRE = 6
    const val VITAMIN_A = 10
    const val RETINOL = 12
    const val VITAMIN_D = 15
    const val VITAMIN_E = 18
    const val VITAMIN_K = 24
    const val THIAMIN = 27
    const val RIBOFLAVIN = 28
    const val NIACIN_EQ = 29
    const val PANTOTHENIC = 31
    const val VITAMIN_B6 = 32
    const val BIOTIN = 33
    const val FOLATE = 34
    const val FOLIC_ACID = 36
    const val VITAMIN_B12 = 37
    const val VITAMIN_C = 38
    const val SALT = 39
    const val SODIUM = 40
    const val POTASSIUM = 42
    const val CALCIUM = 43
    const val MAGNESIUM = 44
    const val PHOSPHORUS = 45
    const val IRON = 47
    const val ZINC = 48
    const val IODINE = 49
    const val COPPER = 50
    const val MANGANESE = 51
    const val FLUORIDE = 52
    const val MOLYBDENUM = 54
    const val SUGAR = 72
    const val SATURATED = 81
    const val ALA = 104
    const val EPA = 106
    const val DHA = 108
    const val LINOLEIC = 110

    /** Not a stored position: the sum of EPA and DHA, which EFSA gives one value for. */
    const val EPA_DHA = -1
}

/** Nutrient amounts. An amount can be unknown, or known only in part (incomplete). */
class Amounts private constructor(private val values: FloatArray, private val incomplete: BitSet) {

    /** The known amount, or null if the source does not state one. */
    operator fun get(nutrient: Int): Float? =
        if (nutrient == Nutrient.EPA_DHA) this[Nutrient.EPA]?.let { epa -> this[Nutrient.DHA]?.plus(epa) }
        else values[nutrient].takeUnless { it.isNaN() }

    /** True if the amount is a lower bound because part of a combination had no data. */
    fun isIncomplete(nutrient: Int): Boolean =
        if (nutrient == Nutrient.EPA_DHA) incomplete[Nutrient.EPA] || incomplete[Nutrient.DHA] else incomplete[nutrient]

    fun scaled(factor: Float) = Amounts(FloatArray(values.size) { values[it] * factor }, incomplete.clone() as BitSet)

    fun toBytes(): ByteArray {
        val flags = incomplete.toByteArray()
        val buffer = ByteBuffer.allocate(values.size * 4 + flags.size).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach(buffer::putFloat)
        return buffer.put(flags).array()
    }

    companion object {
        fun of(known: Map<Int, Float>) =
            Amounts(FloatArray(Nutrient.COUNT) { known[it] ?: Float.NaN }, BitSet())

        fun fromBytes(bytes: ByteArray): Amounts {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            // Negative or infinite amounts can only come from a damaged or tampered backup
            val values = FloatArray(Nutrient.COUNT) { buffer.getFloat().takeIf { it >= 0 && it.isFinite() } ?: Float.NaN }
            return Amounts(values, BitSet.valueOf(buffer))
        }

        internal fun combined(parts: List<Amounts>): Amounts {
            val incomplete = BitSet()
            val values = FloatArray(Nutrient.COUNT) { n ->
                val total = total(parts, n)
                if (total.known != null && total.unknownFoods > 0) incomplete.set(n)
                total.known ?: Float.NaN
            }
            return Amounts(values, incomplete)
        }
    }
}

/** [known] is null when no Food has data. With [unknownFoods] above zero, [known] is a lower bound. */
data class NutrientTotal(val known: Float?, val unknownFoods: Int, val foods: Int)

fun total(parts: List<Amounts>, nutrient: Int): NutrientTotal {
    val known = parts.mapNotNull { it[nutrient] }
    return NutrientTotal(
        known = if (known.isEmpty()) null else known.sum(),
        unknownFoods = parts.count { it[nutrient] == null || it.isIncomplete(nutrient) },
        foods = parts.size,
    )
}

fun combine(parts: List<Amounts>): Amounts = Amounts.combined(parts)
