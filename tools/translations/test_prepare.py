import contextlib
from pathlib import Path
import subprocess
import tempfile
import unittest

from prepare import previous, translation_keys


class TranslationKeysTest(unittest.TestCase):
    def test_resolves_newly_surfaced_aliases_to_local_text_once(self):
        sources = {
            'action': {'text': '@string/apply'},
            'apply': {'text': '@string/hc_apply'},
            'hc_apply': {'text': 'Apply'},
            'system': {'text': '@android:string/ok'},
            'literal': {'text': r'\@string/example'},
            'unrelated': {'text': 'Cancel'},
        }
        keys = {'action', 'apply', 'system', 'literal', 'external'}
        self.assertEqual(translation_keys(sources, keys), {'hc_apply', 'literal'})

    def test_previous_reads_historical_utf8_blobs_in_path_order(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(['git', 'init', '-q'], cwd=root, check=True)
            for file, text in [('a.xml', 'A'), ('b.xml', 'Βήτα')]:
                (root / file).write_text(
                    f'<resources><string name="title">{text}</string></resources>',
                    encoding='utf-8',
                )
            subprocess.run(['git', 'add', '.'], cwd=root, check=True)
            tree = subprocess.check_output(['git', 'write-tree'], cwd=root, text=True).strip()
            (root / 'b.xml').unlink()
            with contextlib.chdir(root):
                self.assertEqual(previous(Path('.'), tree)['title']['text'], 'Βήτα')
                self.assertEqual(previous(Path('absent'), tree), {})
