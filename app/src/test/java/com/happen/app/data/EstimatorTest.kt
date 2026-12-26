package com.happen.app.data

import com.happen.app.domain.Amounts
import com.happen.app.domain.LabelUnit
import com.happen.app.domain.Nutrient
import com.happen.app.domain.StatedAmount
import com.happen.app.domain.Substance
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class EstimatorTest {
    private val meal = """{"foods":[{"name_de":"Reis gekocht","name_en":"Rice boiled","grams":180,"kcal_per_100g":130,"protein_per_100g":2.7,"carbs_per_100g":28,"fat_per_100g":0.3}]}"""
    private val quoted = JsonPrimitive(meal).toString()
    private fun ok(provider: Provider, body: String) = Estimator.parse(provider, HttpReply(200, body))
    private fun problem(provider: Provider, status: Int, body: String) =
        assertThrows(EstimateException::class.java) { Estimator.parse(provider, HttpReply(status, body)) }.problem

    @Test fun readsEveryProvider() {
        val replies = mapOf(
            Provider.CLAUDE to """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":""},{"type":"text","text":$quoted}]}""",
            Provider.OPENAI to """{"status":"completed","output":[{"type":"reasoning"},{"type":"message","content":[{"type":"output_text","text":$quoted}]}]}""",
            Provider.GEMINI to """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"thought":true,"text":"hm"},{"text":$quoted}]}}]}""",
        )
        replies.forEach { (provider, body) ->
            val food = ok(provider, body).single()
            assertEquals("Reis gekocht", food.nameDe)
            assertEquals(180f, food.grams)
            assertEquals(130f, food.per100[Nutrient.KCAL])
            assertNull(food.per100[Nutrient.IRON])
        }
    }
    private fun label(json: String) = Estimator.parseLabel(Provider.CLAUDE, HttpReply(200, """{"stop_reason":"end_turn","content":[{"type":"text","text":${JsonPrimitive(json)}}]}"""))
    @Test fun readsASupplementLabel() {
        val s = label("""{"product_name":"Magnesium Plus","unit":"TABLET","stated_for_units":2,"amounts":[
            {"substance":"MAGNESIUM","name":"Magnesium","amount":300,"unit":"MG"},{"substance":"OTHER","name":"Coenzyme Q10","amount":30,"unit":"MG"}]}""")!!
        assertEquals("Magnesium Plus", s.name); assertEquals(DoseUnit.TABLET, s.unit); assertEquals(2f, s.per); assertEquals(2f, s.dose)
        assertEquals(listOf(StatedAmount(Substance.MAGNESIUM, "", 300f, LabelUnit.MG), StatedAmount(null, "Coenzyme Q10", 30f, LabelUnit.MG)), s.amounts)
    }
    @Test fun aLabelNeverBringsImpossibleAmounts() {
        assertNull(label("""{"product_name":"x","unit":"CAPSULE","stated_for_units":1,"amounts":[]}"""))
        val s = label("""{"product_name":"x","unit":"BOX","stated_for_units":0,"amounts":[
            {"substance":"ZINC","name":"Zinc","amount":-5,"unit":"MG"},{"substance":"ZINC","name":"Zinc","amount":10,"unit":"IU"},
            {"substance":"OTHER","name":" ","amount":10,"unit":"MG"},{"substance":"IRON","name":"Iron","amount":14,"unit":"STONES"},{"substance":"IRON","name":"Iron","amount":14,"unit":"MG"}]}""")!!
        assertEquals(1f, s.per); assertEquals(DoseUnit.PIECE, s.unit)
        // zinc has no IU, so it stays a named amount and is never converted
        assertEquals(listOf(StatedAmount(null, "Zinc", 10f, LabelUnit.IU), StatedAmount(Substance.IRON, "", 14f, LabelUnit.MG)), s.amounts)
    }
    @Test fun aLabelRequestAsksForTheLabelAndNotForAMeal() = Provider.entries.forEach {
        val r = Estimator.request(it, AiModels.DEFAULTS.getValue(it), "sk-1", "", listOf("QUJD"), Estimator.LABEL)
        val body = r.body.toString()
        assertTrue("$it photo", "QUJD" in body); assertTrue("$it schema", "stated_for_units" in body); assertTrue("$it text", Estimator.LABEL.defaultText in body)
        assertFalse("$it asks for a meal", "kcal_per_100g" in body); assertFalse("$it key", "sk-1" in body)
    }
    @Test fun aLabelRequestCarriesEveryPhotoInOrder() = Provider.entries.forEach {
        val body = Estimator.request(it, AiModels.DEFAULTS.getValue(it), "sk-1", "", listOf("FRONT", "BACK", "SIDE"), Estimator.LABEL).body.toString()
        assertEquals("$it", listOf("FRONT", "BACK", "SIDE"), Regex("FRONT|BACK|SIDE").findAll(body).map { m -> m.value }.toList())
        assertEquals("$it", 3, Regex("image/jpeg").findAll(body).count())
        assertTrue("$it photos before text", body.indexOf("SIDE") < body.indexOf(Estimator.LABEL.defaultText))
    }
    @Test fun reportsRefusals() {
        assertEquals(EstimateProblem.REFUSED, problem(Provider.CLAUDE, 200, """{"stop_reason":"refusal","content":[]}"""))
        assertEquals(EstimateProblem.REFUSED, problem(Provider.OPENAI, 200, """{"status":"completed","output":[{"type":"message","content":[{"type":"refusal","refusal":"no"}]}]}"""))
        assertEquals(EstimateProblem.REFUSED, problem(Provider.GEMINI, 200, """{"promptFeedback":{"blockReason":"SAFETY"}}"""))
    }
    @Test fun neverUsesUnfinishedAnswers() {
        listOf("max_tokens", "schema_enforcement_failed").forEach {
            assertEquals(EstimateProblem.UNREADABLE, problem(Provider.CLAUDE, 200, """{"stop_reason":"$it","content":[{"type":"text","text":$quoted}]}"""))
        }
        assertEquals(EstimateProblem.UNREADABLE, problem(Provider.OPENAI, 200, """{"status":"incomplete","output":[{"type":"message","content":[{"type":"output_text","text":$quoted}]}]}"""))
        assertEquals(EstimateProblem.UNREADABLE, problem(Provider.GEMINI, 200, """{"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":$quoted}]}}]}"""))
    }
    @Test fun explainsErrors() {
        assertEquals(EstimateProblem.BAD_KEY, problem(Provider.CLAUDE, 401, "{}"))
        assertEquals(EstimateProblem.BAD_KEY, problem(Provider.GEMINI, 400, """{"error":{"details":[{"reason":"API_KEY_INVALID"}]}}"""))
        assertEquals(EstimateProblem.NO_CREDIT, problem(Provider.OPENAI, 429, """{"error":{"code":"insufficient_quota"}}"""))
        assertEquals(EstimateProblem.BUSY, problem(Provider.CLAUDE, 529, "not json"))
        assertEquals(EstimateProblem.FAILED, problem(Provider.OPENAI, 500, ""))
    }
    @Test fun dropsImpossibleNumbers() {
        val body = """{"foods":[{"name_de":"A","name_en":"A","grams":0,"kcal_per_100g":1},{"name_de":"B","name_en":"","grams":5,"kcal_per_100g":5000}]}"""
        val food = ok(Provider.CLAUDE, """{"stop_reason":"end_turn","content":[{"type":"text","text":${JsonPrimitive(body)}}]}""").single()
        assertEquals("B", food.nameEn); assertNull(food.per100[Nutrient.KCAL])
    }
    @Test fun blsMatchMustHaveSimilarEnergy() {
        fun kcal(v: Float) = Amounts.of(mapOf(Nutrient.KCAL to v))
        assertTrue(Estimator.plausible(kcal(120f), kcal(130f)))
        assertFalse(Estimator.plausible(kcal(350f), kcal(130f))) // dry rice for cooked rice
        assertFalse(Estimator.plausible(kcal(100f), Amounts.of(emptyMap())))
    }
    @Test fun keyNeverGoesIntoUrlOrBody() = Provider.entries.forEach {
        val r = Estimator.request(it, AiModels.DEFAULTS.getValue(it), "SECRET", "Pizza", emptyList())
        assertFalse(r.url.contains("SECRET")); assertFalse(r.body.toString().contains("SECRET"))
    }
    @Test fun macrosGoToTheirOwnNutrients() {
        val food = ok(Provider.CLAUDE, """{"stop_reason":"end_turn","content":[{"type":"text","text":$quoted}]}""").single()
        assertEquals("Rice boiled", food.nameEn)
        assertEquals(listOf(2.7f, 28f, 0.3f), listOf(Nutrient.PROTEIN, Nutrient.CARBS, Nutrient.FAT).map { food.per100[it] })
    }
    @Test fun everyRequestCarriesModelPhotoTextAndKey() = Provider.entries.forEach {
        val r = Estimator.request(it, AiModel("MODEL", "M"), "SECRET", "Pizza", listOf("PHOTO"))
        val body = r.body.toString()
        assertTrue("$it model", "MODEL" in r.url + body)
        assertTrue("$it photo", "PHOTO" in body); assertTrue("$it text", "\"Pizza\"" in body); assertTrue("$it schema", "carbs_per_100g" in body)
        assertTrue("$it key", r.headers.values.any { v -> "SECRET" in v })
        assertFalse("$it sends a photo that is not there", "image/jpeg" in Estimator.request(it, AiModel("MODEL", "M"), "SECRET", "Pizza", emptyList()).body.toString())
    }
    @Test fun everyErrorHasItsOwnExplanation() {
        fun problem(status: Int, body: String = "{}") = assertThrows(EstimateException::class.java) { Estimator.checked(HttpReply(status, body)) }.problem
        assertEquals(EstimateProblem.BAD_KEY, problem(403)); assertEquals(EstimateProblem.NO_CREDIT, problem(402))
        assertEquals(EstimateProblem.BUSY, problem(429)); assertEquals(EstimateProblem.BUSY, problem(503))
        assertEquals(EstimateProblem.MODEL_GONE, problem(400, """{"error":{"code":"model_not_found"}}"""))
        assertEquals(EstimateProblem.UNREADABLE, problem(200, "<html>"))
    }
    private fun kcal(v: Float) = Amounts.of(mapOf(Nutrient.KCAL to v))
    @Test fun blsMatchToleratesThirtyPercentOrTwentyKcal() {
        assertTrue(Estimator.plausible(kcal(100f), kcal(140f))); assertFalse(Estimator.plausible(kcal(100f), kcal(145f)))
        assertTrue(Estimator.plausible(kcal(12f), kcal(30f))); assertFalse(Estimator.plausible(kcal(12f), kcal(34f)))
    }
    @Test fun anEstimateLineUsesTheChosenValues() {
        val bls = Food(source = Source.BLS, externalId = "x", nameDe = "R", nameEn = "R", per100 = kcal(100f))
        val line = EstimateLine(EstimatedFood("Reis", "Rice", 150f, kcal(120f)), bls, 150f)
        assertEquals(100f, line.per100[Nutrient.KCAL]); assertEquals(120f, line.copy(useBls = false).per100[Nutrient.KCAL])
        assertEquals(120f, EstimateLine(line.seen, null, 150f).per100[Nutrient.KCAL])
    }
    @Test fun impossibleMacrosAreUnknownAndEndlessNamesAreCut() {
        val body = """{"foods":[{"name_de":"${"x".repeat(5000)}","name_en":"A","grams":5,"kcal_per_100g":100,"protein_per_100g":101,"fat_per_100g":100}]}"""
        val food = ok(Provider.CLAUDE, """{"stop_reason":"end_turn","content":[{"type":"text","text":${JsonPrimitive(body)}}]}""").single()
        assertEquals(200, food.nameDe.length); assertNull(food.per100[Nutrient.PROTEIN]); assertEquals(100f, food.per100[Nutrient.FAT])
    }
    @Test fun aModelNameCannotChangeTheAddress() {
        val url = Estimator.request(Provider.GEMINI, AiModel("../../v1/files?x=1#", "M"), "SECRET", "Pizza", emptyList()).url
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/..%2F..%2Fv1%2Ffiles%3Fx%3D1%23:generateContent", url)
    }
}
