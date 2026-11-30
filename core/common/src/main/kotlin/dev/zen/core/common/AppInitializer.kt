package dev.zen.core.common

/**
 * One-shot work a feature needs at process start (e.g. seeding first-launch templates).
 *
 * Features contribute implementations with Hilt `@IntoSet`; `ZenApplication` runs every
 * initializer once on `@ApplicationScope`, off the main thread. Implementations must be
 * idempotent because they run on every process start.
 */
interface AppInitializer {
    suspend fun initialize()
}
