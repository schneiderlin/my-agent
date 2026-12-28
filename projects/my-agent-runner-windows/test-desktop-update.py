"""Windows PowerShell integration: disposable channel, signing key, host and data."""
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import shutil
import subprocess
import tempfile
from threading import Thread
import uuid


def ps(*args, failure=None):
    result = subprocess.run(['powershell.exe', '-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', *args],
                            cwd=root, capture_output=True, timeout=45)
    if failure is None:
        assert not result.returncode, result.stderr
    else:
        assert result.returncode and failure in result.stderr, result.stderr
    return result.stdout


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args): pass

    def do_GET(self):
        global withdraw_after_fetch
        if redirect:
            self.send_response(302)
            self.send_header('Location', '/unexpected')
            self.end_headers()
            return
        if self.path.startswith('/intelligence-'):
            self.send_response(200)
            self.end_headers()
            self.wfile.write((manifest.parent / Path(self.path).name).read_bytes())
            return
        assert self.path == '/manifest.json'
        self.send_response(200)
        self.end_headers()
        body = manifest.read_bytes()
        if withdraw_after_fetch:
            manifest.write_bytes(withdraw_after_fetch)
            withdraw_after_fetch = None
        self.wfile.write(body)


def exercise():
    global redirect, withdraw_after_fetch
    withdraw_after_fetch = None
    redirect = False
    runner = root / 'dist/My Agent Runner'
    server = root / '.runtime/desktop-build/server'
    for file in (runner / 'webview.dll', runner / 'desktop_shell.dll', runner / 'resources/runner-ui.js',
                 server / 'my-agent-server.exe', server / 'bridge_java.dll', server / 'BAML-LICENSE',
                 server / 'public/js/my-agent-web-rf2/main.js', server / 'public/styles/my-agent-stylex.js',
                 root / '.runtime/shell-build/_deps/webview2_sdk-src/LICENSE.txt'):
        file.parent.mkdir(parents=True, exist_ok=True)
        file.touch()
    for file in ('desktop-package.ps1', 'desktop-update.ps1', 'build-desktop-update.ps1'):
        shutil.copy(Path(__file__).with_name(file), root)
    ps('-Command', '''$ErrorActionPreference='Stop'
$rsa=[Security.Cryptography.RSACryptoServiceProvider]::new(3072)
$rsa.PersistKeyInCsp=$false
Set-Content public.xml $rsa.ToXmlString($false)
Set-Content private.xml $rsa.ToXmlString($true)
Add-Type -OutputAssembly 'dist/My Agent Runner/my-agent-runner.exe' -OutputType WindowsApplication -TypeDefinition @'
using System.IO;
class Fake {
  static int Main(string[] args) {
    if (args.Length == 2) return 0;
    if (args[2] != "--desktop-update-probe" || !File.Exists(args[1]+"/desktop-update-probe.marker")) return 8;
    string path = args[1]+"/local/server/data";
    string value = File.ReadAllText(path);
    File.WriteAllText(path,"migrated");
    return value == "good" ? 0 : 9;
  }
}
'@
''')
    source = f'http://127.0.0.1:{http.server_port}/manifest.json'
    build = ['-File', 'build-desktop-update.ps1', '-DesktopSource', source, '-DesktopPublicKey', 'public.xml',
             '-SigningKey', 'private.xml', '-OutputDirectory', 'out', '-IsolatedTest']
    ps('-Command', f". ./desktop-package.ps1; New-DesktopPackage '{install}' 0.1.0 '{source}' public.xml $true")
    ps('-Command', ". ./desktop-package.ps1; New-DesktopPackage \"$pwd/plain\" 0.1.0 '' '' $false")
    assert not (root / 'plain/resources/desktop-channel.json').exists()
    ps('-Command', '. ./desktop-update.ps1; Assert-Space $pwd.Path 1PB', failure=b'Insufficient space')
    ps('-Command', f". ./desktop-package.ps1; New-DesktopPackage '{root / 'insecure'}' 0.1.0 '{source}' public.xml $false",
       failure=b'Invalid Desktop channel')
    version = root / '.runtime/runner-app-version.txt'
    for name in ('runtime/bin/java.exe', 'worker.jar', 'clj-kondo.exe'):
        file = runner / 'intelligence' / name
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(b'worker')
    (runner / 'my-agent-kernel.exe').touch()
    version.write_text('0.3.1')
    ps(*build)
    cache = root / 'data/desktop-updates/0.3.1'
    cache.mkdir(parents=True)
    for name in ('desktop-update.ps1', 'desktop-channel.json'):
        shutil.copy(install / 'resources' / name, cache)
    payload = cache / 'payload.zip'
    zipfile = root / 'out/desktop-0.3.1-windows-x64.zip'
    shutil.copy(zipfile, payload)
    script = cache / 'desktop-update.ps1'
    check = ['-File', script, '-Check']
    apply = ['-File', script, '2147483647', install, payload]
    recover = ['-File', script, '-Recover', '-InstallDirectory', install]
    data = root / 'data/local/server/data'
    data.parent.mkdir(parents=True)
    data.write_text('fail')
    response = json.loads(ps(*check).decode('ascii'))
    assert response['manifest']['releases'][0]['url'] == response['origin'] + '/' + zipfile.name
    redirect = True
    ps(*check, failure=b'manifest unavailable')
    redirect = False
    original = manifest.read_bytes()
    bad = json.loads(original)
    bad['signature'] = ('A' if bad['signature'][0] != 'A' else 'B') + bad['signature'][1:]
    manifest.write_text(json.dumps(bad))
    ps(*check, failure=b'Invalid Desktop signature')
    manifest.write_bytes(original)
    ps(*build, '-Withdraw', '0.3.1')
    withdrawn = manifest.read_bytes()
    assert json.loads(ps(*check))['manifest']['releases'][0]['yanked']
    ps(*apply, failure=b'Withdrawn')
    manifest.write_bytes(original)
    payload.write_bytes(bytes(payload.stat().st_size))
    ps(*apply, failure=b'changed Desktop ZIP')
    shutil.copy(zipfile, payload)
    with (data.parent / 'desktop.lock').open('wb'):
        ps(*apply, failure=b'desktop.lock')
    assert not pending.exists()
    ps(*apply, failure=b'probe failed: 9')
    assert data.read_text() == 'fail' and not pending.exists()
    data.write_text('good')
    withdraw_after_fetch = withdrawn
    ps(*apply, failure=b'Withdrawn')
    assert data.read_text() == 'good' and not pending.exists()
    manifest.write_bytes(original)
    uid = uuid.uuid4().hex
    pending.write_text(json.dumps(dict(id=uid, phase='probe', to='0.3.1', **{'from': '0.1.0'})))
    probe = cache.parent / ('probe-' + uid)
    probe.mkdir()
    (probe / 'partial').touch()
    ps(*recover)
    assert not probe.exists() and data.read_text() == 'good'
    for switched in (False, True):
        uid = uuid.uuid4().hex
        pending.write_text(json.dumps(dict(id=uid, phase='switch', to='0.3.1', **{'from': '0.1.0'})))
        install.rename(state / ('previous-' + uid))
        if switched:
            shutil.unpack_archive(zipfile, install)
        ps(*recover)
        assert not pending.exists() and json.loads((install / 'resources/desktop-channel.json').read_text())['version'] == '0.1.0'
    ps(*apply)
    assert data.read_text() == 'good' and not payload.exists() and not pending.exists()
    data.write_text('new work')
    ps(*recover)
    assert data.read_text() == 'new work' and json.loads((install / 'resources/desktop-channel.json').read_text())['version'] == '0.3.1'
    assert not (install / 'intelligence').exists() and not (install / 'my-agent-kernel.exe').exists()
    helper = install / 'resources/desktop-update.ps1'
    component = ['-File', helper, '-DataDirectory', root / 'data', '-Intelligence']
    jar = root / 'data/components/code-v1/intelligence/worker.jar'
    ps(*component, 'install')
    assert jar.read_bytes() == b'worker'
    version.write_text('0.3.2')
    (runner / 'intelligence/worker.jar').write_bytes(b'new')
    (runner / 'resources/runner-ui.js').write_bytes(b'new UI')
    ps(*build)
    def offer():
        return json.loads(ps('-File', helper, '-Check'))['manifest']['releases'][-1]['url']
    dll = install / 'resources/server/bridge_java.dll'
    dll.write_bytes(b'changed')
    assert offer().endswith('/desktop-0.3.2-windows-x64.zip')
    dll.write_bytes(b'')
    delta = 'desktop-0.3.2-from-0.3.1-windows-x64.zip'
    assert offer().endswith('/' + delta)
    cache = cache.parent / '0.3.2'
    cache.mkdir()
    for name in ('desktop-update.ps1', 'desktop-channel.json'):
        shutil.copy(install / 'resources' / name, cache)
    shutil.copy(manifest.parent / delta, cache / 'payload.zip')
    data.write_text('good')
    ps('-File', cache / helper.name, '2147483647', install, cache / 'payload.zip')
    assert (install / 'resources/runner-ui.js').read_bytes() == b'new UI' and dll.exists()
    worker = manifest.parent / 'intelligence-0.3.2-windows-x64.zip'
    valid = worker.read_bytes()
    worker.write_bytes(bytes(len(valid)))
    ps(*component, 'install', failure=b'Invalid worker signature')
    assert jar.read_bytes() == b'worker'
    worker.write_bytes(valid)
    ps(*component, 'install')
    assert jar.read_bytes() == b'new'
    ps(*component, 'remove')
    assert not jar.exists()
    print('Desktop signing, rollback, delta fallback, component integrity and replacement passed')


if __name__ == '__main__':
    if not __debug__:
        raise SystemExit('Enable Python assertions')
    with tempfile.TemporaryDirectory() as tmp, ThreadingHTTPServer(('127.0.0.1', 0), Handler) as http:
        root = Path(tmp)
        install = root / 'My Agent Runner'
        state = root / 'My Agent Runner.desktop-update'
        pending = state / 'pending.json'
        manifest = root / 'out/manifest.json'
        Thread(target=http.serve_forever, daemon=True).start()
        try:
            exercise()
        finally:
            http.shutdown()
