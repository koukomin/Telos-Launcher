import json
import shutil
import subprocess
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


class CatalogTest(unittest.TestCase):
    def test_incremental_batch_preserves_prior_work_and_checks_plural_tokens(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            tools = root / 'tools/i18n'
            tools.mkdir(parents=True)
            for name in ('build.py', 'extract.py', 'resource_catalog.py'):
                shutil.copy(Path(__file__).with_name(name), tools)
            res = root / 'core/i18n/src/main/res'
            for folder in (res / 'values', res / 'values-fr', root / 'missing', root / 'done'):
                folder.mkdir(parents=True)
            (res / 'values/strings.xml').write_text("""<resources>
                <string name="old">Old</string>
                <string name="alias">@string/old</string>
                <string name="new">New</string>
                <plurals name="count">
                    <item quantity="one">Only &amp; exactly <b>%1$d</b> photo</item>
                    <item quantity="other">%1$d photos</item>
                </plurals>
            </resources>""")
            target = res / 'values-fr/strings_telos_translations.xml'
            target.write_text('<resources><!-- keep --><string name="old">Ancien</string></resources>')

            def run(script):
                subprocess.run([sys.executable, tools / script, 'fr'], cwd=root, check=True)

            run('extract.py')
            self.assertEqual(json.loads((root / 'missing/fr.json').read_text()), {'new': 'New'})
            (root / 'done/fr.part1.json').write_text('{"new":"Nouveau"}')
            extracted = json.loads((root / 'missing/fr.plurals.json').read_text())
            self.assertEqual(extracted['count']['one'], 'Only &amp; exactly <b>%1$d</b> photo')
            forms = root / 'done/fr.plurals.json'
            forms.write_text('{"count":{"other":"%1$s photos"}}')
            run('build.py')
            self.assertIsNone(ET.parse(target).find('plurals'))
            forms.write_text('{"count":{"one":"Une &amp; seulement <b>%1$d</b> photo","other":"%1$d photos"}}')
            run('build.py')
            singular = ET.parse(target).find("plurals/item[@quantity='one']")
            self.assertEqual(singular.text, 'Une & seulement ')
            self.assertEqual(singular.findtext('b'), '%1$d')
            self.assertEqual(singular.find('b').tail, ' photo')
            first = target.read_bytes()
            run('build.py')
            self.assertEqual(target.read_bytes(), first)
            self.assertIn(b'<!-- keep -->', first)
            self.assertEqual([item.get('name') for item in ET.parse(target).getroot()], ['old', 'new', 'count'])
