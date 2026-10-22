"""Regenerate protobuf fixtures with the unmodified official lark-oapi==1.7.5 SDK.
Usage: python -m pip install lark-oapi==1.7.5; python scripts/feishu_wire_vectors.py
Never connects to Feishu or uses credentials.
"""
import base64
import importlib.metadata
import json
from pathlib import Path
from lark_oapi.ws.pb.pbbp2_pb2 import Frame

assert importlib.metadata.version("lark-oapi") == "1.7.5"
frames = {}
for name, method, seq, payload, headers in [
    ("ping", 0, 0, None, [("type", "ping")]),
    ("event", 1, 18446744073709551614, b'{"schema":"2.0"}',
     [("type", "event"), ("message_id", "wire-event-1"), ("sum", "1"), ("seq", "0")]),
]:
    frame = Frame(SeqID=seq, LogID=123 if method else 0, service=42, method=method)
    for key, value in headers:
        frame.headers.add(key=key, value=value)
    if payload:
        frame.payload = payload
        frame.payload_type = "application/json"
        frame.LogIDNew = "trace-123"
    frames[name] = base64.b64encode(frame.SerializeToString()).decode()
output = Path(__file__).resolve().parent.parent / "app/src/test/resources/feishu-wire-vectors.json"
output.write_text(json.dumps({"source": "lark-oapi==1.7.5", **frames}, indent=2) + "\n")
print("Official SDK wire vectors written (offline).")
