package dev.zen.wear

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.zen.core.wrist.WristTapResult
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class WristScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var arms = 0
    private var disarms = 0
    private var taps = 0

    private fun show(
        heartRate: Boolean = true,
        armed: Boolean = false,
        ambient: Boolean = false,
        wakeGuardActive: Boolean = false,
        label: String? = null,
        linkAvailable: Boolean = true,
    ) {
        rule.setContent {
            WristScreen(
                label = label,
                heartRate = heartRate,
                armed = armed,
                ambient = ambient,
                wakeGuardActive = wakeGuardActive,
                linkAvailable = linkAvailable,
                onTap = { taps++ },
                onAllowHeartRate = {},
                onArm = { arms++ },
                onDisarm = { disarms++ },
            )
        }
    }

    // A brushed wrist must not switch the REM gate off at 3 AM.
    @Test
    fun anArmedGate_isNotDisarmedByATap_butByAHold() {
        show(armed = true)

        rule.onNodeWithTag("wrist_arm").performClick()
        assertThat(disarms).isEqualTo(0)

        rule.onNodeWithTag("wrist_arm").performTouchInput { longClick() }
        assertThat(disarms).isEqualTo(1)
        assertThat(arms).isEqualTo(0)
    }

    @Test
    fun anUnarmedGate_isArmedByATap() {
        show(armed = false)

        rule.onNodeWithTag("wrist_arm").performClick()

        assertThat(arms).isEqualTo(1)
        assertThat(disarms).isEqualTo(0)
    }

    @Test
    fun inAmbientMode_theScreenShowsNothingButBlack_andIgnoresTaps() {
        show(armed = true, ambient = true, label = "Bookmarked")

        rule.onNodeWithTag("wrist_arm", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("wrist_label", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("wrist_tap_area").performClick()
        assertThat(taps).isEqualTo(0)
    }

    @Test
    fun duringAmbientWakeGuard_tapsAreIgnored_andPendingTapIsBoundedToOne() {
        var guard by mutableStateOf(true)
        rule.setContent {
            WristScreen(
                label = null,
                heartRate = true,
                armed = false,
                ambient = false,
                wakeGuardActive = guard,
                linkAvailable = true,
                onTap = { taps++ },
                onAllowHeartRate = {},
                onArm = { arms++ },
                onDisarm = { disarms++ },
            )
        }

        rule.onNodeWithTag("wrist_tap_area").performTouchInput { click(Offset(centerX, 16f)) }
        assertThat(taps).isEqualTo(0)

        guard = false
        rule.waitForIdle()
        rule.onNodeWithTag("wrist_tap_area").performTouchInput { click(Offset(centerX, 16f)) }
        assertThat(taps).isEqualTo(1)

        WristRuntime.clearNotice()
        assertThat(WristRuntime.markTapPending()).isTrue()
        assertThat(WristRuntime.markTapPending()).isFalse()
        WristRuntime.onPhoneUnreachable(atElapsed = 500L)
        assertThat(WristRuntime.markTapPending()).isTrue()
        WristRuntime.clearNotice()
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round")
    fun onARoundScreen_theContentIsInsetByAFractionOfTheWidth() {
        show()

        // Wear Material's 14.6 % margin: the corners of a round face cut off a flat 24 dp.
        val inset = (192 * 0.146f).dp
        rule.onNodeWithTag("wrist_content", useUnmergedTree = true).assertLeftPositionInRootIsEqualTo(inset).assertWidthIsEqualTo(192.dp - inset * 2)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-notround")
    fun onASquareScreen_theContentKeepsAFlatMargin() {
        show()

        rule.onNodeWithTag("wrist_content", useUnmergedTree = true).assertLeftPositionInRootIsEqualTo(24.dp)
    }

    // Statuses fade, so an old "Bookmarked" is never mistaken for the last tap.

    private var status by mutableStateOf<Any?>(null)

    private fun showStatus() {
        rule.setContent {
            BasicText(rememberExpiringStatus(status, if (status == null) null else "Bookmarked").orEmpty(), Modifier.testTag("status"))
        }
    }

    @Test
    fun aStatus_fadesAfterAFewSeconds_andAFreshOneShowsAgain() {
        rule.mainClock.autoAdvance = false
        status = Any()
        showStatus()

        rule.mainClock.advanceTimeBy(STATUS_VISIBLE_MS - 100L)
        rule.onNodeWithTag("status").assertTextEquals("Bookmarked")

        rule.mainClock.advanceTimeBy(200L)
        rule.onNodeWithTag("status").assertTextEquals("")

        status = Any()
        // The new status reaches the composition once the looper has run.
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(100L)
        rule.onNodeWithTag("status").assertTextEquals("Bookmarked")
    }

    @Test
    fun anAlreadyExpiredNotice_doesNotFlashOnRecreation() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            BasicText(rememberExpiringStatus(Any(), "Bookmarked", visibleMs = 0L).orEmpty(), Modifier.testTag("status"))
        }

        rule.onNodeWithTag("status").assertTextEquals("")
    }

    @Test
    fun aTapResult_replacesAPriorUnreachableNotice() {
        WristRuntime.clearNotice()
        WristRuntime.onPhoneUnreachable(atElapsed = 1_000L)
        assertThat(WristRuntime.notice.value).isInstanceOf(WristRuntime.WristNotice.Unreachable::class.java)

        WristRuntime.onTapResult(WristTapResult.BOOKMARKED, atElapsed = 2_000L)
        val current = WristRuntime.notice.value as WristRuntime.WristNotice.Tap
        assertThat(current.result).isEqualTo(WristTapResult.BOOKMARKED)
        assertThat(current.atElapsed).isEqualTo(2_000L)
        WristRuntime.clearNotice()
    }

    @Test
    fun withoutHeartRatePermission_longPressDoesNotDisarm() {
        show(heartRate = false, armed = true)

        rule.onNodeWithTag("wrist_arm").performTouchInput { longClick() }

        assertThat(disarms).isEqualTo(0)
    }

    @Test
    fun whenLinkUnavailableInStrictOfflineMode_disclosesStatusAndDoesNotSendTap() {
        show(linkAvailable = false)

        rule.onNodeWithTag("wrist_strict_offline", useUnmergedTree = true)
            .assertTextEquals("Companion link unavailable in strict-offline mode")
        rule.onNodeWithTag("wrist_use_phone", useUnmergedTree = true)
            .assertTextEquals("Use phone controls")
        rule.onNodeWithTag("wrist_arm", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("wrist_tap_area").performClick()
        assertThat(taps).isEqualTo(0)
    }
}
