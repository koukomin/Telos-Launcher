import io
import unittest
from contextlib import redirect_stdout
from unittest.mock import MagicMock, patch
from urllib.error import HTTPError

import check_github_security_gate as gate


def response(body=b"[]"):
    result = MagicMock()
    result.__enter__.return_value = result
    result.read.return_value = body
    result.headers = {}
    return result


class SecurityGateTests(unittest.TestCase):
    def run_gate(self, first, expected_code, **options):
        output = io.StringIO()
        with (
            patch.object(gate, "resolve_token", return_value=(None, None)),
            patch.object(gate.urllib.request, "urlopen", side_effect=[first, response(), response()]),
            redirect_stdout(output),
            self.assertRaises(SystemExit) as exit_status,
        ):
            gate.check_security_gate("owner/repo", **options)
        self.assertEqual(exit_status.exception.code, expected_code)
        return output.getvalue()

    def test_only_complete_results_pass(self):
        self.assertIn("SECURITY GATE PASSED", self.run_gate(response(), 0))
        for code in (403, 404):
            with self.subTest(code=code):
                error = HTTPError("", code, "Unavailable", {}, None)
                output = self.run_gate(error, 0)
                self.assertIn("INCOMPLETE: Could not verify Code Scanning", output)
                self.assertNotIn("SECURITY GATE PASSED", output)
                self.run_gate(error, 1, require_full_access=True)

    def test_unexpected_payload_is_not_an_empty_list(self):
        self.run_gate(response(b"{}"), 1)
        self.assertIn("INCOMPLETE", self.run_gate(response(b"{}"), 0, advisory=True))

    def test_alerts_still_block_unless_advisory(self):
        self.assertIn("GATE FAILED", self.run_gate(response(b"[{}]"), 1))
        self.assertIn("ADVISORY WARNING", self.run_gate(response(b"[{}]"), 0, advisory=True))
