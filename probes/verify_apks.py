"""Verify Mint's paired debug artifacts locally. No device access or installation."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile


def require(test, message):
    if not test:
        raise ValueError(message)


def run(tools, command, *args):
    suffix = ('.bat' if command == 'apksigner' else '.exe') if os.name == 'nt' else ''
    binary = tools / (command + suffix)
    return subprocess.run([str(binary), *map(str, args)], check=True, stdout=subprocess.PIPE,
                          encoding='utf-8', errors='replace').stdout


def signer(tools, apk):
    result = run(tools, 'apksigner', 'verify', '--print-certs', apk)
    keys = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})$', result, re.M)
    require(len(keys) == 1, 'Expected a single verified signer')
    return keys[0].lower()


def inspect(tools, apk, desktop=None):
    key = signer(tools, apk)
    run(tools, 'zipalign', '-c', '-P', '16', '4', apk)
    info = run(tools, 'aapt', 'dump', 'badging', apk)
    identity = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", info)
    require(identity and identity[1] == 'dev.mint.mobile', 'Unexpected package')
    permissions = set(re.findall(r"^uses-permission[^:]*: name='([^']+)'", info, re.M))
    require(('android.permission.INTERNET' in permissions) == (desktop is not None),
            'Internet permission does not match selected variant')
    require(('android.permission.RECORD_AUDIO' in permissions) == (int(identity[2]) >= 10),
            'Microphone permission does not match voice draft support')
    expected_sms = {'android.permission.READ_SMS', 'android.permission.RECEIVE_SMS'} if int(identity[2]) >= 8 else set()
    require({name for name in permissions if 'SMS' in name} == expected_sms, 'Unexpected SMS permissions')
    if expected_sms:
        manifest = run(tools, 'aapt', 'dump', 'xmltree', apk, 'AndroidManifest.xml')
        components = re.split(r'(?m)^\s*E: ', manifest)
        for component, permission in [('IncomingSms', 'BROADCAST_SMS'),
                                      ('PaymentListener', 'BIND_NOTIFICATION_LISTENER_SERVICE')]:
            matches = [part for part in components if f'"dev.mint.mobile.{component}"' in part]
            require(len(matches) == 1 and f'"android.permission.{permission}"' in matches[0],
                    f'Missing system-only permission on {component}')
        require('"android.intent.action.SEND"' in manifest and '"text/plain"' in manifest,
                'Missing manual sharing fallback')
    with ZipFile(apk) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), 'Duplicate APK paths')
        require(not any(n.lower().endswith(('.p12', '.pem', '.jks', '.key', '.keystore', '.pfx'))
                        for n in names), 'Unexpected key material filename')
        if desktop is None:
            require('assets/index.html' not in names and
                    not any(n.startswith('assets/') and n.endswith('.js') for n in names),
                    'Desktop files in offline build')
        else:
            expected = {'assets/' + f.relative_to(desktop).as_posix(): f
                        for f in desktop.rglob('*') if f.is_file()}
            require('assets/index.html' in expected, 'Build desktop/dist first')
            for name, local in expected.items():
                require(name in names and archive.read(name) == local.read_bytes(),
                        'Desktop file mismatch: ' + name)
            require(not any(n.startswith('assets/assets/') and n not in expected for n in names),
                    'Unexpected extra desktop asset')
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    print(f'{apk.name}  {identity[3]}  SHA-256 {digest}')
    return identity.groups(), key


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('offline', type=Path)
    parser.add_argument('pc', type=Path)
    parser.add_argument('--tools', type=Path, required=True, help='Android SDK build-tools directory')
    parser.add_argument('--desktop', type=Path, default=Path('desktop/dist'))
    parser.add_argument('--previous', type=Path, help='Optional earlier Mint APK to compare')
    args = parser.parse_args()
    offline = inspect(args.tools, args.offline)
    pc = inspect(args.tools, args.pc, args.desktop)
    require(offline == pc, 'Version, package or signer mismatch')
    print('Matched signing certificate SHA-256', offline[1])
    if args.previous:
        require(signer(args.tools, args.previous) == offline[1],
                'Earlier signer differs. Keep the existing installation intact.')
        print('Earlier APK signer matches. Installation compatibility still needs a device check.')


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        print('Verification failed:', error, file=sys.stderr)
        sys.exit(1)
