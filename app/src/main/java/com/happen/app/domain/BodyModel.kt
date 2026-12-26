package com.happen.app.domain

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * How body weight follows energy intake. Weight change slows down as the body gets lighter, which the old rule of
 * 7700 kcal per kg leaves out. Source: Hall et al., Lancet 2011;378:826-837, linearised model and its web appendix.
 * Differences in weight are positive when there is weight to lose.
 */
class BodyModel(p: Profile) {
    /** Energy per kg of body weight change, in kcal. */
    private val density: Double
    /** Change in daily energy use per kg of body weight, in kcal. */
    private val perKg: Double
    /** Days until about two thirds of a lasting change in intake show up as weight. */
    private val slowness: Double

    init {
        val height = p.heightCm / 100.0
        val logBmi = ln(p.weightKg / (height * height))
        val fatShare = if (p.sex == Sex.MALE) 0.14 * p.age + 37.31 * logBmi - 103.94 else 0.14 * p.age + 39.96 * logBmi - 102.01
        val fat = p.weightKg / 100 * fatShare.coerceIn(5.0, 60.0) // the formula goes below zero for very lean people
        val leanPerFat = 10.4 / fat
        val activity = ((1 - 0.1) * p.activity.factor - 1) * restingEnergy(p) / p.weightKg
        density = (179 + 9441 + leanPerFat * (229 + 1816)) / ((1 - ADAPTATION) * (1 + leanPerFat))
        perKg = ((3.11 + 21.99 * leanPerFat) / (1 + leanPerFat) + activity) / (1 - ADAPTATION)
        slowness = density / perKg
    }

    /** Energy missing or left over per Day when weight changes by [kgPerDay]. */
    fun energyFor(kgPerDay: Double) = density * kgPerDay

    fun paceFor(energyPerDay: Double) = energyPerDay / density

    /** Daily energy that changes weight by [toLose] in [days] Days, for somebody who now stays level on [maintenance]. */
    fun intakeFor(maintenance: Double, toLose: Double, days: Double) = maintenance - perKg * toLose / reached(days)

    /** The pace at the start, in kg per Day, needed to lose or gain [toLose] in [days] Days. */
    fun startingPace(toLose: Double, days: Double) = abs(toLose) / slowness / reached(days)

    /** Days until [toLose] is reached on a constant [intake], or null if it never is. */
    fun daysOn(intake: Double, maintenance: Double, toLose: Double): Double? {
        val missing = maintenance - intake
        return if (missing * toLose <= 0) null else days(perKg * toLose / missing)
    }

    /** Days until [toLose] is reached when weight now changes by [kgPerDay], or null if it never is. */
    fun daysAt(kgPerDay: Double, toLose: Double): Double? = if (kgPerDay <= 0) null else days(abs(toLose) / (slowness * kgPerDay))

    private fun reached(days: Double) = 1 - exp(-days / slowness)
    private fun days(share: Double) = if (share < 1) -slowness * ln(1 - share) else null

    private companion object { const val ADAPTATION = 0.24 }
}
