package dev.zen.feature.sequences.data

import dev.zen.core.common.AppInitializer
import dev.zen.core.datastore.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Seeds [SequenceTemplates] exactly once (`ZenSettings.templatesSeeded`).
 *
 * If the database already holds sequences (e.g. restored from backup) nothing is inserted, but
 * the flag is still set, so templates the user deleted never reappear.
 */
@Singleton
class TemplateSeeder
@Inject
constructor(
    private val repository: SequenceRepository,
    private val settingsRepository: SettingsRepository,
) : AppInitializer {
    private val mutex = Mutex()

    override suspend fun initialize() {
        seedIfNeeded()
    }

    /** @return true if templates were inserted. */
    suspend fun seedIfNeeded(): Boolean = mutex.withLock {
        if (settingsRepository.settings.first().templatesSeeded) return@withLock false
        val inserted =
            if (repository.count() == 0) {
                repository.saveAllNew(SequenceTemplates.all())
                true
            } else {
                false
            }
        settingsRepository.setTemplatesSeeded(true)
        inserted
    }
}
