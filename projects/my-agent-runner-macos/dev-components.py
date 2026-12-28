"""Offline component source for macOS devctl. Installation never needs the signing key."""
import argparse
import base64
import fcntl
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import time


# The Server's signed offline cache requires an HTTPS identity. This reserved
# name is never fetched: Desktop stages the files and only asks Server to open.
SOURCE = 'https://my-agent-dev.invalid/components/manifest.json'
OPENSSL = '/usr/bin/openssl'


def run(*argv, data=None):
    return subprocess.check_output(argv, input=data)


def check(ok):
    if not ok:
        raise SystemExit('Invalid, expired or incompatible local component')


def write(path, obj):
    with tempfile.NamedTemporaryFile('w', dir=path.parent, delete=False) as out:
        json.dump(obj, out)
    os.replace(out.name, path)


def inventory(root):
    check(root.is_dir() and not root.is_symlink())
    files = {}
    for path in sorted(root.rglob('*')):
        check(not path.is_symlink())
        if not path.is_dir():
            check(path.is_file())
            with path.open('rb') as stream:
                files[path.relative_to(root).as_posix()] = hashlib.file_digest(stream, 'sha256').hexdigest()
    return files


def prepare(args, source):
    check(not args.key.resolve().is_relative_to(args.runtime.resolve()))
    check(not args.key.resolve().is_relative_to(Path(__file__).resolve().parents[2]))
    check(not (args.key.stat().st_mode & 0o077))
    # Freeze symlinks in the bundled JRE's legal directory as regular files.
    release = dict(version=args.version, platform='macos', arch='arm64', yanked=False)
    source.mkdir(exist_ok=True)
    for name, original in [('intelligence', args.code), ('embedding', args.embedding)]:
        with tempfile.TemporaryDirectory(dir=source) as stage:
            tree = Path(stage) / name
            run('/bin/cp', '-cRL', original, tree)
            files = inventory(tree)
            if name == 'embedding':
                check(set(files) == {'embedding-worker', 'model.onnx', 'tokenizer.json'})
                run('/usr/bin/codesign', '--verify', '--strict', tree / 'embedding-worker')
            else:
                check({'worker.jar', 'clj-kondo', 'runtime/bin/java'} <= files.keys())
            digest = hashlib.sha256(json.dumps(files, sort_keys=True).encode()).hexdigest()
            dest = source / digest
            if dest.exists():
                check(inventory(dest) == files)
            else:
                tree.rename(dest)
            release[name] = dict(version=args.version, protocol=1, files=files, sha256=digest,
                                 size=sum((dest / f).stat().st_size for f in files))
    public = run(OPENSSL, 'pkey', '-in', args.key, '-pubout')
    with tempfile.TemporaryDirectory() as tmp:
        pem = Path(tmp) / 'public.pem'
        pem.write_bytes(public)
        run('python3', Path(__file__).with_name('desktop-release.py'), 'configure-dev',
            tmp, SOURCE, pem, args.version)
        config = json.loads((Path(tmp) / 'desktop-channel.json').read_bytes())
    channel = args.runtime / 'desktop-channel.json'
    if channel.exists():
        old = json.loads(channel.read_bytes())
        check(old['source'] == SOURCE and old['publicKeySpki'] == config['publicKeySpki'])
    sign(source, args.key, dict(product='my-agent-desktop', channel='stable', source=SOURCE, releases=[release]))
    write(channel, config)


def sign(source, key, manifest):
    manifest['expires'] = int(time.time()) + 14 * 86400
    body = json.dumps(manifest).encode()
    sig = run(OPENSSL, 'dgst', '-sha256', '-sign', key, data=body)
    write(source / 'manifest.json', dict(body=base64.b64encode(body).decode(),
                                         signature=base64.b64encode(sig).decode()))


def verified(args, source):
    config = json.loads((args.runtime / 'desktop-channel.json').read_bytes())
    check(config['enabled'] is True and config['isolated'] is False and config['source'] == SOURCE
          and config['version'] == args.version)
    envelope = json.loads((source / 'manifest.json').read_bytes())
    body = base64.b64decode(envelope['body'], validate=True)
    with tempfile.TemporaryDirectory() as tmp:
        pem, sig = Path(tmp) / 'public.pem', Path(tmp) / 'signature'
        pem.write_bytes(run(OPENSSL, 'pkey', '-pubin', '-inform', 'DER', '-pubout',
                            data=base64.b64decode(config['publicKeySpki'], validate=True)))
        sig.write_bytes(base64.b64decode(envelope['signature'], validate=True))
        run(OPENSSL, 'dgst', '-sha256', '-verify', pem, '-signature', sig, data=body)
    manifest = json.loads(body)
    release, = manifest['releases']
    if args.action == 'renew':
        # Only extend the previously signed inventory. Never bless files on disk.
        check(run(OPENSSL, 'pkey', '-in', args.key, '-pubout', '-outform', 'DER') ==
              base64.b64decode(config['publicKeySpki'], validate=True))
        sign(source, args.key, manifest)
        return
    item = release[args.component]
    check(manifest['source'] == SOURCE and manifest['product'] == 'my-agent-desktop'
          and manifest['channel'] == 'stable' and time.time() < manifest['expires']
          and release['version'] == args.version == item['version'] and release['yanked'] is False
          and release['platform'] == 'macos' and release['arch'] == 'arm64' and item['protocol'] == 1
          and hashlib.sha256(json.dumps(item['files'], sort_keys=True).encode()).hexdigest() == item['sha256'])
    return item, envelope


def manage(args, source):
    data = args.runtime / 'data'
    code = args.component == 'intelligence'
    root = data / ('components/code-v1' if code else 'local/server/components/embedding-v1')
    check(root.resolve() == root.absolute())
    root.mkdir(parents=True, exist_ok=True)
    with (root / 'install.lock').open('a') as lock:
        fcntl.lockf(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        dest, previous = root / 'intelligence', root / 'previous'
        if code and previous.exists() and not dest.exists():
            previous.rename(dest)
        if args.action == 'remove':
            check(code)  # Server owns embedding removal, including the index.
            for path in (previous, dest):
                if path.exists():
                    shutil.rmtree(path)
            return
        item, envelope = verified(args, source)
        digest = item['sha256']
        if not code:
            dest = root / digest
        if args.action == 'verify' or (not code and dest.exists()):
            check(inventory(dest) == item['files'])
        else:
            with tempfile.TemporaryDirectory(dir=root) as stage:
                tree = Path(stage) / 'next'
                run('/bin/cp', '-cR', source / digest, tree)
                check(inventory(tree) == item['files'])
                check(verified(args, source)[0] == item)
                if code and dest.exists():
                    if previous.exists():
                        shutil.rmtree(previous)
                    dest.rename(previous)
                try:
                    tree.rename(dest)
                except OSError:
                    if code and previous.exists():
                        previous.rename(dest)
                    raise
                if code and previous.exists():
                    shutil.rmtree(previous)
        if not code and args.action == 'install':
            write(root / 'active.json', dict(envelope=envelope, version=args.version, sha256=digest))


if __name__ == '__main__':
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument('runtime', type=Path)
    parser.add_argument('version')
    commands = parser.add_subparsers(dest='action', required=True)
    build = commands.add_parser('prepare')
    for field in ('key', 'code', 'embedding'):
        build.add_argument(field, type=Path)
    commands.add_parser('renew').add_argument('key', type=Path)
    for action in ('install', 'verify', 'remove'):
        commands.add_parser(action).add_argument('component', choices=['intelligence', 'embedding'])
    args = parser.parse_args()
    source = args.runtime / 'component-source'
    {'prepare': prepare, 'renew': verified}.get(args.action, manage)(args, source)
