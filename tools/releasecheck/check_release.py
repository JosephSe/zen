#!/usr/bin/env python3
"""Checks the phone and watch builds for what R8 and the manifests must never get wrong.

Run after `./gradlew assembleDebug :app:assembleRelease :wear:assembleRelease`, from the repo root:

    python3 tools/releasecheck/check_release.py

It reads only build outputs and exits non-zero on the first kind of failure it reports:
  1. No network permission in the merged manifest of either module, debug or release (Zen is offline).
  2. Every `dev.zen` activity, service, receiver and provider in a release manifest keeps its name in
     R8's mapping.txt (Android instantiates them by name).
  3. Room's database implementation keeps its name (Room finds it with `Class.forName`).
  4. The serializers of the session and night runtime codecs survive (a running practice is restored
     from them after process death).
  5. `array/android_wear_capabilities` survives R8 resource shrinking in both release builds
     (Wear Data Layer `CapabilityClient` discovers peers by it).
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP_ID = "dev.zen.app"
NETWORK_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.ACCESS_WIFI_STATE",
    "android.permission.CHANGE_NETWORK_STATE",
}
KEPT_BY_NAME = {"app": ["dev.zen.core.database.ZenDatabase_Impl"], "wear": []}
SERIALIZERS = {
    "app": [
        "dev.zen.feature.sequences.session.SessionRuntimeCodec$RuntimeDto$$serializer",
        "dev.zen.feature.liminal.session.NightRuntimeCodec$RuntimeDto$$serializer",
    ],
    "wear": [],
}
KEPT_RESOURCES = ("array:android_wear_capabilities:",)
COMPONENT = re.compile(r"<(activity|service|receiver|provider)\s[^>]*?android:name=\"([^\"]+)\"", re.S)
PERMISSION = re.compile(r"<uses-permission[^>]*android:name=\"([^\"]+)\"")


def manifest(module: str, variant: str) -> str:
    found = sorted((ROOT / module / "build/intermediates/merged_manifests" / variant).glob("*/AndroidManifest.xml"))
    if not found:
        sys.exit(f"missing merged {variant} manifest for :{module}; build it first")
    return found[0].read_text()


def mapping(module: str) -> dict:
    path = ROOT / module / "build/outputs/mapping/release/mapping.txt"
    if not path.is_file():
        sys.exit(f"missing {path.relative_to(ROOT)}; run :{module}:assembleRelease first")
    names = {}
    for line in path.read_text().splitlines():
        if line.startswith(("#", " ")) or " -> " not in line:
            continue
        original, obfuscated = line.split(" -> ", 1)
        names[original] = obfuscated.rstrip(":")
    return names


def resource_lines(module: str) -> list[str]:
    path = ROOT / module / "build/outputs/mapping/release/resources.txt"
    if not path.is_file():
        sys.exit(f"missing {path.relative_to(ROOT)}; run :{module}:assembleRelease first")
    return path.read_text().splitlines()


def main() -> int:
    failures = []
    for module in ("app", "wear"):
        for variant in ("debug", "release"):
            network = NETWORK_PERMISSIONS & set(PERMISSION.findall(manifest(module, variant)))
            if network:
                failures.append(f":{module} {variant} asks for {sorted(network)}")
        names = mapping(module)
        for kind, name in COMPONENT.findall(manifest(module, "release")):
            name = APP_ID + name if name.startswith(".") else name
            if name.startswith("dev.zen") and names.get(name) != name:
                failures.append(f":{module} {kind} {name} is {names.get(name, 'missing')} after R8")
        for name in KEPT_BY_NAME[module]:
            if names.get(name) != name:
                failures.append(f":{module} {name} is {names.get(name, 'missing')} after R8")
        for name in SERIALIZERS[module]:
            if name not in names or names[name].startswith("R8$$REMOVED"):
                failures.append(f":{module} {name} was removed by R8")
        res_lines = resource_lines(module)
        for resource in KEPT_RESOURCES:
            matched = [line for line in res_lines if line.startswith(resource)]
            if not matched or any("is not reachable." in line for line in matched) or not any(" reachable " in line for line in matched):
                failures.append(f":{module} resource {resource} did not survive R8 shrinking")
    for failure in failures:
        print("FAIL", failure)
    if not failures:
        print("OK: no network permission; manifest classes, Room, runtime codecs and Wear capabilities survive R8")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
