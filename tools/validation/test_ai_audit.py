import importlib.util
import io
from pathlib import Path
import unittest
from unittest.mock import patch


class PrePushTest(unittest.TestCase):
    def test_all_pushed_branches_select_module_checks(self):
        script = Path(__file__).with_name("ai-audit.py")
        spec = importlib.util.spec_from_file_location("audit", script)
        audit = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(audit)

        refs = io.StringIO(
            "refs/heads/ui a refs/heads/ui b\n"
            "refs/heads/music c refs/heads/music d\n"
        )
        def git(*args):
            if args[:2] == ("diff", "--name-only") and "-z" in args:
                return {"a": "app/ui/Screen.kt", "c": "services/comms/Track.kt"}[args[-2]] + "\0"
            return ""

        with (
            patch("sys.argv", [str(script), "--pre-push"]),
            patch("sys.stdin", refs),
            patch.object(audit, "git", git),
            patch.object(audit, "run_command", return_value=True) as run,
            self.assertRaises(SystemExit) as result,
        ):
            audit.main()
        self.assertEqual(result.exception.code, 0)
        self.assertEqual(run.call_args.args[1], [
            str(audit.ROOT_DIR / "gradlew"),
            ":app:ui:compileDefaultDebugKotlin",
            ":services:comms:test",
        ])
