# Zen watch R8 rules. Add keeps here only for code reached by reflection that the libraries'
# bundled consumer rules do not cover.
#
# None are needed today (audited 2026-12-01): Health Services keeps its protobuf-lite message fields
# (`-keepclassmembers class * extends androidx.health.services.client.proto.GeneratedMessageLite`),
# play-services-wearable and androidx.wear ship their own rules, the manifest's services and activity
# are kept by name, and `WristProtocol` decodes enums by `name`, which R8 leaves as written.
# `tools/releasecheck/check_release.py` checks the manifest classes and permissions after a build.
