"""Shared location of the launcher resource catalog for manual i18n tools."""

import os

RESOURCE_ROOT = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), '..', '..', 'core', 'i18n', 'src', 'main', 'res'
)


def escape_translation(text: str, *, preserve_markup: bool) -> str:
    """Escape a translation using the caller's existing markup policy."""
    if not preserve_markup:
        text = text.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')
    text = text.replace("'", "\\'").replace('"', '\\"').replace('\n', '\\n')
    if text.startswith(('@', '?')):
        text = '\\' + text
    return text
