"""Regression tests for the Android Tor upstream sentinel."""

import importlib.util
import io
import json
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest.mock import patch
from urllib.error import HTTPError

spec = importlib.util.spec_from_file_location(
    "check_tor", Path(__file__).resolve().parents[1] / "upstream" / "check-tor.py"
)
check_tor = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check_tor)


class TorAndroidUpstreamTest(unittest.TestCase):
    def setUp(self):
        self.responses = {
            f"{check_tor.MAVEN}/maven-metadata.xml":
                b"<metadata><versioning><versions><version>0.4.9.17</version>"
                b"</versions></versioning></metadata>",
            check_tor.GUARDIAN_INDEX: json.dumps([
                {"type": "dir", "name": "0.4.9.18.1"},
                {"type": "dir", "name": "0.4.9.18.2"},
                {"type": "dir", "name": "0.4.9.19-rc1"},
                {"type": "file", "name": "maven-metadata.xml"},
            ]).encode(),
        }
        self.add_release(check_tor.MAVEN, "0.4.9.17")
        self.guardian_aar = self.add_release(check_tor.GUARDIAN_MAVEN, "0.4.9.18.1")

        def read(url, *, limit=None):
            data = self.responses.get(url)
            if data is None:
                raise HTTPError(url, 404, "Not Found", None, None)
            if isinstance(data, Exception):
                raise data
            if url.endswith(".aar"):
                self.assertEqual(limit, 4)
            return data[:limit]

        patcher = patch.object(check_tor, "read", side_effect=read)
        patcher.start()
        self.addCleanup(patcher.stop)

    def add_release(self, root, version, *, aar=b"PK\x03\x04", packaging="aar"):
        stem = f"{root}/{version}/tor-android-{version}"
        self.responses[f"{stem}.pom"] = (
            '<project xmlns="http://maven.apache.org/POM/4.0.0">'
            "<groupId>info.guardianproject</groupId><artifactId>tor-android</artifactId>"
            f"<version>{version}</version><packaging>{packaging}</packaging></project>"
        ).encode()
        if aar is not None:
            self.responses[f"{stem}.aar"] = aar
        return f"{stem}.aar"

    def test_discovers_guardian_release_missing_from_central_metadata(self):
        self.assertEqual(check_tor.latest_tor_android(), ("0.4.9.18.1", self.guardian_aar))

    def test_skips_release_with_pom_but_no_aar(self):
        self.add_release(check_tor.GUARDIAN_MAVEN, "0.4.9.18.2", aar=None)
        self.assertEqual(check_tor.latest_tor_android(), ("0.4.9.18.1", self.guardian_aar))

    def test_rejects_non_zip_aar_and_falls_back_to_central(self):
        self.responses[self.guardian_aar] = b"<html>not an archive</html>"
        expected = f"{check_tor.MAVEN}/0.4.9.17/tor-android-0.4.9.17.aar"
        self.assertEqual(check_tor.latest_tor_android(), ("0.4.9.17", expected))

    def test_does_not_report_success_when_guardian_index_is_unavailable(self):
        self.responses[check_tor.GUARDIAN_INDEX] = HTTPError(
            check_tor.GUARDIAN_INDEX, 503, "Service Unavailable", None, None
        )
        with self.assertRaises(HTTPError):
            check_tor.latest_tor_android()

    def test_main_reports_android_without_the_removed_client(self):
        output = io.StringIO()
        with patch.dict(check_tor.os.environ, {}, clear=True), redirect_stdout(output):
            check_tor.main()
        self.assertIn("Telos Network tor-android", output.getvalue())
        self.assertIn(self.guardian_aar, output.getvalue())


if __name__ == "__main__":
    unittest.main()
