"""Exercise pre-push selection with Git's single-use stdin stream."""
import importlib.util
import io
from pathlib import Path
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("ai-audit.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


class PrePushTest(unittest.TestCase):
    def test_selects_modules_across_pushed_branches(self):
        updates = io.StringIO(
            "refs/heads/a new1 refs/heads/a old1\n"
            "refs/heads/b new2 refs/heads/b old2\n"
        )

        def git(*args):
            if args[:2] == ("diff", "--name-only"):
                if "new1" in args:
                    return "app/ui/Screen.kt\0"
                if "new2" in args:
                    return "services/store/Store.kt\0"
            return ""

        with (
            patch("sys.argv", ["ai-audit.py", "--pre-push"]),
            patch("sys.stdin", updates),
            patch.object(audit, "git", git),
            patch.object(audit, "run_command", return_value=True) as run,
            self.assertRaises(SystemExit) as exit_context,
        ):
            audit.main()
        self.assertEqual(exit_context.exception.code, 0)
        builds = [call.args[1][1:] for call in run.call_args_list
                  if Path(call.args[1][0]).name == "gradlew"]
        self.assertEqual(builds, [[":app:ui:compileDefaultDebugKotlin", ":services:store:test"]])
