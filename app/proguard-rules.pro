# Zen R8 rules.
#
# No app-specific keeps are needed today (verified for M6 against mapping.txt):
#  - Type-safe Navigation routes and the SessionRuntimeCodec DTOs are @Serializable. The Kotlin
#    serialization plugin generates their serializers at compile time, and kotlinx-serialization's
#    bundled consumer rules keep `$$serializer`, `Companion.serializer()` and `$cachedSerializer`.
#    Route names come from each descriptor's baked-in serialName, so obfuscation cannot change them.
#  - Room (generated *_Impl classes) and Hilt/Dagger (generated components) ship their own consumer rules.
# Add keeps here only for code reached by reflection that those rules do not cover.
