package com.happen.app.data

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AiModelsTest {
    private val today = LocalDate.of(2026, 12, 26)
    private fun ids(provider: Provider, body: String) = AiModels.parse(provider, HttpReply(200, body), today).map { it.id }
    private fun claude(id: String, image: Boolean = true, json: Boolean = true, lifecycle: String = "active", retires: String = "null") =
        """{"id":"$id","display_name":"N $id","lifecycle":"$lifecycle","retires_at":$retires,"capabilities":{"image_input":{"supported":$image},"structured_outputs":{"supported":$json},"effort":{"supported":true}}}"""

    @Test fun claudeKeepsOnlyModelsThatCanDoTheJob() = assertEquals(
        listOf("good", "leaving"),
        ids(Provider.CLAUDE, """{"data":[${claude("good")},${claude("blind", image = false)},${claude("free", json = false)},${claude("old", lifecycle = "retired")},
            ${claude("leaving", lifecycle = "deprecated", retires = "\"2027-02-01T00:00:00Z\"")},${claude("gone", retires = "\"2026-12-01T00:00:00Z\"")},{"id":"unknown","capabilities":null}]}"""),
    )
    @Test fun openAiSkipsOtherKindsSnapshotsAndShutDownModels() = assertEquals(
        listOf("gpt-7", "gpt-6-luna"),
        ids(Provider.OPENAI, """{"data":[{"id":"gpt-6-luna","created":5,"shutdown_date":null},{"id":"gpt-7","created":9},{"id":"gpt-7-2026-12-01","created":9},
            {"id":"gpt-4","created":1},{"id":"gpt-4-turbo","created":1},{"id":"gpt-image-3","created":9},{"id":"gpt-realtime-2","created":9},{"id":"text-embedding-3","created":9},{"id":"gpt-5","created":3,"shutdown_date":"2026-12-26"}]}"""),
    )
    @Test fun aDatedModelStaysWhenItsShortNameHasEnded() = assertEquals(
        listOf("gpt-6-2026-05-01"),
        ids(Provider.OPENAI, """{"data":[{"id":"gpt-6","created":5,"shutdown_date":"2026-12-01"},{"id":"gpt-6-2026-05-01","created":5}]}"""),
    )
    @Test fun geminiNeedsGenerateContent() = assertEquals(
        listOf("gemini-4-flash"),
        ids(Provider.GEMINI, """{"models":[{"name":"models/gemini-4-flash","displayName":"Gemini 4 Flash","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-4-flash-image","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-embedding-2","supportedGenerationMethods":["embedContent"]},{"name":"models/gemma-5","supportedGenerationMethods":["generateContent"]}]}"""),
    )
    @Test fun anEmptyOrFailedScanNeverReplacesTheList() {
        fun problem(status: Int, body: String) = assertThrows(EstimateException::class.java) { AiModels.parse(Provider.OPENAI, HttpReply(status, body), today) }.problem
        assertEquals(EstimateProblem.UNREADABLE, problem(200, """{"data":[]}"""))
        assertEquals(EstimateProblem.BAD_KEY, problem(401, "{}"))
    }

    private fun model(id: String) = AiModel(id, id)
    private val default = AiModels.DEFAULTS.getValue(Provider.OPENAI)

    @Test fun reportsNewAndRemovedModelsAndKeepsTheChoice() {
        val s = Settings(models = mapOf(Provider.OPENAI to model("a")), modelLists = mapOf(Provider.OPENAI to listOf(model("a"), model("b"))))
        val r = AiModels.apply(s, Provider.OPENAI, listOf(model("a"), model("c")))
        assertEquals(listOf(model("c")), r.added); assertEquals(listOf(model("b")), r.removed)
        assertEquals("a", r.settings.model(Provider.OPENAI).id); assertNull(r.replaced); assertFalse(r.chosenIsGone)
    }
    @Test fun aRemovedChoiceFallsBackToTheDefault() {
        val r = AiModels.apply(Settings(models = mapOf(Provider.OPENAI to model("a"))), Provider.OPENAI, listOf(default, model("c")))
        assertEquals(default.id, r.settings.model(Provider.OPENAI).id); assertEquals("a", r.replaced?.id)
        assertTrue("a first scan has nothing to compare with", r.added.isEmpty())
    }
    @Test fun withoutTheDefaultThePersonHasToChoose() {
        val r = AiModels.apply(Settings(), Provider.OPENAI, listOf(model("c")))
        assertTrue(r.chosenIsGone); assertEquals(default.id, r.settings.model(Provider.OPENAI).id)
    }
    @Test fun optionalClaudeSettingsAreOnlySentWhereSupported() {
        val known = Estimator.request(Provider.CLAUDE, AiModels.DEFAULTS.getValue(Provider.CLAUDE), "k", "x", emptyList())
        assertTrue("fallbacks" in known.body); assertTrue("effort" in known.body["output_config"]!!.jsonObject)
        val new = Estimator.request(Provider.CLAUDE, model("claude-new"), "k", "x", emptyList())
        assertFalse("fallbacks" in new.body); assertFalse("anthropic-beta" in new.headers); assertFalse("effort" in new.body["output_config"]!!.jsonObject)
    }
    @Test fun aMissingModelIsExplained() = assertEquals(
        EstimateProblem.MODEL_GONE,
        assertThrows(EstimateException::class.java) { Estimator.parse(Provider.CLAUDE, HttpReply(404, """{"error":{"type":"not_found_error"}}""")) }.problem,
    )
    @Test fun aScanLeavesOtherProvidersAloneAndRefreshesTheChoice() {
        val claude = listOf(model("c")); val leaving = model("a").copy(endsOn = "2027-02-01")
        val s = Settings(models = mapOf(Provider.CLAUDE to model("c"), Provider.OPENAI to model("a")), modelLists = mapOf(Provider.CLAUDE to claude))
        val r = AiModels.apply(s, Provider.OPENAI, listOf(leaving)).settings
        assertEquals(claude, r.modelLists[Provider.CLAUDE]); assertEquals(model("c"), r.model(Provider.CLAUDE)); assertEquals(leaving, r.model(Provider.OPENAI))
    }
    @Test fun aClaudeModelKeepsNameEffortAndShutdownDate() = assertEquals(
        listOf(AiModel("a", "A", effort = true, endsOn = "2027-02-01"), AiModel("b", "b")),
        AiModels.parse(Provider.CLAUDE, HttpReply(200, """{"data":[
            {"id":"a","display_name":"A","retires_at":"2027-02-01T00:00:00Z","capabilities":{"image_input":{"supported":true},"structured_outputs":{"supported":true},"effort":{"supported":true}}},
            {"id":"b","capabilities":{"image_input":{"supported":true},"structured_outputs":{"supported":true},"effort":{"supported":false}}}]}"""), today),
    )
}
