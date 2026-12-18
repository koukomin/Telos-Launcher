"""Append validated translations from the missing-key workflow to a locale catalog."""

import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from resource_catalog import RESOURCE_END, RESOURCE_HEADER, RESOURCE_ROOT, escape_translation, is_string_alias


def placeholders(text):
    # INVARIANT: PDF and batch rename templates use literal, case-sensitive tokens.
    return sorted(re.findall(r'%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]|<[^>]+>|\{(?:name|ext|total|n(?::\d+)?)\}', text))


def escape(text):
    return escape_translation(text, preserve_markup=re.search(r'<[a-z]', text) is not None)


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def build(locale, filename='strings_telos_translations.xml'):
    directory = Path(RESOURCE_ROOT) / ('values-' + locale)
    target = directory / filename
    source = load(Path(f'missing/{locale}.json'))
    translations = {}
    for part in sorted(Path('done').glob(f'{locale}.part*.json')):
        translations.update(load(part))

    # INVARIANT: an extraction contains only missing keys. Never replace prior batches,
    # even on a retry or when another locale file gained the same key after extraction.
    existing = {(item.tag, item.get('name')) for file in directory.glob('*.xml')
                for item in ET.parse(file).getroot()}
    lines = []
    bad = []
    for key, text in translations.items():
        if key not in source or is_string_alias(source[key]) or ('string', key) in existing:
            continue
        if placeholders(source[key]) != placeholders(text):
            bad.append(key)
            continue
        lines.append(f'    <string name="{key}">{escape(text)}</string>')

    plural_file = Path(f'done/{locale}.plurals.json')
    if plural_file.exists():
        originals = load(Path(f'missing/{locale}.plurals.json'))
        for key, forms in load(plural_file).items():
            if key not in originals or ('plurals', key) in existing:
                continue
            base = originals[key]
            if 'other' not in forms or any(
                quantity not in {'zero', 'one', 'two', 'few', 'many', 'other'}
                or placeholders(text) != placeholders(base.get(quantity, base['other']))
                for quantity, text in forms.items()
            ):
                bad.append(key)
                continue
            lines.append(f'    <plurals name="{key}">')
            for quantity, text in forms.items():
                lines.append(f'        <item quantity="{quantity}">{escape(text)}</item>')
            lines.append('    </plurals>')

    if lines:
        document = target.read_text(encoding='utf-8') if target.exists() else RESOURCE_HEADER + '\n' + RESOURCE_END + '\n'
        before, closing, after = document.rpartition(RESOURCE_END)
        if not closing:
            raise ValueError(f'Expected {RESOURCE_END} in {target}')
        updated = before.rstrip() + '\n' + '\n'.join(lines) + '\n' + closing + after
        ET.fromstring(updated)
        directory.mkdir(parents=True, exist_ok=True)
        target.write_text(updated, encoding='utf-8')
    print(locale, 'skipped invalid translations:', len(bad), bad[:10])


if __name__ == '__main__':
    build(*sys.argv[1:])
