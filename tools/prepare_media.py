#!/usr/bin/env python3
"""Regenerate Jora's offline expression data using the manifest named by Gboard 18.8.4.
The APK supplies the manifest location. The downloaded bundle and its graph are pinned.
Requires Python 3.10+ and marisa-trie. This never contacts a search endpoint.
"""
import collections
import hashlib
import io
import json
import os
from pathlib import Path
from struct import unpack_from
from urllib.request import urlopen
import zipfile

import marisa_trie

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / 'app/src/main/assets/tenor'
PREP = ROOT / '.packs'
MANIFEST = 'https://www.gstatic.com/android/keyboard/modelpack/transformer_expression/2022041306/superpacks_manifest.json'
PACK_SHA = 'c011e5d8d6e535c94751770099965e25f1c04ad299a29459fff3b536bdcc0211'
MODEL_SHA = 'a95afbb6eb6b8f5ab1779c1cd46698c5eb6dc96dd97f81058463c49d5f3fb263'


def symbols(data):
    # The permutation in these CSYM files maps model indices to one-based MARISA IDs.
    header = 8 + unpack_from('<I',data,4)[0]
    header += 4 + unpack_from('<I',data,header)[0]
    start = data.index(b'We love Marisa.')
    end = start + unpack_from('<Q',data,header)[0]
    trie = marisa_trie.BinaryTrie().frombytes(data[start:end])
    stride,size = unpack_from('<QQ',data,end+8)
    assert stride in (1,2) and size == len(trie)*stride
    raw = data[end+24:end+24+size]
    order = [int.from_bytes(raw[i:i+stride],'little')-1 for i in range(0,size,stride)]
    assert sorted(order) == list(range(len(trie)))
    return [trie.restore_key(i).decode() for i in order]


def varint(buf,i):
    n = 0
    for shift in range(0,70,7):
        c = buf[i]
        i += 1
        n |= (c & 127) << shift
        if c < 128:
            return n,i
    raise ValueError('bad varint')


def fields(data):
    i = 0
    out = collections.defaultdict(list)
    while i < len(data):
        tag,i = varint(data,i)
        field,wire = tag >> 3,tag & 7
        if wire == 0:
            v,i = varint(data,i)
        else:
            if wire == 2:
                n,i = varint(data,i)
            elif wire in (1,5):
                n = {1:8,5:4}[wire]
            else:
                raise ValueError('unknown wire type')
            assert 0 <= n <= len(data)-i
            v = data[i:i+n]
            i += n
        out[field].append(v)
    return out


def checked(url,path,digest):
    if path.exists():
        data = path.read_bytes()
    else:
        assert url.startswith('https://www.gstatic.com/android/keyboard/modelpack/transformer_expression/')
        with urlopen(url,timeout=45) as response:
            data = response.read(2_000_000)
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError('Unexpected data for '+path.name)
    if not path.exists():
        path.write_bytes(data)
    return data


def main():
    apk = Path(os.environ['APK']) if 'APK' in os.environ else next(ROOT.glob('com.google.android.inputmethod.latin_18.8.4*.apk'))
    with zipfile.ZipFile(apk) as archive:
        assert any(MANIFEST.encode() in archive.read(n) for n in archive.namelist() if n.endswith('.dex'))
    DEST.mkdir(parents=True,exist_ok=True)
    PREP.mkdir(exist_ok=True)
    pack = json.loads(checked(MANIFEST,PREP/'expressions.json','64f11df69a037744a72d198dd4d2224e4abd15ef228dcfa05b4483161ca429e1'))['packs'][0]
    data = checked(pack['download_urls'][0],PREP/'expressions.zip',PACK_SHA)
    z = zipfile.ZipFile(io.BytesIO(data))
    assert len(z.namelist()) == 12 and z.testzip() is None
    graph = z.read('transformer_expression.tflite')
    assert hashlib.sha256(graph).hexdigest() == MODEL_SHA
    tokens = symbols(z.read('token.csym'))
    names = symbols(z.read('transformer_concept.concepts.csym'))
    assert tokens[:3] == ['</S>','<S>','<UNK>'] and len(tokens) == 15529 and len(names) == 105
    assert all(t and '\n' not in t and '\r' not in t for t in tokens)
    (DEST/'expression.tflite').write_bytes(graph)
    (DEST/'expression.tokens').write_text('\n'.join(tokens)+'\n',encoding='utf-8')
    rows = []
    def emit(*values):
        strings = [v.decode() if isinstance(v,bytes) else str(v) for v in values]
        assert all('\n' not in v and '\t' not in v and '\r' not in v for v in strings)
        rows.append('\t'.join(strings))
    def proto(name):
        return fields(z.read(name+'.pb'))
    emit('V',pack['name'],pack['transformer_expression_triggering_threshold'],pack['tenor_query_threshold'])
    aliases = {}
    for entry in proto('concept_display_name')[1]:
        item = fields(entry)
        for trans in fields(item[2][0])[1]:
            pair = fields(trans)
            if pair[1][0] == b'en':
                aliases[item[1][0].decode()] = pair[2][0].decode()
    emoji = {}
    for entry in proto('transformer_concept.emoji_mapping')[1]:
        item = fields(entry)
        emoji[item[2][0].decode()] = list(dict.fromkeys(fields(v)[2][0].decode() for v in item[3]))
    for index,name in enumerate(names):
        emit('C',index,name,aliases.get(name,name.replace('_',' ')),*emoji[name])
    groups = proto('expression_query_set')
    for slot in (1,2,3):
        for phrase in groups[slot]:
            emit('Q',slot,phrase)
    links = {}
    for entry in proto('transformer_concept.query_mapping')[1]:
        item = fields(entry)
        values = fields(item[2][0])
        links[item[1][0]] = [values.get(i,[b''])[0] for i in (4,1,2)]
    for i,(name,short,long) in sorted(links.items()):
        emit('M',i,name,short,long)
    for mode,entries in proto('concept_prediction_rules').items():
        for entry in entries:
            item = fields(entry)
            phrase = item[1][0]
            rules = fields(item[2][0])
            for group in (2,3):
                for encoded in rules[group]:
                    for option in fields(encoded)[2]:
                        rule = fields(option)
                        emit('R',mode,phrase,rule[1][0],rule[2][0])
    (DEST/'expression.tsv').write_text('\n'.join(rows)+'\n',encoding='utf-8')
    print('Expression pack',pack['name'],len(graph),'model bytes,',len(tokens),'tokens,',len(names),'concepts,',
          len(links),'query mappings,',len(rows),'records')


if __name__ == '__main__':
    main()
