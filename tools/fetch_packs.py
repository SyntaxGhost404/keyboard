"""Fetch the pinned UK, Bangladesh and English grammar data from the analysed release."""
from hashlib import sha256
from pathlib import Path
from urllib.request import urlopen
import lzma, sys, zipfile
root=Path(__file__).resolve().parents[1]
cache=root/'.packs'
cache.mkdir(exist_ok=True)
packs={
'en-GB':('dictionarypack/prod/en-gb_d3_2026062209_c76eeea2f155c6c7main.dict','38640716e744532ae67dffb17b4dca780764ae55dd68253355f131a5114699d4','8622b2158ead5c674179ed7c6ee728af94877148cb5cf3b44123d74f82a5c18f'),
'bn-BD':('dictionarypack/prod/bn-bd_d3_2026062509_bd9547d2d60cbf97main.dict','751328738d127bb757b9bb2b85056789ca29be6870525b4af8265d95346898b3','1b224a6e3cf5f3543d86b46230fc712ebc90bff16def77783b189d4e54ae4807'),
'grammar':('grammar_checker/experiment/en_f34f901a3652d0ce9310656d66d9a20b.zip','475d27bbed1f1397b862f3eab6828099039638095d82bfd8d072593509244a82',None)}
def fetch(k):
    ref,digest,plain=packs[k]
    target=cache/k
    if not target.exists() or sha256(target.read_bytes()).hexdigest()!=digest:
        with urlopen('https://www.gstatic.com/android/keyboard/'+ref,timeout=90)as r:
            data=r.read(16000000)
        if sha256(data).hexdigest()!=digest:raise ValueError('Integrity check failed for '+k)
        target.write_bytes(data)
    if plain:
        data=lzma.decompress(target.read_bytes())
        if sha256(data).hexdigest()!=plain:raise ValueError(k)
        (cache/(k+'.data')).write_bytes(data)
    else:
        with zipfile.ZipFile(target)as z:assert not z.testzip()
    print(k,'verified',digest)
if __name__=='__main__':
    for k in packs:fetch(k)

