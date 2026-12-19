import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


class TranslationInventoryTest(unittest.TestCase):
    def test_inherited_aliases_and_stale_overrides(self):
        script = Path(__file__).resolve().parents[1] / "translations/prepare.py"
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            res = root / "core/i18n/src/main/res"
            default = res / "values"
            greek = res / "values-el"
            default.mkdir(parents=True)
            greek.mkdir()
            (default / "labels.xml").write_text('<resources><string name="action">Go</string></resources>')
            (greek / "labels.xml").write_text('<resources><string name="action">Μετάβαση</string></resources>')
            for args in (["init", "-q"], ["add", "."], ["-c", "user.name=Test",
                         "-c", "user.email=test@example.invalid", "commit", "-qm", "base"]):
                subprocess.run(["git", *args], cwd=root, check=True)

            (default / "labels.xml").write_text(
                '<resources><string name="action">@string/title</string>'
                '<string name="title">Continue</string>'
                '<string name="alias">@string/title</string>'
                '<string name="ok">@android:string/ok</string></resources>'
            )
            subprocess.run([sys.executable, script, "--base", "HEAD", "--output", "result.json"],
                           cwd=root, check=True)
            result = json.loads((root / "result.json").read_text())
            self.assertEqual(set(result["locales"]["el"]), {"action", "title"})
