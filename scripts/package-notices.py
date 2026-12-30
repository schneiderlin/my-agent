"""Assemble offline attribution and make Shadow source locations portable."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def notices(directory):
    for path in sorted(directory.iterdir()):
        if path.is_file() and re.match(r'^(licen[cs]e|copying|notice|copyright|unlicense|third.party.notices)(?:[._-]|$)', path.name, re.I):
            yield path.read_text(encoding='utf-8', errors='replace')


def npm_notices(base, modules, output):
    packages = json.loads((base / 'package-lock.json').read_text(encoding='utf-8'))['packages']
    for key, meta in sorted(packages.items()):
        if not key or meta.get('dev'):
            continue
        directory = modules / key
        if meta.get('optional') and not directory.exists():
            continue
        package = json.loads((directory / 'package.json').read_text(encoding='utf-8'))
        if package['version'] != meta['version']:
            raise ValueError(f'Run npm ci to restore {key}')
        name = package['name']
        print(f"\n{name} {meta['version']} ({meta.get('license', 'see below')})", file=output)
        for text in notices(directory):
            print(text, file=output)
        if name == 'isarray':
            print((directory / 'README.md').read_text(encoding='utf-8'), file=output)


def rust_notices(output):
    fork = Path(os.environ.get('SYNAPSE_BAML_FORK_ROOT', ROOT.parent / 'baml')).resolve()
    registry = Path(os.environ.get('CARGO_HOME', Path.home() / '.cargo')) / 'registry/src'
    tree = subprocess.check_output([
        'cargo', 'tree', '--locked', '--offline', '--manifest-path', str(fork / 'baml_language/Cargo.toml'),
        '-p', 'bridge_java', '--edges', 'normal', '--prefix', 'none', '--format', '{p} {l}',
    ], text=True, encoding='utf-8')
    for row in sorted({line.removesuffix(' (*)') for line in tree.splitlines()}):
        name, version, license_id = row.split(' ', 2)
        if str(fork) in license_id:
            continue  # Workspace crates are covered by BAML-LICENSE.
        version = version.removeprefix('v')
        directory, = registry.glob(f'*/{name}-{version}')
        print(f'\n{name} {version} {license_id}\nhttps://crates.io/crates/{name}/{version}', file=output)
        for text in notices(directory):
            print(text, file=output)


def check_jvm_libraries(base, desktop, native_image):
    notices = ROOT / 'third_party'
    rows = (notices / 'jvm/libraries.tsv').read_text(encoding='utf-8').splitlines()[1:]
    texts = {name: path for name, _, path, _ in (row.split('\t') for row in rows)}
    if desktop:
        entries = (base / 'jvm-libraries.txt').read_text(encoding='utf-8-sig').splitlines()
        root = base.parent if native_image else base
        jars = {name: root / path for path, name in (entry.split() for entry in entries)}
    else:
        jars = {jar.name: jar for jar in (base / 'intelligence/lib').glob('*.jar')}
    if not jars:
        raise ValueError('Missing packaged JVM dependencies')
    embedded = []
    for name, jar in sorted(jars.items()):
        if name not in texts:
            raise ValueError(f'Review {name} and update third_party/jvm/libraries.tsv')
        path = texts[name]
        with zipfile.ZipFile(jar) as archive:
            text = archive.read(path[5:]) if path.startswith('jar!/') else (notices / path).read_bytes()
            # Windows Native Image does not distribute the input server JARs.
            if native_image:
                for entry in sorted(archive.namelist()):
                    if re.fullmatch(r'(license|notice|copying|copyright)([.-].*)?', Path(entry).name, re.I) and not entry.endswith('.class'):
                        embedded.append(f'{name}!/{entry}\n' + archive.read(entry).decode('utf-8', 'replace'))
        if not text.strip():
            raise ValueError(f'Empty license for {name}')
    if native_image:
        (base / 'licenses/jvm-embedded.txt').write_text('\n\n'.join(embedded), encoding='utf-8')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--desktop', action='store_true')
    parser.add_argument('--native-image', action='store_true')
    parser.add_argument('destination', type=Path)
    parser.add_argument('bundles', nargs='+', type=Path)
    args = parser.parse_args()
    dest = args.destination
    dest.mkdir(parents=True, exist_ok=True)
    check_jvm_libraries(dest.parent, args.desktop, args.native_image)
    for bundle in args.bundles:
        data = bundle.read_text(encoding='utf-8')
        for prefix in (ROOT.as_posix() + '/', json.dumps(str(ROOT) + os.sep, ensure_ascii=False)[1:-1]):
            data = data.replace(prefix, '')
        bundle.write_text(data, encoding='utf-8')

    if args.desktop:
        with (dest / 'rust.txt').open('w', encoding='utf-8') as output:
            rust_notices(output)
    else:
        shutil.copytree(ROOT / 'third_party', dest / 'third_party', dirs_exist_ok=True)
        for file in ['LICENSE', 'THIRD_PARTY_NOTICES.md', 'components/flow-transport/epl-v10.html',
                     'components/flow-transport/src/com/zihao/flow_transport/wire_edn.cljs']:
            shutil.copyfile(ROOT / file, dest / Path(file).name)
        for name in ['re-frame-component', 're-frame-playbook']:
            shutil.copyfile(ROOT / 'components' / name / 'LICENSE', dest / f'{name}-LICENSE')

    with (dest / 'npm.txt').open('w', encoding='utf-8') as output:
        if os.name == 'nt' and not args.desktop:
            base = ROOT / 'projects/my-agent-runner-windows'
            npm_notices(base, base / '.runtime', output)
        else:
            npm_notices(ROOT, ROOT, output)


if __name__ == '__main__':
    main()
