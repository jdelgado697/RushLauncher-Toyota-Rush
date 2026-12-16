# Exercise handler with an isolated Flask adapter and simulated upstream; never uses real credentials/network.
import sys, types, os, importlib.util, urllib.error
from pathlib import Path
class Response:
    def __init__(self, body): self.body=body; self.headers={}
class Flask:
    def __init__(self,*a): self.config={}
    def get(self,*a): return lambda f:f
    def post(self,*a): return lambda f:f
req=types.SimpleNamespace(headers={})
sys.modules["flask"]=types.SimpleNamespace(Flask=Flask,request=req,jsonify=lambda **v:Response(v))
spec=importlib.util.spec_from_file_location("session",Path(__file__).resolve().parent.parent/"server/odin_session.py")
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
os.environ["ODIN_ACCESS_TOKEN"]="a"*32;os.environ["OPENAI_API_KEY"]="test-placeholder"
req.headers={"Authorization":"Bearer "+"a"*32}
def err(code,headers):
    def f(*a,**k): raise urllib.error.HTTPError("https://example.invalid",code,"simulated",headers,None)
    return f
for code in (401,403,429,503,500):
    m._recent.clear();m.urllib.request.urlopen=err(code,{"Retry-After":"120"})
    resp,status=m.session();assert status==(code if code!=500 else 502)
    if code==429: assert resp.headers["Retry-After"]=="120"
req.headers={"Authorization":"Bearer café"}
assert m.session()[1]==401
print("Odín session: upstream errors, Retry-After and non-ASCII authorization OK")
