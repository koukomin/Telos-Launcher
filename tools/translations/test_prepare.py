from contextlib import chdir
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import prepare


class InventoryTest(unittest.TestCase):
    def test_aliases_require_only_the_translated_target(self):
        sources = {
            "apply": {"text": "@string/action"},
            "action": {"text": "@string/label"},
            "label": {"text": "Apply"},
            "cancel": {"text": "@android:string/cancel"},
            "literal": {"text": r"\@string/example"},
        }
        self.assertEqual(
            prepare.translation_keys({"apply", "cancel", "literal"}, sources),
            {"label", "literal"},
        )
        sources["label"]["text"] = "@string/apply"
        with self.assertRaisesRegex(ValueError, "Circular"):
            prepare.translation_keys({"apply"}, sources)
        del sources["label"]
        with self.assertRaisesRegex(ValueError, "Unknown"):
            prepare.translation_keys({"apply"}, sources)

    def test_previous_reads_multibyte_historical_blobs_in_one_batch(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            git = ["git", "-C", tmp]
            subprocess.run([*git, "init", "-q"], check=True)
            for name, text in (("a", "Εφαρμογή"), ("b", "試す")):
                (root / f"{name} label.xml").write_text(
                    f'<resources><string name="{name}">{text}</string></resources>'
                )
            subprocess.run([*git, "add", "."], check=True)
            tree = subprocess.check_output([*git, "write-tree"], text=True).strip()
            (root / "a label.xml").unlink()
            with patch("prepare.subprocess.check_output", wraps=subprocess.check_output) as calls:
                with chdir(root):
                    rows = prepare.previous(Path("."), tree)
                self.assertEqual(calls.call_count, 2)
            self.assertEqual({k: v["text"] for k, v in rows.items()}, {"a": "Εφαρμογή", "b": "試す"})
