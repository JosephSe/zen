package dev.zen.feature.liminal

import com.google.common.truth.Truth.assertThat
import dev.zen.feature.liminal.navigation.LiminalInsightsRoute
import org.junit.Test

class LiminalInsightsFeatureEntryTest {
    // Insights, which compares sits with nights, was reachable only from inside Liminal.
    @Test
    fun insightsHasAHomeCard_afterLiminal_openingInsights() {
        val insights = LiminalInsightsFeatureEntry()
        assertThat(insights.startRoute).isEqualTo(LiminalInsightsRoute)
        assertThat(insights.order).isGreaterThan(LiminalFeatureEntry().order)
        assertThat(insights.id).isNotEqualTo(LiminalFeatureEntry().id)
    }
}
