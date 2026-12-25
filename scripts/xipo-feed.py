"""Validate a signed pure-native personal APK and generate APP自动更新/汐珀音乐-自研/latest.json."""
import argparse
import hashlib
import json
import os
import re
import subprocess
from pathlib import Path
from urllib.parse import quote
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'icu.xinbio.xipo.music'
CERT = (ROOT / 'signing.sha256').read_text().strip().lower()

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('note')
    parser.add_argument('--feed-root', default=os.environ.get('XIPO_FEED_ROOT', ''))
    parser.add_argument('--out', type=Path)
    args = parser.parse_args()

    feed_root = args.feed_root.strip().rstrip('/')
    if not feed_root.startswith('https://'):
        raise SystemExit('Missing --feed-root or XIPO_FEED_ROOT (https://...)')

    apk = args.apk.resolve()
    sdk = Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
    tools = sdk / 'build-tools' / '36.0.0'
    java = Path(os.environ['JAVA_HOME']) / 'bin' / ('java.exe' if os.name == 'nt' else 'java')
    aapt = tools / ('aapt.exe' if os.name == 'nt' else 'aapt')

    signers = subprocess.check_output(
        [str(java), '-jar', str(tools / 'lib/apksigner.jar'), 'verify', '--print-certs', str(apk)],
        encoding='utf-8', errors='replace'
    )
    certs = [c.lower() for c in re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)', signers)]
    if certs != [CERT]:
        raise SystemExit('Signing certificate mismatch')

    info = subprocess.check_output([str(aapt), 'dump', 'badging', str(apk)], encoding='utf-8', errors='replace')
    m = re.search(r"package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", info)
    if not m or m.group(1) != PACKAGE:
        raise SystemExit('Wrong application ID')
    if "application-label:'汐珀音乐'" not in info:
        raise SystemExit('Wrong application label')

    with ZipFile(apk) as z:
        if 'assets/xipo-b2-read' not in z.namelist():
            raise SystemExit('Expected personal release APK with external read asset')
        if 'assets/public/index.html' in z.namelist():
            raise SystemExit('Unexpected webview bundle in pure native APK')

    version_code = int(m.group(2))
    version = m.group(3)
    data = apk.read_bytes()
    size = len(data)
    apk_name = f'汐珀音乐-{version}.apk'
    if not 0 < size <= 256 * 1024 * 1024:
        raise SystemExit('Invalid APK size')

    payload = {
        'packageName': PACKAGE,
        'version': version,
        'versionCode': version_code,
        'bytes': size,
        'sha256': hashlib.sha256(data).hexdigest(),
        'note': args.note.strip(),
        'url': feed_root + '/' + quote(f'汐珀音乐-自研/{version}/{apk_name}')
    }
    text = json.dumps(payload, ensure_ascii=False, indent=2) + '\n'
    if args.out:
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(text, encoding='utf-8')
    print(text, end='')

if __name__ == '__main__':
    main()
