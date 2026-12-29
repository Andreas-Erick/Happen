package com.happen.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.happen.app.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Everything here goes into backups. API keys are stored separately and do not. */
@Serializable
data class Settings(
    val accent: String = "ROTKOHL",
    val listView: Boolean = false,
    val provider: Provider = Provider.CLAUDE,
    val models: Map<Provider, AiModel> = emptyMap(),
    /** What the last scan found, per provider. */
    val modelLists: Map<Provider, List<AiModel>> = emptyMap(),
    val sex: Sex? = null,
    val birthYear: Int? = null,
    val heightCm: Float? = null,
    val postmenopausal: Boolean = false,
    val activity: Activity = Activity.LOW,
    val direction: Direction = Direction.MAINTAIN,
    val kgPerWeek: Float = 0f,
    /** Nutrient position to a Target set by hand. */
    val ownTargets: Map<Int, Float> = emptyMap(),
    val adjustmentSnoozedUntil: Long = 0,
    /** Both are set when the Goal has a Goal Weight and Goal Date instead of a pace. */
    val goalWeight: Float? = null,
    val goalDate: Long? = null,
    /** The Day the Goal was last changed. */
    val goalSince: Long = 0,
    /** Set during pregnancy, breastfeeding or with an eating disorder. Nothing about weight is suggested then. */
    val coachingOff: Boolean = false,
    val strengthTraining: Boolean = false,
    /** The Kept Weight, while the Goal is to maintain. */
    val keptWeight: Float? = null,
) {
    val goal get() = Goal(
        direction, if (direction == Direction.MAINTAIN) 0f else kgPerWeek,
        if (direction == Direction.MAINTAIN || goalWeight == null || goalDate == null) null else GoalWeight(goalWeight, goalDate), goalSince,
    )

    /** True while Sitos helps to lose weight. */
    val losing get() = direction == Direction.LOSE && !coachingOff

    /** True while the protein Target allows for strength training. */
    val training get() = strengthTraining && !coachingOff

    /** Remembers [kg] when maintaining starts, and forgets it when it ends. */
    fun keeping(kg: Float?) = copy(keptWeight = if (direction == Direction.MAINTAIN && !coachingOff) keptWeight ?: kg else null)

    fun model(provider: Provider) = models[provider] ?: AiModels.DEFAULTS.getValue(provider)

    fun profile(weightKg: Float?, year: Int): Profile? {
        return Profile(sex ?: return null, year - (birthYear ?: return null), heightCm ?: return null, weightKg ?: return null, activity, postmenopausal)
    }
}

private val Context.store by preferencesDataStore("settings")
private val settingsKey = stringPreferencesKey("settings")
internal val lenientJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

class SettingsStore(private val context: Context) {
    val settings: Flow<Settings> = context.store.data.map { p ->
        p[settingsKey]?.let { lenientJson.decodeFromString<Settings>(it) } ?: Settings()
    }
    val providersWithKey: Flow<Set<Provider>> =
        context.store.data.map { p -> Provider.entries.filter { p[keyFor(it)] != null }.toSet() }

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { p ->
            val current = p[settingsKey]?.let { lenientJson.decodeFromString<Settings>(it) } ?: Settings()
            p[settingsKey] = Json.encodeToString(change(current))
        }
    }

    suspend fun setApiKey(provider: Provider, key: String?) {
        context.store.edit { p -> if (key.isNullOrBlank()) p.remove(keyFor(provider)) else p[keyFor(provider)] = encrypt(key.trim()) }
    }

    /** Null if there is no key, or if it can no longer be decrypted and must be entered again. */
    suspend fun apiKey(provider: Provider): String? = withContext(Dispatchers.Default) {
        context.store.data.first()[keyFor(provider)]?.let { runCatching { decrypt(it) }.onFailure { e -> ErrorLog.add("key.decrypt $provider", e) }.getOrNull() }
    }

    private fun keyFor(provider: Provider) = stringPreferencesKey("key_${provider.name}")

    private fun secret(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secret()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(text: String): String {
        val bytes = Base64.decode(text, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    }

    private companion object {
        const val ALIAS = "happen_api_keys"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
