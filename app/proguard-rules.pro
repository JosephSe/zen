# Zen R8 rules.
#
# No app-specific keeps are needed today (audited against configuration.txt and mapping.txt on
# 2026-12-01, after Liminal, the watch Data Layer, Health Connect, voice recall and Repeat stages;
# `tools/releasecheck/check_release.py` repeats the mechanical part):
#  - Type-safe Navigation routes and the session and night runtime codec DTOs are @Serializable. The Kotlin
#    serialization plugin generates their serializers at compile time, and kotlinx-serialization's
#    bundled consumer rules keep `$$serializer`, `Companion.serializer()` and `$cachedSerializer`.
#    Route names come from each descriptor's baked-in serialName, so obfuscation cannot change them.
#  - Room (generated *_Impl classes, `ZenDatabase_Impl` kept by name) and Hilt/Dagger (generated
#    components) ship their own consumer rules.
#  - Manifest components (activities, services, receivers) are kept by name by AAPT's rules.
#  - Enums stored or sent by name use `valueOf`/`entries` and `name`: the default optimize rules keep
#    `values()`/`valueOf()`, and R8 does not rewrite the names enum constructors are given.
#  - Health Connect is the platform API (`android.health.connect`), so there is no library to shrink.
#  - The Wearable Data Layer (play-services-wearable) ships its own consumer rules.
# Add keeps here only for code reached by reflection that those rules do not cover.
