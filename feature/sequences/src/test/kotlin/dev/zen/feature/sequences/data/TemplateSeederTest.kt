package dev.zen.feature.sequences.data

import com.google.common.truth.Truth.assertThat
import dev.zen.core.datastore.ZenSettings
import dev.zen.core.testing.FakeSettingsRepository
import dev.zen.feature.sequences.testing.FakeSequenceRepository
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TemplateSeederTest {
    @Test
    fun firstLaunch_seedsAllTemplatesOnce() = runTest {
        val repository = FakeSequenceRepository()
        val settings = FakeSettingsRepository()
        val seeder = TemplateSeeder(repository, settings)

        assertThat(seeder.seedIfNeeded()).isTrue()
        assertThat(seeder.seedIfNeeded()).isFalse()

        assertThat(repository.sequences.map { it.name })
            .containsExactly("Kriya Sadhana", "Quick Calm", "Classic Sit", "Body Scan")
            .inOrder()
        assertThat(settings.current.templatesSeeded).isTrue()
    }

    @Test
    fun existingData_isNotSeededButFlagIsSet() = runTest {
        val repository = FakeSequenceRepository()
        repository.save(SequenceTemplates.quickCalm())
        val settings = FakeSettingsRepository()

        assertThat(TemplateSeeder(repository, settings).seedIfNeeded()).isFalse()

        assertThat(repository.count()).isEqualTo(1)
        assertThat(settings.current.templatesSeeded).isTrue()
    }

    @Test
    fun deletedTemplates_neverReappear() = runTest {
        val repository = FakeSequenceRepository()
        val settings = FakeSettingsRepository(ZenSettings(templatesSeeded = true))

        TemplateSeeder(repository, settings).initialize()

        assertThat(repository.count()).isEqualTo(0)
    }
}
