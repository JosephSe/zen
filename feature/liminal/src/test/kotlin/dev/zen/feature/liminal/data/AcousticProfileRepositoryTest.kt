package dev.zen.feature.liminal.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.core.database.ZenDatabase
import dev.zen.core.database.ZenMigrations
import dev.zen.core.testing.FakeClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AcousticProfileRepositoryTest {
    private lateinit var db: ZenDatabase
    private lateinit var repo: AcousticProfileRepositoryImpl
    private val clock = FakeClock()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room.inMemoryDatabaseBuilder(context, ZenDatabase::class.java)
                .addCallback(ZenMigrations.SeedCallback)
                .allowMainThreadQueries()
                .build()
        repo = AcousticProfileRepositoryImpl(db.liminalDao(), clock)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun seededProfile_mapsToDomainDefaults() = runTest {
        val seeded = repo.observeProfiles().first().single()
        assertThat(seeded.name).isEqualTo("Next to Pillow (Quiet)")
        assertThat(seeded.totemSoundId).isEqualTo("totem_theta_shimmer")
        assertThat(seeded.whisperFloorDb).isEqualTo(-36f)
        assertThat(seeded.cueBoostDb).isEqualTo(2f)
        assertThat(seeded.audioOutput).isEqualTo(AudioOutput.ALARM)
    }

    @Test
    fun createUpdateCalibrateDelete_roundTripWithClamping() = runTest {
        val id = repo.create("Fan on")
        val created = repo.observeProfile(id).first()
        assertThat(created?.name).isEqualTo("Fan on")

        repo.update(requireNotNull(created).copy(name = "  Fan on (summer) ", cueBoostDb = 9f, audioOutput = AudioOutput.MEDIA, totemSoundId = "totem_distant_bowl"))
        val updated = requireNotNull(repo.observeProfile(id).first())
        assertThat(updated.name).isEqualTo("Fan on (summer)")
        assertThat(updated.cueBoostDb).isEqualTo(6f)
        assertThat(updated.audioOutput).isEqualTo(AudioOutput.MEDIA)
        assertThat(updated.totemSoundId).isEqualTo("totem_distant_bowl")

        clock.currentTimeMillisValue = 42_000L
        repo.saveCalibration(id, whisperFloorDb = -70f, streamStep = 2)
        val calibrated = requireNotNull(repo.observeProfile(id).first())
        assertThat(calibrated.whisperFloorDb).isEqualTo(-54f)
        assertThat(calibrated.calibratedStreamStep).isEqualTo(2)
        assertThat(calibrated.name).isEqualTo("Fan on (summer)")
        assertThat(db.liminalDao().getProfile(id)?.updatedAt).isEqualTo(42_000L)

        repo.delete(id)
        assertThat(repo.observeProfile(id).first()).isNull()
        assertThat(repo.observeProfiles().first()).hasSize(1)
    }

    @Test
    fun saveCalibration_forAMissingProfileIsANoOp() = runTest {
        repo.saveCalibration(999L, -30f, 1)
        assertThat(repo.observeProfiles().first()).hasSize(1)
    }
}
