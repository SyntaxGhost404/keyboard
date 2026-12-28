#!/usr/bin/env python3
"""Regenerate expression picker vectors and emoticons from the pinned 18.8.4 APK.

Requires Python 3.10+, androguard 4 and Android's aapt2 on PATH. The build uses
the checked-in products so this is only needed when auditing the reference.
"""
import hashlib
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET
from zipfile import ZipFile

from loguru import logger
from androguard.core.axml import AXMLPrinter

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'app/src/main'
APK_SHA = '0c2da69d8ec8bbbd6ac765f1946048eaa74184ffa1993d4eea62dc1bfcb6af8c'
# Default ten-item category array 0x7f030026, followed by the footer's emoticon key.
ICONS = 'spN fOZ 4Tr zFG 4nM b71 nYA Q80 isQ wQo PYw1'.split()


def main():
    logger.remove()
    apk = Path(os.environ['APK']) if os.environ.get('APK') else next(ROOT.glob('com.google*.apk'))
    if hashlib.sha256(apk.read_bytes()).hexdigest() != APK_SHA:
        raise SystemExit('Expected the full Gboard 18.8.4 binary. Check git lfs pull.')
    dump = subprocess.check_output(['aapt2', 'dump', 'resources', str(apk)], encoding='utf-8')
    paths = {int(i, 16): x for i, x in re.findall(
        r'resource 0x([0-9a-f]+) [^\n]+\n +\(\) \(file\) (res/[\w.-]+)', dump)}
    labels = {int(i, 16): s for i, s in re.findall(
        r'resource 0x([0-9a-f]+) string/[^\n]+\n +\(\) "(.*)"', dump)}
    with ZipFile(apk) as z:
        def xml(path):
            return AXMLPrinter(z.read(path)).get_xml().decode('utf8')

        groups = []
        for key in ET.fromstring(xml('res/iow.xml')).find('softkeys'):
            if key.tag == 'softkey':
                name = key.find('action').attrib['data'].capitalize()
            elif key.tag == 'include':
                body = ET.fromstring(xml(paths[int(key.attrib['href'][1:], 16)]))
                items = [v.attrib['param_data'] for v in body.iter('softkey')]
                items = [labels[int(v[1:], 16)] if re.fullmatch(r'@[0-9A-F]{8}', v) else v for v in items]
                assert len(items) == 32 and all(v and not set('\t\r\n').intersection(v) for v in items)
                groups.append('\t'.join([name, *items]))
        assert len(groups) == 14
        (MAIN / 'assets/emoticons.tsv').write_text('\n'.join(groups) + '\n', encoding='utf8')
        for i, key in enumerate(ICONS):
            vector = xml(f'res/{key}.xml')
            vector = re.sub(r' android:(?:tint|autoMirrored)="[^"]+"', '', vector)
            vector = re.sub(r'(\d+)\.000000dip', r'\1dp', vector)
            vector = re.sub(r'(\d+)\.000000"', r'\1"', vector)
            vector = re.sub(r'android:fillColor="[^"]+"', 'android:fillColor="#FFFFFFFF"', vector)
            vector = vector.replace('android:fillType="1"', 'android:fillType="evenOdd"')
            assert '@' not in vector and '?' not in vector and '<vector' in vector
            icon = 'emoticons' if key == 'PYw1' else f'category_{i}'
            (MAIN / f'res/drawable/ime_{icon}.xml').write_text(vector.strip() + '\n', encoding='utf8')
    print('Wrote 448 emoticons and 11 picker icons.')


if __name__ == '__main__':
    main()
