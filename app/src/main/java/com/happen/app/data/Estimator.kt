package com.happen.app.data

import com.happen.app.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.IOException
import java.net.URLEncoder
import kotlin.math.abs

enum class Provider { CLAUDE, OPENAI, GEMINI }

/** What the AI saw. [per100] is its own guess and is used only when no BLS Food fits. */
data class EstimatedFood(val nameDe: String, val nameEn: String, val grams: Float, val per100: Amounts)

enum class EstimateProblem { BAD_KEY, NO_CREDIT, BUSY, REFUSED, UNREADABLE, FAILED, OFFLINE, MODEL_GONE }
/** [detail] goes to the [ErrorLog]: only status numbers and fixed code words, never text from a reply. */
class EstimateException(val problem: EstimateProblem, val detail: String = "", cause: Throwable? = null) : Exception(problem.name, cause)

private const val LONGEST_LABEL = 80

/** One request format per provider, all asking for the same JSON. */
object Estimator {
    /** Only these are documented to accept a fallback model. Others, including new ones, run without. */
    private val WITH_FALLBACK = setOf(
        "claude-opus-5-6", "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-6", "claude-sonnet-5-5", "claude-fable-5-2", "claude-fable-5-1",
    )

    /** What to ask for: the same request formats serve meals and Supplement labels. */
    class Task(val name: String, val instructions: String, val defaultText: String, val schema: JsonObject)

    private fun objectOf(vararg properties: Pair<String, JsonObject>) = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { properties.forEach { (name, schema) -> put(name, schema) } }
        putJsonArray("required") { properties.forEach { add(it.first) } }
        put("additionalProperties", false)
    }
    private fun listOfObjects(item: JsonObject) = buildJsonObject { put("type", "array"); put("items", item) }
    private fun oneOf(words: List<String>) = buildJsonObject { put("type", "string"); putJsonArray("enum") { words.forEach { add(it) } } }
    private val text = buildJsonObject { put("type", "string") }
    private val number = buildJsonObject { put("type", "number") }

    private val MEAL = Task(
        "meal",
        "You estimate meals for a food diary. List each food that is eaten, split mixed dishes into their main parts " +
            "only when the parts are clearly separate, and include visible fats, sauces and drinks. Estimate the edible " +
            "weight in grams as served. Name each food in plain generic German (name_de) and English (name_en), the way a " +
            "national food composition table would, including the preparation, for example 'Reis gekocht' and 'Rice boiled'. " +
            "Give energy and macronutrients per 100 g as served. If there is no food, return an empty list.",
        "Estimate the meal in this photo.",
        objectOf(
            "foods" to listOfObjects(
                objectOf(
                    "name_de" to text, "name_en" to text, "grams" to number, "kcal_per_100g" to number,
                    "protein_per_100g" to number, "carbs_per_100g" to number, "fat_per_100g" to number,
                ),
            ),
        ),
    )

    private const val OTHER = "OTHER"

    val LABEL = Task(
        "supplement_label",
        "You read the label of a dietary supplement. Copy only what is printed, never guess or add from memory. " +
            "Several photos show different sides or close-ups of the same pack: combine them and list each substance once. " +
            "product_name is the name on the pack. unit is what a dose is counted in. stated_for_units is the number of these units " +
            "the printed amounts are for, for example 2 when the table says 'per 2 capsules'. List every substance with an amount, " +
            "without energy, macronutrients and percentages. When the amount of the substance itself and of its compound are both " +
            "printed, take the substance itself, for example magnesium and not magnesium citrate. If only the compound has an amount, " +
            "use OTHER with the compound as name. When an amount is printed in two units, take the one in µg, mg or g. Niacin " +
            "without a form is NICOTINAMIDE, vitamin A is VITAMIN_A unless the amount is given for beta-carotene, vitamin E in mg is " +
            "VITAMIN_E, vitamin D without a form is VITAMIN_D3 and vitamin K without a form is VITAMIN_K1. Use OTHER for substances " +
            "that are not in the list. name is always the name as printed. BILLION is for bacterial cultures in billions. " +
            "If there is no readable supplement label, return an empty list of amounts.",
        "Read the supplement label.",
        objectOf(
            "product_name" to text, "unit" to oneOf(DoseUnit.entries.map { it.name }), "stated_for_units" to number,
            "amounts" to listOfObjects(
                objectOf(
                    "substance" to oneOf(Substance.entries.map { it.name } + OTHER), "name" to text, "amount" to number,
                    "unit" to oneOf(LabelUnit.entries.map { it.name }),
                ),
            ),
        ),
    )

    class Request(val url: String, val headers: Map<String, String>, val body: JsonObject)

    /** [photos] are JPEGs in Base64. */
    fun request(provider: Provider, model: AiModel, key: String, description: String, photos: List<String>, task: Task = MEAL): Request {
        val text = description.ifBlank { task.defaultText }
        return when (provider) {
            Provider.CLAUDE -> Request(
                "https://api.anthropic.com/v1/messages",
                mapOf("x-api-key" to key, "anthropic-version" to "2026-10-21") +
                    if (model.id in WITH_FALLBACK) mapOf("anthropic-beta" to "server-side-fallback-2026-07-01") else emptyMap(),
                buildJsonObject {
                    put("model", model.id)
                    put("max_tokens", 16000)
                    if (model.id in WITH_FALLBACK) put("fallbacks", "default")
                    put("system", task.instructions)
                    putJsonObject("output_config") {
                        if (model.effort) put("effort", "medium")
                        putJsonObject("format") { put("type", "json_schema"); put("schema", task.schema) }
                    }
                    putJsonArray("messages") {
                        addJsonObject {
                            put("role", "user")
                            putJsonArray("content") {
                                photos.forEach { photo -> addJsonObject {
                                    put("type", "image")
                                    putJsonObject("source") {
                                        put("type", "base64"); put("media_type", "image/jpeg"); put("data", photo)
                                    }
                                } }
                                addJsonObject { put("type", "text"); put("text", text) }
                            }
                        }
                    }
                },
            )
            Provider.OPENAI -> Request(
                "https://api.openai.com/v1/responses",
                mapOf("Authorization" to "Bearer $key"),
                buildJsonObject {
                    put("model", model.id)
                    put("store", false)
                    put("instructions", task.instructions)
                    putJsonArray("input") {
                        addJsonObject {
                            put("role", "user")
                            putJsonArray("content") {
                                photos.forEach { photo -> addJsonObject {
                                    put("type", "input_image"); put("image_url", "data:image/jpeg;base64,$photo")
                                } }
                                addJsonObject { put("type", "input_text"); put("text", text) }
                            }
                        }
                    }
                    putJsonObject("text") {
                        putJsonObject("format") {
                            put("type", "json_schema"); put("name", task.name); put("strict", true); put("schema", task.schema)
                        }
                    }
                },
            )
            Provider.GEMINI -> Request(
                "https://generativelanguage.googleapis.com/v1beta/models/${URLEncoder.encode(model.id, "UTF-8")}:generateContent",
                mapOf("x-goog-api-key" to key),
                buildJsonObject {
                    putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", task.instructions) } } }
                    putJsonArray("contents") {
                        addJsonObject {
                            put("role", "user")
                            putJsonArray("parts") {
                                photos.forEach { photo -> addJsonObject {
                                    putJsonObject("inlineData") { put("mimeType", "image/jpeg"); put("data", photo) }
                                } }
                                addJsonObject { put("text", text) }
                            }
                        }
                    }
                    putJsonObject("generationConfig") {
                        putJsonObject("responseFormat") {
                            putJsonObject("text") { put("mimeType", "APPLICATION_JSON"); put("schema", task.schema) }
                        }
                    }
                },
            )
        }
    }

    suspend fun estimate(provider: Provider, model: AiModel, key: String, description: String, jpegBase64: String?): List<EstimatedFood> =
        withContext(Dispatchers.Default) { parse(provider, send(request(provider, model, key, description, listOfNotNull(jpegBase64)))) }

    suspend fun readLabel(provider: Provider, model: AiModel, key: String, photos: List<String>): Supplement? =
        withContext(Dispatchers.Default) { parseLabel(provider, send(request(provider, model, key, "", photos, LABEL))) }

    private suspend fun send(r: Request): HttpReply =
        try {
            http(r.url, r.headers, r.body.toString(), readTimeoutMs = 120_000)
        } catch (e: IOException) {
            throw EstimateException(EstimateProblem.OFFLINE, cause = e)
        } catch (e: IllegalArgumentException) { // a key with characters that no header may contain
            throw EstimateException(EstimateProblem.BAD_KEY, "key=bad_characters")
        }

    /** The JSON of a successful reply. Any other reply becomes an [EstimateException]. */
    fun checked(reply: HttpReply): JsonObject {
        val root = runCatching { Json.parseToJsonElement(reply.body).jsonObject }.getOrNull()
        if (reply.status !in 200..299) throw EstimateException(problemFor(reply.status, root), detail(reply.status, root))
        return root ?: throw EstimateException(EstimateProblem.UNREADABLE, detail(reply.status, null))
    }

    fun parse(provider: Provider, reply: HttpReply): List<EstimatedFood> = answer(provider, reply) { it.list("foods").mapNotNull(::toFood) }

    /** A Supplement to check before saving, or null if no amounts could be read. */
    fun parseLabel(provider: Provider, reply: HttpReply): Supplement? = answer(provider, reply) { o ->
        val amounts = o.list("amounts").mapNotNull(::toStated).take(LONGEST_LABEL)
        val per = o.text("stated_for_units")?.toFloatOrNull()?.takeIf { it > 0 && it <= 1000 } ?: 1f
        if (amounts.isEmpty()) null
        else Supplement(name = o.text("product_name").orEmpty().take(LONGEST_NAME), unit = DoseUnit.entries.find { it.name == o.text("unit") } ?: DoseUnit.PIECE, dose = per, per = per, amounts = amounts)
    }

    private fun toStated(o: JsonObject): StatedAmount? {
        val amount = o.text("amount")?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
        val unit = LabelUnit.entries.find { it.name == o.text("unit") } ?: return null
        val substance = Substance.entries.find { it.name == o.text("substance") }?.takeIf { unit in it.units }
        val name = o.text("name").orEmpty().trim().take(LONGEST_NAME)
        return if (substance == null && name.isEmpty()) null else StatedAmount(substance, if (substance == null) name else "", amount, unit)
    }

    private fun <T> answer(provider: Provider, reply: HttpReply, read: (JsonObject) -> T): T {
        val root = checked(reply)
        val text = when (provider) {
            Provider.CLAUDE -> when (root.text("stop_reason")) {
                "end_turn" -> root.list("content").lastOrNull { it.text("type") == "text" }?.text("text")
                "refusal" -> throw EstimateException(EstimateProblem.REFUSED, "stop=${stopReason(root)}")
                else -> null
            }
            Provider.OPENAI -> {
                val parts = root.list("output").filter { it.text("type") == "message" }.flatMap { it.list("content") }
                if (parts.any { it.text("type") == "refusal" }) throw EstimateException(EstimateProblem.REFUSED, "stop=${stopReason(root)}")
                if (root.text("status") == "completed") parts.lastOrNull { it.text("type") == "output_text" }?.text("text") else null
            }
            Provider.GEMINI -> {
                val candidate = root.list("candidates").firstOrNull() ?: throw EstimateException(EstimateProblem.REFUSED, "stop=${stopReason(root)}")
                if (candidate.text("finishReason") != "STOP") null
                else (candidate["content"] as? JsonObject)?.list("parts")
                    ?.filter { (it["thought"] as? JsonPrimitive)?.booleanOrNull != true }
                    ?.mapNotNull { it.text("text") }?.joinToString("")
            }
        } ?: throw EstimateException(EstimateProblem.UNREADABLE, "stop=${stopReason(root)}")
        return runCatching { read(Json.parseToJsonElement(text).jsonObject) }
            .getOrElse { throw EstimateException(EstimateProblem.UNREADABLE, "answer=not_the_agreed_json", it) }
    }

    /** Providers use fixed words here. Anything else, such as a quoted key, does not match. */
    private val CODE_WORD = Regex("[A-Za-z_]{1,40}")

    private fun detail(status: Int, root: JsonObject?): String {
        val error = root?.get("error") as? JsonObject
        val words = listOf("type", "code", "status").mapNotNull { error?.text(it) } + error?.list("details").orEmpty().mapNotNull { it.text("reason") }
        return "status=$status json=${root != null} codes=${words.filter(CODE_WORD::matches)}"
    }

    private fun stopReason(root: JsonObject): String = listOfNotNull(
        root.text("stop_reason"), (root["incomplete_details"] as? JsonObject)?.text("reason"), root.text("status"),
        root.list("candidates").firstOrNull()?.text("finishReason"), (root["promptFeedback"] as? JsonObject)?.text("blockReason"),
    ).firstOrNull(CODE_WORD::matches) ?: "none"

    private fun problemFor(status: Int, root: JsonObject?): EstimateProblem {
        val error = root?.get("error") as? JsonObject
        val details = error?.list("details").orEmpty().mapNotNull { it.text("reason") }
        return when {
            status == 401 || status == 403 || "API_KEY_INVALID" in details -> EstimateProblem.BAD_KEY
            status == 404 || error?.text("code") == "model_not_found" -> EstimateProblem.MODEL_GONE
            status == 402 || error?.text("code") == "insufficient_quota" -> EstimateProblem.NO_CREDIT
            status == 429 || status == 503 || status == 529 -> EstimateProblem.BUSY
            else -> EstimateProblem.FAILED
        }
    }

    private fun toFood(o: JsonObject): EstimatedFood? {
        fun number(key: String) = o.text(key)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }
        val grams = number("grams")?.takeIf { it > 0 } ?: return null
        fun name(key: String) = o.text(key)?.take(LONGEST_NAME)?.ifBlank { null }
        val de = name("name_de") ?: return null
        val known = listOf(
            Nutrient.KCAL to number("kcal_per_100g")?.takeIf { it <= 900 }, Nutrient.PROTEIN to number("protein_per_100g")?.takeIf { it <= 100 },
            Nutrient.CARBS to number("carbs_per_100g")?.takeIf { it <= 100 }, Nutrient.FAT to number("fat_per_100g")?.takeIf { it <= 100 },
        ).mapNotNull { (n, v) -> v?.let { n to it } }.toMap()
        return EstimatedFood(de, name("name_en") ?: de, grams, Amounts.of(known))
    }

    /** A BLS Food replaces the AI's numbers only if its energy is close to what the AI expected. */
    fun plausible(bls: Amounts, estimate: Amounts): Boolean {
        val a = bls[Nutrient.KCAL] ?: return false
        val b = estimate[Nutrient.KCAL] ?: return false
        return abs(a - b) <= maxOf(20f, 0.3f * maxOf(a, b))
    }

}

internal fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.list(key: String) = (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
