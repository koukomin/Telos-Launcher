"""History reads must preserve XML boundaries and resource ordering."""
import subprocess
import tempfile
import unittest
from pathlib import Path
from contextlib import chdir

from prepare import previous


class TranslationHistoryTest(unittest.TestCase):
    def test_multiple_files_and_missing_locale(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(['git', 'init', '-q', tmp], check=True)
            values = root / 'values-el'
            values.mkdir()
            for name, text in [('a', 'Άλμπουμ'), ('b', 'Λίστα')]:
                (values / f'{name}.xml').write_text(
                    f'<resources>\n<string name="{name}">{text}</string>\n</resources>',
                    encoding='utf-8',
                )
            subprocess.run(['git', '-C', tmp, 'add', 'values-el'], check=True)
            tree = subprocess.check_output(['git', '-C', tmp, 'write-tree'], text=True).strip()
            with chdir(tmp):
                rows = previous(Path('values-el'), tree)
                self.assertEqual({k: v['text'] for k, v in rows.items()}, {'a': 'Άλμπουμ', 'b': 'Λίστα'})
                self.assertEqual(previous(Path('values-fr'), tree), {})
