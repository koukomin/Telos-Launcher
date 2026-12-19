import subprocess
import tempfile
import unittest
from contextlib import chdir

from prepare import RES, inventory


class TranslationInventoryTest(unittest.TestCase):
    def test_new_alias_uses_localized_target_unless_overridden(self):
        def git(*args):
            return subprocess.check_output(["git", *args], text=True).strip()

        with tempfile.TemporaryDirectory() as tmp, chdir(tmp):
            git("init", "-q")
            default = RES / "values"
            default.mkdir(parents=True)
            (default / "label.xml").write_text(
                '<resources><string name="apply">Apply</string></resources>'
            )
            git("add", ".")
            git("-c", "user.name=Test", "-c", "user.email=test@example.invalid",
                "commit", "-qm", "Base resources")
            (default / "alias.xml").write_text(
                '<resources><string name="wallpaper_apply">@string/apply</string></resources>'
            )
            for locale, content in {
                "el": '<string name="apply">Εφαρμογή</string>',
                "fr": '<string name="wallpaper_apply">Appliquer</string>',
                "de": "",
            }.items():
                folder = RES / f"values-{locale}"
                folder.mkdir()
                (folder / "strings.xml").write_text(f"<resources>{content}</resources>")

            result = inventory("HEAD")
            self.assertEqual(result["locales"]["el"], {})
            self.assertEqual(result["locales"]["fr"], {})
            self.assertEqual(list(result["locales"]["de"]), ["apply"])
            self.assertEqual(result["strings"]["apply"]["text"], "Apply")
