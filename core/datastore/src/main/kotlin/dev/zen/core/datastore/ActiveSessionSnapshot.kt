package dev.zen.core.datastore

data class ActiveSessionSnapshot(
    val token: String,
    val sequenceId: Long,
    val sequenceName: String,
    val bootCount: Int,
    val savedAtWallMs: Long,
    val plannedEndWallMs: Long?,
    val payloadJson: String,
)
