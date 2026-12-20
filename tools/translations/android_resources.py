"""Shared rules for Android translation resources."""

import sys
from pathlib import Path

# Translation scripts run directly, with only tools/translations on the import path.
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "i18n"))
from resource_catalog import FORMAT_TOKEN_PATTERN as FORMAT_TOKEN_PATTERN


def locale_folder(locale: str, *, appops: bool) -> str:
    if appops:
        if locale == "zh-rCN":
            return "values-b+zh+Hans"
        if locale == "zh-rTW":
            return "values-b+zh+Hant"
    return "values-" + locale
