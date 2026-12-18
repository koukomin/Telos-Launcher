import importlib.util
import io
import unittest
from pathlib import Path
from unittest.mock import patch


spec = importlib.util.spec_from_file_location("ai_audit", Path(__file__).with_name("ai-audit.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


class PrePushTests(unittest.TestCase):
    def test_selects_modules_from_every_pushed_branch(self):
        refs = "refs/heads/ui b refs/heads/ui a\nrefs/heads/store d refs/heads/store c\n"

        def git(*args):
            if args[:2] == ("diff", "--name-only") and "-z" in args:
                return {"a": "app/ui/Screen.kt\0", "c": "services/store/Store.kt\0"}[args[3]]
            return ""

        with (
            patch("sys.stdin", io.StringIO(refs)),
            patch("sys.argv", ["ai-audit.py", "--pre-push"]),
            patch.object(audit, "git", side_effect=git),
            patch.object(audit, "run_command", return_value=True) as run,
            self.assertRaises(SystemExit) as result,
        ):
            audit.main()

        self.assertEqual(result.exception.code, 0)
        self.assertIn(
            [str(audit.ROOT_DIR / "gradlew"), ":app:ui:compileDefaultDebugKotlin", ":services:store:test"],
            [call.args[1] for call in run.call_args_list],
        )
