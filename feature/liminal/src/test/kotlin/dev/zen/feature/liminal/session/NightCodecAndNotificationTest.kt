package dev.zen.feature.liminal.session

import com.google.common.truth.Truth.assertThat
import dev.zen.core.common.AudioOutput
import dev.zen.feature.liminal.domain.AcousticProfile
import dev.zen.feature.liminal.domain.LiminalConfig
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.LiminalTimeline
import dev.zen.feature.liminal.domain.NightBoundary
import dev.zen.feature.liminal.domain.NightBoundaryKind
import dev.zen.feature.liminal.domain.NightPhase
import dev.zen.feature.liminal.domain.PlacementMode
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class NightCodecAndNotificationTest {
    private val config =
        LiminalConfig(
            mode = LiminalMode.WBTB_CANWILD,
            profile = AcousticProfile(4L, "Fan on", "totem_distant_bowl", -30f, 3.5f, 2, AudioOutput.MEDIA),
            runBedtimeConditioning = false,
            wbtbBridgeDuration = 6.minutes,
            wbtbReboundOffsets = listOf(15.minutes, 40.minutes),
            placementMode = PlacementMode.NIGHTSTAND,
        )

    @Test
    fun restoringAnArmedNightNeverReappliesNewNightTrialFlags() {
        val armed = config.copy(mode = LiminalMode.PASSIVE_TLR, singleChimeSlot = 2, cueWindowCount = 1, ladderPulsesPerWindow = 1)
        val runtime = LiminalTimeline.start(armed, 1_000L, 1_700_000_000_000L)
        val restored = requireNotNull(NightRuntimeCodec.decode(NightRuntimeCodec.encode(runtime)))
        assertThat(restored.config.singleChimeSlot).isEqualTo(2)
        assertThat(restored.pendingCues).isEqualTo(runtime.pendingCues)
    }

    @Test
    fun codec_roundTripsAMidNightRuntimeExactly() {
        val start = LiminalTimeline.start(config, 1_000L, 1_700_000_000_000L)
        val wakeAt = start.pendingCues.first().atElapsed
        val waking = LiminalTimeline.advanceDue(start, wakeAt).runtime
        val bridge = LiminalTimeline.tap(waking, wakeAt + 5_000L).runtime
        val bookmarked = LiminalTimeline.tap(bridge, wakeAt + 10_000L).runtime

        assertThat(NightRuntimeCodec.decode(NightRuntimeCodec.encode(bookmarked))).isEqualTo(bookmarked)
        // L4: a pending stillness sample and the listening flag survive too.
        val listening =
            bookmarked.copy(
                boundaries = bookmarked.boundaries + NightBoundary(NightBoundaryKind.STILLNESS_SAMPLE, wakeAt + 60_000L),
                stillnessSampling = true,
            )
        assertThat(NightRuntimeCodec.decode(NightRuntimeCodec.encode(listening))).isEqualTo(listening)
        val finished = LiminalTimeline.end(bookmarked, wakeAt + 20_000L)
        assertThat(NightRuntimeCodec.decode(NightRuntimeCodec.encode(finished))).isEqualTo(finished)
        // K3: the voice recall switch and a bookmark's memo survive too.
        val recalled =
            LiminalTimeline.attachMemo(bookmarked, wakeAt + 10_000L, "night_1_2.m4a")
                .let { it.copy(config = it.config.copy(voiceRecall = true)) }
        assertThat(NightRuntimeCodec.decode(NightRuntimeCodec.encode(recalled))).isEqualTo(recalled)
    }

    @Test
    fun codec_readsAPayloadWrittenBeforeVoiceRecall() {
        val encoded = NightRuntimeCodec.encode(LiminalTimeline.tap(LiminalTimeline.start(config, 0L, 0L), 5_000L).runtime)
        val legacy = encoded.replace(",\"voiceRecall\":false", "").replace(",\"audioMemo\":null", "")
        assertThat(legacy).doesNotContain("voiceRecall")
        assertThat(legacy).doesNotContain("audioMemo")

        val decoded = NightRuntimeCodec.decode(legacy)

        assertThat(decoded?.config?.voiceRecall).isFalse()
        assertThat(decoded?.events?.single()?.audioMemo).isNull()
    }

    @Test
    fun codec_rejectsGarbageAndOtherVersions() {
        assertThat(NightRuntimeCodec.decode("not json")).isNull()
        val encoded = NightRuntimeCodec.encode(LiminalTimeline.start(config, 0L, 0L))
        assertThat(NightRuntimeCodec.decode(encoded.replace("\"version\":1", "\"version\":99"))).isNull()
    }

    @Test
    fun notification_showsThePhaseAndTheNextAudibleCueOnTheWallClock() {
        val start = LiminalTimeline.start(config, 1_000L, 1_700_000_000_000L)

        val model = NightNotificationModel.from(start)

        assertThat(model.phase).isEqualTo(NightPhase.SILENCE_GATE)
        assertThat(model.nextCueWall).isEqualTo(1_700_000_000_000L + 5 * 60 * 60_000L)
        assertThat(model.bookmarks).isEqualTo(0)
    }
}
