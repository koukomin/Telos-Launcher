import unittest

from prepare import missing_keys


class TranslationInventoryTest(unittest.TestCase):
    def test_inherited_alias_requires_a_current_localized_target(self):
        source = {
            'wallpaper_apply': {'text': '@string/hc_apply', 'module': 'core'},
            'hc_apply': {'text': 'Apply', 'module': 'core'},
        }
        keys = set(source)
        greek = {'hc_apply': {'text': 'Εφαρμογή'}}
        self.assertEqual(missing_keys(keys, source, greek, set()), [])
        self.assertEqual(missing_keys(keys, source, {}, set()), sorted(keys))
        self.assertEqual(missing_keys(keys, source, greek, {'hc_apply'}), sorted(keys))

        # An explicit but outdated override shadows the default alias.
        greek['wallpaper_apply'] = {'text': 'ΟΚ'}
        self.assertEqual(missing_keys(keys, source, greek, {'wallpaper_apply'}), ['wallpaper_apply'])
