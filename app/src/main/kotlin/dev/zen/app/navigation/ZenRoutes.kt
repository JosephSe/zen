package dev.zen.app.navigation

import kotlinx.serialization.Serializable

/** Sanctum root destination (Sit | Tonight faces, fixed Studio / Journal doors). */
@Serializable
data object HomeRoute

/** Fixed Studio door (Sequence library, editor, Wave Sculptor, Acoustic profiles → Floor Finder). */
@Serializable
data object StudioRoute

/** Fixed Journal door (Sit history, Night history, Sleep & correlations). */
@Serializable
data object JournalRoute

/** Quiet Instrument menu (Settings, sovereignty/light policy, editable night window, reliability). */
@Serializable
data object SettingsRoute
