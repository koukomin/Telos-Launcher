#!/usr/bin/env python3
"""Inventory changed host and embedded AppOps resources without running inference."""
import argparse, json, pathlib, re, subprocess, xml.etree.ElementTree as ET
from io import BytesIO
from android_resources import locale_folder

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
    paths = subprocess.check_output(['git','ls-tree','-r','--name-only',base,str(directory)], text=True).splitlines()
    paths = [p for p in paths if p.endswith('.xml')]
    if not paths:
        return {}

    # Read one locale per process. Git reports byte lengths, not character counts.
    requests = ''.join(f'{base}:{path}\n' for path in paths).encode()
    blobs = BytesIO(subprocess.check_output(['git', 'cat-file', '--batch'], input=requests))
    documents = {}
    for path in paths:
        header = blobs.readline().split()
        if len(header) != 3 or header[1] != b'blob':
            raise ValueError(f'Expected a resource blob for {base}:{path}')
        documents[path] = blobs.read(int(header[2])).decode('utf-8')
        if blobs.read(1) != b'\n':
            raise ValueError(f'Incomplete resource blob for {base}:{path}')
    return records(paths, documents.__getitem__)

def locale_directory(root, locale):
    return root / locale_folder(locale, appops=root == APP_OPS_RES)

def missing_keys(keys, current, localized, stale):
    missing = keys - localized.keys()
    for key in tuple(missing):
        # Android resolves an inherited alias in the active locale. Only accept
        # a concrete translation; unresolved references still need review.
        text = current[key]['text'].strip()
        if re.fullmatch(r'@android:string/[\w.]+', text):
            missing.remove(key)
            continue
        alias = re.fullmatch(r'@string/([\w.]+)', text)
        if not alias:
            continue
        target = alias[1]
        text = localized.get(target, {}).get('text', '').strip()
        if (target in current and current[target]['module'] == current[key]['module']
                and target not in stale and text and not text.startswith('@')):
            missing.remove(key)
    return sorted(missing | stale)


def inventory(base):
    current, old, core_sources = {}, {}, {}
    for module, root in RESOURCE_MODULES.items():
        rows = records((root/'values').glob('*.xml'),lambda p:p.read_text(),module)
        if module == 'core': core_sources = rows
        if current.keys() & rows.keys(): raise ValueError('Resource names must be unique between modules')
        current.update(rows); old.update(previous(root/'values',base))
    delta = subprocess.check_output(['git','diff',base,'--','app/ui/src/main/java','libs/appops-next/src/main/java','core/base/src/main/java/de/mm20/launcher2/search/TelosAppLabels.kt'],text=True)
    surfaced = set(re.findall(r'R\.string\.(\w+)', '\n'.join(line for line in delta.splitlines() if line.startswith('+') and not line.startswith('+++'))))
    changed = {
        key for key in current.keys() & old.keys()
        if current[key]['text'] != old[key]['text']
    }
    keys = (current.keys() - old.keys()) | changed | (surfaced & current.keys())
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
            # Only edits to existing source text can make a translation stale.
            if changed:
                old_localized.update(previous(path, base))
        stale = {
            key for key in changed & localized.keys() & old_localized.keys()
            if localized[key]['text'] == old_localized[key]['text']
        }
        missing = missing_keys(keys, current, localized, stale)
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
