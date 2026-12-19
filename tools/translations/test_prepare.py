import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import prepare


class InventoryTest(unittest.TestCase):
    def test_inherited_alias_requires_a_current_localized_target(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            base = root / 'values'
            greek = root / 'values-el'
            base.mkdir()
            greek.mkdir()
            (base / 'strings.xml').write_text(
                '<resources><string name="apply">Apply</string>'
                '<string name="wallpaper_apply">@string/apply</string></resources>'
            )
            target = greek / 'strings.xml'
            target.write_text('<resources><string name="apply">Εφαρμογή</string></resources>')

            with (
                patch.object(prepare, 'RES', root),
                patch.object(prepare, 'RESOURCE_MODULES', {'core': root}),
                patch.object(prepare.subprocess, 'check_output', return_value=''),
                patch.object(prepare, 'previous') as previous,
            ):
                previous.return_value = {}
                self.assertEqual({}, prepare.inventory('base')['locales']['el'])
                previous.assert_called_once_with(base, 'base')

                previous.side_effect = lambda path, _: {
                    'apply': {'text': 'Use' if path == base else 'Εφαρμογή'}
                }
                expected = {'apply', 'wallpaper_apply'}
                self.assertEqual(expected, set(prepare.inventory('base')['locales']['el']))
                target.unlink()
                self.assertEqual(expected, set(prepare.inventory('base')['locales']['el']))
