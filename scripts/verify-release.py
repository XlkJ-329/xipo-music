"""Scan pure-native Android source tree and packaged APKs. Never print matched content."""
import argparse, base64, hashlib, io, json, os, re, subprocess, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ENV = os.environ
BLOCK = [bytes.fromhex(x) for x in (
    "6d696e65726164696f", "666f6c6961", "736f6e69632d776f726b73686f70",
    "796f757475626569", "6b75676f75", "6e657465617365", "71716d75736963",
    "6d757369632d31323231", "7869706f2d617574682e78696e62696f2e696375",
    "6d757369632d6f6e6c79726561642e747874", "6a732f706f727465642f")]

private = []
for var in ('XIPO_KEYSTORE_PASS', 'XIPO_KEY_PASS', 'XIPO_B2_ORIGIN', 'XIPO_AUTH_URL', 'XIPO_FEED_ROOT'):
    if ENV.get(var):
        private.append(ENV[var].encode())
if ENV.get('XIPO_B2_READ_FILE'):
    raw = Path(ENV['XIPO_B2_READ_FILE']).read_bytes()
    private += raw.splitlines() + [base64.b64encode(raw)]
private = [x for x in private if len(x) >= 8]

def require(ok, msg):
    if not ok:
        raise SystemExit('FAIL ' + msg)

def scan(name, data, personal=False, depth=0):
    path = name.lower().replace('\\', '/')
    require(depth < 5, 'nested archive depth')
    require(not path.endswith(('.jks', '.keystore', '.dpapi', '.p12', '.pfx', '.pem', '.apk', '.key')) and
            not Path(path).name.startswith('.env') and '..' not in path.split('/'), 'forbidden file')
    if path == 'assets/xipo-b2-read' and personal:
        require(data == Path(ENV['XIPO_B2_READ_FILE']).read_bytes(), 'wrong external asset')
        return
    require(not path.endswith('xipo-b2-read'), 'private asset')
    blob = path.encode() + b'\n' + data
    low = blob.lower().replace(b'\0', b'')
    for term in (BLOCK[:7] + BLOCK[-1:] if personal else BLOCK):
        require(term not in low, 'blocked marker in ' + Path(name).suffix)
    if not personal:
        require(not any(x in blob or x in blob.replace(b'\0', b'') for x in private), 'private value')
        require(not re.search(rb'-----begin (?:rsa |ec |encrypted )?private key|(?:akia|asia)[a-z0-9]{16}|(?:applicationkey|secretaccesskey|storepassword)\s*[=:]\s*["\x27][^"\x27]{10,}|x-amz-signature=[0-9a-f]{64}', low), 'credential pattern')
        require(not data.startswith(bytes.fromhex("feedfeed")), 'key store binary')
    if data.startswith(b'PK\x03\x04'):
        with zipfile.ZipFile(io.BytesIO(data)) as nested:
            for info in nested.infolist():
                scan(info.filename, nested.read(info), personal, depth + 1)

def sources():
    for p in ROOT.rglob('*'):
        rel = p.relative_to(ROOT)
        if any(x in rel.parts for x in ('.git', '.gradle', 'node_modules')):
            continue
        if rel.as_posix().startswith(('android/app/build/', 'android/build/')):
            continue
        if p.is_file():
            require(not p.is_symlink(), 'symlink')
            if rel.as_posix() == 'android/local.properties':
                require(all(x.startswith(('#', 'sdk.dir=')) or not x.strip() for x in p.read_text().splitlines()), 'local config')
                continue
            scan(rel.as_posix(), p.read_bytes())
            yield p, rel.as_posix()

def icons():
    for name, digest in json.loads((ROOT / 'scripts/icons.json').read_text()).items():
        if not name.startswith('android-res/'):
            continue
        target = ROOT / name.replace('android-res/', 'android/app/src/main/res/')
        require(hashlib.sha256(target.read_bytes()).hexdigest() == digest, 'icon ' + name)

def apk(path, flavor, debug):
    personal = flavor == 'personal'
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        require(len(set(names)) == len(names), 'duplicate APK entries')
        require(('assets/xipo-b2-read' in names) == personal, 'flavor asset')
        require('assets/public/index.html' not in names, 'unexpected webview bundle in pure native APK')
        for item in z.infolist():
            scan(item.filename, z.read(item), personal)
    sdk = Path(ENV.get('ANDROID_HOME') or ENV['ANDROID_SDK_ROOT'])
    tools = sdk / 'build-tools' / '36.0.0'
    def run(*args):
        return subprocess.check_output(list(map(str, args)), encoding='utf-8', errors='replace')
    gradle_txt = (ROOT / 'android/app/build.gradle').read_text(encoding='utf-8')
    vc = re.search(r"versionCode\s+(\d+)", gradle_txt)
    vn = re.search(r"versionName\s+['\"]([^'\"]+)['\"]", gradle_txt)
    require(vc and vn, 'gradle version')
    facts = run(tools / ('aapt.exe' if os.name == 'nt' else 'aapt'), 'dump', 'badging', path)
    for marker in (f"package: name='icu.xinbio.xipo.music' versionCode='{vc.group(1)}' versionName='{vn.group(1)}'", "application-label:'汐珀音乐'", "application-icon-"):
        require(marker in facts, 'identity ' + marker)
    require(('application-debuggable' in facts) == debug, 'debug flag')
    signer = run(Path(ENV['JAVA_HOME']) / 'bin' / ('java.exe' if os.name == 'nt' else 'java'), '-jar', tools / 'lib/apksigner.jar', 'verify', '--print-certs', path)
    certs = re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)', signer)
    require(len(certs) == 1, 'APK signature')
    if not debug:
        require(certs[0].lower() == (ROOT / 'signing.sha256').read_text().strip().lower(), 'signer')
    print('PASS PURE-NATIVE', flavor, 'debug' if debug else 'release', 'identity, icons, signature', certs[0])

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--apk', type=Path)
    parser.add_argument('--flavor', choices=('oss', 'personal'), default='oss')
    parser.add_argument('--debug', action='store_true')
    parser.add_argument('--source', type=Path)
    args = parser.parse_args()
    files = dict((rel, p) for p, rel in sources())
    icons()
    print('PASS pure-native source and icons', len(files), 'files')
    if args.source:
        require(not args.source.resolve().is_relative_to(ROOT), 'archive must be external')
        with zipfile.ZipFile(args.source, 'w', zipfile.ZIP_DEFLATED) as out:
            for name, p in sorted(files.items()):
                out.write(p, name)
        with zipfile.ZipFile(args.source) as z:
            for info in z.infolist():
                scan(info.filename, z.read(info))
        print('PASS archive', hashlib.sha256(args.source.read_bytes()).hexdigest())
    if args.apk:
        apk(args.apk, args.flavor, args.debug)
