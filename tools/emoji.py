"""Generate the self-contained multilingual emoji index from pinned Unicode files."""
import hashlib, re, xml.etree.ElementTree as ET
from collections import defaultdict,Counter
from pathlib import Path
from urllib.request import urlopen
root=Path(__file__).resolve().parents[1]
cache=root/'.packs'
cache.mkdir(exist_ok=True)
def asset(name,url,digest):
    dest=cache/name
    if not dest.exists():
        with urlopen(url,timeout=40) as response:dest.write_bytes(response.read(2000000))
    if hashlib.sha256(dest.read_bytes()).hexdigest()!=digest:raise ValueError(name)
    return dest
def key(s):return s.replace('\ufe0f','')
def base(s):return re.sub('[\U0001F3FB-\U0001F3FF]','',key(s))
tags=defaultdict(dict)
for lang,code in [('en','7d491f1782480d50ee953d3943e8a65eacaa4394b41af9e9f89c9be418256ade'),
                  ('bn','96d351e8ab77adfb8be85f1e025f7e5384dba2aa420b93a48b2739f18793cc45')]:
    xml=asset(lang+'.xml','https://raw.githubusercontent.com/unicode-org/cldr/release-46/common/annotations/'+lang+'.xml',code)
    for t in ET.parse(xml).iter('annotation'):
        if t.text and t.get('cp'):
            for tag in t.text.split('|'):
                tags[key(t.get('cp'))][tag.strip()]=1
file=asset('emoji.txt','https://www.unicode.org/Public/emoji/16.0/emoji-test.txt',
           '24f0c534e86cf142e2496953e8f0e46a3e702392911eddcd29c6cced85139697')
group=-1
variants=defaultdict(list)
rows=[]
for line in file.read_text().splitlines():
    if line.startswith('# group:'):
        group+=1
    if '; fully-qualified' not in line:continue
    symbol=''.join(chr(int(c,16))for c in line.split(';')[0].split())
    label=line.split('# ')[-1].split(' ',2)[2]
    if base(symbol)!=key(symbol):variants[base(symbol)].append(symbol)
    else:rows.append((group-(1 if group>=3 else 0),symbol,label))
print(Counter(i for i,_,_ in rows))
with (root/'app/src/main/assets/emoji.tsv').open('w',encoding='utf-8')as out:
    for group,symbol,title in rows:
        labels={title:1,**tags[key(symbol)]}
        print(group,symbol,'|'.join(labels).lower(),' '.join(variants[key(symbol)]),sep='\t',file=out)

