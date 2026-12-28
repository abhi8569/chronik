#!/usr/bin/env python3
"""Tiny Nextcloud Login Flow v2 + WebDAV mock for Earmark integration testing."""
import json
import os
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import quote, unquote, urlparse

ROOT = os.path.expanduser("~/earmark/mock-nextcloud-data")
STATE = {"approved": False, "files": {}, "dirs": set()}
LOCK = threading.Lock()


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        print("MOCK", fmt % args, flush=True)

    def _send(self, code, body=b"", content_type="application/json"):
        if isinstance(body, str):
            body = body.encode()
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("DAV", "1, 2")
        self.end_headers()
        if body:
            self.wfile.write(body)

    def _body(self):
        length = int(self.headers.get("Content-Length", "0") or "0")
        return self.rfile.read(length) if length else b""

    def do_POST(self):
        path = urlparse(self.path).path
        body = self._body()
        if path == "/index.php/login/v2":
            with LOCK:
                STATE["approved"] = False
            base = f"http://{self.headers.get('Host')}"
            self._send(200, json.dumps({
                "poll": {"token": "mock-token", "endpoint": f"{base}/login/v2/poll"},
                "login": f"{base}/login/v2/flow/mock-flow",
            }))
            return
        if path == "/login/v2/poll":
            with LOCK:
                approved = STATE["approved"]
            if not approved:
                self._send(404, json.dumps({"message": "pending"}))
            else:
                base = f"http://{self.headers.get('Host')}"
                self._send(200, json.dumps({
                    "server": base,
                    "loginName": "demo",
                    "appPassword": "demo-app-password",
                }))
            return
        self._send(404, json.dumps({"message": "not found"}))

    def do_GET(self):
        path = unquote(urlparse(self.path).path)
        if path == "/login/v2/flow/mock-flow":
            with LOCK:
                STATE["approved"] = True
            html = "<html><body><h1>Mock Nextcloud</h1><p>Approved. Return to Earmark.</p></body></html>"
            self._send(200, html, "text/html; charset=utf-8")
            return
        prefix = "/remote.php/dav/files/demo/"
        if path.startswith(prefix):
            rel = path[len(prefix):]
            with LOCK:
                data = STATE["files"].get(rel)
            if data is not None:
                self._send(200, data, "application/octet-stream")
            else:
                self._send(404, b"missing", "text/plain")
            return
        if path == "/mock/status":
            with LOCK:
                payload = {
                    "approved": STATE["approved"],
                    "dirs": sorted(STATE["dirs"]),
                    "files": sorted(STATE["files"].keys()),
                }
            self._send(200, json.dumps(payload))
            return
        self._send(404, "not found", "text/plain")

    def do_PROPFIND(self):
        self._body()
        path = unquote(urlparse(self.path).path)
        base = "/remote.php/dav/files/demo/"
        if not path.startswith(base):
            self._send(404, b"missing", "text/plain")
            return
        rel = path[len(base):].strip("/")
        with LOCK:
            dirs = set(STATE["dirs"])
            files = dict(STATE["files"])
        if rel and rel not in dirs:
            self._send(404, b"missing", "text/plain")
            return

        def parent_of(value):
            return "/".join(value.split("/")[:-1])

        children = []
        for directory in sorted(dirs):
            if directory and parent_of(directory) == rel and directory != rel:
                children.append((directory, True, 0))
        for filename, data in sorted(files.items()):
            if parent_of(filename) == rel:
                children.append((filename, False, len(data)))

        def href_for(value, is_dir):
            target = base + (value + "/" if is_dir and value else value)
            return quote(target, safe="/")

        xml = ['<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">']
        xml.append(
            "<d:response><d:href>" + href_for(rel, True) + "</d:href>"
            "<d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop>"
            "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
        )
        for value, is_dir, size in children:
            if is_dir:
                xml.append(
                    "<d:response><d:href>" + href_for(value, True) + "</d:href>"
                    "<d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop>"
                    "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
                )
            else:
                xml.append(
                    "<d:response><d:href>" + href_for(value, False) + "</d:href>"
                    "<d:propstat><d:prop><d:resourcetype/><d:getcontentlength>" + str(size) +
                    "</d:getcontentlength></d:prop>"
                    "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"
                )
        xml.append("</d:multistatus>")
        self._send(207, "".join(xml), "application/xml; charset=utf-8")

    def do_MKCOL(self):
        path = unquote(urlparse(self.path).path)
        prefix = "/remote.php/dav/files/demo/"
        if not path.startswith(prefix):
            self._send(404, b"missing", "text/plain")
            return
        rel = path[len(prefix):].strip("/")
        if not rel:
            self._send(405, b"")
            return
        parts = rel.split("/")
        with LOCK:
            exists = rel in STATE["dirs"]
            for i in range(1, len(parts) + 1):
                STATE["dirs"].add("/".join(parts[:i]))
        self._send(405 if exists else 201, b"")

    def do_PUT(self):
        path = unquote(urlparse(self.path).path)
        prefix = "/remote.php/dav/files/demo/"
        if not path.startswith(prefix):
            self._send(404, b"missing", "text/plain")
            return
        rel = path[len(prefix):].strip("/")
        body = self._body()
        parts = rel.split("/")
        with LOCK:
            for i in range(1, len(parts)):
                STATE["dirs"].add("/".join(parts[:i]))
            STATE["files"][rel] = body
        self._send(201, b"")


if __name__ == "__main__":
    os.makedirs(ROOT, exist_ok=True)
    server = ThreadingHTTPServer(("0.0.0.0", 8787), Handler)
    print("Mock Nextcloud listening on :8787", flush=True)
    server.serve_forever()
