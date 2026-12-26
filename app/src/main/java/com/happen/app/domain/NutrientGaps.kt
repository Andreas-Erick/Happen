package com.happen.app.domain

private const val MIN_DAYS = 14
private const val LOW = 0.7f
/** Foods without data may make up at most this share of the energy, or a low amount says nothing. */
private const val MAX_UNKNOWN_SHARE = 0.1f
private const val MAX_GAPS = 3

/** [share] is the part of the recommended amount that was logged on average. */
data class NutrientGap(val nutrient: Int, val share: Float)

/**
 * Nutrients whose logged amount is clearly below the reference, lowest first. [days] are complete Days of Foods,
 * [fromSupplements] the average that Supplements add per Day.
 */
fun nutrientGaps(days: Map<Long, List<Amounts>>, fromSupplements: (Int) -> Float?, reference: Map<Int, Float>): List<NutrientGap> {
    if (days.size < MIN_DAYS) return emptyList()
    val foods = days.values.flatten()
    val energy = foods.sumOf { (it[Nutrient.KCAL] ?: 0f).toDouble() }
    return reference.mapNotNull { (n, wanted) ->
        val unknown = foods.filter { it[n] == null || it.isIncomplete(n) }
        if (unknown.any { it[Nutrient.KCAL] == null } || unknown.sumOf { it[Nutrient.KCAL]!!.toDouble() } > energy * MAX_UNKNOWN_SHARE) return@mapNotNull null
        val average = (total(foods, n).known ?: return@mapNotNull null) / days.size + (fromSupplements(n) ?: 0f)
        NutrientGap(n, average / wanted).takeIf { it.share < LOW }
    }.sortedBy { it.share }.take(MAX_GAPS)
}
