import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET


class TranslationBatchTest(unittest.TestCase):
    def test_replaying_batch_preserves_existing_work(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scripts = root / "tools/i18n"
            shutil.copytree(Path(__file__).resolve().parents[1] / "i18n", scripts)
            resources = root / "core/i18n/src/main/res"
            locale = resources / "values-el"
            for folder in (resources / "values", locale, root / "missing", root / "done"):
                folder.mkdir(parents=True)
            (resources / "values/strings.xml").write_text(
                '<resources><string name="ok">@android:string/ok</string><string name="alias">@string/title</string>'
                '<string name="title">Title</string><string name="count">%d items</string>'
                '<string name="pages">{n} of {total}</string>'
                '<string name="rename">{name}.{ext} ({n:3})</string>'
                '<string name="late">Late</string></resources>'
            )
            target = locale / "strings_telos_translations.xml"
            target.write_text('<resources><string name="old">Αρχικό</string></resources>')
            subprocess.run([sys.executable, scripts / "extract.py", "el"], cwd=root, check=True)
            missing = json.loads((root / "missing/el.json").read_text())
            self.assertEqual(set(missing), {"title", "count", "late", "pages", "rename"})
            missing["alias"] = "@string/title"
            (root / "missing/el.json").write_text(json.dumps(missing))
            (locale / "other.xml").write_text('<resources><string name="late">Νέο</string></resources>')
            (root / "done/el.part1.json").write_text(json.dumps({
                "pages": "{n} από {σύνολο}", "rename": "{name}.{ext} ({n})",
                "alias": "@string/title", "title": "Τίτλος", "late": "Late", "count": "missing placeholder"
            }))
            for _ in range(2):
                subprocess.run([sys.executable, scripts / "build.py", "el"], cwd=root, check=True)
                self.assertEqual(
                    [(item.get("name"), item.text) for item in ET.parse(target).getroot()],
                    [("old", "Αρχικό"), ("title", "Τίτλος")],
                )
