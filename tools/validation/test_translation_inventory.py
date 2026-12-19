from contextlib import chdir
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "translations"))
from prepare import previous, translation_targets
sys.path.pop(0)


class TranslationInventoryTest(unittest.TestCase):
    def test_aliases_require_only_the_localized_target(self):
        current = {key: {"text": value} for key, value in {
            "apply": "@string/button", "button": "@string/label",
            "label": "Apply", "ok": "@android:string/ok", "literal": r"\@string/text",
        }.items()}
        self.assertEqual(translation_targets({"apply", "ok", "literal"}, current), {"label", "literal"})
        current["label"]["text"] = "@string/apply"
        with self.assertRaisesRegex(ValueError, "Cyclic"):
            translation_targets({"apply"}, current)

    def test_historical_resources_are_read_from_git_in_byte_order(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(["git", "init", "-q", tmp], check=True)
            resources = root / "values"
            resources.mkdir()
            for key, text in [("a", "Λήψεις"), ("b", "Two\nlines")]:
                (resources / f"{key}.xml").write_text(
                    f'<resources><string name="{key}">{text}</string></resources>'
                )
            subprocess.run(["git", "-C", tmp, "add", "."], check=True)
            tree = subprocess.check_output(["git", "-C", tmp, "write-tree"], text=True).strip()
            (resources / "a.xml").unlink()
            with chdir(tmp):
                rows = previous("values", tree)
                self.assertEqual(previous("absent", tree), {})
            self.assertEqual({k: v["text"] for k, v in rows.items()}, {"a": "Λήψεις", "b": "Two\nlines"})
