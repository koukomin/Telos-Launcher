import glob
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from resource_catalog import RESOURCE_END, RESOURCE_HEADER, RESOURCE_ROOT, escape_translation, is_string_alias

loc=sys.argv[1]
OUT=sys.argv[2] if len(sys.argv)>2 else 'strings_telos_translations.xml'
src=json.load(open(f'missing/{loc}.json'))
# Old missing-key files may still contain aliases from before extraction filtered them.
src = {key: text for key, text in src.items() if not is_string_alias(text)}
tr={}
for f in sorted(glob.glob(f'done/{loc}.part*.json')): tr.update(json.load(open(f)))
plr_path = Path(f'done/{loc}.plurals.json')
plr = json.loads(plr_path.read_text(encoding='utf-8')) if plr_path.exists() else {}
directory = Path(RESOURCE_ROOT) / f'values-{loc}'
target = directory / OUT
# INVARIANT: a missing-key batch can be stale or replayed after another translator's work.
existing = {
    (entry.tag, entry.get('name'))
    for path in directory.glob('*.xml')
    for entry in ET.parse(path).getroot()
}
ph=lambda s:sorted(re.findall(r'%(?:\d+\$)?[sdfx%]|<[^>]+>',s))
def esc(text):
    return escape_translation(text, preserve_markup=re.search(r'<[a-z]', text) is not None)
out=[];bad=[]
for k,v in tr.items():
    if k not in src or ('string', k) in existing: continue
    if ph(src[k])!=ph(v): bad.append(k); continue
    out.append(f'    <string name="{k}">{esc(v)}</string>')
pl=[]
if plr:
    for k,q in plr.items():
        if ('plurals', k) in existing: continue
        pl.append(f'    <plurals name="{k}">')
        for qq,t in q.items(): pl.append(f'        <item quantity="{qq}">{esc(t)}</item>')
        pl.append('    </plurals>')
if out or pl:
    directory.mkdir(parents=True, exist_ok=True)
    document = target.read_text(encoding='utf-8') if target.exists() else RESOURCE_HEADER + '\n' + RESOURCE_END + '\n'
    prefix, closing, suffix = document.rpartition(RESOURCE_END)
    if not closing:
        raise ValueError(f"Expected a closing resources tag in {target}")
    updated = prefix.rstrip() + '\n' + '\n'.join(out + pl) + '\n' + closing + suffix
    ET.fromstring(updated)
    target.write_text(updated, encoding='utf-8')
print(loc,'written',len(out),'skipped(placeholder mismatch)',bad[:10],len(bad),'missing',sum(('string', k) not in existing for k in src)-len(out)-len(bad))
