package dev.zen.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

interface ActiveSessionDataStore {
    val snapshot: Flow<ActiveSessionSnapshot?>

    suspend fun get(): ActiveSessionSnapshot?

    suspend fun save(snapshot: ActiveSessionSnapshot)

    suspend fun clear()
}

@Singleton
class ActiveSessionDataStoreImpl
@Inject
constructor(
    @param:ActiveSessionPrefs private val dataStore: DataStore<Preferences>,
) : ActiveSessionDataStore {
    override val snapshot: Flow<ActiveSessionSnapshot?> =
        dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .map { prefs -> prefs.toSnapshot() }

    override suspend fun get(): ActiveSessionSnapshot? = snapshot.first()

    override suspend fun save(snapshot: ActiveSessionSnapshot) {
        dataStore.edit { prefs ->
            prefs[KEY_TOKEN] = snapshot.token
            prefs[KEY_SEQUENCE_ID] = snapshot.sequenceId
            prefs[KEY_SEQUENCE_NAME] = snapshot.sequenceName
            prefs[KEY_BOOT_COUNT] = snapshot.bootCount
            prefs[KEY_SAVED_AT_WALL_MS] = snapshot.savedAtWallMs
            if (snapshot.plannedEndWallMs != null) {
                prefs[KEY_PLANNED_END_WALL_MS] = snapshot.plannedEndWallMs
            } else {
                prefs.remove(KEY_PLANNED_END_WALL_MS)
            }
            prefs[KEY_PAYLOAD_JSON] = snapshot.payloadJson
        }
    }

    override suspend fun clear() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private fun Preferences.toSnapshot(): ActiveSessionSnapshot? {
        val token = this[KEY_TOKEN] ?: return null
        val payloadJson = this[KEY_PAYLOAD_JSON] ?: return null
        return ActiveSessionSnapshot(
            token = token,
            sequenceId = this[KEY_SEQUENCE_ID] ?: 0L,
            sequenceName = this[KEY_SEQUENCE_NAME] ?: "",
            bootCount = this[KEY_BOOT_COUNT] ?: 0,
            savedAtWallMs = this[KEY_SAVED_AT_WALL_MS] ?: 0L,
            plannedEndWallMs = this[KEY_PLANNED_END_WALL_MS],
            payloadJson = payloadJson,
        )
    }

    private companion object {
        val KEY_TOKEN = stringPreferencesKey("token")
        val KEY_SEQUENCE_ID = longPreferencesKey("sequence_id")
        val KEY_SEQUENCE_NAME = stringPreferencesKey("sequence_name")
        val KEY_BOOT_COUNT = intPreferencesKey("boot_count")
        val KEY_SAVED_AT_WALL_MS = longPreferencesKey("saved_at_wall_ms")
        val KEY_PLANNED_END_WALL_MS = longPreferencesKey("planned_end_wall_ms")
        val KEY_PAYLOAD_JSON = stringPreferencesKey("payload_json")
    }
}
