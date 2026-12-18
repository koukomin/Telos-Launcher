"""Collect missing keys without overwriting translator work or installed resources."""
import subprocess
import sys
from pathlib import Path

languages = ["el", "de", "es", "fr", "it", "pt", "pt-rBR", "ru", "tr", "nl", "pl", "cs", "sk", "sl", "hr", "bg", "ro", "hu", "da", "sv", "fi", "et", "lv", "lt", "ga", "mt", "uk", "nb-rNO", "zh-rCN", "zh-rTW", "ja", "ko", "ar", "hi", "bn", "be", "ia", "ca", "in", "ms", "eo", "iw", "eu", "vi", "th", "az", "fa", "he"]

scratch = Path(__file__).resolve().parent
(scratch / "missing").mkdir(exist_ok=True)
for lang in languages:
    subprocess.run([sys.executable, "../tools/i18n/extract.py", lang], cwd=scratch, check=True)
