from pathlib import Path
import sys
import unittest
from unittest.mock import patch


with patch.object(sys, "path", [str(Path(__file__).resolve().parents[1] / "translations"), *sys.path]):
    from generate import android, human, protect, restore


class TranslationEscapesTest(unittest.TestCase):
    def test_android_whitespace_survives_tokenizer_normalization(self):
        source = r"First\nSecond\t%1$s\rLast\\n"
        guarded, values = protect(human(source))
        translated = " ".join(guarded.replace("First", "Πρώτο").split())
        result = android(restore(translated, values))
        self.assertEqual(result, r"Πρώτο\nSecond\t%1$s\rLast\\n")
