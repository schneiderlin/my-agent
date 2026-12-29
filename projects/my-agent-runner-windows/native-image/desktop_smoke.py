"""Exercise the desktop control pipe, Web handoff and a simulated Runner on loopback."""
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
import base64
import json
import os
from pathlib import Path
import re
import shutil
import sqlite3
import subprocess
import sys
from threading import Timer
import time
import uuid
from zipfile import ZipFile, ZIP_DEFLATED
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from websocket import create_connection
from turn_fixture import ANSWER, TOOL, model_server, png

if not __debug__:
    raise SystemExit('Desktop smoke requires Python assertions')
server, work = (Path(p).resolve() for p in sys.argv[1:3])
data = work / uuid.uuid4().hex
data.mkdir()
command = sys.argv[3:] or [server / 'my-agent-server.exe']
os.environ['NO_PROXY'] = '127.0.0.1,localhost'


def turn(identity, cookie, port):
    origin = identity['server']
    def post(path, body, method='POST'):
        req = Request(origin + path, json.dumps(body).encode(), method=method,
                      headers={'Origin': origin, 'Cookie': cookie, 'Content-Type': 'application/json'})
        try:
            # The tracing JVM initializes the memory store on first session creation.
            with urlopen(req, timeout=210 if path == '/api/sessions' and sys.argv[3:] else 120) as response:
                return json.load(response)
        except HTTPError as error:
            raise RuntimeError(path, error.code, error.read()[:300]) from error

    post('/api/preferences', {'auto_thread_title': False}, 'PATCH')
    pid = post('/api/providers', {'name': 'Fixture', 'protocol': 'openai-chat-completions',
               'base_url': f'http://127.0.0.1:{port}/v1', 'api_key': 'fixture'})['id']
    mid = post('/api/models', {'name': 'Probe', 'provider_id': pid, 'remote_model': 'deepseek-v4.1-flash',
               'reasoning_replay': True,
               'context_window': 512000, 'max_output_tokens': 4000, 'supports_images': True})['id']
    ws = origin.replace('http:', 'ws:')
    with closing(create_connection(ws + '/api/runner/ws', suppress_origin=True, timeout=30,
                 header=['Authorization: Bearer ' + identity['token']])) as runner, ThreadPoolExecutor(1) as pool:
        runner.send(json.dumps({'kind': 'hello', 'protocol': 2, 'name': 'Probe', 'directories': [str(data)]}))
        assert json.loads(runner.recv())['kind'] == 'welcome'
        with closing(create_connection(ws + '/api/flow', origin=origin, cookie=cookie, timeout=10)) as flow:
            flow.send('{:ops [{:op :subscribe :slot 1 :key [:client :session/index {}]}]}')
            assert flow.recv()
        def submit(text):
            session = post('/api/sessions', {'agent_id': 'normal', 'model_id': mid,
                           'runner_id': identity['runner_id'], 'workdir': str(data), 'title': 'Desktop fixture'})
            sid = session['session_id']
            post(f'/api/sessions/{sid}/messages', {'text': text})
            return sid

        def respond(op):
            while True:
                if pending.done():
                    pending.result()
                if time.monotonic() > deadline:
                    raise TimeoutError(op)
                rpc = json.loads(runner.recv())
                if rpc.get('op') != 'ping':
                    break
                runner.send(json.dumps({'kind': 'reply', 'request_id': rpc['request_id'], 'response': {'state': 'ok'}}))
            print('Runner:', rpc.get('op'), flush=True)
            assert rpc['op'] in (op if isinstance(op, tuple) else (op,)), rpc.get('op')
            op = rpc['op']
            reply = {'context': {'state': 'ok', 'skills': []}, 'execute': {'state': 'completed',
                     'result': {'kind': 'succeeded', 'output': TOOL}}, 'ack': {'state': 'delivered'}}[op]
            if op == 'execute':
                call = rpc['request']['call']
                if call['name'] == 'view_media':
                    name = call['args']['path']
                    raw = {'small.png': png(13, 7), 'tall.png': png(12, 9000),
                           'wide.png': png(9216, 9), 'bad.png': png(12, 9000)[:33]}[name]
                    reply['result'] = {'kind': 'succeeded', 'output': name, 'image': {
                        'name': name, 'media_type': 'image/png', 'data_base64': base64.b64encode(raw).decode()}}
                else:
                    assert call['name'] == 'read_file'
            runner.send(json.dumps({'kind': 'reply', 'request_id': rpc['request_id'], 'response': reply}))
            return op

        pending = pool.submit(submit, 'Read probe.txt and report the result.')
        deadline = time.monotonic() + (240 if sys.argv[3:] else 150)
        respond('context')
        # Delivery ACKs are asynchronous and may arrive after the next execute.
        assert sorted(respond(('execute', 'ack')) for _ in range(8)) == ['ack'] * 4 + ['execute'] * 4
        sid = pending.result()
        with closing(sqlite3.connect(data / 'server.sqlite')) as db:
            for _ in range(300):
                rows = db.execute('select round_edn from rounds where session_id=? order by round_id', (sid,)).fetchall()
                if len(rows) == 2 and ANSWER in rows[-1][0]:
                    break
                time.sleep(.05)
            else:
                raise AssertionError('no final answer', (data / 'Logs' / 'desktop-server.log').read_text(encoding='utf8')[:600])
            usage = re.search(r':usage\s+\{([^}]*)\}', rows[-1][0])
            assert usage and re.search(r':input-tokens\s+137\b', usage[1]) and re.search(
                r':output-tokens\s+23\b', usage[1]), 'missing or incorrect persisted token counts'
            results = dict(db.execute('select tool_id, output_edn from tool_results where session_id=?', (sid,)))
            assert TOOL in results['call_probe']
            assert '记忆-371' in results['call_memory']

        pending = pool.submit(submit, 'broken-371')
        deadline = time.monotonic() + 60
        for op in ('context', 'execute', 'ack'):
            respond(op)
        broken = pending.result()
        path = f'/api/sessions/{broken}'
        with closing(sqlite3.connect(data / 'server.sqlite')) as db:
            for _ in range(800):
                row = db.execute('select turn_id, turn_edn from turns where session_id=?', (broken,)).fetchone()
                if row and ':status :paused' in row[1]:
                    break
                time.sleep(.05)
            else:
                raise AssertionError('codec failure did not pause the round')
            assert 'image_processing_failed' in (data / 'Logs' / 'desktop-server.log').read_text(encoding='utf8')
            post(path + '/cancel', {'turn_id': row[0]})
            post(path + '/messages', {'text': 'continue-371'})
            for _ in range(400):
                if any('Continued 371.' in t and ':status :completed' in t for t, in db.execute(
                        'select turn_edn from turns where session_id=?', (broken,))):
                    break
                time.sleep(.05)
            else:
                raise AssertionError('could not continue after failed image')
            assert db.execute('select count(*) from tool_results where session_id=?', (broken,)).fetchone() == (1,)
        print('Codec failure paused, cancelled, continued without replay', flush=True)
        pending = pool.submit(submit, 'reject-probe-371')
        deadline = time.monotonic() + 60
        respond('context')
        failed = pending.result()
        with closing(sqlite3.connect(data / 'server.sqlite')) as db:
            for _ in range(400):
                row = db.execute('select turn_id, turn_edn from turns where session_id=?', (failed,)).fetchone()
                if row and ':status :paused' in row[1]:
                    break
                time.sleep(.05)
            else:
                raise AssertionError('rejected model call did not pause')
        log = (data / 'Logs' / 'desktop-server.log').read_text(encoding='utf8')
        assert any(failed in line and ':round/failed' in line and ':status-code 401' in line
                   for line in log.splitlines()), 'missing Desktop failure diagnostic'
        path = f'/api/sessions/{failed}'
        try:
            post(path, {}, 'DELETE')
            raise AssertionError('paused turn was erased without cancellation')
        except RuntimeError as exc:
            assert exc.args[1] == 409 and b'session_busy' in exc.args[2], exc
        post(path + '/cancel', {'turn_id': row[0]})
        assert post(path, {}, 'DELETE')['deleted']
        print('401 logged; paused delete blocked; cancel then delete passed', flush=True)


def run(first, archive=None):
    start = time.monotonic()
    env = dict(os.environ, USERPROFILE=str(data), TEMP=str(data), TMP=str(data))
    child = subprocess.Popen([*command, data, 'public'], cwd=server, env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    watchdog = Timer(300, child.kill)
    watchdog.start()
    def send(cmd):
        child.stdin.write(cmd + b'\n')
        child.stdin.flush()
        for line in child.stdout:
            if line.startswith(b'desktop:'):
                return json.loads(line[8:])
        raise RuntimeError('desktop pipe closed')
    try:
        if archive:
            identity = send(b'import\n' + json.dumps(str(archive)).encode())
            assert send(b'accept-import')['accepted']
        else:
            identity = send(b'start' if first else b'probe')
        origin = identity['server']
        assert origin.startswith('http://127.0.0.1:')
        req = Request(origin + '/api/desktop/session/complete', json.dumps({'ticket': identity['handoff_ticket']}).encode(),
                      headers={'Origin': origin, 'Content-Type': 'application/json'})
        with urlopen(req, timeout=15) as response:
            cookie = response.headers['Set-Cookie'].split(';')[0]
            assert response.status == 200 and cookie.startswith('desktop-session=')
        print('pipe to session:', round(time.monotonic() - start, 3), flush=True)
        # The HTTP response can arrive before the server's finally releases the request.
        deadline = time.monotonic() + 5
        while send(b'status')['busy']:
            print('Waiting for session request to finish', flush=True)
            if time.monotonic() >= deadline:
                raise AssertionError('Desktop stayed busy after session handoff')
            time.sleep(.05)
        assert send(b'handoff')['handoff_ticket']
        assert not send(b'prepare-update')['busy']
        try:
            with urlopen(origin + '/health', timeout=10):
                raise AssertionError('Desktop accepted traffic during update')
        except HTTPError as error:
            assert error.code == 503
        assert send(b'resume')['ready']
        for path in ('/health', '/', '/js/my-agent-web-rf2/main.js', '/styles/my-agent-stylex.js'):
            with urlopen(Request(origin + path, headers={'Cookie': cookie}), timeout=10) as res:
                assert res.status == 200 and res.read()
        if first:
            with urlopen(Request(origin + '/api/runtime', headers={'Cookie': cookie}), timeout=10) as res:
                runtimes = json.load(res)['runtimes']
                assert runtimes == ['builtin', 'dsh', 'agy'], runtimes
                print('Desktop runtimes:', runtimes, flush=True)
            fixture, calls = model_server()
            try:
                turn(identity, cookie, fixture.server_port)
                assert calls == ['tool_calls', 'stop', 'tool_calls', 'stop']
                print('BAML + Runner + memory schema/write/query passed', flush=True)
            finally:
                fixture.shutdown()
                fixture.server_close()
        return identity['runner_id']
    finally:
        watchdog.cancel()
        child.stdin.close()
        try:
            assert child.wait(timeout=90) == 0
        except subprocess.TimeoutExpired:
            child.kill()
            child.wait()
            raise


try:
    runner = run(True)
    assert runner == run(False)
    print('restart identity and EOF exit passed')
    # Exercise ZIP, SQLite snapshot and account rebinding in both the tracing
    # JVM and the shipped image, which cannot discover new reflection at runtime.
    archive = data / 'test import.mabackup'
    with ZipFile(archive, 'w', compression=ZIP_DEFLATED) as z:
        with z.open('my-agent-v1.rows', 'w') as out:
            def row(values):
                payload = json.dumps(values).encode()
                out.write(len(payload).to_bytes(4, 'big') + payload)
            row(['cloud', 'Test'])
            out.write(bytes(4 * 2))
            row(['cloud', 0, 0, 'classic'])
            out.write(bytes(4 * 12))
    assert runner == run(False, archive)
    with closing(sqlite3.connect(data / 'server.sqlite')) as db:
        assert db.execute('select count(*) from sessions').fetchone() == (0,)
        owner, enter = db.execute('select user_id,enter_to_send from product_preferences').fetchone()
        assert owner != 'cloud' and enter == 0
    # Recreate the state just before acceptance. Recovery must also be traced
    # because the native image needs the Files.copy overload used only here.
    snapshot, = data.glob('before-import-*')
    snapshot.rename(data / 'import-pending')
    assert runner == run(False)
    with closing(sqlite3.connect(data / 'server.sqlite')) as db:
        assert db.execute('select count(*) from sessions').fetchone() == (2,)
        assert db.execute("select count(*) from turns where turn_edn like '%Continued 371.%'").fetchone() == (1,)
    with closing(sqlite3.connect(data / 'models.sqlite')) as db:
        assert db.execute('select count(*) from user_models').fetchone() == (1,)
    print('Desktop import and interrupted import recovery passed')
finally:
    shutil.rmtree(data)
