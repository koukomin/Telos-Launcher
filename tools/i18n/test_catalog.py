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
                <plurals name="count"><item quantity="other"><b>%1$d</b> photos</item></plurals>
            </resources>""")
            target = res / 'values-fr/strings_telos_translations.xml'
            target.write_text('<resources><!-- keep --><string name="old">Ancien</string></resources>')

            def run(script):
                subprocess.run([sys.executable, tools / script, 'fr'], cwd=root, check=True)

            run('extract.py')
            self.assertEqual(json.loads((root / 'missing/fr.json').read_text()), {'new': 'New'})
            (root / 'done/fr.part1.json').write_text('{"new":"Nouveau"}')
            extracted = json.loads((root / 'missing/fr.plurals.json').read_text())
            self.assertEqual(extracted['count']['other'], '<b>%1$d</b> photos')
            forms = root / 'done/fr.plurals.json'
            forms.write_text('{"count":{"other":"<b>%1$s</b> photos"}}')
            run('build.py')
            self.assertIsNone(ET.parse(target).find('plurals'))
            forms.write_text('{"count":{"other":"<b>%1$d</b> photos"}}')
            run('build.py')
            self.assertEqual(ET.parse(target).findtext('plurals/item/b'), '%1$d')
            first = target.read_bytes()
            run('build.py')
            self.assertEqual(target.read_bytes(), first)
            self.assertIn(b'<!-- keep -->', first)
            self.assertEqual([item.get('name') for item in ET.parse(target).getroot()], ['old', 'new', 'count'])

    def test_fill_preserves_trailing_comment_and_rejects_malformed_catalog(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scripts = root / 'tools/i18n'
            scripts.mkdir(parents=True)
            for name in ('fill_all_translations.py', 'resource_catalog.py'):
                shutil.copy(Path(__file__).with_name(name), scripts)
            locale = root / 'core/i18n/src/main/res/values-el'
            locale.mkdir(parents=True)
            target = locale / 'strings_telos_translations.xml'
            command = [sys.executable, scripts / 'fill_all_translations.py']
            broken = '<resources><string name="old">Αρχικό</string>'
            target.write_text(broken)
            result = subprocess.run(command, capture_output=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertEqual(target.read_text(), broken)

            target.write_text(broken + '</resources><!-- translator notes -->')
            subprocess.run(command, check=True)
            self.assertTrue(target.read_text().endswith('<!-- translator notes -->'))
            catalog = ET.parse(target)
            self.assertEqual(catalog.findtext("string[@name='old']"), 'Αρχικό')
            self.assertIsNotNone(catalog.find("string[@name='telos_link_router_label']"))
