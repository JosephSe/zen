package dev.zen.feature.sequences

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.ui.graphics.vector.ImageVector
import dev.zen.core.designsystem.FeatureEntry
import dev.zen.feature.sequences.navigation.SequencesListRoute
import javax.inject.Inject

class SequencesFeatureEntry @Inject constructor() : FeatureEntry {
    override val id: String = "sequences"
    override val titleRes: Int = R.string.sequences_feature_title
    override val subtitleRes: Int = R.string.sequences_feature_subtitle
    override val icon: ImageVector = Icons.Rounded.SelfImprovement
    override val startRoute: Any = SequencesListRoute
    override val order: Int = 0
}
