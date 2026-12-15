import json
import math
import subprocess
import sys
import tempfile
from pathlib import Path
import unittest

from virtual_app_frames import parse_frames, summarize


class FrameStatsTest(unittest.TestCase):
    def test_parses_completed_frames_and_ignores_skipped_or_malformed_rows(self):
        dump = """header
---PROFILEDATA---
Flags,IntendedVsync,FrameCompleted,Other
0,1000000000,1010000000,1
1,1000000000,1010000000,1
0,2000000000,2030000000,1
0,3000000000,0,1
0,3000000000,9223372036854775807,1
0,not-a-time,3,1
---PROFILEDATA---
"""
        frames = parse_frames(dump)
        self.assertEqual([10.0, 30.0], frames)
        self.assertEqual(2, summarize(frames, 60)["frames"])
        self.assertEqual(1, summarize(frames, 60)["over_budget_frames"])
        self.assertEqual(30.0, summarize(frames, 60)["p95_ms"])

    def test_missing_data_and_invalid_refresh_are_errors(self):
        self.assertEqual([], parse_frames("No process found"))
        with self.assertRaises(ValueError):
            summarize([], 60)
        for invalid in (0, -1, math.nan, math.inf):
            with self.assertRaises(ValueError):
                summarize([1.0], invalid)

    def test_cli_summarizes_a_dump_and_rejects_missing_profile_data(self):
        with tempfile.TemporaryDirectory() as tmp:
            dump = Path(tmp) / "framestats.txt"
            dump.write_text("---PROFILEDATA---\nFlags,IntendedVsync,FrameCompleted\n0,1,20000001\n---PROFILEDATA---")
            command = [sys.executable, str(Path(__file__).with_name("virtual_app_frames.py")), "--input", str(dump), "--refresh-rate", "60"]
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertEqual(1, json.loads(result.stdout)["over_budget_frames"])
            dump.write_text("No process found")
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertNotEqual(0, result.returncode)
            self.assertIn("No completed", result.stderr)

    def test_multiple_windows_are_collected(self):
        section = "---PROFILEDATA---\nFlags,IntendedVsync,FrameCompleted\n0,1,1000001\n---PROFILEDATA---"
        self.assertEqual([1.0, 1.0], parse_frames(section + "\n" + section))


if __name__ == "__main__":
    unittest.main()
