package dev.zen.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

class BlindInputReducerTest {
    @Test
    fun tapWithin220MsAnd12Dp_routesPerMode() {
        val expected =
            mapOf(
                BlindInputMode.COUNT_SIT to BlindInputAction.COUNT_TAP,
                BlindInputMode.OTHER_SIT to BlindInputAction.NONE,
                BlindInputMode.NIGHT_ACTIVE to BlindInputAction.NIGHT_BOOKMARK,
                BlindInputMode.NIGHT_WBTB_WAKE to BlindInputAction.NIGHT_WAKE_ACK,
                BlindInputMode.NIGHT_CONDITIONING to BlindInputAction.NONE,
            )

        expected.forEach { (mode, expectedAction) ->
            val reducer = BlindInputReducer(mode = mode, voiceEnabled = true)
            assertThat(reducer.dispatch(BlindInputEvent.PointerDown(0, 100f, 100f, 1_000L))).isEqualTo(BlindInputAction.NONE)
            assertThat(reducer.dispatch(BlindInputEvent.PointerMove(0, 111.9f, 100f, 1_150L))).isEqualTo(BlindInputAction.NONE)
            val up = reducer.dispatch(BlindInputEvent.PointerUp(0, 111.9f, 100f, 1_220L))
            assertThat(up).isEqualTo(expectedAction)
        }
    }

    @Test
    fun tapBoundaries_rejectOver220MsOr12DpTravel() {
        val slow = BlindInputReducer(BlindInputMode.COUNT_SIT)
        slow.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 100L))
        assertThat(slow.dispatch(BlindInputEvent.PointerUp(0, 0f, 0f, 321L))).isEqualTo(BlindInputAction.NONE)

        val dragged = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE)
        dragged.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 100L))
        dragged.dispatch(BlindInputEvent.PointerMove(0, 12.0f, 0f, 150L))
        assertThat(dragged.dispatch(BlindInputEvent.PointerUp(0, 12.0f, 0f, 160L))).isEqualTo(BlindInputAction.NONE)
    }

    @Test
    fun singlePointerHeld900Ms_revealsWithoutBeadOrBookmark_andRequiresReleaseBeforeDestructiveHold() {
        val reducer = BlindInputReducer(BlindInputMode.COUNT_SIT)
        reducer.dispatch(BlindInputEvent.PointerDown(0, 50f, 50f, 1_000L))
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(1_899L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.state.revealed).isFalse()

        assertThat(reducer.dispatch(BlindInputEvent.Timeout(1_900L))).isEqualTo(BlindInputAction.REVEAL_CONTROLS)
        assertThat(reducer.state.revealed).isTrue()
        assertThat(reducer.state.awaitingReleaseAfterReveal).isTrue()
        assertThat(reducer.state.nextDeadlineMs).isNull()

        // While finger stays down, 4 s timeout must not start or hide controls.
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(10_000L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.state.revealed).isTrue()

        // Lifting the reveal finger clears awaitingReleaseAfterReveal and starts the 4 s idle timer.
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(0, 50f, 50f, 2_100L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.state.awaitingReleaseAfterReveal).isFalse()
        assertThat(reducer.state.nextDeadlineMs).isEqualTo(6_100L)

        assertThat(reducer.dispatch(BlindInputEvent.Timeout(6_099L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(6_100L))).isEqualTo(BlindInputAction.HIDE_CONTROLS)
        assertThat(reducer.state.revealed).isFalse()
    }

    @Test
    fun revealTimeout_freezesOnContactOrAccessibilityFocus_andResetsOnInteraction() {
        val reducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE)
        reducer.dispatch(BlindInputEvent.ControlsShown(1_000L))
        assertThat(reducer.state.nextDeadlineMs).isEqualTo(5_000L)

        reducer.dispatch(BlindInputEvent.RevealInteraction(3_000L))
        assertThat(reducer.state.nextDeadlineMs).isEqualTo(7_000L)

        reducer.dispatch(BlindInputEvent.RevealContactChanged(touching = true, accessibilityFocused = false, uptimeMs = 4_000L))
        assertThat(reducer.state.nextDeadlineMs).isNull()
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(20_000L))).isEqualTo(BlindInputAction.NONE)

        reducer.dispatch(BlindInputEvent.RevealContactChanged(touching = false, accessibilityFocused = true, uptimeMs = 20_500L))
        assertThat(reducer.state.nextDeadlineMs).isNull()

        reducer.dispatch(BlindInputEvent.RevealContactChanged(touching = false, accessibilityFocused = false, uptimeMs = 21_000L))
        assertThat(reducer.state.nextDeadlineMs).isEqualTo(25_000L)
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(25_000L))).isEqualTo(BlindInputAction.HIDE_CONTROLS)
    }

    @Test
    fun twoFingerHold400Ms_startsMemoWithoutBookmark_andStopsOnAllLifted() {
        val reducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE, voiceEnabled = true)
        reducer.dispatch(BlindInputEvent.PointerDown(0, 10f, 10f, 1_000L))
        reducer.dispatch(BlindInputEvent.PointerDown(1, 50f, 10f, 1_020L))

        assertThat(reducer.dispatch(BlindInputEvent.Timeout(1_419L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.dispatch(BlindInputEvent.Timeout(1_420L))).isEqualTo(BlindInputAction.START_MEMO)
        assertThat(reducer.state.recordingMemo).isTrue()

        // Lifting one finger keeps recording.
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(1, 50f, 10f, 2_000L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.state.recordingMemo).isTrue()

        // Lifting the last finger emits STOP_MEMO with no stray bookmark.
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(0, 10f, 10f, 2_200L))).isEqualTo(BlindInputAction.STOP_MEMO)
        assertThat(reducer.state.recordingMemo).isFalse()
    }

    @Test
    fun shortTwoFingerTouch_emitsNoSynthesizedClickOrBookmark() {
        val reducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE, voiceEnabled = true)
        reducer.dispatch(BlindInputEvent.PointerDown(0, 10f, 10f, 1_000L))
        reducer.dispatch(BlindInputEvent.PointerDown(1, 50f, 10f, 1_020L))
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(1, 50f, 10f, 1_150L))).isEqualTo(BlindInputAction.NONE)
        assertThat(reducer.dispatch(BlindInputEvent.PointerUp(0, 10f, 10f, 1_180L))).isEqualTo(BlindInputAction.NONE)
    }

    @Test
    fun thirdPointerCancelAndFocusLoss_stopMemoOrCancelWithoutAction() {
        // Third pointer during memo stops memo without bookmark.
        val memoReducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE, voiceEnabled = true)
        memoReducer.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 100L))
        memoReducer.dispatch(BlindInputEvent.PointerDown(1, 20f, 0f, 110L))
        assertThat(memoReducer.dispatch(BlindInputEvent.Timeout(510L))).isEqualTo(BlindInputAction.START_MEMO)
        assertThat(memoReducer.dispatch(BlindInputEvent.PointerDown(2, 40f, 0f, 600L))).isEqualTo(BlindInputAction.STOP_MEMO)
        assertThat(memoReducer.dispatch(BlindInputEvent.PointerUp(2, 40f, 0f, 620L))).isEqualTo(BlindInputAction.NONE)
        assertThat(memoReducer.dispatch(BlindInputEvent.PointerUp(1, 20f, 0f, 630L))).isEqualTo(BlindInputAction.NONE)
        assertThat(memoReducer.dispatch(BlindInputEvent.PointerUp(0, 0f, 0f, 640L))).isEqualTo(BlindInputAction.NONE)

        // PointerCancel during single-finger hold never emits tap.
        val cancelReducer = BlindInputReducer(BlindInputMode.COUNT_SIT)
        cancelReducer.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 100L))
        assertThat(cancelReducer.dispatch(BlindInputEvent.PointerCancel(150L))).isEqualTo(BlindInputAction.NONE)

        // FocusLost during single-finger hold never emits tap.
        val focusReducer = BlindInputReducer(BlindInputMode.NIGHT_ACTIVE)
        focusReducer.dispatch(BlindInputEvent.PointerDown(0, 0f, 0f, 100L))
        assertThat(focusReducer.dispatch(BlindInputEvent.FocusLost(150L))).isEqualTo(BlindInputAction.NONE)
    }

    @Test
    fun volumeDown_onlyCountsInCountSitWithZeroRepeat() {
        assertThat(BlindInputReducer(BlindInputMode.COUNT_SIT).dispatch(BlindInputEvent.VolumeDown(0, 100L)))
            .isEqualTo(BlindInputAction.COUNT_TAP)
        assertThat(BlindInputReducer(BlindInputMode.COUNT_SIT).dispatch(BlindInputEvent.VolumeDown(1, 100L)))
            .isEqualTo(BlindInputAction.NONE)
        assertThat(BlindInputReducer(BlindInputMode.OTHER_SIT).dispatch(BlindInputEvent.VolumeDown(0, 100L)))
            .isEqualTo(BlindInputAction.NONE)
        assertThat(BlindInputReducer(BlindInputMode.NIGHT_ACTIVE).dispatch(BlindInputEvent.VolumeDown(0, 100L)))
            .isEqualTo(BlindInputAction.NONE)
    }

    @Test
    fun randomizedTraces_preserveExclusivityAndInvariantsAcross2500Traces() {
        val rng = Random(20261213L)
        val modes = BlindInputMode.entries

        repeat(2_500) { traceIdx ->
            val mode = modes[traceIdx % modes.size]
            val voice = rng.nextBoolean()
            val reducer = BlindInputReducer(mode = mode, voiceEnabled = voice)
            var now = 1_000L
            val downPointers = linkedMapOf<Int, Pair<Float, Float>>()
            var maxPointersInGesture = 0
            var recordingMemo = false

            repeat(30) {
                now += rng.nextLong(5L, 600L)
                reducer.state.nextDeadlineMs?.let { deadline ->
                    if (now >= deadline && rng.nextInt(3) == 0) {
                        val timeoutAction = reducer.dispatch(BlindInputEvent.Timeout(deadline))
                        when (timeoutAction) {
                            BlindInputAction.START_MEMO -> recordingMemo = true
                            BlindInputAction.STOP_MEMO -> recordingMemo = false
                            else -> Unit
                        }
                    }
                }

                val action =
                    when (rng.nextInt(7)) {
                        0 -> {
                            val id = rng.nextInt(4)
                            if (id !in downPointers) {
                                val x = rng.nextFloat() * 300f
                                val y = rng.nextFloat() * 300f
                                downPointers[id] = x to y
                                maxPointersInGesture = maxOf(maxPointersInGesture, downPointers.size)
                                reducer.dispatch(BlindInputEvent.PointerDown(id, x, y, now))
                            } else {
                                BlindInputAction.NONE
                            }
                        }

                        1 -> {
                            val first = downPointers.entries.firstOrNull()
                            if (first != null) {
                                val nx = first.value.first + rng.nextFloat() * 30f - 15f
                                val ny = first.value.second + rng.nextFloat() * 30f - 15f
                                downPointers[first.key] = nx to ny
                                reducer.dispatch(BlindInputEvent.PointerMove(first.key, nx, ny, now))
                            } else {
                                BlindInputAction.NONE
                            }
                        }

                        2 -> {
                            val last = downPointers.keys.lastOrNull()
                            if (last != null) {
                                val pos = downPointers.remove(last)!!
                                val res = reducer.dispatch(BlindInputEvent.PointerUp(last, pos.first, pos.second, now))
                                if (downPointers.isEmpty()) {
                                    // Never emit a single-pointer tap after a multi-pointer gesture.
                                    if (maxPointersInGesture >= 2) {
                                        assertThat(res).isNotEqualTo(BlindInputAction.COUNT_TAP)
                                        assertThat(res).isNotEqualTo(BlindInputAction.NIGHT_BOOKMARK)
                                        assertThat(res).isNotEqualTo(BlindInputAction.NIGHT_WAKE_ACK)
                                    }
                                    maxPointersInGesture = 0
                                }
                                res
                            } else {
                                BlindInputAction.NONE
                            }
                        }

                        3 -> {
                            downPointers.clear()
                            maxPointersInGesture = 0
                            reducer.dispatch(BlindInputEvent.PointerCancel(now))
                        }

                        4 -> {
                            downPointers.clear()
                            maxPointersInGesture = 0
                            reducer.dispatch(BlindInputEvent.FocusLost(now))
                        }

                        5 -> reducer.dispatch(BlindInputEvent.VolumeDown(rng.nextInt(3), now))

                        else -> {
                            val deadline = reducer.state.nextDeadlineMs ?: now
                            reducer.dispatch(BlindInputEvent.Timeout(maxOf(now, deadline)))
                        }
                    }

                when (action) {
                    BlindInputAction.START_MEMO -> {
                        assertThat(mode).isEqualTo(BlindInputMode.NIGHT_ACTIVE)
                        assertThat(voice).isTrue()
                        recordingMemo = true
                    }

                    BlindInputAction.STOP_MEMO -> {
                        assertThat(recordingMemo).isTrue()
                        recordingMemo = false
                    }

                    BlindInputAction.COUNT_TAP -> {
                        assertThat(mode).isEqualTo(BlindInputMode.COUNT_SIT)
                    }

                    BlindInputAction.NIGHT_BOOKMARK -> {
                        assertThat(mode).isEqualTo(BlindInputMode.NIGHT_ACTIVE)
                    }

                    BlindInputAction.NIGHT_WAKE_ACK -> {
                        assertThat(mode).isEqualTo(BlindInputMode.NIGHT_WBTB_WAKE)
                    }

                    else -> Unit
                }

                if (downPointers.isEmpty()) {
                    assertThat(reducer.state.awaitingReleaseAfterReveal).isFalse()
                    assertThat(reducer.state.recordingMemo).isFalse()
                }
            }
        }
    }
}
