import glob
import json
import re
import sys
import xml.etree.ElementTree as ET
from xml.sax.saxutils import escape

from resource_catalog import RESOURCE_ROOT, is_string_alias


def inner_text(element):
    text = element.text or ''
    if len(element) == 0:
        return text
    # ElementTree includes each child's trailing text in its serialization.
    return escape(text) + ''.join(ET.tostring(child, encoding='unicode') for child in element)


def load(d):
    out={}; plurals={}
    for f in sorted(glob.glob(f'{RESOURCE_ROOT}/{d}/*.xml')):
        try: root=ET.parse(f).getroot()
        except ET.ParseError as error: raise ValueError(f"Invalid resource file: {f}") from error
        for e in root:
            if e.tag=='string' and e.get('translatable')!='false':
                out[e.get('name')] = inner_text(e)
            elif e.tag=='plurals' and e.get('translatable')!='false':
                plurals[e.get('name')] = {
                    item.get('quantity'): unesc(inner_text(item)) for item in e
                }
    return out,plurals
def unesc(s): return s.replace("\\'","'").replace('\\"','"').replace('\\n','\n').replace('\\@','@').replace('\\?','?')
loc=sys.argv[1]
base,bp=load('values')
have,hp=load('values-'+loc)
miss={k:unesc(v) for k,v in base.items() if k not in have and not is_string_alias(v) and re.search(r'[A-Za-z]',v)}
json.dump(miss,open(f'missing/{loc}.json','w'),ensure_ascii=False,indent=0)
pm={k:v for k,v in bp.items() if k not in hp}
json.dump(pm,open(f'missing/{loc}.plurals.json','w'),ensure_ascii=False,indent=0)
print(loc,len(miss),len(pm))
