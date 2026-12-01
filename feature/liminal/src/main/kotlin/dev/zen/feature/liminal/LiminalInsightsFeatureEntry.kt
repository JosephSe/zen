package dev.zen.feature.liminal

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.ui.graphics.vector.ImageVector
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.feature.liminal.navigation.LiminalInsightsRoute
import javax.inject.Inject

/** Insights compares sits with nights, so it has its own card on Home rather than only a button inside Liminal. */
class LiminalInsightsFeatureEntry @Inject constructor() : FeatureEntry {
    override val id: String = "insights"
    override val titleRes: Int = R.string.insights_feature_title
    override val subtitleRes: Int = R.string.insights_feature_subtitle
    override val icon: ImageVector = Icons.Rounded.Insights
    override val startRoute: Any = LiminalInsightsRoute
    override val order: Int = 30
}
