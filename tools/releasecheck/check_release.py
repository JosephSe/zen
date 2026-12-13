#!/usr/bin/env python3
"""Checks the phone and watch builds for what R8 and the manifests must never get wrong.

Run after `./gradlew assembleDebug :app:assembleRelease :wear:assembleRelease`, from the repo root:

    python3 tools/releasecheck/check_release.py

It reads only build outputs and backup rule XMLs and exits non-zero on the first kind of failure:
  1. No network permission in the merged manifest of either module, debug or release (Zen is offline).
  2. Both modules disable app backup (`android:allowBackup="false"`) and attach both
     `@xml/data_extraction_rules` and `@xml/backup_rules` in merged debug and release manifests.
  3. Backup and device-transfer rule XMLs in both modules contain zero `<include>` rules and exclude
     all sensitive root, database, file, sharedpref, external, and device-protected domains.
  4. Every `dev.zen` activity, service, receiver and provider in a release manifest keeps its name in
     R8's mapping.txt (Android instantiates them by name).
  5. Room's database implementation keeps its name (Room finds it with `Class.forName`).
  6. The serializers of the session and night runtime codecs survive (a running practice is restored
     from them after process death).
  7. `array/android_wear_capabilities`, `xml/data_extraction_rules`, and `xml/backup_rules` survive
     R8 resource shrinking in both release builds.
"""

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP_ID = "dev.zen.app"
NETWORK_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.ACCESS_WIFI_STATE",
    "android.permission.CHANGE_NETWORK_STATE",
    "android.permission.CHANGE_WIFI_STATE",
    "android.permission.CHANGE_WIFI_MULTICAST_STATE",
    "android.permission.NEARBY_WIFI_DEVICES",
}
REQUIRED_EXCLUDED_DOMAINS = {
    "root",
    "database",
    "file",
    "sharedpref",
    "external",
    "device_root",
    "device_database",
    "device_file",
    "device_sharedpref",
}
KEPT_BY_NAME = {"app": ["dev.zen.core.database.ZenDatabase_Impl"], "wear": []}
SERIALIZERS = {
    "app": [
        "dev.zen.feature.sequences.session.SessionRuntimeCodec$RuntimeDto$$serializer",
        "dev.zen.feature.liminal.session.NightRuntimeCodec$RuntimeDto$$serializer",
    ],
    "wear": [],
}
KEPT_RESOURCES = (
    "array:android_wear_capabilities:",
    "xml:data_extraction_rules:",
    "xml:backup_rules:",
)
APPLICATION = re.compile(r"<application\b([^>]*)>", re.S)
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


def check_manifest_backup(module: str, variant: str, text: str, failures: list[str]) -> None:
    match = APPLICATION.search(text)
    if not match:
        failures.append(f":{module} {variant} merged manifest has no <application> tag")
        return
    attrs = match.group(1)
    if 'android:allowBackup="false"' not in attrs:
        failures.append(f":{module} {variant} merged manifest must declare android:allowBackup=\"false\"")
    if 'android:dataExtractionRules="@xml/data_extraction_rules"' not in attrs:
        failures.append(f":{module} {variant} merged manifest missing @xml/data_extraction_rules")
    if 'android:fullBackupContent="@xml/backup_rules"' not in attrs:
        failures.append(f":{module} {variant} merged manifest missing @xml/backup_rules")


def check_backup_xmls(module: str, failures: list[str]) -> None:
    extraction_path = ROOT / module / "src/main/res/xml/data_extraction_rules.xml"
    backup_path = ROOT / module / "src/main/res/xml/backup_rules.xml"
    if not extraction_path.is_file():
        failures.append(f":{module} missing {extraction_path.relative_to(ROOT)}")
        return
    if not backup_path.is_file():
        failures.append(f":{module} missing {backup_path.relative_to(ROOT)}")
        return

    extraction_root = ET.parse(extraction_path).getroot()
    for section_name in ("cloud-backup", "device-transfer"):
        section = extraction_root.find(section_name)
        if section is None:
            failures.append(f":{module} data_extraction_rules.xml missing <{section_name}>")
            continue
        includes = section.findall("include")
        if includes:
            failures.append(f":{module} data_extraction_rules.xml <{section_name}> has <include> entries")
        excluded = {
            el.attrib.get("domain")
            for el in section.findall("exclude")
            if el.attrib.get("path") == "."
        }
        missing = sorted(REQUIRED_EXCLUDED_DOMAINS - excluded)
        if missing:
            failures.append(f":{module} data_extraction_rules.xml <{section_name}> missing root exclusions for {missing}")

    backup_root = ET.parse(backup_path).getroot()
    if backup_root.findall("include"):
        failures.append(f":{module} backup_rules.xml has <include> entries")
    backup_excluded = {
        el.attrib.get("domain")
        for el in backup_root.findall("exclude")
        if el.attrib.get("path") == "."
    }
    missing_backup = sorted(REQUIRED_EXCLUDED_DOMAINS - backup_excluded)
    if missing_backup:
        failures.append(f":{module} backup_rules.xml missing root exclusions for {missing_backup}")


def main() -> int:
    failures: list[str] = []
    for module in ("app", "wear"):
        for variant in ("debug", "release"):
            merged = manifest(module, variant)
            network = NETWORK_PERMISSIONS & set(PERMISSION.findall(merged))
            if network:
                failures.append(f":{module} {variant} asks for {sorted(network)}")
            check_manifest_backup(module, variant, merged, failures)
        check_backup_xmls(module, failures)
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
        print("OK: no network permission; backups/transfer disabled across all domains; manifest classes, Room, runtime codecs and resources survive R8")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
