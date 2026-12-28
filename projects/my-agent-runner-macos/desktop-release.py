"""Build local artifacts. Only the explicit notarize command contacts Apple."""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import plistlib
import re
import subprocess
import tempfile
import time
import zipfile as archives
from urllib.parse import urlsplit


def run(*args, data=None):
    return subprocess.check_output(args, input=data)


def encode(data):
    return base64.b64encode(data).decode('ascii')


def public_key(path, private=False):
    openssl = Path(run('brew', '--prefix', 'openssl@3').decode().strip()) / 'bin/openssl'
    key = run(openssl, 'rsa', *([] if private else ['-pubin']), '-in', path, '-RSAPublicKey_out', '-outform', 'DER')
    bits = run(openssl, 'rsa', '-RSAPublicKey_in', '-inform', 'DER', '-text', '-noout', data=key)
    if int(re.search(rb'(\d+) bit', bits)[1]) < 3072:
        raise SystemExit('Use a dedicated RSA key of at least 3072 bits')
    return encode(key)


def archive(app, target):
    run('/usr/bin/ditto', '-c', '-k', '--keepParent', app, target)


def publish(app, config, key, output, action, withdraw, embedding):
    if public_key(key, private=True) != config['publicKey']:
        raise SystemExit('Wrong signing key')
    if output.resolve() in key.resolve().parents or app in key.resolve().parents:
        raise SystemExit('Keep signing material outside the bundle and the served directory')
    source = config['source']
    output.mkdir(parents=True, exist_ok=True)
    manifest = output / 'manifest.json'

    def sign(message):
        return encode(run('/usr/bin/openssl', 'dgst', '-sha256', '-sign', key, data=message))

    body = dict(channel='stable', product='my-agent-desktop', source=source, releases=[])
    if manifest.exists():
        envelope = json.loads(manifest.read_bytes())
        previous = base64.b64decode(envelope['body'], validate=True)
        # RSA PKCS#1 v1.5 signatures are deterministic. Authenticate history before extending it.
        if sign(previous) != envelope['signature']:
            raise SystemExit('Invalid signed history')
        history = json.loads(previous)
        if any(history[field] != body[field] for field in ('channel', 'product', 'source')):
            raise SystemExit('Wrong channel history')
        body = history
    entries = {r['version']: r for r in body['releases']}
    if action == 'release':
        if not config['isolated']:
            run('xcrun', 'stapler', 'validate', app)
            run('/usr/sbin/spctl', '--assess', '--type', 'execute', app)
        version = config['version']
        name = f'desktop-{version}-macos-arm64.zip'
        target = output / name
        if version in entries or target.exists():
            raise SystemExit('Versions are immutable')
        with tempfile.TemporaryDirectory(dir=output) as tmp:
            zipfile = Path(tmp) / name
            archive(app, zipfile)
            size = zipfile.stat().st_size
            if not 0 < size <= 1024**3:
                raise SystemExit('Desktop ZIP exceeds 1 GiB')
            signature = run('/usr/bin/openssl', 'dgst', '-sha256', '-sign', key, zipfile)
            with zipfile.open('rb') as stream:
                digest = hashlib.file_digest(stream, 'sha256').hexdigest()
            body['releases'].append(dict(version=version, platform='macos', arch='arm64', yanked=False,
                url=source.removesuffix('manifest.json') + name, size=size, sha256=digest, signature=encode(signature)))
            if embedding:
                worker = embedding / 'embedding-worker'
                run('/usr/bin/codesign', '--verify', '--strict', worker)
                if not config['isolated']:
                    run('/usr/sbin/spctl', '--assess', '--type', 'execute', worker)
                bundle = Path(tmp) / f'embedding-{version}-macos-arm64.zip'
                files = {}
                with archives.ZipFile(bundle, 'x') as package:
                    for filename in ('embedding-worker', 'model.onnx', 'tokenizer.json'):
                        path = embedding / filename
                        if path.is_symlink() or not path.is_file():
                            raise SystemExit('Expected a regular component file')
                        with path.open('rb') as stream:
                            files[filename] = hashlib.file_digest(stream, 'sha256').hexdigest()
                        package.write(path, filename)
                if bundle.stat().st_size > 2 * 1024**3 or (output / bundle.name).exists():
                    raise SystemExit('Oversized or existing embedding package')
                with bundle.open('rb') as stream:
                    sha = hashlib.file_digest(stream, 'sha256').hexdigest()
                body['releases'][-1]['embedding'] = dict(version=version, protocol=1, files=files,
                    url=source.removesuffix('manifest.json') + bundle.name, size=bundle.stat().st_size,
                    sha256=sha, signature=encode(run('/usr/bin/openssl', 'dgst', '-sha256', '-sign', key, bundle)))
                bundle.rename(output / bundle.name)
            zipfile.rename(target)
    elif not entries:
        raise SystemExit('No signed history')
    elif action == 'withdraw':
        entries[withdraw]['yanked'] = True
    body['expires'] = int(time.time()) + 14 * 86400
    message = json.dumps(body, separators=(',', ':')).encode()
    text = json.dumps(dict(body=encode(message), signature=sign(message)))
    if len(text) > 1024**2:
        raise SystemExit('Manifest exceeds 1 MiB')
    with tempfile.NamedTemporaryFile(mode='w', dir=output, delete=False) as tmp:
        tmp.write(text)
    os.replace(tmp.name, manifest)
    print(manifest)


parser = argparse.ArgumentParser()
commands = parser.add_subparsers(dest='action', required=True)
for action in ('configure', 'configure-dev', 'notarize', 'release', 'withdraw', 'renew'):
    cmd = commands.add_parser(action)
    cmd.add_argument('app', type=Path)
    if action in ('configure', 'configure-dev'):
        cmd.add_argument('source')
        cmd.add_argument('public', type=Path)
        if action == 'configure-dev':
            cmd.add_argument('version')
    elif action == 'notarize':
        cmd.add_argument('profile')
    else:
        cmd.add_argument('key', type=Path)
        cmd.add_argument('output', type=Path)
        if action == 'withdraw':
            cmd.add_argument('version')
        if action == 'release':
            cmd.add_argument('--embedding', type=Path)
args = parser.parse_args()
app = args.app.resolve()
channel = app / 'Contents/Resources/desktop-channel.json'
if args.action in ('configure', 'configure-dev'):
    isolated = os.environ.get('DESKTOP_ISOLATED') == '1'
    if args.action == 'configure-dev':
        if isolated or not re.fullmatch(r'[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}', args.version):
            raise SystemExit('Development data requires a non-isolated Desktop channel and a core version')
        channel = app / 'desktop-channel.json'
        version = args.version
    else:
        version = plistlib.loads((app / 'Contents/Info.plist').read_bytes())['CFBundleShortVersionString']
    url = urlsplit(args.source)
    if not (url.hostname and url.username is None and url.password is None and not url.query and not url.fragment
            and url.path.endswith('/manifest.json') and args.source.isascii() and not re.search(r'\s', args.source)
            and (url.scheme == 'https' or (isolated and url.scheme == 'http' and url.hostname == '127.0.0.1' and url.port))):
        raise SystemExit('Invalid Desktop source')
    config = dict(version=version, enabled=True, isolated=isolated,
                  source=args.source, publicKey=public_key(args.public),
                  publicKeySpki=encode(run('/usr/bin/openssl', 'pkey', '-pubin', '-in',
                                           args.public, '-outform', 'DER', '-pubout')))
    with tempfile.NamedTemporaryFile(mode='w', dir=channel.parent, delete=False) as tmp:
        json.dump(config, tmp)
    os.replace(tmp.name, channel)
else:
    run('/usr/bin/codesign', '--verify', '--strict', '--deep', app)
    if args.action == 'notarize':
        if channel.exists() and json.loads(channel.read_bytes())['isolated']:
            raise SystemExit('Refusing to notarize an isolated build')
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / 'Desktop.zip'
            archive(app, target)
            subprocess.run(['xcrun', 'notarytool', 'submit', target, '--keychain-profile', args.profile, '--wait'], check=True)
        run('xcrun', 'stapler', 'staple', app)
        run('xcrun', 'stapler', 'validate', app)
    else:
        publish(app, json.loads(channel.read_bytes()), args.key, args.output, args.action,
                getattr(args, 'version', None), getattr(args, 'embedding', None))
