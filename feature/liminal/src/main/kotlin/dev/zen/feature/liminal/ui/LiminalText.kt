package dev.zen.feature.liminal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import dev.zen.feature.liminal.domain.AcousticLevels
import java.util.Locale

@Composable
@ReadOnlyComposable
internal fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
@ReadOnlyComposable
internal fun formatDb(db: Float, signed: Boolean = false): String = AcousticLevels.formatDb(db, currentLocale(), signed)

@Composable
@ReadOnlyComposable
internal fun formatPercent(db: Float): String = AcousticLevels.formatPercent(db, currentLocale())
