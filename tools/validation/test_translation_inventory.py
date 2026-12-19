import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


class TranslationInventoryTest(unittest.TestCase):
    def test_aliases_follow_targets_without_hiding_stale_overrides(self):
        script = Path(__file__).resolve().parents[1] / "translations/prepare.py"
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            res = root / "core/i18n/src/main/res"
            source = res / "values/strings.xml"
            greek = res / "values-el/strings.xml"
            for file in (source, greek):
                file.parent.mkdir(parents=True)
            source.write_text('<resources><string name="title">Title</string>'
                              '<string name="override">Previous</string></resources>')
            greek.write_text('<resources><string name="override">Παλαιό</string>'
                             '<string name="apply">Εφαρμογή</string></resources>')
            subprocess.run(["git", "init", "-q"], cwd=root, check=True)
            subprocess.run(["git", "add", "."], cwd=root, check=True)
            base = subprocess.check_output(["git", "write-tree"], cwd=root, text=True).strip()
            source.write_text("""<resources>
                <string name="title">Title</string>
                <string name="override">@string/apply</string>
                <string name="apply">Apply</string>
                <string name="confirm">@string/apply</string>
                <string name="ok">@android:string/ok</string>
                <string name="header">@string/title</string>
                <string name="heading">@string/header</string>
                <string name="broken">@string/unknown</string>
                <string name="loop">@string/loop</string>
            </resources>""")
            subprocess.run(["git", "add", "."], cwd=root, check=True)
            subprocess.run(["git", "-c", "user.name=Test", "-c", "user.email=test@example.org",
                            "commit", "-qm", "Fixture"], cwd=root, check=True)
            subprocess.run([sys.executable, script, "--base", base, "--output", "out.json"],
                           cwd=root, check=True)
            data = json.loads((root / "out.json").read_text())
            self.assertEqual(set(data["locales"]["el"]), {"override", "title", "broken", "loop"})
            self.assertEqual(data["strings"]["title"]["text"], "Title")
