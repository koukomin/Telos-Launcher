#!/usr/bin/env python3
"""Inventory changed host and embedded AppOps resources without running inference."""
from io import BytesIO
import argparse, json, pathlib, re, subprocess, xml.etree.ElementTree as ET
from android_resources import is_string_alias, locale_folder

BASE = 'af228c22344bd1bd214db65d8bb16c502d654113'
RES = pathlib.Path('core/i18n/src/main/res')
APP_OPS_RES = pathlib.Path('libs/appops-next/src/main/res')
RESOURCE_MODULES = {'core': RES, 'appops': APP_OPS_RES}

def records(paths, reader, module=None):
    result = {}
    for path in sorted(paths):
        for item in ET.fromstring(reader(path)):
            if item.tag == 'string' and item.get('translatable') != 'false':
                row = {'text': ''.join(item.itertext()), 'xml': ET.tostring(item, encoding='unicode')}
                if module: row['module'] = module
                result[item.get('name')] = row
    return result

def previous(directory, base):
    tree = subprocess.check_output(['git', 'ls-tree', '-rz', base, '--', str(directory)])
    blobs = {}
    for entry in tree.split(b'\0'):
        if entry.endswith(b'.xml'):
            metadata, path = entry.split(b'\t', 1)
            blobs[path] = metadata.split()[2]
    if not blobs:
        return {}

    # INVARIANT: preserve path order for duplicate keys, but read one locale per Git
    # process. Frame by byte length because translated XML contains multibyte text.
    query = b''.join(blobs[path] + b'\n' for path in sorted(blobs))
    stream = BytesIO(subprocess.check_output(['git', 'cat-file', '--batch'], input=query))

    def read_xml(path):
        oid, kind, size = stream.readline().split()
        if oid != blobs[path] or kind != b'blob':
            raise ValueError(f'Expected XML blob for {path!r}')
        data = stream.read(int(size))
        if stream.read(1) != b'\n':
            raise ValueError(f'Incomplete XML blob for {path!r}')
        return data.decode('utf-8')

    return records(blobs, read_xml)

def locale_directory(root, locale):
    return root / locale_folder(locale, appops=root == APP_OPS_RES)

def inherits_translation(key, current, localized):
    # INVARIANT: only omit absent aliases that actually resolve to localized text.
    # Never hide a stale local override, a cycle or an unresolved reference.
    seen = set()
    while key not in seen:
        seen.add(key)
        value = localized.get(key, current.get(key))
        if value is None:
            return False
        text = value['text'].strip()
        if not is_string_alias(text):
            return key in localized and bool(text) and not text.startswith('@')
        if text.startswith('@android:'):
            return True
        key = text.removeprefix('@string/')
    return False


def inventory(base):
    current, old, core_sources = {}, {}, {}
    for module, root in RESOURCE_MODULES.items():
        rows = records((root/'values').glob('*.xml'),lambda p:p.read_text(),module)
        if module == 'core': core_sources = rows
        if current.keys() & rows.keys(): raise ValueError('Resource names must be unique between modules')
        current.update(rows); old.update(previous(root/'values',base))
    delta = subprocess.check_output(['git','diff',base,'--','app/ui/src/main/java','libs/appops-next/src/main/java','core/base/src/main/java/de/mm20/launcher2/search/TelosAppLabels.kt'],text=True)
    surfaced = set(re.findall(r'R\.string\.(\w+)', '\n'.join(line for line in delta.splitlines() if line.startswith('+') and not line.startswith('+++'))))
    keys = {k for k,v in current.items() if k not in old or v['text'] != old[k]['text']} | surfaced
    keys &= current.keys()
    english_matches = {}
    for name,row in core_sources.items(): english_matches.setdefault(row['text'],[]).append(name)
    directories = sorted([p for p in RES.iterdir() if re.fullmatch(r'values-[a-z]{2,3}(?:-r[A-Z]{2})?',p.name) and not p.name.startswith('values-en-')],key=lambda p:(p.name != 'values-el',p.name))
    locales = {}
    for directory in directories:
        locale = directory.name.removeprefix('values-')
        core_localized = records(directory.glob('*.xml'),lambda p:p.read_text())
        localized, old_localized = {}, {}
        for module,root in RESOURCE_MODULES.items():
            path = locale_directory(root,locale)
            localized.update(core_localized if module == 'core' else records(path.glob('*.xml'),lambda p:p.read_text()))
            old_localized.update(previous(path,base))
        stale = {k for k in keys & localized.keys() & old_localized.keys() if k in old and current[k]['text'] != old[k]['text'] and localized[k]['text'] == old_localized[k]['text']}
        absent = keys - localized.keys()
        missing = sorted(stale | {k for k in absent if not inherits_translation(k, current, localized)})
        rows = {}
        for key in missing:
            row = dict(current[key])
            if row.get('module') == 'appops':
                for match in english_matches.get(row['text'],[]):
                    existing = core_localized.get(match)
                    if existing:
                        node = ET.fromstring(existing['xml'])
                        if not len(node) and node.text and not node.text.startswith('@'):
                            row['reuse_text'] = node.text
                            break
            rows[key] = row
        locales[locale] = rows
    return {'base':base,'source_commit':subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),'strings':{k:current[k] for k in sorted(keys)},'locales':locales}

if __name__ == '__main__':
    p=argparse.ArgumentParser();p.add_argument('--base',default=BASE);p.add_argument('--output',default='translation-artifact/inventory.json');a=p.parse_args()
    data=inventory(a.base);out=pathlib.Path(a.output);out.parent.mkdir(parents=True,exist_ok=True);out.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps({'strings':len(data['strings']),'missing':{l:len(v) for l,v in data['locales'].items()},'reused':sum('reuse_text' in r for rows in data['locales'].values() for r in rows.values())},ensure_ascii=False))
