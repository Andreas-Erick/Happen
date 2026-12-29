package com.happen.app.domain

private const val KCAL_PER_MJ = 238.83f

/**
 * Daily reference values for adults, in the units BLS uses.
 * Source: EFSA, Dietary Reference Values for nutrients: summary report (2017), tables 2, 3, 5, 7, 9 and 11.
 * Zinc uses the lowest phytate level (300 mg a day). Nutrients without an EFSA value there are left out.
 * Fluoride for men is EFSA's newer safe level of 3.3 mg, which the 3.4 mg from 2017 would exceed.
 * While [losing] weight, more protein spares muscle: 1.4 g per kg, from 1.2 to 1.6 in studies (Wycherley 2012),
 * counted for the weight at BMI 25 if that is lower. With strength [training] it is 1.6 g per kg for every Goal, above which
 * small trials found no clear benefit (Kanaan 2025, Schild 2026).
 */
fun references(profile: Profile, energyTarget: Int, losing: Boolean = false, training: Boolean = false): Map<Int, Float> {
    if (profile.age < 18) return emptyMap()
    val male = profile.sex == Sex.MALE
    fun bySex(m: Float, f: Float) = if (male) m else f
    val mj = energyTarget / KCAL_PER_MJ
    val healthyWeight = minOf(profile.weightKg, profile.weightKg * 25f / profile.bmi)
    return mapOf(
        Nutrient.PROTEIN to if (training) 1.6f * healthyWeight else if (losing) 1.4f * healthyWeight else 0.83f * profile.weightKg,
        Nutrient.FIBRE to 25f,
        Nutrient.LINOLEIC to 0.04f * energyTarget / 9f,
        Nutrient.ALA to 0.005f * energyTarget / 9f,
        Nutrient.EPA_DHA to 0.25f,
        Nutrient.WATER to bySex(2500f, 2000f),
        Nutrient.CALCIUM to if (profile.age < 25) 1000f else 950f,
        Nutrient.FLUORIDE to bySex(3300f, 2900f),
        Nutrient.IODINE to 150f,
        Nutrient.MANGANESE to 3000f,
        Nutrient.MOLYBDENUM to 65f,
        Nutrient.PHOSPHORUS to 550f,
        Nutrient.POTASSIUM to 3500f,
        Nutrient.IRON to if (male || profile.postmenopausal) 11f else 16f,
        Nutrient.ZINC to bySex(9.4f, 7.5f),
        Nutrient.COPPER to bySex(1600f, 1300f),
        Nutrient.MAGNESIUM to bySex(350f, 300f),
        Nutrient.VITAMIN_E to bySex(13f, 11f),
        Nutrient.BIOTIN to 40f,
        Nutrient.VITAMIN_B12 to 4f,
        Nutrient.FOLATE to 330f,
        Nutrient.NIACIN_EQ to 1.6f * mj,
        Nutrient.PANTOTHENIC to 5f,
        Nutrient.RIBOFLAVIN to 1.6f,
        Nutrient.THIAMIN to 0.1f * mj,
        Nutrient.VITAMIN_A to bySex(750f, 650f),
        Nutrient.VITAMIN_B6 to bySex(1700f, 1600f),
        Nutrient.VITAMIN_C to bySex(110f, 95f),
        Nutrient.VITAMIN_D to 15f,
        Nutrient.VITAMIN_K to 70f,
    )
}
