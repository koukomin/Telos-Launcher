import unittest

from prepare import translation_keys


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
