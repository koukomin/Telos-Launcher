import unittest

from prepare import inherits_translation


class AliasTest(unittest.TestCase):
    def test_alias_requires_a_translated_endpoint(self):
        source = {
            'action': {'text': '@string/label'},
            'label': {'text': '@string/save'},
            'save': {'text': 'Save'},
            'ok': {'text': '@android:string/ok'},
        }
        self.assertTrue(inherits_translation('ok', source, {}))
        self.assertTrue(inherits_translation('action', source, {'save': {'text': 'Guardar'}}))
        self.assertFalse(inherits_translation('action', source, {}))
        self.assertFalse(inherits_translation('action', source, {'save': {'text': '@string/action'}}))
        self.assertFalse(inherits_translation('action', source, {'label': {'text': '@string/missing'}}))
