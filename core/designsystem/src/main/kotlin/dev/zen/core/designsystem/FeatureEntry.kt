package dev.zen.core.designsystem

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector

interface FeatureEntry {
    val id: String

    @get:StringRes
    val titleRes: Int

    @get:StringRes
    val subtitleRes: Int
    val icon: ImageVector
    val startRoute: Any
    val order: Int
}
