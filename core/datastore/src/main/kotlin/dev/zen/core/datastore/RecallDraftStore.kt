package dev.zen.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local first-light drafts (plan 0004 §7.2, U4). Stored in the non-backed-up `recall_drafts` file.
 *
 * Schema `1` is the only format this build writes. A newer schema is left untouched.
 */
interface RecallDraftStore {
    val promptNightId: Flow<Long?>

    fun observeDraft(nightId: Long): Flow<String>

    fun observePreferredOrigin(nightId: Long): Flow<String?>

    /** Chosen sleep source for each night. Empty when the schema is not this build's. */
    fun observePreferredOrigins(): Flow<Map<Long, String>>

    suspend fun saveDraft(nightId: Long, text: String, atWallMs: Long)

    /** Sanctum line for a night whose recall is still unanswered. */
    suspend fun markUnfinished(nightId: Long)

    suspend fun clearPrompt(nightId: Long)

    suspend fun setPreferredOrigin(nightId: Long, originId: String)

    suspend fun clearNight(nightId: Long)

    suspend fun clearAll()

    object None : RecallDraftStore {
        override val promptNightId: Flow<Long?> = flowOf(null)

        override fun observeDraft(nightId: Long): Flow<String> = flowOf("")

        override fun observePreferredOrigin(nightId: Long): Flow<String?> = flowOf(null)

        override fun observePreferredOrigins(): Flow<Map<Long, String>> = flowOf(emptyMap())

        override suspend fun saveDraft(nightId: Long, text: String, atWallMs: Long) = Unit

        override suspend fun markUnfinished(nightId: Long) = Unit

        override suspend fun clearPrompt(nightId: Long) = Unit

        override suspend fun setPreferredOrigin(nightId: Long, originId: String) = Unit

        override suspend fun clearNight(nightId: Long) = Unit

        override suspend fun clearAll() = Unit
    }
}

@Singleton
class RecallDraftStoreImpl
@Inject
constructor(
    @param:RecallDraftPrefs private val dataStore: DataStore<Preferences>,
) : RecallDraftStore {
    private val readable: Flow<Preferences?> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { prefs -> prefs.takeIf { schemaOf(it) == null || schemaOf(it) == SCHEMA } }

    override val promptNightId: Flow<Long?> = readable.map { prefs -> prefs?.get(KEY_PROMPT) }

    override fun observeDraft(nightId: Long): Flow<String> = readable.map { prefs -> prefs?.get(textKey(nightId)).orEmpty() }

    override fun observePreferredOrigin(nightId: Long): Flow<String?> = readable.map { prefs -> prefs?.get(originKey(nightId)) }

    override fun observePreferredOrigins(): Flow<Map<Long, String>> = readable.map { prefs ->
        if (prefs == null) return@map emptyMap()
        prefs.asMap().mapNotNull { (key, value) ->
            val name = key.name
            if (!name.startsWith(ORIGIN_PREFIX)) return@mapNotNull null
            val id = name.removePrefix(ORIGIN_PREFIX).toLongOrNull() ?: return@mapNotNull null
            val origin = value as? String ?: return@mapNotNull null
            id to origin
        }.toMap()
    }

    override suspend fun saveDraft(nightId: Long, text: String, atWallMs: Long) {
        if (!writable()) return
        dataStore.edit { prefs ->
            prefs[KEY_SCHEMA] = SCHEMA
            prefs[textKey(nightId)] = text.take(MAX_TEXT)
            prefs[atKey(nightId)] = atWallMs
            prefs[KEY_INDEX] = touchIndex(prefs[KEY_INDEX], nightId)
            dropOverflow(prefs)
        }
    }

    override suspend fun markUnfinished(nightId: Long) {
        if (!writable()) return
        dataStore.edit { prefs ->
            prefs[KEY_SCHEMA] = SCHEMA
            prefs[KEY_PROMPT] = nightId
        }
    }

    override suspend fun clearPrompt(nightId: Long) {
        if (!writable()) return
        dataStore.edit { prefs ->
            if (prefs[KEY_PROMPT] == nightId) prefs.remove(KEY_PROMPT)
        }
    }

    override suspend fun setPreferredOrigin(nightId: Long, originId: String) {
        if (!writable() || originId.isEmpty()) return
        dataStore.edit { prefs ->
            prefs[KEY_SCHEMA] = SCHEMA
            prefs[originKey(nightId)] = originId.take(MAX_ORIGIN)
        }
    }

    override suspend fun clearNight(nightId: Long) {
        if (!writable()) return
        dataStore.edit { prefs ->
            prefs.remove(textKey(nightId))
            prefs.remove(atKey(nightId))
            prefs.remove(originKey(nightId))
            if (prefs[KEY_PROMPT] == nightId) prefs.remove(KEY_PROMPT)
            prefs[KEY_INDEX] = indexIds(prefs[KEY_INDEX]).filterNot { it == nightId }.joinToString(",")
        }
    }

    override suspend fun clearAll() {
        if (!writable()) return
        dataStore.edit { it.clear() }
    }

    private suspend fun writable(): Boolean = try {
        val schema = schemaOf(dataStore.data.first())
        schema == null || schema == SCHEMA
    } catch (_: IOException) {
        false
    }

    private fun touchIndex(raw: String?, nightId: Long): String {
        val ids = indexIds(raw).filterNot { it == nightId }
        return (listOf(nightId) + ids).joinToString(",")
    }

    private fun dropOverflow(prefs: MutablePreferences) {
        val ids = indexIds(prefs[KEY_INDEX])
        if (ids.size <= MAX_DRAFTS) return
        ids.drop(MAX_DRAFTS).forEach { id ->
            prefs.remove(textKey(id))
            prefs.remove(atKey(id))
            prefs.remove(originKey(id))
        }
        prefs[KEY_INDEX] = ids.take(MAX_DRAFTS).joinToString(",")
    }

    private fun schemaOf(prefs: Preferences): Int? = prefs[KEY_SCHEMA]

    private fun indexIds(raw: String?): List<Long> = raw.orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    private fun textKey(nightId: Long) = stringPreferencesKey("text_$nightId")

    private fun atKey(nightId: Long) = longPreferencesKey("at_$nightId")

    private fun originKey(nightId: Long) = stringPreferencesKey("$ORIGIN_PREFIX$nightId")

    private companion object {
        const val SCHEMA = 1
        const val MAX_TEXT = 4_000
        const val MAX_ORIGIN = 200
        const val MAX_DRAFTS = 24
        const val ORIGIN_PREFIX = "origin_"
        val KEY_SCHEMA = intPreferencesKey("schema")
        val KEY_PROMPT = longPreferencesKey("prompt_night_id")
        val KEY_INDEX = stringPreferencesKey("draft_index")
    }
}
