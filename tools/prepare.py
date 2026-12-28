"""Build Jora's read-only, memory-mappable indices from the three pinned downloads.
Requires Python 3.10+, numpy and marisa-trie. No Android tooling is needed here.
"""
from pathlib import Path
from struct import pack, unpack_from
from collections import deque
import zipfile
import unicodedata as ud
import numpy as np
import marisa_trie
from fetch_packs import root, cache, fetch, packs

dest = root / 'app/src/main/assets'
dest.mkdir(parents=True, exist_ok=True)


def blocks(tag):
    raw = (cache/(tag+'.data')).read_bytes()
    magic, version, mask = unpack_from('<IIQ', raw)
    assert magic == 122711814 and version == 3
    pos = 16
    result = {}
    while pos < len(raw):
        flag, count = unpack_from('<QQ', raw, pos)
        pos += 16
        assert flag & mask and not flag & (flag-1)
        mask ^= flag
        result[flag] = (raw[pos:pos+count], pos)
        pos += count
    assert pos == len(raw) and mask == 0
    return result


def symbols(block):
    data, _ = block
    first = data.index(b'We love Marisa.')
    header = 8 + unpack_from('<I',data,4)[0]
    header += 4 + unpack_from('<I',data,header)[0]
    end = first + unpack_from('<Q', data, header)[0]
    trie = marisa_trie.BinaryTrie().frombytes(data[first:end])
    for pos in (end+8, end+16):
        stride, size = unpack_from('<QQ', data, pos)
        if size == len(trie)*stride and stride in (2,3):
            break
    assert size == len(trie)*stride and stride in (2,3)
    raw = data[pos+16:pos+16+size]
    permutation = [int.from_bytes(raw[i:i+stride], 'little')-1 for i in range(0,size,stride)]
    assert sorted(permutation)==list(range(len(trie)))
    return trie,permutation


def ngram(block):
    data, start = block
    n, extra, _, step, size = unpack_from('<IIBfQ', data, 70)
    pos = base = ((start+91+15)//16)*16-start
    states, arcs, finals = unpack_from('<QQQ', data, pos)
    pos += 24
    def take(count,dtype):
        nonlocal pos
        a = np.frombuffer(data, dtype=dtype, count=count, offset=pos)
        pos += count * a.itemsize
        return a
    def bitset(count):
        return np.unpackbits(take((count+63)//64*8,'u1'), bitorder='little')[:count]
    def spans(bits):
        return (np.flatnonzero(bits==0) - np.arange(states+1)).astype('<u4')
    children = spans(bitset(2*states+1))
    futures = spans(bitset(states+arcs+1))
    assert bitset(states).sum() == finals == 0
    labels = take(states+1,'<u2')
    tokens = take(arcs, '<u2')
    fallback = take(states+1,'u1')
    weights = take(arcs+1,'u1')
    assert pos==base+size
    pos = ((pos+start+7)//8)*8-start
    mask = bitset(n)
    low = take(extra,'u1')
    assert pos==len(data)
    return children,futures,labels,tokens,fallback,weights,mask,low


def word(raw, bn):
    try:
        s = ud.normalize('NFC',raw.decode('utf8'))
    except UnicodeDecodeError:
        return ''
    if not (1<=len(s)<=38 and all(ord(c)<65536 for c in s)):
        return ''
    if bn:
        return s if all('\u0980'<=c<='\u09ff' or c in '\u200c\u200d' for c in s) else ''
    if not s[0].isalpha() or not all(c.isalpha() or c in "'-" for c in s):
        return ''
    return s


def lexicon(tag):
    bn = tag=='bn-BD'
    locale='bn' if bn else 'en'
    parts=blocks(tag)
    keys,ordering=symbols(parts[32])
    child,future,context,arcs,back,costs,mask,extras=ngram(parts[2])
    index=np.cumsum(mask,dtype='i4')-1
    # Each of the explicit first-state futures has exactly one short word label.
    count=int(future[1])
    assert count+1==mask.sum() and (arcs[:count]==np.arange(1,count+1)).all()
    words={}
    short_keys=['']*(count+1)
    for i,rid in enumerate(ordering):
        form=word(keys.restore_key(rid),bn)
        if not form:
            continue
        key=form.lower()
        code=int(index[i]) if i<len(mask) and mask[i] else 0
        if code:
            cost=int(costs[code-1])
            short_keys[code]=key
        else:
            offset=i-int(index[i])-1 if i<len(mask) else len(extras)
            cost=int(extras[offset]) if 0<=offset<len(extras) else 252
        old=words.get(key)
        if old is None or cost < old[0] or (cost==old[0] and key==form):
            words[key]=(cost,form,code)
    if not bn:
        # Add British secondary spellings without overriding the regional ranks.
        for key in ('organize','organization','recognize','analyse','licence','practise','travelling','judgement','organise','favourite','cancelled','theatre','metre','colour'):
            words.setdefault(key,(178,key,0))
    records=sorted(words)
    ids={k:i for i,k in enumerate(records)}
    lookup=np.array([ids.get(k,-1) for k in short_keys],dtype='<i4')
    # A breadth-first trie stores siblings contiguously. Child node number is
    # the edge number, so no object allocation is needed during a key press.
    queue=deque([(0,len(records),0,0)])
    first=[]; labels=[]; terminals=[]; mins=[]
    while queue:
        lo,hi,depth,c=queue.popleft()
        labels.append(c)
        first.append(len(labels)+len(queue))
        if len(records[lo])==depth:
            terminals.append(lo)
            mins.append(words[records[lo]][0])
            lo+=1
        else:
            terminals.append(-1)
            mins.append(255)
        while lo<hi:
            a=records[lo][depth]
            end=lo+1
            while end<hi and records[end][depth]==a:
                end+=1
            queue.append((lo,end,depth+1,ord(a)))
            lo=end
    first.append(len(labels))
    for i in range(len(labels)-1,-1,-1):
        if first[i+1]>first[i]:
            mins[i]=min(mins[i],min(mins[first[i]:first[i+1]]))
    with (dest/(locale+'.lex')).open('wb') as out:
        out.write(pack('<III',0x314c524a,len(records),len(labels)))
        for array,dtype in ((first,'<u4'),(labels,'<u2'),(terminals,'<i4'),(mins,'u1')):
            out.write(np.asarray(array,dtype=dtype).tobytes())
        strings=bytearray()
        for k in records:
            cost,s,j=words[k]
            out.write(pack('<IHB',len(strings),j,cost))
            strings.extend(s.encode('utf8'))
        out.write(pack('<I',len(strings)))
        out.write(strings)
    print(locale, len(records),'search keys,',len(labels),'nodes',flush=True)
    if bn:
        with (dest/'bn.ctx').open('wb')as out:
            out.write(pack('<4I',0x3143524a,len(child)-1,len(arcs),len(lookup)))
            for a in (child,future,context,arcs,back,costs,lookup):
                out.write(a.tobytes())
    else:
        small,_ = symbols(parts[0x1000000])
        assert len(small)==30004
        with (dest/'en.tokens').open('w',encoding='utf-8')as out:
            for i in range(len(small)):
                s=small.restore_key(i-3 if i<918 else i).decode() if i>=3 else ''
                out.write(s+'\n')
        model=parts[0x800000][0]
        model=model[model.index(b'TFL3')-4:]
        assert len(model)==6473696
        (dest/'en.next.tflite').write_bytes(model)


def grammar():
    with zipfile.ZipFile(cache/'grammar')as z:
        for name in ('encoder','decoder_init','decoder_step'):
            (dest/(name+'.tflite')).write_bytes(z.read(name+'_0.tflite'))
        tokens=[s.split('\t')[0] for s in z.read('wpm_model.vocab').decode().splitlines()]
        assert len(tokens)==16000
        (dest/'grammar.tokens').write_text('\n'.join(tokens)+'\n',encoding='utf8')


if __name__=='__main__':
    for k in packs:
        fetch(k)
    lexicon('en-GB')
    lexicon('bn-BD')
    grammar()

