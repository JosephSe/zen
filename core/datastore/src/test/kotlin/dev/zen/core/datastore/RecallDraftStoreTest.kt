package dev.zen.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecallDraftStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun draftSurvivesANewStoreOnTheSameFile() = runTest {
        val file = tempFolder.newFile("recall_drafts.preferences_pb")
        val job = SupervisorJob(coroutineContext[Job])
        val first =
            RecallDraftStoreImpl(
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(coroutineContext + job),
                    produceFile = { file },
                ),
            )
        first.saveDraft(nightId = 4L, text = "a doorway", atWallMs = 10L)
        first.markUnfinished(4L)
        assertThat(first.observeDraft(4L).first()).isEqualTo("a doorway")
        job.cancel()
        job.join()

        val restored = store(file, backgroundScope)
        assertThat(restored.observeDraft(4L).first()).isEqualTo("a doorway")
        assertThat(restored.promptNightId.first()).isEqualTo(4L)
    }

    @Test
    fun saveAndLaterClearThePromptWithoutErasingTheDraftOnLater() = runTest {
        val store = store(tempFolder.newFile("recall_drafts.preferences_pb"), backgroundScope)
        store.saveDraft(7L, "words", 1L)
        store.markUnfinished(7L)
        store.clearPrompt(7L)
        assertThat(store.promptNightId.first()).isNull()
        assertThat(store.observeDraft(7L).first()).isEqualTo("words")
    }

    @Test
    fun textIsBounded() = runTest {
        val store = store(tempFolder.newFile("recall_drafts.preferences_pb"), backgroundScope)
        store.saveDraft(1L, "x".repeat(5_000), 1L)
        assertThat(store.observeDraft(1L).first()).hasLength(4_000)
    }

    @Test
    fun newerSchemaIsNotOverwritten() = runTest {
        val file = tempFolder.newFile("recall_drafts.preferences_pb")
        val raw = PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { file })
        raw.edit { prefs ->
            prefs[intPreferencesKey("schema")] = 2
            prefs[longPreferencesKey("prompt_night_id")] = 99L
        }
        val future = RecallDraftStoreImpl(raw)
        future.saveDraft(1L, "replaced", 2L)
        future.markUnfinished(1L)
        future.clearAll()
        val seen = raw.data.first()
        assertThat(seen[intPreferencesKey("schema")]).isEqualTo(2)
        assertThat(seen[longPreferencesKey("prompt_night_id")]).isEqualTo(99L)
        future.promptNightId.test {
            assertThat(awaitItem()).isNull()
        }
    }

    @Test
    fun clearNightDropsItsDraftOriginAndPrompt() = runTest {
        val store = store(tempFolder.newFile("recall_drafts.preferences_pb"), backgroundScope)
        store.saveDraft(3L, "keep me", 1L)
        store.setPreferredOrigin(3L, "com.fitbit")
        store.markUnfinished(3L)
        store.clearNight(3L)
        assertThat(store.observeDraft(3L).first()).isEmpty()
        assertThat(store.observePreferredOrigin(3L).first()).isNull()
        assertThat(store.promptNightId.first()).isNull()
    }

    @Test
    fun draftCountIsBoundedToTheNewest() = runTest {
        val store = store(tempFolder.newFile("recall_drafts.preferences_pb"), backgroundScope)
        repeat(30) { index -> store.saveDraft(index.toLong(), "n$index", 1L) }
        assertThat(store.observeDraft(29L).first()).isEqualTo("n29")
        assertThat(store.observeDraft(6L).first()).isEqualTo("n6")
        assertThat(store.observeDraft(5L).first()).isEmpty()
        assertThat(store.observeDraft(0L).first()).isEmpty()
    }

    @Test
    fun preferredOriginIsReadableAcrossNights() = runTest {
        val store = store(tempFolder.newFile("recall_drafts.preferences_pb"), backgroundScope)
        store.setPreferredOrigin(4L, "com.example.a")
        store.setPreferredOrigin(9L, "com.example.b")
        assertThat(store.observePreferredOrigins().first()).containsExactly(4L, "com.example.a", 9L, "com.example.b")
    }

    private fun store(file: java.io.File, scope: CoroutineScope): RecallDraftStoreImpl {
        val dataStore: DataStore<Preferences> =
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return RecallDraftStoreImpl(dataStore)
    }
}
