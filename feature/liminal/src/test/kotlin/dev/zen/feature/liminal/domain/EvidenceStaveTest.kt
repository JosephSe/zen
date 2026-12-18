package dev.zen.feature.liminal.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EvidenceStaveTest {
    @Test
    fun equalTimestampsStayDistinctAndDescriptionsDoNotCollapseOutcomes() {
        val emitted = TraceFact.Output(5_000L, OutputKind.EMITTED, "cue-a")
        val sameTime = TraceFact.Output(5_000L, OutputKind.EMITTED, "cue-b")
        val deferred = TraceFact.Output(5_000L, OutputKind.DEFERRED, "cue-c")
        val skipped = TraceFact.Output(6_000L, OutputKind.SKIPPED, "cue-d")
        val uncertain = TraceFact.Output(7_000L, OutputKind.UNCERTAIN, "legacy")
        val firstMark = TraceFact.Recall(8_000L, false)
        val secondMark = TraceFact.Recall(8_000L, false)
        val withAudio = TraceFact.Recall(9_000L, true)
        val gap = TraceFact.Gap(1_000L, 4_000L)
        val facts = listOf(gap, emitted, sameTime, deferred, skipped, uncertain, firstMark, secondMark, withAudio)

        assertThat(facts.indexOf(secondMark)).isEqualTo(facts.indexOf(firstMark))
        assertThat(evidenceIndex(facts, secondMark)).isEqualTo(7)
        assertThat(evidenceIndex(facts, sameTime)).isEqualTo(2)
        assertThat(factsInWindow(facts, 5_000L, 6_000L).map { evidenceDescription(it) })
            .containsExactly(
                "Player-confirmed emitted",
                "Player-confirmed emitted",
                "Deferred",
                "Skipped",
            ).inOrder()
        assertThat(evidenceDescription(uncertain)).isEqualTo("Uncertain or unconfirmed")
        assertThat(evidenceDescription(deferred)).isNotEqualTo(evidenceDescription(skipped))
        assertThat(evidenceDescription(firstMark)).isEqualTo("Bookmark")
        assertThat(evidenceDescription(withAudio)).isEqualTo("Bookmark with audio")
        assertThat(evidenceDescription(gap)).isEqualTo("Unknown interval")
    }
}
