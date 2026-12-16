"""Odín: servidor mínimo de credenciales efímeras. Ejecutar detrás de HTTPS.
Dependencias: Python 3.10+, Flask, gunicorn. No almacena audio ni transcripciones.
Variables: OPENAI_API_KEY, ODIN_ACCESS_TOKEN (aleatorio y privado).
"""
import os, hmac, json, urllib.request, urllib.error, time, threading
from collections import deque
from flask import Flask, request, jsonify
app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 4096
# Per-process limiter, not a global quota; use one worker or a shared external limiter.
_recent = deque()
_lock = threading.Lock()
def allow_session():
    now = time.monotonic()
    with _lock:
        while _recent and now - _recent[0] >= 60: _recent.popleft()
        if len(_recent) >= 6: return False
        _recent.append(now)
        return True
@app.get("/health")
def health():
    return jsonify(ok=True)
@app.post("/session")
def session():
    expected = os.environ.get("ODIN_ACCESS_TOKEN", "")
    supplied = request.headers.get("Authorization", "")
    if len(expected) < 32 or not hmac.compare_digest(supplied.encode("utf-8"), ("Bearer " + expected).encode("utf-8")):
        return jsonify(error="Unauthorized"), 401
    key = os.environ.get("OPENAI_API_KEY", "")
    if not key:
        return jsonify(error="Server not configured"), 503
    if not allow_session():
        response = jsonify(error="Too many session requests")
        response.headers["Retry-After"] = "60"
        return response, 429
    payload = {"expires_after":{"anchor":"created_at","seconds":60},"session":{"type":"realtime","model":"gpt-realtime"}}
    req = urllib.request.Request("https://api.openai.com/v1/realtime/client_secrets",
        data=json.dumps(payload).encode(), headers={"Authorization":"Bearer "+key,"Content-Type":"application/json"}, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=15) as res:
            result=json.load(res)
        value=result["value"]
        if not isinstance(value,str) or not value: raise ValueError("invalid secret")
        response=jsonify(value=value)
        response.headers["Cache-Control"]="no-store"
        return response
    except urllib.error.HTTPError as exc:
        code=exc.code if exc.code in (401,403,429,503) else 502
        response=jsonify(error="Upstream session unavailable")
        if code==429:
            try: delay=max(1,min(300,int(exc.headers.get("Retry-After","60"))))
            except (ValueError,TypeError,AttributeError): delay=60
            response.headers["Retry-After"]=str(delay)
        return response,code
    except (OSError, ValueError, KeyError, TypeError):
        return jsonify(error="Session unavailable"), 502
