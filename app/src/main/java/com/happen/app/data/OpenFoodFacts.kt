package com.happen.app.data

import com.happen.app.domain.Amounts
import com.happen.app.domain.Nutrient
import kotlinx.serialization.json.*
import java.io.IOException
import java.net.URLEncoder

sealed interface Lookup<out T> {
    data class Found<T>(val value: T) : Lookup<T>
    data object NotFound : Lookup<Nothing>
    data object Busy : Lookup<Nothing>
    data object Failed : Lookup<Nothing>
    data object Offline : Lookup<Nothing>
}

/** Names from outside are cut here, so that one cannot fill the screen or the diary. */
internal const val LONGEST_NAME = 200

/** Open Food Facts allows 15 product reads and 10 searches a minute, and no search while typing. */
class OpenFoodFacts {
    private val headers = mapOf("User-Agent" to "Happen/1.0")

    suspend fun product(barcode: String): Lookup<Food> = guarded("off.product") {
        val reply = http("https://world.openfoodfacts.org/api/v3/product/${encode(barcode)}.json?fields=$FIELDS", headers, followRedirects = true)
        when (reply.status) {
            200 -> parseProduct(reply.body)?.let { Lookup.Found(it) } ?: Lookup.NotFound
            404 -> Lookup.NotFound
            429, 503 -> Lookup.Busy
            else -> Lookup.Failed.also { ErrorLog.add("off.product status=${reply.status}") }
        }
    }

    suspend fun search(query: String): Lookup<List<Food>> = guarded("off.search") {
        val reply = http(
            "https://world.openfoodfacts.org/cgi/search.pl?search_terms=${encode(query)}&search_simple=1&action=process" +
                "&json=1&page_size=25&cc=de&lc=de&fields=$FIELDS",
            headers, followRedirects = true,
        )
        when (reply.status) {
            200 -> parseSearch(reply.body).let { if (it.isEmpty()) Lookup.NotFound else Lookup.Found(it) }
            429, 503 -> Lookup.Busy
            else -> Lookup.Failed.also { ErrorLog.add("off.search status=${reply.status}") }
        }
    }

    private suspend fun <T> guarded(event: String, request: suspend () -> Lookup<T>): Lookup<T> = try {
        request()
    } catch (e: IOException) {
        ErrorLog.add("$event offline", e)
        Lookup.Offline
    } catch (e: IllegalArgumentException) { // malformed JSON
        ErrorLog.add("$event unreadable", e)
        Lookup.Failed
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    companion object {
        private const val FIELDS =
            "code,product_name,product_name_de,product_name_en,brands,serving_quantity,serving_quantity_unit,product_quantity_unit,nutriments"

        /** OFF field to position and the factor from OFF's grams to the unit BLS uses. */
        private val FIELDS_TO_NUTRIENTS = mapOf(
            "fat" to (Nutrient.FAT to 1f), "saturated-fat" to (Nutrient.SATURATED to 1f),
            "carbohydrates" to (Nutrient.CARBS to 1f), "sugars" to (Nutrient.SUGAR to 1f),
            "fiber" to (Nutrient.FIBRE to 1f), "proteins" to (Nutrient.PROTEIN to 1f), "salt" to (Nutrient.SALT to 1f),
            "alpha-linolenic-acid" to (Nutrient.ALA to 1f), "linoleic-acid" to (Nutrient.LINOLEIC to 1f),
            "eicosapentaenoic-acid" to (Nutrient.EPA to 1f), "docosahexaenoic-acid" to (Nutrient.DHA to 1f),
            "sodium" to (Nutrient.SODIUM to 1e3f), "potassium" to (Nutrient.POTASSIUM to 1e3f),
            "calcium" to (Nutrient.CALCIUM to 1e3f), "phosphorus" to (Nutrient.PHOSPHORUS to 1e3f),
            "magnesium" to (Nutrient.MAGNESIUM to 1e3f), "iron" to (Nutrient.IRON to 1e3f), "zinc" to (Nutrient.ZINC to 1e3f),
            "copper" to (Nutrient.COPPER to 1e6f), "manganese" to (Nutrient.MANGANESE to 1e6f),
            "fluoride" to (Nutrient.FLUORIDE to 1e6f), "molybdenum" to (Nutrient.MOLYBDENUM to 1e6f),
            "iodine" to (Nutrient.IODINE to 1e6f),
            "vitamin-a" to (Nutrient.VITAMIN_A to 1e6f), "vitamin-d" to (Nutrient.VITAMIN_D to 1e6f),
            "vitamin-e" to (Nutrient.VITAMIN_E to 1e3f), "vitamin-k" to (Nutrient.VITAMIN_K to 1e6f),
            "vitamin-c" to (Nutrient.VITAMIN_C to 1e3f), "vitamin-b1" to (Nutrient.THIAMIN to 1e3f),
            "vitamin-b2" to (Nutrient.RIBOFLAVIN to 1e3f), "vitamin-pp" to (Nutrient.NIACIN_EQ to 1e3f),
            "vitamin-b6" to (Nutrient.VITAMIN_B6 to 1e6f), "vitamin-b9" to (Nutrient.FOLATE to 1e6f),
            "vitamin-b12" to (Nutrient.VITAMIN_B12 to 1e6f), "biotin" to (Nutrient.BIOTIN to 1e6f),
            "pantothenic-acid" to (Nutrient.PANTOTHENIC to 1e3f),
        )

        fun parseProduct(body: String): Food? =
            Json.parseToJsonElement(body).jsonObject["product"]?.let { it as? JsonObject }?.let(::toFood)

        fun parseSearch(body: String): List<Food> =
            Json.parseToJsonElement(body).jsonObject["products"]?.jsonArray.orEmpty().mapNotNull { (it as? JsonObject)?.let(::toFood) }

        private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
        private fun JsonObject.name(key: String) = text(key)?.take(LONGEST_NAME)
        private fun JsonObject.number(key: String) = text(key)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }

        /** Anybody can edit Open Food Facts, so impossible values count as unknown. Pure fat has 900 kcal, the rest is rounding. */
        private const val MOST_KCAL = 910f

        /** Null without a name or energy, since neither can be logged. */
        private fun toFood(p: JsonObject): Food? {
            val code = p.text("code") ?: return null
            val any = p.name("product_name")
            val de = p.name("product_name_de") ?: any ?: p.name("product_name_en") ?: return null
            val n = p["nutriments"] as? JsonObject ?: return null
            val kj = (n.number("energy-kj_100g") ?: n.number("energy_100g"))?.takeIf { it <= MOST_KCAL * 4.184f }
            val kcal = n.number("energy-kcal_100g")?.takeIf { it <= MOST_KCAL } ?: kj?.div(4.184f) ?: return null
            val known = mutableMapOf(Nutrient.KCAL to kcal, Nutrient.KJ to (kj ?: (kcal * 4.184f)))
            FIELDS_TO_NUTRIENTS.forEach { (field, target) ->
                n.number("${field}_100g")?.takeIf { it <= 100 }?.let { known[target.first] = it * target.second }
            }
            val unit = p.text("serving_quantity_unit") ?: p.text("product_quantity_unit")
            return Food(
                source = Source.OPEN_FOOD_FACTS,
                externalId = code,
                nameDe = de,
                nameEn = p.name("product_name_en") ?: any ?: de,
                brand = p.text("brands")?.substringBefore(',')?.trim()?.take(LONGEST_NAME),
                per100 = Amounts.of(known),
                liquid = unit == "ml",
                packServing = p.number("serving_quantity")?.takeIf { it > 0 },
            )
        }
    }
}
