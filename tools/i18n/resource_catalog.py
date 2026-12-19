"""Shared location of the launcher resource catalog for manual i18n tools."""

import os
import re
import xml.etree.ElementTree as ET
from pathlib import Path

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


def append_translations(target: Path, lines: list[str]) -> None:
    # INVARIANT: preserve existing entries and translator comments, even after the root.
    if lines:
        document = target.read_text(encoding='utf-8') if target.exists() else RESOURCE_HEADER + '\n' + RESOURCE_END + '\n'
        before, closing, after = document.rpartition(RESOURCE_END)
        if not closing:
            raise ValueError(f'Expected {RESOURCE_END} in {target}')
        updated = before.rstrip() + '\n' + '\n'.join(lines) + '\n' + closing + after
        if len(ET.fromstring(updated)) <= len(ET.fromstring(document)):
            raise ValueError(f'No resources appended to {target}')
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(updated, encoding='utf-8')
