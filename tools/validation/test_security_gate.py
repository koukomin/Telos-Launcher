import io
import unittest
from contextlib import redirect_stdout
from unittest.mock import patch
from urllib.error import HTTPError, URLError

import check_github_security_gate as gate


class GateTest(unittest.TestCase):
    def check(self, responses, status, **options):
        output = io.StringIO()
        with (
            patch.object(gate, "resolve_token", return_value=(None, None)),
            patch.object(gate, "fetch_paginated_alerts", side_effect=responses),
            redirect_stdout(output),
            self.assertRaises(SystemExit) as exit_result,
        ):
            gate.check_security_gate("owner/repo", **options)
        self.assertEqual(exit_result.exception.code, status)
        return output.getvalue()

    def test_all_endpoints_required_for_pass_message(self):
        self.assertIn("GATE PASSED", self.check([[], [], []], 0))
        denied = HTTPError("", 403, "Forbidden", {}, None)
        for responses in ([denied] * 3, [[], denied, []]):
            output = self.check(responses, 0)
            self.assertIn("GATE INCOMPLETE", output)
            self.assertNotIn("GATE PASSED", output)
        self.assertIn("GATE FAILED", self.check([denied, [{}], []], 1))

    def test_unavailable_scanner(self):
        missing = HTTPError("", 404, "Not found", {}, None)
        self.assertIn("GATE INCOMPLETE", self.check([missing, [], []], 0))
        self.check([missing], 1, require_full_access=True)
        output = self.check([[], URLError("offline"), []], 0, advisory=True)
        self.assertIn("GATE INCOMPLETE", output)
