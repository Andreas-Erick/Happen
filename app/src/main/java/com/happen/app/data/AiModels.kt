package com.happen.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** [effort] says whether Claude accepts the effort setting on this model. [endsOn] is an announced shutdown date. */
@Serializable
data class AiModel(val id: String, val name: String, val effort: Boolean = false, val endsOn: String? = null) {
    /** False only in a damaged or tampered backup. The app could not show such a date. */
    val hasValidDate get() = endsOn == null || runCatching { LocalDate.parse(endsOn) }.isSuccess
}

/** What a scan changed. [replaced] is a chosen model that is gone while the default still exists. */
data class ScanResult(val settings: Settings, val added: List<AiModel>, val removed: List<AiModel>, val replaced: AiModel?, val chosenIsGone: Boolean)

object AiModels {
    val DEFAULTS = mapOf(
        Provider.CLAUDE to AiModel("claude-opus-5-6", "Claude Opus 5.6", effort = true),
        Provider.OPENAI to AiModel("gpt-6.3-astra", "gpt-6.3-astra"),
        Provider.GEMINI to AiModel("gemini-3.8-flash", "Gemini 3.8 Flash"),
    )

    /** OpenAI and Google do not say what a model can do, so other kinds are recognised by name. */
    private val OTHER_KINDS = Regex("image|banana|audio|realtime|live|transcribe|tts|speech|search|instruct|embedding|moderation|robotics|computer-use|codex|research")
    private val TOO_OLD = Regex("gpt-(3\\.5|4)(-.*)?")
    private val SNAPSHOT = Regex("-\\d{4}-\\d{2}-\\d{2}$")

    /** Lists the models this key can use for estimates, newest first where the provider says so. */
    suspend fun scan(provider: Provider, key: String): List<AiModel> {
        val (url, headers) = when (provider) {
            Provider.CLAUDE -> "https://api.anthropic.com/v1/models?limit=1000" to mapOf("x-api-key" to key, "anthropic-version" to "2026-10-21")
            Provider.OPENAI -> "https://api.openai.com/v1/models" to mapOf("Authorization" to "Bearer $key")
            Provider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000" to mapOf("x-goog-api-key" to key)
        }
        val reply = try {
            http(url, headers)
        } catch (e: IOException) {
            throw EstimateException(EstimateProblem.OFFLINE, cause = e)
        } catch (e: IllegalArgumentException) { // a key with characters that no header may contain
            throw EstimateException(EstimateProblem.BAD_KEY, "key=bad_characters")
        }
        return parse(provider, reply, LocalDate.now())
    }

    fun parse(provider: Provider, reply: HttpReply, today: LocalDate): List<AiModel> {
        val root = Estimator.checked(reply)
        val models = when (provider) {
            Provider.CLAUDE -> root.list("data").filter { m ->
                m.text("lifecycle") != "retired" && m.supports("image_input") && m.supports("structured_outputs")
            }.mapNotNull { m ->
                val id = m.text("id") ?: return@mapNotNull null
                AiModel(id, m.text("display_name") ?: id, m.supports("effort"), m.text("retires_at")?.let(::dateOf))
            }
            Provider.OPENAI -> {
                val all = root.list("data").filter { m -> stillOffered(m.text("shutdown_date")?.let(::dateOf), today) && m.text("id")?.let { it.startsWith("gpt-") && !OTHER_KINDS.containsMatchIn(it) && !TOO_OLD.matches(it) } == true }
                val ids = all.mapNotNull { it.text("id") }.toSet()
                all.filterNot { m -> m.text("id")!!.let { SNAPSHOT.containsMatchIn(it) && it.replace(SNAPSHOT, "") in ids } }
                    .sortedByDescending { it.text("created")?.toLongOrNull() ?: 0 }
                    .map { m -> m.text("id")!!.let { AiModel(it, it, endsOn = m.text("shutdown_date")?.let(::dateOf)) } }
            }
            Provider.GEMINI -> root.list("models").filter { m ->
                (m["supportedGenerationMethods"] as? JsonArray).orEmpty().any { (it as? JsonPrimitive)?.contentOrNull == "generateContent" }
            }.mapNotNull { m ->
                val id = m.text("name")?.removePrefix("models/") ?: return@mapNotNull null
                if (id.startsWith("gemini-") && !OTHER_KINDS.containsMatchIn(id)) AiModel(id, m.text("displayName") ?: id) else null
            }
        }.filter { stillOffered(it.endsOn, today) }.distinctBy { it.id }
        if (models.isEmpty()) throw EstimateException(EstimateProblem.UNREADABLE, "usable=0 listed=${root.list("data").size + root.list("models").size}") // never wipe the known list
        return models
    }

    /** Keeps the chosen model while it exists, otherwise goes back to the default if that is still offered. */
    fun apply(settings: Settings, provider: Provider, found: List<AiModel>): ScanResult {
        val before = settings.modelLists[provider].orEmpty()
        val ids = found.map { it.id }.toSet()
        val chosen = settings.model(provider)
        val next = found.find { it.id == chosen.id } ?: found.find { it.id == DEFAULTS.getValue(provider).id }
        return ScanResult(
            settings = settings.copy(modelLists = settings.modelLists + (provider to found), models = if (next == null) settings.models else settings.models + (provider to next)),
            added = if (before.isEmpty()) emptyList() else found.filter { f -> before.none { it.id == f.id } },
            removed = before.filter { it.id !in ids },
            replaced = chosen.takeIf { next != null && next.id != it.id },
            chosenIsGone = next == null,
        )
    }

    private fun stillOffered(endsOn: String?, today: LocalDate) = endsOn == null || LocalDate.parse(endsOn) > today

    private fun dateOf(text: String): String? = try {
        if ('T' in text) Instant.parse(text).toString().take(10) else LocalDate.parse(text).toString()
    } catch (e: DateTimeParseException) { null }

    private fun JsonObject.supports(capability: String): Boolean =
        (((this["capabilities"] as? JsonObject)?.get(capability) as? JsonObject)?.get("supported") as? JsonPrimitive)?.booleanOrNull == true
}
