"""Publish the devctl watch's phone companion without touching its output."""
import gzip
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import traceback

ROOT = Path(__file__).resolve().parents[2]
PUBLIC = ROOT / 'bases/my-agent-web/resources/public'
ROOTS = [PUBLIC, *(ROOT / 'components' / name / 'resources/public' for name in
                   ('my-agent-classic-ui', 'my-agent-graphite-ui', 'my-agent-minimal-ui',
                    're-frame-playbook', 're-frame-workspace'))]
MAIN = '/js/my-agent-web-rf2/main.js'
WEB = Path(os.environ['MY_AGENT_TAILNET_WEB'])
CURRENT = WEB / 'current.json'


def inputs():
    html = (PUBLIC / 'index.html').read_text()
    paths = {}
    for url in re.findall(r'(?:src|href)="(/[^"?]+\.(?:js|css))"', html):
        paths[url] = next(root / url[1:] for root in ROOTS if (root / url[1:]).is_file())
    for face in sorted((PUBLIC / 'fonts').glob('*/face.css')):
        paths['/' + str(face.relative_to(PUBLIC))] = face
    # EDN catalogs are macro inputs outside the Shadow dependency graph.
    stamp = [p.stat().st_mtime_ns for p in
             [paths[MAIN], *sorted(PUBLIC.parent.glob('i18n/messages/*.edn'))]]
    return html, paths, stamp, [p.stat().st_mtime_ns for p in paths.values()]


def digest(data):
    return hashlib.sha256(data).hexdigest()[:24]


def publish(snapshot, parent):
    html, paths, stamp, _ = snapshot
    old = json.loads(CURRENT.read_text()) if CURRENT.exists() else {}
    with tempfile.TemporaryDirectory(dir=WEB) as tmp:
        stage = Path(tmp)
        assets = {}
        for url, path in paths.items():
            if url == MAIN:
                if stamp == old.get('stamp') and all(
                        (WEB / (old['assets'][MAIN] + suffix)).is_file() for suffix in ('', '.gz')):
                    assets[url] = old['assets'][MAIN]
                    continue
                subprocess.run(['clojure', '-M:dev', '-m', 'shadow.cljs.devtools.cli',
                                '--force-spawn', '--config-merge', f'{{:output-dir "{stage}"}}',
                                'release', 'my-agent-web-rf2'], cwd=ROOT, check=True)
                path = stage / 'main.js'
            data = path.read_bytes()
            if not data:
                raise ValueError(f'Empty resource: {url}')
            if url.startswith('/fonts/'):
                # The font subsets already have content-addressed names.
                data = data.replace(b'url(', f'url({os.path.dirname(url)}/'.encode())
            name = digest(data) + path.suffix
            assets[url] = name
            if not (WEB / name).exists() or not (WEB / (name + '.gz')).exists():
                (stage / name).write_bytes(data)
                (stage / (name + '.gz')).write_bytes(gzip.compress(data, mtime=0))
                for filename in (name, name + '.gz'):
                    (stage / filename).replace(WEB / filename)
        for url, name in assets.items():
            target = '/_web/' + name
            if url.startswith('/fonts/'):
                html = html.replace('</head>', f'<meta name="font-{url.split("/")[2]}" content="{target}"></head>')
            else:
                html = html.replace(f'"{url}"', f'"{target}"')
        version = digest(html.encode())
        html = html.replace('</head>', f'<meta name="web-version" content="{version}"></head>')
        manifest = dict(version=version, html=html, assets=assets, stamp=stamp)
        (stage / 'current.json').write_text(json.dumps(manifest))
        if os.getppid() == parent and inputs() == snapshot:
            (stage / 'current.json').replace(CURRENT)
            print('Tailnet web ready:', version, flush=True)
            # Keep in-flight page loads and recently suspended tabs working.
            for file in WEB.glob('*.*'):
                if (re.fullmatch(r'[a-f0-9]{24}\.(css|js)(\.gz)?', file.name)
                        and file.name.removesuffix('.gz') not in assets.values()
                        and time.time() - file.stat().st_mtime > 7 * 86400):
                    file.unlink()


def watch(parent):
    WEB.mkdir(parents=True, exist_ok=True)
    seen = None
    due = None
    while os.getppid() == parent:
        try:
            local = WEB.parent / 'data' / 'local'
            if not any((local / name).is_file() for name in ('tailnet.edn', 'portal-enabled')):
                time.sleep(2)
                continue
            current = inputs()
            if current != seen:
                due = time.monotonic() + (30 if seen else 0)
                seen = current
            if due is not None and time.monotonic() >= due:
                due = None
                publish(current, parent)
        except Exception:
            traceback.print_exc()
            time.sleep(10)
        time.sleep(2)


if __name__ == '__main__':
    watch(int(sys.argv[1]))
