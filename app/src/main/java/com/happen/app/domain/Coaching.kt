package com.happen.app.domain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Sex { MALE, FEMALE }

/** Factors are the physical activity levels used by EFSA. */
enum class Activity(val factor: Float) { LOW(1.4f), MODERATE(1.6f), ACTIVE(1.8f), VERY_ACTIVE(2.0f) }

data class Profile(
    val sex: Sex,
    val age: Int,
    val heightCm: Float,
    val weightKg: Float,
    val activity: Activity,
    val postmenopausal: Boolean = false,
) {
    val bmi: Float get() = weightKg / (heightCm / 100f).let { it * it }
}

enum class Direction { LOSE, MAINTAIN, GAIN }

/** Follows a pace, or a [GoalWeight] when there is one. [since] is the Day it was set. */
data class Goal(val direction: Direction, val kgPerWeek: Float, val weight: GoalWeight? = null, val since: Long = 0)

/** The Goal Weight and its Goal Date. */
data class GoalWeight(val kg: Float, val date: Long)

enum class Refusal { UNDER_18, UNDERWEIGHT, TOO_FAST, GOAL_UNDERWEIGHT, WRONG_SIDE }

/** [limited] means the pace asked for would have gone below the lowest Target allowed. */
data class EnergyTarget(val kcal: Int, val limited: Boolean)

data class WeighIn(val day: Long, val kg: Float)

/** A Target Adjustment. Nothing changes until it is accepted. */
sealed interface Proposal { val maintenance: Int }
data class TargetAdjustment(val oldTarget: Int, val newTarget: Int, override val maintenance: Int) : Proposal
/** The plan no longer fits the Goal Date. Every option leads to the Goal Weight. */
data class DateAdjustment(val options: List<PlanOption>, override val maintenance: Int) : Proposal
data class GoalReached(override val maintenance: Int) : Proposal

data class PlanOption(val target: Int, val date: Long)

/** [target] is null when the date is not realistic. [earliest] is null when no date is. */
data class DatePlan(val target: Int?, val earliest: Long?)

enum class WeightSignal { PLATEAU, WATER }

private const val HEALTHY_BMI = 18.5f
private const val MAX_WEEKLY_LOSS = 0.0075f // share of body weight
private const val MAX_WEEKLY_LOSS_KG = 0.9f
private const val MAX_WEEKLY_GAIN = 0.005f
private const val WINDOW_DAYS = 28
private const val MIN_SPAN_DAYS = 21
private const val MIN_LOGGED_DAYS = 14
private const val MIN_WEIGH_INS = 12
private const val MAX_STEP = 150
private const val MIN_STEP = 50
/** Water moves the scale at the start of a new Goal. */
private const val SETTLING_DAYS = 14
/** So close to the Goal Date, a correction would have to be drastic. */
private const val FREEZE_DAYS = 28
private const val LATEST_PLAN_DAYS = 5 * 365.0
private const val WIDEST_RANGE_DAYS = 120
/** Day-to-day scatter in kg is never taken to be smaller, so a lucky run of weigh-ins does not look certain. */
private const val MIN_SCATTER = 0.3
private const val REGAIN_KG = 2f
private const val REGAIN_DAYS = 21
private const val REGAIN_WEIGH_INS = 3

fun lowestTarget(sex: Sex) = if (sex == Sex.MALE) 1500 else 1200

/** Mifflin-St Jeor resting energy. */
internal fun restingEnergy(p: Profile) = 10 * p.weightKg + 6.25f * p.heightCm - 5 * p.age + if (p.sex == Sex.MALE) 5 else -161

fun maintenanceEstimate(p: Profile): Int = (restingEnergy(p) * p.activity.factor).roundToInt()

/** In kg per week. The small extra keeps rounding from refusing exactly the limit. */
fun fastestPace(weightKg: Float, direction: Direction = Direction.LOSE) = 0.0005f +
    if (direction == Direction.GAIN) weightKg * MAX_WEEKLY_GAIN else (weightKg * MAX_WEEKLY_LOSS).coerceAtMost(MAX_WEEKLY_LOSS_KG)

/** The lowest Goal Weight Sitos helps to reach. */
fun lowestGoalWeight(heightCm: Float): Float = HEALTHY_BMI * (heightCm / 100f).let { it * it }

fun checkGoal(p: Profile, goal: Goal): Refusal? = when {
    p.age < 18 -> Refusal.UNDER_18
    goal.direction == Direction.LOSE && p.bmi < HEALTHY_BMI -> Refusal.UNDERWEIGHT
    goal.direction == Direction.MAINTAIN -> null
    goal.weight == null -> Refusal.TOO_FAST.takeIf { goal.kgPerWeek > fastestPace(p.weightKg, goal.direction) }
    goal.weight.kg < lowestGoalWeight(p.heightCm) -> Refusal.GOAL_UNDERWEIGHT
    (goal.weight.kg < p.weightKg) != (goal.direction == Direction.LOSE) || goal.weight.kg == p.weightKg -> Refusal.WRONG_SIDE
    else -> null
}

fun startingTarget(p: Profile, goal: Goal, maintenance: Int = maintenanceEstimate(p)): EnergyTarget = targetFor(maintenance, p, goal)

private fun targetFor(maintenance: Int, p: Profile, goal: Goal): EnergyTarget {
    val daily = BodyModel(p).energyFor(goal.kgPerWeek / 7.0).roundToInt()
    val wanted = when (goal.direction) {
        Direction.LOSE -> maintenance - daily
        Direction.MAINTAIN -> maintenance
        Direction.GAIN -> maintenance + daily
    }
    return EnergyTarget(wanted.coerceAtLeast(lowestTarget(p.sex)), limited = wanted < lowestTarget(p.sex))
}

/** The Target that leads to [goal] on time, or the earliest Day that is realistic. */
fun datePlan(p: Profile, goal: GoalWeight, today: Long, maintenance: Int = maintenanceEstimate(p)): DatePlan {
    val model = BodyModel(p)
    val toLose = (p.weightKg - goal.kg).toDouble()
    val direction = if (toLose > 0) Direction.LOSE else Direction.GAIN
    val byPace = model.daysAt(fastestPace(p.weightKg, direction) / 7.0, toLose)
    val byFloor = if (direction == Direction.GAIN) 0.0 else model.daysOn(lowestTarget(p.sex).toDouble(), maintenance.toDouble(), toLose)
    if (byPace == null || byFloor == null) return DatePlan(null, null)
    val earliest = today + ceil(maxOf(byPace, byFloor, 1.0)).toLong()
    if (goal.date < earliest) return DatePlan(null, earliest)
    return DatePlan(model.intakeFor(maintenance.toDouble(), toLose, (goal.date - today).toDouble()).roundToInt(), earliest)
}

/** Exponentially smoothed weights, one per weigh-in. */
fun weightTrend(weighIns: List<WeighIn>): List<WeighIn> {
    var trend = 0f
    var previous = 0L
    return weighIns.sortedBy { it.day }.mapIndexed { i, w ->
        val keep = if (i == 0) 0f else Math.pow(0.9, (w.day - previous).coerceAtLeast(1).toDouble()).toFloat()
        trend = trend * keep + w.kg * (1 - keep)
        previous = w.day
        WeighIn(w.day, trend)
    }
}

/** A straight line through weigh-ins: kg per Day, its standard error, and the weight it gives for today. */
private class Line(points: List<WeighIn>, today: Long) {
    val slope: Double
    val error: Double
    val now: Double

    init {
        val x = points.map { it.day.toDouble() }.average()
        val y = points.map { it.kg.toDouble() }.average()
        val spread = points.sumOf { (it.day - x) * (it.day - x) }
        slope = points.sumOf { (it.day - x) * (it.kg - y) } / spread
        val rest = points.sumOf { val r = it.kg - y - slope * (it.day - x); r * r }
        error = sqrt(rest / (points.size - 2)).coerceAtLeast(MIN_SCATTER) / sqrt(spread)
        now = y + slope * (today - x)
    }
}

/** The Days that say something about the present: the last four weeks, without the first two of a new Goal. */
private fun window(since: Long, today: Long) = maxOf(today - WINDOW_DAYS + 1, since + if (since > 0) SETTLING_DAYS else 0)..today

private fun line(weighIns: List<WeighIn>, since: Long, today: Long): Line? {
    val window = window(since, today)
    val weights = weighIns.filter { it.day in window }
    if (weights.size < MIN_WEIGH_INS || weights.maxOf { it.day } - weights.minOf { it.day } < MIN_SPAN_DAYS) return null
    return Line(weights, today)
}

/** Days logged with less than half the median are treated as incomplete, even when nobody marked them. */
fun <T> plausibleDays(intake: Map<Long, T>, kcal: (T) -> Int): Map<Long, T> {
    val eaten = intake.filterValues { kcal(it) > 0 }
    val median = eaten.values.map(kcal).sorted().let { it.getOrNull(it.size / 2) } ?: return emptyMap()
    return eaten.filterValues { kcal(it) >= median / 2 }
}

/** Energy use implied by what was eaten and how weight changed over the last four weeks. */
fun observedMaintenance(p: Profile, weighIns: List<WeighIn>, intake: Map<Long, Int>, today: Long, since: Long = 0): Int? {
    val line = line(weighIns, since, today) ?: return null
    val window = window(since, today)
    val logged = plausibleDays(intake.filterKeys { it in window }) { it }.values
    if (logged.size < MIN_LOGGED_DAYS) return null
    return (logged.average() - BodyModel(p).energyFor(line.slope)).roundToInt()
}

/** Null when there is too little data or the change is too small to matter. */
fun proposeAdjustment(
    p: Profile, goal: Goal, currentTarget: Int, weighIns: List<WeighIn>, intake: Map<Long, Int>, today: Long,
): TargetAdjustment? {
    if (checkGoal(p, goal) != null) return null
    val maintenance = observedMaintenance(p, weighIns, intake, today, goal.since) ?: return null
    val step = (targetFor(maintenance, p, goal).kcal - currentTarget).coerceIn(-MAX_STEP, MAX_STEP)
    if (abs(step) < MIN_STEP) return null
    val next = (currentTarget + step).coerceAtLeast(lowestTarget(p.sex))
    return if (next == currentTarget) null else TargetAdjustment(currentTarget, next, maintenance)
}

fun propose(p: Profile, goal: Goal, currentTarget: Int, weighIns: List<WeighIn>, intake: Map<Long, Int>, today: Long): Proposal? {
    val end = goal.weight
    if (end == null || goal.direction == Direction.MAINTAIN) return proposeAdjustment(p, goal, currentTarget, weighIns, intake, today)
    if (p.age < 18) return null
    val trend = weightTrend(weighIns).lastOrNull()?.takeIf { it.day > today - SETTLING_DAYS && it.day >= goal.since } ?: return null
    val observed = observedMaintenance(p, weighIns, intake, today, goal.since)
    val reached = if (goal.direction == Direction.LOSE) trend.kg <= end.kg else trend.kg >= end.kg
    if (reached) return GoalReached(observed ?: maintenanceEstimate(p.copy(weightKg = trend.kg)))
    if (observed == null || end.date - today in 0 until FREEZE_DAYS) return null
    val now = p.copy(weightKg = line(weighIns, goal.since, today)!!.now.toFloat()) // the Weight Trend lags behind by more than a week
    if (checkGoal(now, goal) != null) return null
    val plan = datePlan(now, end, today, observed)
    if (plan.target != null && abs(plan.target - currentTarget) < MIN_STEP) return null
    val sameTarget = BodyModel(now).daysOn(currentTarget.toDouble(), observed.toDouble(), (now.weightKg - end.kg).toDouble())
        ?.takeIf { it < LATEST_PLAN_DAYS }?.let { PlanOption(currentTarget, today + ceil(it).toLong()) }
        ?.takeIf { it.date >= (plan.earliest ?: Long.MAX_VALUE) }
    val options = listOfNotNull(plan.target?.let { PlanOption(it, end.date) }, sameTarget).ifEmpty {
        val earliest = plan.earliest ?: return null
        listOf(PlanOption(datePlan(now, end.copy(date = earliest), today, observed).target ?: return null, earliest))
    }
    return DateAdjustment(options, observed)
}

/** The first and last Day on which the Goal Weight is likely reached. Null while that is too uncertain to help. */
fun expectedDates(p: Profile, goal: Goal, weighIns: List<WeighIn>, today: Long): LongRange? {
    val end = goal.weight ?: return null
    if (checkGoal(p, goal) != null) return null
    val line = line(weighIns, goal.since, today) ?: return null
    val toLose = line.now - end.kg
    val pace = if (goal.direction == Direction.LOSE) -line.slope else line.slope
    if ((toLose > 0) != (goal.direction == Direction.LOSE)) return null
    val model = BodyModel(p)
    val first = model.daysAt(pace + 2 * line.error, toLose) ?: return null
    val last = model.daysAt(pace - 2 * line.error, toLose) ?: return null
    return if (last - first > WIDEST_RANGE_DAYS) null else today + first.toLong()..today + ceil(last).toLong()
}

/** How many kg the Weight Trend is above the Kept Weight, or null while that is not worth mentioning. */
fun regained(p: Profile, kept: Float, weighIns: List<WeighIn>, today: Long): Float? {
    if (p.age < 18 || kept < lowestGoalWeight(p.heightCm)) return null
    // after a long break the trend is little more than the last weigh-in, which may be a heavy morning
    if (weighIns.count { it.day > today - REGAIN_DAYS } < REGAIN_WEIGH_INS) return null
    return (weightTrend(weighIns).last().kg - kept).takeIf { it >= REGAIN_KG }
}

/** Tells a real standstill from water, and says nothing while the data allows both. */
fun weightSignal(p: Profile, goal: Goal, currentTarget: Int, weighIns: List<WeighIn>, today: Long): WeightSignal? {
    if (goal.direction != Direction.LOSE || checkGoal(p, goal) != null) return null
    val line = line(weighIns, goal.since, today) ?: return null
    val model = BodyModel(p)
    val asked = goal.weight?.let { model.startingPace((p.weightKg - it.kg).toDouble(), (it.date - today).coerceAtLeast(1).toDouble()) } ?: (goal.kgPerWeek / 7.0)
    val half = minOf(asked, model.paceFor((maintenanceEstimate(p) - currentTarget).toDouble())) / 2 // a limited Target cannot give the pace asked for
    if (half <= 0) return null
    val lately = weighIns.filter { it.day in today - 9..today }
    return when {
        -line.slope + 2 * line.error < half -> WeightSignal.PLATEAU
        -line.slope - 2 * line.error > half && lately.size >= 5 && Line(lately, today).slope >= 0 -> WeightSignal.WATER
        else -> null
    }
}
