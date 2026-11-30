package dev.zen.feature.liminal

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.ui.graphics.vector.ImageVector
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.feature.liminal.navigation.LiminalHomeRoute
import javax.inject.Inject

class LiminalFeatureEntry @Inject constructor() : FeatureEntry {
    override val id: String = "liminal"
    override val titleRes: Int = R.string.liminal_feature_title
    override val subtitleRes: Int = R.string.liminal_feature_subtitle
    override val icon: ImageVector = Icons.Rounded.Bedtime
    override val startRoute: Any = LiminalHomeRoute
    override val order: Int = 20
}
