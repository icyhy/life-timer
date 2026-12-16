"""Synthetic emulator fixture, not a real drawing service. Run explicitly on the host."""
import base64
import hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import re
import uuid


PNG = base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQjqsDAAF3APD80QbqAAAAAElFTkSuQmCC')
INFO = dict(agent='合成测试 Agent', provider='本机固定像素（非真实生图）', cost='0', retention='仅测试进程内存', policy='fixture-v1')


class Drawings:
    def __init__(self):
        self.requests = {}
        self.polls = {}

    def submit(self, payload):
        if (not isinstance(payload, dict) or set(payload) != set('request_id prompt style aspect view policy'.split())
                or not all(isinstance(value, str) for value in payload.values())
                or not 1 <= len(payload['prompt']) <= 3000 or not payload['prompt'].strip()
                or payload['policy'] != INFO['policy'] or payload['view'] not in ('first', 'wide')
                or payload['aspect'] not in ('landscape', 'portrait') or payload['style'] not in ('healing', 'minimal')):
            raise ValueError('invalid request')
        identifier = uuid.UUID(payload['request_id'])
        if str(identifier) != payload['request_id'] or self.requests.setdefault(identifier.hex, payload.copy()) != payload:
            raise ValueError('request identity changed')
        self.polls.setdefault(identifier.hex, 0)
        return dict(id=identifier.hex, status='queued')

    def status(self, identifier):
        self.polls[identifier] += 1
        if self.polls[identifier] == 1:
            return dict(id=identifier, status='running')
        return dict(id=identifier, status='ready', mime='image/png', bytes=len(PNG), sha256=hashlib.sha256(PNG).hexdigest())


class Handler(BaseHTTPRequestHandler):
    store = Drawings()

    def log_message(self, *_):
        pass

    def send(self, status, data, mime='application/json'):
        body = data if isinstance(data, bytes) else json.dumps(data, ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Content-Type', mime)
        self.end_headers()
        self.wfile.write(body)

    def authorized(self):
        if self.headers.get('Authorization') == 'Bearer synthetic-probe-only':
            return True
        self.send(401, {})
        return False

    def do_GET(self):
        if not self.authorized():
            return
        if self.path == '/v1/drawings/info':
            return self.send(200, INFO)
        path = re.fullmatch(r'/v1/drawings/([a-f0-9]{32})(/image)?', self.path)
        if path and path[1] in self.store.polls:
            if not path[2]:
                return self.send(200, self.store.status(path[1]))
            if self.store.polls[path[1]] >= 2:
                return self.send(200, PNG, 'image/png')
        self.send(404, {})

    def do_POST(self):
        if not self.authorized():
            return
        if self.path != '/v1/drawings':
            return self.send(404, {})
        try:
            size = int(self.headers.get('Content-Length', '0'))
            if not 0 < size <= 65536:
                raise ValueError('size')
            result = self.store.submit(json.loads(self.rfile.read(size)))
        except (ValueError, TypeError, KeyError):
            return self.send(400, {})
        self.send(202, result)


if __name__ == '__main__':
    print('Synthetic fixture only: 127.0.0.1:18765. Stop with Ctrl-C.', flush=True)
    with HTTPServer(('127.0.0.1', 18765), Handler) as server:
        server.serve_forever()
