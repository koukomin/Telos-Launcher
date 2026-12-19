import glob
import json
import re
import sys
import xml.etree.ElementTree as ET

from resource_catalog import RESOURCE_ROOT, is_string_alias

def inner_xml(element):
    return (element.text or '') + ''.join(ET.tostring(child, encoding='unicode') for child in element)


def load(d):
    out={}; plurals={}
    for f in sorted(glob.glob(f'{RESOURCE_ROOT}/{d}/*.xml')):
        try: root=ET.parse(f).getroot()
        except ET.ParseError as error: raise ValueError(f"Invalid resource file: {f}") from error
        for e in root:
            if e.tag=='string' and e.get('translatable')!='false':
                out[e.get('name')]=inner_xml(e)
            elif e.tag=='plurals' and e.get('translatable')!='false':
                plurals[e.get('name')]={i.get('quantity'):inner_xml(i) for i in e}
    return out,plurals
def unesc(s): return s.replace("\\'","'").replace('\\"','"').replace('\\n','\n').replace('\\@','@').replace('\\?','?')
loc=sys.argv[1]
base,bp=load('values')
have,hp=load('values-'+loc)
miss={k:unesc(v) for k,v in base.items() if k not in have and not is_string_alias(v) and re.search(r'[A-Za-z]',v)}
with open(f'missing/{loc}.json', 'w', encoding='utf-8') as output:
    json.dump(miss, output, ensure_ascii=False, indent=0)
pm={k:v for k,v in bp.items() if k not in hp}
with open(f'missing/{loc}.plurals.json', 'w', encoding='utf-8') as output:
    json.dump(pm, output, ensure_ascii=False, indent=0)
print(loc,len(miss),len(pm))
