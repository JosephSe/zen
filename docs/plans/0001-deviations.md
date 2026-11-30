# Plan 0001 Deviations Log

This document records unavoidable toolchain, API, and library adjustments made relative to `docs/plans/0001-meditation-interval-timer.md` during implementation.

## M0 — Repository Scaffolding & Build Logic

1. **Gradle Wrapper Version (`9.4.1` instead of `9.2.1`):**
   - `0001` §11 / `PROJECT.md` referenced Gradle `9.2.1` ("latest stable").
   - AGP `9.2.1` enforces a minimum Gradle version of `9.4.1` (`com.android.internal.version-check`).
   - **Adjustment:** Generated and committed the Gradle `9.4.1` (`-bin`) wrapper running on Corretto JDK `21.0.5`.

2. **API 36 `compileSdk` / `targetSdk` with API-36-Compatible AndroidX Versions:**
   - Installed `platforms;android-36` and `build-tools;36.0.0` via `sdkmanager` (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 34`).
   - Latest AndroidX releases (`compose-bom:2026.11.01`, `core-ktx:1.19.1`, `activity-compose:1.13.0`, `lifecycle:2.11.1`, `navigation-compose:2.10.2`, `hilt-navigation-compose:1.4.0`) declare `minCompileSdk` of `37`/`37.1` in AAR metadata.
   - **Adjustment:** Pinned the latest stable API-36-compatible AndroidX versions in `gradle/libs.versions.toml`: `composeBom = "2026.06.01"`, `coreKtx = "1.18.0"`, `activityCompose = "1.12.4"`, `lifecycle = "2.10.0"`, `navigationCompose = "2.9.8"`, `hiltNavigationCompose = "1.3.0"`.

3. **Gradle 9 `failOnNoDiscoveredTests` on Hilt Library Modules:**
   - In Gradle `9.4.1`, `Test` tasks fail if test-source directories exist (including Hilt `kspTest`-generated sources) without any `@Test` methods.
   - **Adjustment:** Configured `failOnNoDiscoveredTests.set(false)` on `Test` tasks in `AndroidLibraryConventionPlugin` so stub/non-test library modules pass `testDebugUnitTest`, while `:app` and test-containing modules still execute all JUnit 4 tests strictly.

4. **Spotless / ktlint `@Composable` Function Naming:**
   - Added `.editorconfig` and Spotless `editorConfigOverride` with `ktlint_function_naming_ignore_when_annotated_with = Composable` so PascalCase Compose functions pass `spotlessApply` / `spotlessCheck`.
