import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread

TOOL = 'probe-tool-output-371'
ANSWER = 'Native turn verified 371.'
MEMORY = '''(do
  (mem/transact! [{:memory/id "probe-371" :memory/content "记忆-371"}])
  [(contains? (mem/schema) :memory/content)
   (first (first (mem/q '[:find ?v :where [?e :memory/id "probe-371"] [?e :memory/content ?v]])))])'''

def model_server():
    calls = []
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args): pass

        def do_POST(self):
            body = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
            assert self.path == '/v1/chat/completions', self.path
            assert body['model'] == 'probe-model' and body['stream'] is True, body.keys()
            messages = body['messages']
            if 'reject-probe-371' in json.dumps(messages):
                self.send_response(401)
                self.send_header('Content-Type', 'application/json')
                self.end_headers()
                self.wfile.write(b'{"error":{"message":"fixture credential rejected","type":"authentication_error"}}')
                return
            outputs = [m['content'] for m in messages if m['role'] == 'tool']
            if outputs:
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
                            'function': {'name': 'memory', 'arguments': json.dumps({'code': MEMORY})}}]}]
                finish = 'tool_calls'
            calls.append(finish)
            self.send_response(200)
            self.send_header('Content-Type', 'text/event-stream')
            self.end_headers()
            for delta, reason in [({'role': 'assistant'}, None), *((d, None) for d in deltas), ({}, finish)]:
                event = {'id': 'probe-chat', 'object': 'chat.completion.chunk', 'created': 1,
                         'model': 'probe-model', 'choices': [{'index': 0, 'delta': delta, 'finish_reason': reason}]}
                if reason == 'stop':
                    event['usage'] = {'prompt_tokens': 137, 'completion_tokens': 23, 'total_tokens': 160}
                self.wfile.write(('data: ' + json.dumps(event) + '\n\n').encode())
                self.wfile.flush()
            self.wfile.write(b'data: [DONE]\n\n')

    server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
    Thread(target=server.serve_forever, daemon=True).start()
    return server, calls
