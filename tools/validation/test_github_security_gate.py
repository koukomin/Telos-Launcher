import io
import unittest
from contextlib import redirect_stdout
from unittest.mock import patch
from urllib.error import HTTPError

import check_github_security_gate as gate


class SecurityGateTest(unittest.TestCase):
    def run_gate(self, responses, expected_exit, **options):
        output = io.StringIO()
        with patch.object(gate, "resolve_token", return_value=(None, None)), \
                patch.object(gate, "fetch_paginated_alerts", side_effect=responses), \
                redirect_stdout(output), self.assertRaises(SystemExit) as result:
            gate.check_security_gate("example/project", **options)
        self.assertEqual(expected_exit, result.exception.code)
        return output.getvalue()

    def test_complete(self):
        self.assertIn("GATE PASSED", self.run_gate([[], [], []], 0))

    def test_partial_access(self):
        denied = HTTPError("", 403, "Forbidden", {}, io.BytesIO())
        output = self.run_gate([[], denied, []], 0)
        self.assertIn("INCOMPLETE: could not verify Secret Scanning", output)
        self.assertNotIn("GATE PASSED", output)
        self.run_gate([[], denied, [{"number": 1}]], 1)

    def test_code_scanning_unavailable(self):
        with patch.object(gate.urllib.request, "urlopen",
                          side_effect=HTTPError("", 404, "Not Found", {}, io.BytesIO())):
            with patch.object(gate, "resolve_token", return_value=(None, None)), \
                    redirect_stdout(io.StringIO()), self.assertRaises(SystemExit) as result:
                gate.check_security_gate("example/project", require_full_access=True)
            self.assertEqual(1, result.exception.code)
