"""Exercise the private Serve backend only, never configure or contact Tailscale."""
from contextlib import closing
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile
from urllib.request import Request, urlopen
from urllib.error import HTTPError

from websocket import create_connection, WebSocketBadStatusException


def check(server, command, root):
    key = secrets.token_hex(32)
    host = 'isolated.example.ts.net'
    external = 'https://' + host
    backend = 'http://127.0.0.1:3467/' + key
    file = root / 'tailnet.edn'
    data = root / 'server'
    data.mkdir()
    a, b = 'alice@example.invalid', 'bob@example.invalid'

    def allow(*names):
        values = ' '.join(map(json.dumps, names))
        file.write_text(f'{{:host "{host}" :proxy-key "{key}" :logins #{{{values}}}}}', encoding='utf8')

    def run(previous=None):
        allow(a, b)
        child = subprocess.Popen([*command, data, 'public'], cwd=server, stdin=subprocess.PIPE,
                                 stdout=subprocess.PIPE, env=dict(os.environ, USERPROFILE=str(root),
                                                                  TEMP=str(root), TMP=str(root)))
        try:
            child.stdin.write(b'start\n')
            child.stdin.flush()
            identity = next(json.loads(line[8:]) for line in child.stdout if line.startswith(b'desktop:'))
            origin = identity['server']
            req = Request(origin + '/api/desktop/session/complete', json.dumps({'ticket': identity['handoff_ticket']}).encode(),
                          headers={'Origin': origin, 'Content-Type': 'application/json'})
            with urlopen(req, timeout=15) as response:
                cookie = response.headers['Set-Cookie'].split(';')[0]

            def headers(name):
                return {'X-Forwarded-Proto': 'https', 'X-Forwarded-Host': host, 'Tailscale-User-Login': name}

            def http(name, path='/api/auth/me', body=None, status=200, extra=None, base=backend):
                h = {'Cookie': cookie, 'Origin': origin if name is None else external, 'Content-Type': 'application/json'}
                if name is not None:
                    h.update(headers(name), Authorization='Bearer ' + identity['token'])
                h.update(extra or {})
                request = Request((origin if name is None else base) + path,
                                  None if body is None else json.dumps(body).encode(), headers=h)
                try:
                    with urlopen(request, timeout=15) as response:
                        assert response.status == status and 'Set-Cookie' not in response.headers
                        return json.load(response)
                except HTTPError as error:
                    assert error.code == status, (path, error.code, status)
                    error.close()

            def flow(name):
                return create_connection(backend.replace('http:', 'ws:') + '/api/flow', origin=external,
                                         header=headers(name), cookie=cookie, timeout=8)

            def directory(ws, slot, expected, member):
                ws.send('{:ops [{:op :subscribe :slot %d :key [:client :spaces/directory {}]}]}' % slot)
                packet = ws.recv()
                if ':values {}' in packet:
                    packet = ws.recv()
                assert expected in packet and (space in packet) == member

            owner, alice, bob = (http(name)['user_id'] for name in (None, a, b))
            assert len({owner, alice, bob}) == 3 and owner == identity['user_id']
            assert http(a)['role'] == http(b)['role'] == 'user'
            assert http(None, extra=headers(a))['user_id'] == owner
            http(None, extra={**headers(a), 'Cookie': ''}, status=401)
            http(a, base='http://127.0.0.1:3467', status=403)
            http(a, extra={'Origin': 'https://untrusted.invalid'}, status=403)
            http(a, extra={'Tailscale-Funnel-Request': '?1'}, status=403)
            http('unknown', status=403)
            for path in ['/api/runner/account', '/api/desktop/session/complete', '/api/admin/accounts']:
                http(a, path, status=403)
            if previous:
                assert previous == (owner, alice, bob)
                assert len(http(a, '/api/spaces')['spaces']) == 1
                print('Restart: identities and membership persisted')
                return
            cmd = '/api/spaces/commands'
            space = http(None, cmd, {'op': 'create-space', 'title': 'Owner only'})['space']
            assert not http(a, '/api/spaces')['spaces'] and not http(b, '/api/spaces')['spaces']
            http(None, cmd, {'op': 'add-member', 'space': space, 'member': alice})
            assert http(a, '/api/spaces')['spaces'][0]['id'] == space
            assert not http(b, '/api/spaces')['spaces']
            with closing(flow(a)) as ws, closing(flow(b)) as other:
                directory(ws, 1, alice, True)
                directory(other, 1, bob, False)
                allow(b)
                assert not ws.recv(), 'revoked socket remained open'
                http(a, status=403)
                try:
                    flow(a).close()
                    raise AssertionError('revoked socket reconnected')
                except WebSocketBadStatusException as error:
                    assert error.status_code == 403
                directory(other, 2, bob, False)
                assert http(None)['user_id'] == owner
            allow(a, b)
            assert http(a)['user_id'] == alice
            file.unlink()
            http(b, status=403)
            print('HTTP, WS, revocation and Space isolation passed')
            return owner, alice, bob
        finally:
            child.stdin.close()
            try:
                assert child.wait(timeout=45) == 0
            finally:
                if child.poll() is None:
                    child.kill()
                    child.wait()

    run(run())


if __name__ == '__main__':
    if not __debug__:
        raise SystemExit('Assertions required')
    os.environ['NO_PROXY'] = '127.0.0.1,localhost'
    server = Path(sys.argv[1]).resolve()
    command = sys.argv[2:] or [server / 'my-agent-server.exe']
    with tempfile.TemporaryDirectory() as tmp:
        check(server, command, Path(tmp))
