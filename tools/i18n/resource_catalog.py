"""Shared location of the launcher resource catalog for manual i18n tools."""

import os
import re

RESOURCE_ROOT = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), '..', '..', 'core', 'i18n', 'src', 'main', 'res'
)

RESOURCE_HEADER = "<?xml version='1.0' encoding='utf-8'?>\n<resources>"
RESOURCE_END = "</resources>"


def escape_translation(text: str, *, preserve_markup: bool) -> str:
    """Escape a translation using the caller's existing markup policy."""
    if not preserve_markup:
        text = text.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')
    text = text.replace("'", "\\'").replace('"', '\\"').replace('\n', '\\n')
    if text.startswith(('@', '?')):
        text = '\\' + text
    return text


def is_string_alias(value: str) -> bool:
    """Android resolves these through the target resource in the active locale."""
    return re.fullmatch(r'@(?:android:)?string/[\w.]+', value.strip()) is not None
