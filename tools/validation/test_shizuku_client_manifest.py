#!/usr/bin/env python3
"""Check the manifest contract shared by the built-in and standalone Shizuku servers."""

import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ANDROID_NAME = "{http://schemas.android.com/apk/res/android}name"
ANDROID = "{http://schemas.android.com/apk/res/android}"
API = "moe.shizuku.manager.permission.API_V23"
MANAGER = "moe.shizuku.manager.permission.MANAGER"
GROUP = "moe.shizuku.manager.permission-group.API"


class ShizukuClientManifestTest(unittest.TestCase):
    def test_teloss_manifest_is_a_client_without_redeclaring_standalone_permissions(self):
        manifest = ET.parse(ROOT / "app/app/src/main/AndroidManifest.xml").getroot()
        uses = {node.get(ANDROID_NAME) for node in manifest.findall("uses-permission")}
        definitions = {node.get(ANDROID_NAME) for node in manifest.findall("permission")}
        groups = {node.get(ANDROID_NAME) for node in manifest.findall("permission-group")}
        self.assertIn(API, uses)
        self.assertNotIn(MANAGER, uses)
        self.assertNotIn(API, definitions)
        self.assertNotIn(MANAGER, definitions)
        self.assertNotIn(GROUP, groups)

    def test_receiver_remains_accessible_only_to_a_privileged_server(self):
        manifest = ET.parse(ROOT / "services/app-management/src/main/AndroidManifest.xml").getroot()
        provider = next(node for node in manifest.findall("application/provider")
                        if node.get(ANDROID_NAME) == "rikka.shizuku.ShizukuProvider")
        self.assertIn("${applicationId}.shizuku", provider.get(ANDROID + "authorities").split(";"))
        self.assertEqual("true", provider.get(ANDROID + "exported"))
        self.assertEqual("false", provider.get(ANDROID + "multiprocess"))
        self.assertEqual("android.permission.INTERACT_ACROSS_USERS_FULL", provider.get(ANDROID + "permission"))


if __name__ == "__main__":
    unittest.main()
