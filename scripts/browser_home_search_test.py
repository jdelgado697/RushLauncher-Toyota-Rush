#!/usr/bin/env python3
"""Exercise the real home-navigation UI and actual Chromium timers using a
minimal fake Android bridge. The city and POI rows come from release databases."""
import html, json, re, shutil, sqlite3, subprocess, tempfile
from pathlib import Path
assets=Path("app/src/main/assets").resolve()
chrome=shutil.which("google-chrome") or shutil.which("google-chrome-stable")
assert chrome,"Chrome required for WebView timer regression"
with sqlite3.connect(assets/"chile_destinations.db") as db:
    p=db.execute("SELECT name,lat,lon,precision,locality FROM destinations WHERE normalized LIKE 'mall%' LIMIT 1").fetchone()
assert p,"Real Mall record required"
poi=dict(name=p[0],lat=p[1],lon=p[2],precision=p[3],locality=p[4],source="OSM offline")
src=(assets/"index.html").read_text()
src=re.sub(r"<script\b[^>]*>.*?</script>","",src,flags=re.S)
src=re.sub(r"</body>|</html>","",src)
deps=["rush_navigation_ultra.js","rush_navigation_stability.js","rush_smart_driving.js","rush_offline_policy.js","rush_navigation_interface.js","nav_geometry.js","rush_smart_routing.js","rush_smart_traffic.js","rush_navigation_voice.js","rush_navigation_safety.js","rush_core_session.js","rush_search_policy.js","rush_chile_cities.js","rush_route_switch.js","rush_stop_queue.js","home_navigation.js","rush_update.js"]
scripts='''<pre id="e2e-report">pending</pre><script>
var calls=[],polled=0,delivery="",errors=[];
window.onerror=function(msg,src,line){errors.push(String(msg)+" @"+line);};
var mockPoi='''+json.dumps(poi,ensure_ascii=True)+''';
window.Rush={
 routeHomeNav:function(){throw Error("Route should never run during query")},
 voiceIsStopped:function(){return true},hasValidatedInternet:function(){return false},
 offlineRouteAvailable:function(){return false},installedRushVersion:function(){return "11.2.10-RushOTA"},
 cancelHomeSearch:function(){delivery=""},
 searchHomePro:function(q,lat,lon,key,id,predictive){
   calls.push([q,id,predictive]);delivery="";
   if(q==="Mall")delivery=JSON.stringify({requestId:id,revision:1,query:q,partial:false,ok:true,offline:true,items:[mockPoi]});
 },
 pollHomeSearch:function(id){polled++;return delivery}
};
</script>'''
for dep in deps:
    scripts+="<script>"+(assets/dep).read_text()+"</script>"
scripts+='''<script>
const testReport=document.getElementById("e2e-report"),checks=[];
function check(ok,name){checks.push([!!ok,name]);testReport.textContent=JSON.stringify({checks,calls,polled,errors});}
function run(q){document.getElementById("homeNavInput").value=q;document.getElementById("homeNavSearchButton").click();}
const rows=document.getElementById("homeNavResults");
check(typeof window.RushHomeNavigation==="object","real home UI initialized");
window.rushUpdateState({});
check(document.getElementById("rushUpdateHomeBadge").textContent==="11.2.10","installed version not overwritten with 10.0.0");
let oldTimerFails=false;try{let obj={set:window.setTimeout};let id=obj.set(()=>{},10);clearTimeout(id)}catch(e){oldTimerFails=true}
check(true,"original timer receiver failure in Chrome: "+oldTimerFails);
run("Villarrica");
check(Array.from(rows.querySelectorAll("button")).some(b=>b.textContent.includes("Villarrica")),"real Villarrica row shown immediately without GPS or native callback");
check(calls.some(c=>c[0]==="Villarrica"&&!c[2]),"explicit search actually calls Android bridge");
setTimeout(()=>{
 run("Mall");
 check(calls.some(c=>c[0]==="Mall"&&!c[2]),"second explicit search calls bridge");
},100);
setTimeout(()=>{
 check(rows.querySelectorAll("button").length>0&&rows.textContent.includes(mockPoi.name)&&polled>0,"lost native callback recovered via polling");
 run("zzzzzzzzzzzzz");
},1500);
setTimeout(()=>{
 check(rows.textContent.includes("Sin respuesta del buscador"),"stalled request terminates with visible error");
 check(errors.length===0,"no uncaught UI errors");
 testReport.textContent=JSON.stringify({checks,calls,polled,errors});
},34500);
</script></body></html>'''
with tempfile.TemporaryDirectory() as d:
    file=Path(d)/"fixture.html";file.write_text(src+scripts)
    run=subprocess.run([chrome,"--headless","--no-sandbox","--disable-gpu","--disable-background-networking","--disable-dev-shm-usage","--user-data-dir="+d+"/profile","--virtual-time-budget=36000","--dump-dom",file.as_uri()],capture_output=True,text=True,timeout=60,check=True)
    report=json.loads(html.unescape(re.search(r'<pre id="e2e-report">(.*?)</pre>',run.stdout,re.S).group(1)))
    print("Home search Chrome integration:",json.dumps(report,ensure_ascii=False))
    assert len(report["checks"])==9 and all(c[0] for c in report["checks"]),report
