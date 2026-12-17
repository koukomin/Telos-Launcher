import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("drawer_capture", Path(__file__).with_name("collect_drawer_sample.py"))
capture = importlib.util.module_from_spec(spec)
spec.loader.exec_module(capture)


class DrawerCaptureTest(unittest.TestCase):
    def test_collects_before_after_and_frame_stats_from_selected_device(self):
        calls = []

        def fake_run(command, **kwargs):
            calls.append(command)
            return subprocess.CompletedProcess(command, 0, stdout="123\n", stderr="")

        with tempfile.TemporaryDirectory() as root, patch.object(capture.subprocess, "run", fake_run):
            out = Path(root) / "before"
            capture.collect("adb", "serial-1", "com.dimitris.telos.debug", out, 3, sleep=lambda _: None)
            self.assertEqual(json.loads((out / "device.json").read_text())["duration_seconds"], 3)
            self.assertTrue((out / "memory-before.txt").exists())
            self.assertTrue((out / "memory-after.txt").exists())
            self.assertTrue((out / "framestats.txt").exists())
            self.assertTrue(all(call[:3] == ["adb", "-s", "serial-1"] for call in calls))
            self.assertTrue(any(call[-3:] == ["gfxinfo", "com.dimitris.telos.debug", "reset"] for call in calls))
            with self.assertRaises(FileExistsError):
                capture.collect("adb", "serial-1", "com.dimitris.telos.debug", out, 3, sleep=lambda _: None)

    def test_invalid_input_does_not_contact_device(self):
        with tempfile.TemporaryDirectory() as root, patch.object(capture.subprocess, "run") as run:
            with self.assertRaises(ValueError):
                capture.collect("adb", "serial-1", "bad;package", Path(root) / "out", 3)
            run.assert_not_called()


if __name__ == "__main__":
    unittest.main()
