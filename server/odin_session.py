"""Odín: servidor mínimo de credenciales efímeras. Ejecutar detrás de HTTPS.
Dependencias: Python 3.10+, Flask, gunicorn. No almacena audio ni transcripciones.
Variables: OPENAI_API_KEY, ODIN_ACCESS_TOKEN (aleatorio y privado).
"""
import os, hmac, json, urllib.request, urllib.error
from flask import Flask, request, jsonify
app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 4096
@app.post("/session")
def session():
    expected = os.environ.get("ODIN_ACCESS_TOKEN", "")
    supplied = request.headers.get("Authorization", "")
    if len(expected) < 32 or not hmac.compare_digest(supplied, "Bearer " + expected):
        return jsonify(error="Unauthorized"), 401
    key = os.environ.get("OPENAI_API_KEY", "")
    if not key:
        return jsonify(error="Server not configured"), 503
    payload = {"expires_after":{"anchor":"created_at","seconds":60},"session":{"type":"realtime","model":"gpt-realtime"}}
    req = urllib.request.Request("https://api.openai.com/v1/realtime/client_secrets",
        data=json.dumps(payload).encode(), headers={"Authorization":"Bearer "+key,"Content-Type":"application/json"}, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=15) as res:
            result=json.load(res)
        response=jsonify(value=result["value"])
        response.headers["Cache-Control"]="no-store"
        return response
    except (OSError, ValueError, KeyError):
        return jsonify(error="Session unavailable"), 502
