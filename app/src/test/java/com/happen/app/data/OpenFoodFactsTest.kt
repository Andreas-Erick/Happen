package com.happen.app.data

import com.happen.app.domain.Nutrient
import org.junit.Assert.*
import org.junit.Test

class OpenFoodFactsTest {
    private fun product(fields: String, nutriments: String) = """{"product":{"code":"1",$fields,"nutriments":{$nutriments}}}"""

    @Test fun convertsGramsToBlsUnits() {
        val f = OpenFoodFacts.parseProduct(product(
            """"product_name":"Brotaufstrich","product_name_en":"Nutella","brands":"Ferrero, Nutella","serving_quantity":15,"serving_quantity_unit":"g"""",
            """"energy-kcal_100g":539,"calcium_100g":0.02,"vitamin-b12_100g":5e-08,"vitamin-b6_100g":"0.00001"""",
        ))!!
        assertEquals("Brotaufstrich", f.nameDe); assertEquals("Nutella", f.nameEn); assertEquals("Ferrero", f.brand)
        assertEquals(20f, f.per100[Nutrient.CALCIUM]!!, 0.001f)
        assertEquals(0.05f, f.per100[Nutrient.VITAMIN_B12]!!, 0.0001f)
        assertEquals(10f, f.per100[Nutrient.VITAMIN_B6]!!, 0.001f)
        assertNull(f.per100[Nutrient.MAGNESIUM])
        assertEquals(15f, f.packServing)
    }
    @Test fun ignoresValuesEstimatedFromIngredients() {
        val f = OpenFoodFacts.parseProduct("""{"product":{"code":"1","product_name":"A","nutriments":{"energy-kcal_100g":1},"nutriments_estimated":{"iron_100g":0.004}}}""")!!
        assertNull(f.per100[Nutrient.IRON])
    }
    @Test fun derivesKcalFromKj() =
        assertEquals(100f, OpenFoodFacts.parseProduct(product(""""product_name":"A"""", """"energy-kj_100g":418.4"""))!!.per100[Nutrient.KCAL]!!, 0.01f)
    @Test fun rejectsProductsWithoutNameOrEnergy() {
        assertNull(OpenFoodFacts.parseProduct(product(""""product_name":"A"""", """"fat_100g":3""")))
        assertNull(OpenFoodFacts.parseProduct(product(""""product_name":" """", """"energy-kcal_100g":3""")))
        assertNull(OpenFoodFacts.parseProduct("""{"status":"failure"}"""))
    }
    @Test fun searchSkipsUnusableProducts() {
        val list = OpenFoodFacts.parseSearch("""{"products":[{"code":"1"},{"code":"2","product_name":"Skyr","product_quantity_unit":"ml","nutriments":{"energy-kcal_100g":60}}]}""")
        assertEquals(1, list.size); assertTrue(list[0].liquid)
    }
    private fun per100(nutriments: String) = OpenFoodFacts.parseProduct(product(""""product_name":"A"""", nutriments))!!.per100
    @Test fun everyFieldLandsInTheUnitBlsUses() {
        val grams = listOf("fat", "saturated-fat", "carbohydrates", "sugars", "fiber", "proteins", "salt", "alpha-linolenic-acid", "linoleic-acid", "eicosapentaenoic-acid", "docosahexaenoic-acid") zip
            listOf(Nutrient.FAT, Nutrient.SATURATED, Nutrient.CARBS, Nutrient.SUGAR, Nutrient.FIBRE, Nutrient.PROTEIN, Nutrient.SALT, Nutrient.ALA, Nutrient.LINOLEIC, Nutrient.EPA, Nutrient.DHA)
        val milligrams = listOf("sodium", "potassium", "calcium", "phosphorus", "magnesium", "iron", "zinc", "vitamin-e", "vitamin-c", "vitamin-b1", "vitamin-b2", "vitamin-pp", "pantothenic-acid") zip
            listOf(Nutrient.SODIUM, Nutrient.POTASSIUM, Nutrient.CALCIUM, Nutrient.PHOSPHORUS, Nutrient.MAGNESIUM, Nutrient.IRON, Nutrient.ZINC, Nutrient.VITAMIN_E, Nutrient.VITAMIN_C, Nutrient.THIAMIN, Nutrient.RIBOFLAVIN, Nutrient.NIACIN_EQ, Nutrient.PANTOTHENIC)
        val micrograms = listOf("copper", "manganese", "fluoride", "molybdenum", "iodine", "vitamin-a", "vitamin-d", "vitamin-k", "vitamin-b6", "vitamin-b9", "vitamin-b12", "biotin") zip
            listOf(Nutrient.COPPER, Nutrient.MANGANESE, Nutrient.FLUORIDE, Nutrient.MOLYBDENUM, Nutrient.IODINE, Nutrient.VITAMIN_A, Nutrient.VITAMIN_D, Nutrient.VITAMIN_K, Nutrient.VITAMIN_B6, Nutrient.FOLATE, Nutrient.VITAMIN_B12, Nutrient.BIOTIN)
        listOf(grams to 1f, milligrams to 1e3f, micrograms to 1e6f).forEach { (fields, perGram) ->
            fields.forEach { (field, nutrient) ->
                val per100 = per100(""""energy-kcal_100g":1,"${field}_100g":0.5""")
                assertEquals(field, 0.5f * perGram, per100[nutrient]!!, 0.0001f * perGram)
            }
        }
    }
    @Test fun energyComesInBothUnitsAndNegativesAreUnknown() {
        assertEquals(418.4f, per100(""""energy-kcal_100g":100""")[Nutrient.KJ]!!, 0.01f)
        assertEquals(100f, per100(""""energy_100g":418.4""")[Nutrient.KCAL]!!, 0.01f)
        assertEquals(90f, per100(""""energy-kcal_100g":90,"energy-kj_100g":418.4""")[Nutrient.KCAL]!!, 0.01f)
        assertNull(per100(""""energy-kcal_100g":100,"iron_100g":-1""")[Nutrient.IRON])
    }
    @Test fun impossibleValuesAreUnknown() {
        assertEquals(100f, per100(""""energy-kcal_100g":4184,"energy-kj_100g":418.4""")[Nutrient.KCAL]!!, 0.01f) // kJ typed into the kcal field
        assertEquals(900f, per100(""""energy-kcal_100g":900,"fat_100g":100""")[Nutrient.KCAL]!!, 0f)
        assertNull(per100(""""energy-kcal_100g":100,"iron_100g":101""")[Nutrient.IRON])
        assertNull(OpenFoodFacts.parseProduct(product(""""product_name":"A"""", """"energy-kcal_100g":5000""")))
    }
    @Test fun endlessNamesAreCut() {
        val f = OpenFoodFacts.parseProduct(product(""""product_name":"${"x".repeat(5000)}","brands":"${"y".repeat(5000)}"""", """"energy-kcal_100g":1"""))!!
        assertEquals(200, f.nameDe.length); assertEquals(200, f.nameEn.length); assertEquals(200, f.brand!!.length)
    }
}
