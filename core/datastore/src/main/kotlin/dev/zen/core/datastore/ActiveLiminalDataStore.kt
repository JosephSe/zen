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

/** The in-flight Liminal night (plan 0002 §7), kept in the non-backed-up `active_liminal` file. */
data class ActiveLiminalSnapshot(
    val token: String,
    val bootCount: Int,
    val savedAtWallMs: Long,
    /** When the night completes by itself; `null` while a WBTB night's end is still open. */
    val plannedEndWallMs: Long?,
    val payloadJson: String,
)

interface ActiveLiminalDataStore {
    val snapshot: Flow<ActiveLiminalSnapshot?>

    suspend fun get(): ActiveLiminalSnapshot?

    suspend fun save(snapshot: ActiveLiminalSnapshot)

    suspend fun clear()
}

@Singleton
class ActiveLiminalDataStoreImpl
@Inject
constructor(
    @param:ActiveLiminalPrefs private val dataStore: DataStore<Preferences>,
) : ActiveLiminalDataStore {
    override val snapshot: Flow<ActiveLiminalSnapshot?> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { prefs -> prefs.toSnapshot() }

    override suspend fun get(): ActiveLiminalSnapshot? = snapshot.first()

    override suspend fun save(snapshot: ActiveLiminalSnapshot) {
        dataStore.edit { prefs ->
            prefs[KEY_TOKEN] = snapshot.token
            prefs[KEY_BOOT_COUNT] = snapshot.bootCount
            prefs[KEY_SAVED_AT_WALL_MS] = snapshot.savedAtWallMs
            if (snapshot.plannedEndWallMs != null) prefs[KEY_PLANNED_END_WALL_MS] = snapshot.plannedEndWallMs else prefs.remove(KEY_PLANNED_END_WALL_MS)
            prefs[KEY_PAYLOAD_JSON] = snapshot.payloadJson
        }
    }

    override suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private fun Preferences.toSnapshot(): ActiveLiminalSnapshot? {
        val token = this[KEY_TOKEN] ?: return null
        val payload = this[KEY_PAYLOAD_JSON] ?: return null
        return ActiveLiminalSnapshot(
            token = token,
            bootCount = this[KEY_BOOT_COUNT] ?: 0,
            savedAtWallMs = this[KEY_SAVED_AT_WALL_MS] ?: 0L,
            plannedEndWallMs = this[KEY_PLANNED_END_WALL_MS],
            payloadJson = payload,
        )
    }

    private companion object {
        val KEY_TOKEN = stringPreferencesKey("token")
        val KEY_BOOT_COUNT = intPreferencesKey("boot_count")
        val KEY_SAVED_AT_WALL_MS = longPreferencesKey("saved_at_wall_ms")
        val KEY_PLANNED_END_WALL_MS = longPreferencesKey("planned_end_wall_ms")
        val KEY_PAYLOAD_JSON = stringPreferencesKey("payload_json")
    }
}
