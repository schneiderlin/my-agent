import base64
import json
import re
import struct
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread

TOOL = 'probe-tool-output-371'
ANSWER = 'Native turn verified 371.'
MEMORY = '''(do
  (mem/transact! [{:memory/id "probe-371" :memory/content "记忆-371"}])
  [(contains? (mem/schema) :memory/content)
   (first (first (mem/q '[:find ?v :where [?e :memory/id "probe-371"] [?e :memory/content ?v]])))])'''

def png(width, height):
    def chunk(kind, data):
        return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
    return (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 2, 0, 0, 0))
            + chunk(b'IDAT', zlib.compress((b'\0' + b'\x11\x77\xaa' * width) * height)) + chunk(b'IEND', b''))


def model_server():
    calls = []
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args): pass

        def do_POST(self):
            body = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
            assert self.path == '/v1/chat/completions', self.path
            assert body['model'] == 'deepseek-v4.1-flash' and body['stream'] is True, body.keys()
            messages = body['messages']
            if 'reject-probe-371' in json.dumps(messages):
                self.send_response(401)
                self.send_header('Content-Type', 'application/json')
                self.end_headers()
                self.wfile.write(b'{"error":{"message":"fixture credential rejected","type":"authentication_error"}}')
                return
            outputs = [m['content'] for m in messages if m['role'] == 'tool']
            if 'continue-371' in json.dumps(messages):
                assert 'Historical image unavailable' in json.dumps(messages)
                deltas, finish = [{'content': 'Continued 371.'}], 'stop'
            elif 'broken-371' in json.dumps(messages):
                assert not outputs, 'bad image reached provider'
                deltas = [{'tool_calls': [{'index': 0, 'id': 'bad', 'type': 'function',
                           'function': {'name': 'view_media', 'arguments': '{"path":"bad.png"}'}}]}]
                finish = 'tool_calls'
            elif outputs:
                images = [base64.b64decode(b) for b in re.findall(r'data:image/png;base64,([a-zA-Z0-9+/=]+)', json.dumps(messages))]
                assert len(images) == 7 and images[0] == png(13, 7), len(images)
                assert [struct.unpack('>II', img[16:24]) for img in images[1:]] == [(12, 2048)] * 5 + [(8192, 8)]
                print('DeepSeek: original, five tiles and scaled image verified', flush=True)
                assert TOOL in json.dumps(outputs), outputs
                assert '[true "记忆-371"]' in outputs, outputs
                assert any(m['role'] == 'assistant' and m.get('reasoning_content') == 'Before tool 371.'
                           for m in messages), 'Missing reasoning replay after tool execution'
                print('reasoning_content replay confirmed', flush=True)
                deltas = [{'reasoning_content': 'Check the tool result.'},
                          {'content': 'Native turn '}, {'content': 'verified 371.'}]
                finish = 'stop'
            else:
                assert any(t['function']['name'] == 'read_file' for t in body['tools']), body['tools']
                deltas = [{'reasoning_content': 'Before tool 371.'},
                          {'tool_calls': [{'index': 0, 'id': 'call_probe', 'type': 'function',
                            'function': {'name': 'read_file', 'arguments': '{"path":"probe.txt"}'}},
                           {'index': 1, 'id': 'call_memory', 'type': 'function',
                            'function': {'name': 'memory', 'arguments': json.dumps({'code': MEMORY})}},
                           *[{'index': i, 'id': 'img' + str(i), 'type': 'function',
                              'function': {'name': 'view_media', 'arguments': json.dumps({'path': path})}}
                             for i, path in enumerate(['small.png', 'tall.png', 'wide.png'], 2)]]}]
                finish = 'tool_calls'
            calls.append(finish)
            self.send_response(200)
            self.send_header('Content-Type', 'text/event-stream')
            self.end_headers()
            for delta, reason in [({'role': 'assistant'}, None), *((d, None) for d in deltas), ({}, finish)]:
                event = {'id': 'probe-chat', 'object': 'chat.completion.chunk', 'created': 1,
                         'model': body['model'], 'choices': [{'index': 0, 'delta': delta, 'finish_reason': reason}]}
                if reason == 'stop':
                    event['usage'] = {'prompt_tokens': 137, 'completion_tokens': 23, 'total_tokens': 160}
                self.wfile.write(('data: ' + json.dumps(event) + '\n\n').encode())
                self.wfile.flush()
            self.wfile.write(b'data: [DONE]\n\n')

    server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
    Thread(target=server.serve_forever, daemon=True).start()
    return server, calls
