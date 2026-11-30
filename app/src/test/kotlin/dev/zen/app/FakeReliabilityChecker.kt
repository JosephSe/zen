package dev.zen.app

import android.content.Intent
import dev.zen.core.scheduling.BackgroundReliability
import dev.zen.core.scheduling.BackgroundReliabilityChecker
import dev.zen.core.scheduling.ReliabilityFix

class FakeReliabilityChecker(
    var status: BackgroundReliability = BackgroundReliability(exactAlarmsAllowed = true, ignoringBatteryOptimizations = true, notificationsEnabled = true),
) : BackgroundReliabilityChecker {
    var checks = 0

    override fun check(): BackgroundReliability {
        checks++
        return status
    }

    override fun fixIntent(fix: ReliabilityFix): Intent = error("Settings deep links are not exercised in unit tests")
}
