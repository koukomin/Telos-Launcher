import json
import shutil
import tempfile
import unittest
import xml.etree.ElementTree as ET
from contextlib import chdir
from pathlib import Path
from unittest.mock import patch

import build


class TranslationBatchTest(unittest.TestCase):
    def setUp(self):
        root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.enterContext(patch.object(build, 'RESOURCE_ROOT', root))
        self.enterContext(chdir(root))
        Path('missing').mkdir()
        Path('done').mkdir()
        self.catalog = Path('values-el/strings_telos_translations.xml')
        self.catalog.parent.mkdir()
        shutil.copy(Path(build.__file__).resolve().parents[2] / 'core/i18n/src/main/res' / self.catalog,
                    self.catalog)
        self.original = self.catalog.read_bytes()
        Path('missing/el.json').write_text(json.dumps({'sample_new': 'Hi %s', 'sample_bad': '%d'}))
        Path('done/el.part1.json').write_text(json.dumps({'sample_new': 'Γεια %s', 'sample_bad': '%s'}))
        Path('done/el.plurals.json').write_text(json.dumps({'sample_count': {'other': '%d'}}))

    def test_default_adds_missing_entries_once_and_preserves_existing_markup(self):
        build.build('el')
        result = self.catalog.read_bytes()
        self.assertTrue(result.startswith(self.original.rsplit(b'</resources>', 1)[0]))
        root = ET.fromstring(result)
        self.assertEqual(root.findtext("string[@name='sample_new']"), 'Γεια %s')
        self.assertIsNone(root.find("string[@name='sample_bad']"))
        self.assertEqual(root.findtext("plurals[@name='sample_count']/item"), '%d')
        build.build('el')
        self.assertEqual(self.catalog.read_bytes(), result)

    def test_explicit_batch_replaces_only_named_output(self):
        batch = self.catalog.with_name('batch.xml')
        batch.write_text('<resources><string name="old">Old</string></resources>')
        build.build('el', batch.name)
        self.assertEqual([item.get('name') for item in ET.parse(batch).getroot()],
                         ['sample_new', 'sample_count'])
        self.assertEqual(self.catalog.read_bytes(), self.original)

    def test_preserves_precision_and_rename_tokens_but_allows_literal_percent(self):
        source = {'bmi': 'BMI: %1$.1f', 'rename': '{name}.{ext} {n:3}', 'battery': '20% remaining'}
        translated = {'bmi': 'ΔΜΣ', 'rename': '{name}.{ext} {n}', 'battery': 'Απομένει 20%'}
        Path('missing/el.json').write_text(json.dumps(source))
        Path('done/el.part1.json').write_text(json.dumps(translated))
        build.build('el', 'batch.xml')
        root = ET.parse(self.catalog.with_name('batch.xml')).getroot()
        self.assertEqual([(item.get('name'), item.text) for item in root.findall('string')],
                         [('battery', translated['battery'])])

    def test_invalid_markup_leaves_existing_file_intact(self):
        Path('missing/el.json').write_text(json.dumps({'sample_new': '<b>Hi'}))
        Path('done/el.part1.json').write_text(json.dumps({'sample_new': '<b>Γεια'}))
        with self.assertRaises(ET.ParseError):
            build.build('el')
        self.assertEqual(self.catalog.read_bytes(), self.original)
