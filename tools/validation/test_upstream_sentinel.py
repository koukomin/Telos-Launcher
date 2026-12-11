"""Regression tests for GitHub upstream requests."""

import importlib.util
import io
import json
import unittest
from pathlib import Path
from unittest.mock import patch
from urllib.error import HTTPError

spec = importlib.util.spec_from_file_location(
    "check_upstreams", Path(__file__).resolve().parents[1] / "upstream" / "check-upstreams.py"
)
sentinel = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sentinel)


class UpstreamSentinelTest(unittest.TestCase):
    def test_commit_baseline_requests_repository_and_comparison(self):
        urls = []

        def respond(request, timeout):
            urls.append(request.full_url)
            responses = {
                "https://api.github.com/repos/owner/repo": {"default_branch": "main"},
                "https://api.github.com/repos/owner/repo/compare/1234567...main": {
                    "status": "ahead", "ahead_by": 2, "html_url": "https://example.com/compare"
                },
            }
            return io.BytesIO(json.dumps(responses[request.full_url]).encode())

        with patch.object(sentinel, "urlopen", side_effect=respond):
            result = sentinel.candidate("owner/repo", {"current_commit": "1234567"})

        self.assertEqual(result, "2 newer commits: https://example.com/compare")
        self.assertEqual(len(urls), 2)

    def test_missing_optional_release_is_not_a_failed_check(self):
        def missing(request, timeout):
            raise HTTPError(request.full_url, 404, "Not Found", None, None)

        with patch.object(sentinel, "urlopen", side_effect=missing):
            self.assertEqual(
                sentinel.candidate("owner/repo", {"current_version": "v1"}),
                "No published stable release. Consider tracking a reviewed commit.",
            )
            with self.assertRaises(HTTPError):
                sentinel.candidate("owner/repo", {"current_commit": "1234567"})


if __name__ == "__main__":
    unittest.main()
