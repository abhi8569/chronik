#!/usr/bin/env python3
"""Mock OpenAI-compatible endpoint for Chronik integration testing."""
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

SUMMARY = """## Overview
A short mock meeting about shipping the Q1 beta. [00:01]
## Key points
- The team wants to ship the beta on Friday. [00:02]
- Design is ready; engineering needs one more day. [00:04]
## Decisions
- Ship the beta on Friday. [00:02]
## Action items
- [ ] Maya — finish the beta checklist (due: Thursday)
- [ ] Unassigned — send the launch note (due: no due date)
## Open questions
- Do we need a second reviewer? [00:06]
"""

SEGMENTS = [
    {"type": "transcript.text.segment", "id": "seg_001", "start": 0.0, "end": 3.0,
     "text": "Welcome everyone. Let's ship the beta on Friday.", "speaker": "A"},
    {"type": "transcript.text.segment", "id": "seg_002", "start": 3.0, "end": 5.5,
     "text": "Design is ready, but engineering needs one more day.", "speaker": "B"},
    {"type": "transcript.text.segment", "id": "seg_003", "start": 5.5, "end": 7.0,
     "text": "Then Friday works. Maya will finish the checklist.", "speaker": "A"},
    {"type": "transcript.text.segment", "id": "seg_004", "start": 7.0, "end": 9.0,
     "text": "Do we need a second reviewer?", "speaker": "B"},
]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        print("OPENAI_MOCK", fmt % args, flush=True)

    def _send(self, code, payload, content_type="application/json"):
        body = payload.encode() if isinstance(payload, str) else payload
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def _json(self, code, payload):
        self._send(code, json.dumps(payload))

    def _body(self):
        n = int(self.headers.get("Content-Length", "0") or "0")
        return self.rfile.read(n) if n else b""

    def do_GET(self):
        path = urlparse(self.path).path
        if path in ("/v1/models", "/models"):
            self._json(200, {"object": "list", "data": [
                {"id": "gpt-4.1", "object": "model"},
                {"id": "gpt-4o-mini-tts", "object": "model"},
                {"id": "text-embedding-3-large", "object": "model"},
                {"id": "whisper-1", "object": "model"},
                {"id": "gpt-4o-transcribe-diarize", "object": "model"},
                {"id": "gpt-4o-mini-transcribe", "object": "model"},
                {"id": "dall-e-3", "object": "model"},
            ]})
            return
        if path == "/health":
            self._json(200, {"ok": True})
            return
        self._send(404, "not found", "text/plain")

    def do_POST(self):
        path = urlparse(self.path).path
        raw = self._body()
        if path.endswith("/audio/transcriptions"):
            text = raw.decode("latin-1", errors="ignore")
            diarized = "diarized_json" in text
            if diarized:
                self._json(200, {
                    "task": "transcribe", "duration": 9.0,
                    "text": " ".join(s["text"] for s in SEGMENTS),
                    "segments": SEGMENTS,
                })
            else:
                segments = [dict(seg) for seg in SEGMENTS]
                for seg in segments:
                    seg.pop("speaker", None)
                self._json(200, {
                    "task": "transcribe", "duration": 9.0,
                    "language": "english",
                    "text": " ".join(s["text"] for s in SEGMENTS),
                    "segments": segments,
                })
            return

        if path.endswith("/chat/completions") or path.endswith("/messages"):
            try:
                payload = json.loads(raw.decode())
            except Exception:
                payload = {}
            messages = payload.get("messages", [])
            system = " ".join(str(m.get("content", "")) for m in messages if m.get("role") == "system")
            if "label who is speaking" in system.lower():
                self._json(200, {
                    "id": "chatcmpl-label", "object": "chat.completion",
                    "model": payload.get("model", "gpt-4.1"),
                    "choices": [{"index": 0, "finish_reason": "stop", "message": {
                        "role": "assistant",
                        "content": json.dumps({
                            "segments": [
                                {"index": 0, "speaker": "S1"},
                                {"index": 1, "speaker": "S2"},
                                {"index": 2, "speaker": "S1"},
                                {"index": 3, "speaker": "S2"},
                            ],
                            "speaker_count": 2,
                        }),
                    }}],
                })
                return

            self._json(200, {
                "id": "chatcmpl-summary", "object": "chat.completion",
                "model": payload.get("model", "gpt-4.1"),
                "choices": [{"index": 0, "finish_reason": "stop", "message": {
                    "role": "assistant", "content": SUMMARY,
                }}],
            })
            return

        self._send(404, "not found", "text/plain")


if __name__ == "__main__":
    server = ThreadingHTTPServer(("0.0.0.0", 8788), Handler)
    print("Mock OpenAI listening on :8788", flush=True)
    server.serve_forever()
