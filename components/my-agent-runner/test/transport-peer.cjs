// Explicit native transport fixture, not a product Server or Runner mode.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const https = require('node:https');
const { WebSocketServer } = require('ws');
const root = process.argv[2];
let starts = 0, polls = 0, connections = 0, requestCounter = 0;
let original, held, available;
let uploads = 0;
const send = (ws, value) => ws.send(JSON.stringify(value));
const sendFragmented = (ws, value) => {
  const text = JSON.stringify(value);
  const split = Math.floor(text.length / 2);
  ws.send(text.slice(0, split), {fin: false});
  ws.send(text.slice(split), {fin: true});
};
const call1 = {id: 'one', name: 'bash', args: {command: 'printf x >> count; printf actual; sleep 60', wait_ms: 0}};
const large = {id: 'large', name: 'view_media', args: {path: '原图.png'}};
const bytes = Buffer.alloc(256 * 1024, 0xa5);
fs.writeFileSync(root + '/原图.png', bytes);
const server = https.createServer({key: fs.readFileSync(root + '/key.pem'), cert: fs.readFileSync(root + '/cert.pem')}, (req, res) => {
  let text = '';
  req.setEncoding('utf8');
  req.on('data', data => text += data);
  req.on('end', () => {
    const body = JSON.parse(text);
    res.setHeader('content-type', 'application/json');
    if (req.url.startsWith('/api/runner/results/')) {
      assert.equal(req.method, 'PUT');
      assert.equal(req.headers.authorization, 'Bearer test-token-2');
      assert.match(req.headers['content-type'], /^application\/json/);
      assert.equal(Number(req.headers['content-length']), available.size);
      assert.equal(Buffer.byteLength(text), available.size);
      assert.equal(body.kind, 'succeeded');
      assert.equal(body.image.data_base64, bytes.toString('base64'));
      if (++uploads === 1) {
        assert.equal(req.url, '/api/runner/results/first');
        original = body;
        held = res;
      } else {
        assert.equal(uploads, 2);
        assert.equal(req.url, '/api/runner/results/retry');
        assert.deepEqual(body, original);
        res.writeHead(204).end();
      }
    } else if (req.url === '/api/runner/device/start') {
      assert.deepEqual(body, starts === 0 ? {} : {runner_id: 'runner'});
      starts++; polls = 0;
      const origin = `https://localhost:${server.address().port}`;
      res.end(JSON.stringify({device_code: 'device', user_code: 'CODE', verification_uri: origin + '/runner/authorize', verification_uri_complete: origin + '/runner/authorize?user_code=CODE', interval: 1, expires_in: 20}));
    } else {
      assert.equal(req.url, '/api/runner/device/poll');
      assert.deepEqual(body, {device_code: 'device'});
      if (++polls === 1) { res.statusCode = 202; res.end('{"error":"authorization_pending"}'); }
      else res.end(JSON.stringify({runner_id: 'runner', token: 'test-token-' + starts,
        account: {identity_type: 'github', identity_value: 'test'},
        desktop_completion_uri: `https://localhost:${server.address().port}/desktop/session/complete#ticket=handoff`}));
    }
  });
});
const wss = new WebSocketServer({noServer: true});
const frameErrors = {
  'frame-binary': ws => ws.send(Buffer.from([0, 1, 2]), {binary: true}),
  'frame-malformed': ws => ws.send('{"kind":'),
  'frame-oversized': ws => ws.send('x'.repeat(4194305)),
  'frame-merged': ws => ws.send('{"kind":"ping"}{"kind":"ping"}'),
};
server.on('upgrade', (req, socket, head) => {
  assert.equal(req.url, '/api/runner/ws');
  if (req.headers.authorization === 'Bearer unauthorized-test') {
    socket.end('HTTP/1.1 401 Unauthorized\r\nConnection: close\r\nContent-Length: 0\r\n\r\n'); return;
  }
  if (['Bearer upgrade-test', 'Bearer revoked-test'].includes(req.headers.authorization)) {
    wss.handleUpgrade(req, socket, head, ws => {
      ws.on('message', bytes => {
        assert.equal(JSON.parse(bytes.toString()).kind, 'hello', 'no results before welcome');
        send(ws, {kind: 'error', code: req.headers.authorization === 'Bearer upgrade-test' ? 'runner_upgrade_required' : 'runner_revoked'});
      });
    }); return;
  }
  const frameCase = req.headers.authorization?.replace('Bearer ', '');
  if (frameErrors[frameCase]) {
    wss.handleUpgrade(req, socket, head, ws => {
      let injected = false;
      ws.on('message', bytes => {
        const message = JSON.parse(bytes.toString());
        if (!injected) {
          assert.equal(message.kind, 'hello');
          injected = true;
          send(ws, {kind: 'welcome', protocol: 2});
          setTimeout(() => frameErrors[frameCase](ws), 10);
        } else {
          assert.notEqual(message.kind, 'pong', 'invalid inbound data must not be partially accepted');
        }
      });
      ws.on('close', () => fs.writeFileSync(root + '/' + frameCase + '-closed', 'closed'));
    });
    return;
  }
  assert.equal(req.headers.authorization, 'Bearer test-token-2');
  wss.handleUpgrade(req, socket, head, ws => wss.emit('connection', ws));
});
wss.on('connection', ws => {
  const connection = ++connections;
  assert.ok(connection <= 3, 'terminal rejection must not reconnect');
  let welcomed = false;
  const pending = new Map();
  const rpc = (op, key, call, query) => new Promise(resolve => {
    const request_id = String(++requestCounter);
    pending.set(request_id, resolve);
    send(ws, {kind: 'request', request_id, op,
      ...(key ? {execution_key: ['s', 1, 0, key]} : {}),
      ...(call ? {request: {session_id: 's', runner_id: 'runner', turn_id: 'turn', workdir: root, call}} : {}),
      ...(query ? {query} : {})});
  });
  const finish = async (key, call) => {
    let response = await rpc('execute', key, call);
    while (response.state === 'running') {
      await new Promise(resolve => setTimeout(resolve, 15));
      response = await rpc('poll', key);
    }
    assert.equal(response.state, 'completed');
    return response.result;
  };
  const scenario = async () => {
    const ctx = await rpc('context', null, null, {workdir: root, home: '/must-not-use'});
    assert.equal(ctx.agents_md.content, 'local context');
    assert.ok(ctx.skills.some(s => s.name === 'local-test' && s.scope === 'user'));
    const current = await finish('1', call1);
    assert.equal(current.kind, 'succeeded');
    assert.equal(current.shell.status, 'running');
    const upload = upload_id => rpc('upload', 'large', null, {upload_id});
    if (connection < 3) {
      let response = await rpc('execute', 'large', large);
      while (response.state === 'running') response = await rpc('poll', 'large');
      assert.deepEqual(response, {state: 'result-available', size: response.size});
      assert.ok(response.size > 262144);
      available = response;
      if (connection === 1) fs.unlinkSync(root + '/原图.png');
      assert.deepEqual(await rpc('poll', 'large'), available);
      assert.deepEqual(await upload('first'), {state: 'uploading'});
      while (!held) await new Promise(resolve => setTimeout(resolve, 10));
      assert.deepEqual(await upload('other'), {state: 'busy'});
      if (connection === 2) {
        assert.equal(held.destroyed, false);
        held.writeHead(503).end();
        let retry;
        do {
          await new Promise(resolve => setTimeout(resolve, 10));
          retry = await upload('retry');
        } while (retry.state === 'busy');
        assert.deepEqual(retry, {state: 'uploading'});
        while (uploads < 2) await new Promise(resolve => setTimeout(resolve, 10));
      }
      ws.terminate();
      return;
    }
    assert.equal((await upload('legacy')).state, 'rejected');
    assert.deepEqual(await finish('large', large), original);
    const conflict = await rpc('execute', '1', {...call1, args: {command: 'touch forbidden'}});
    assert.equal(conflict.state, 'rejected');
    assert.equal(conflict.error.code, 'execution_key_conflict');
    const skill = ctx.skills.find(s => s.name === 'local-test');
    const resource = await rpc('resources', null, null, {workdir: root, paths: [skill.path]});
    assert.equal(resource.skill_files[0].path, skill.path);
    const image = await finish('2', {id: 'image', name: 'view_media', args: {path: 'image.png'}});
    assert.equal(image.image.data_base64, 'AQID');
    fs.unlinkSync(root + '/image.png');
    assert.deepEqual((await rpc('poll', '2')).result, image);
    const status = await finish('3', {id: 'status', name: 'bash_status', args: {process_id: current.shell.id, wait_ms: 100, offset: 0}});
    assert.equal(status.shell.status, 'running');
    assert.ok(status.output.endsWith('\nactual'));
    assert.equal(status.shell.output, 'actual');
    const killed = await finish('4', {id: 'kill', name: 'bash_kill', args: {process_id: current.shell.id}});
    assert.equal(killed.shell.status, 'killed');
    for (const key of ['large', '1', '2', '3', '4']) {
      assert.equal((await rpc('ack', key)).state, 'delivered');
      assert.equal((await rpc('ack', key)).state, 'delivered');
    }
    fs.writeFileSync(root + '/add-directory', 'go');
  };
  ws.on('message', bytes => {
    const msg = JSON.parse(bytes.toString());
    if (msg.kind === 'hello') {
      assert.equal(msg.protocol, 2); assert.ok(Array.isArray(msg.directories));
      assert.equal(msg['device-name'], 'Test Mac');
      assert.ok(msg.capabilities.includes('http_result_upload'));
      welcomed = true;
      sendFragmented(ws, {kind: 'welcome', protocol: 2, ...(connection < 3 ?
        {capabilities: ['future', 'http_result_upload'], inline_result_max_bytes: 262144} : {})});
      scenario().catch(error => { console.error(error); process.exit(1); });
      return;
    }
    assert.ok(welcomed, 'no messages before welcome');
    assert.ok(['directories', 'reply'].includes(msg.kind), 'no unsolicited tool-result channel');
    if (msg.kind === 'reply') {
      assert.ok(pending.has(msg.request_id), 'reply must pair with a live network request');
      const resolve = pending.get(msg.request_id); pending.delete(msg.request_id); resolve(msg.response);
    }
    if (connection === 3 && msg.kind === 'directories' && msg.directories.includes(root) && !fs.existsSync(root + '/passed')) {
      fs.writeFileSync(root + '/passed', 'passed');
      send(ws, {kind: 'error', code: 'runner_upgrade_required'});
    }
  });
});
server.listen(0, '127.0.0.1', () => fs.writeFileSync(root + '/origin', 'https://localhost:' + server.address().port));
