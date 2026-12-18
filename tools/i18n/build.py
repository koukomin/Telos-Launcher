import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from resource_catalog import RESOURCE_END, RESOURCE_HEADER, RESOURCE_ROOT, escape_translation


def placeholders(text):
    # Keep literal percentages such as "20% remaining" out of the format tokens.
    return sorted(re.findall(
        r'%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[a-zA-Z%]|\{(?:name|ext|n(?::\d+)?)\}|<[^>]+>',
        text,
    ))


def esc(text):
    return escape_translation(text, preserve_markup=re.search(r'<[a-z]', text) is not None)


def build(locale, output=None):
    directory = Path(RESOURCE_ROOT) / f'values-{locale}'
    target = directory / (output or 'strings_telos_translations.xml')
    source = json.loads(Path(f'missing/{locale}.json').read_text(encoding='utf-8'))
    translations = {}
    for part in sorted(Path('done').glob(f'{locale}.part*.json')):
        translations.update(json.loads(part.read_text(encoding='utf-8')))
    plural_file = Path(f'done/{locale}.plurals.json')
    plurals = json.loads(plural_file.read_text(encoding='utf-8')) if plural_file.exists() else {}

    # Extraction only includes missing keys. Never replace earlier batches by default.
    prefix, suffix = RESOURCE_HEADER + '\n', RESOURCE_END + '\n'
    existing = set()
    if output is None and target.exists():
        catalog = target.read_text(encoding='utf-8')
        root = ET.fromstring(catalog)
        existing = {(item.tag, item.get('name')) for item in root}
        prefix, end, tail = catalog.rpartition(RESOURCE_END)
        if root.tag != 'resources' or not end:
            raise ValueError(f'Expected a resources catalog in {target}')
        suffix = end + tail

    lines = []
    bad = []
    for key, value in translations.items():
        if key not in source or ('string', key) in existing:
            continue
        if placeholders(source[key]) != placeholders(value):
            bad.append(key)
            continue
        lines.append(f'    <string name="{key}">{esc(value)}</string>')
    written = len(lines)
    for key, quantities in plurals.items():
        if ('plurals', key) in existing:
            continue
        lines.append(f'    <plurals name="{key}">')
        for quantity, text in quantities.items():
            lines.append(f'        <item quantity="{quantity}">{esc(text)}</item>')
        lines.append('    </plurals>')

    if lines or output is not None or not target.exists():
        result = prefix + '\n'.join(lines) + '\n' + suffix
        ET.fromstring(result)
        directory.mkdir(parents=True, exist_ok=True)
        target.write_text(result, encoding='utf-8')
    remaining = source.keys() - {name for tag, name in existing if tag == 'string'}
    print(locale, 'written', written, 'skipped(placeholder mismatch)', bad[:10], len(bad),
          'missing', len(remaining) - written - len(bad))


if __name__ == '__main__':
    build(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
