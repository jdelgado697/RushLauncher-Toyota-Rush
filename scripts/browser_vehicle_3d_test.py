#!/usr/bin/env python3
"""Exercise actual WebGL rasterization and production viewer DOM with simulated bridge."""
import base64,html,re,shutil,subprocess,tempfile
from pathlib import Path
assets=Path('app/src/main/assets').resolve()
chrome=shutil.which('google-chrome') or shutil.which('google-chrome-stable') or shutil.which('chromium')
assert chrome,'Chrome required'
encoded=base64.b64encode((assets/'rush_vehicle_3d.glb').read_bytes()).decode()
source=(assets/'index.html').read_text()
source=re.sub(r'<script\b[^>]*>.*?</script>','',source,flags=re.S)
source=re.sub(r'</body>|</html>','',source)
source=source.replace('<head>',"<head><base href='"+assets.as_uri()+"/'>",1)
source+=f'<script>window.stationary=false;window.Rush={{voiceIsStopped:()=>window.stationary,rushVehicle3DModel:()=>"{encoded}"}};</script>'
source+='<script>'+(assets/'rush_vehicle_3d.js').read_text()+'</script>'
source+=r'''<script>
(async function(){
const checks=[],P=RushVehicle3DPolicy,el=id=>document.getElementById(id),panel=el('rush3DPanel'),canvas=el('rushVehicle3DCanvas');
function check(x,msg){if(!x)throw Error(msg);checks.push(msg)}
function sleep(ms){return new Promise(r=>setTimeout(r,ms))}
try{
 const c=document.createElement('canvas');c.width=400;c.height=250;
 const R=new P.Renderer(c,P.decode(Rush.rushVehicle3DModel()));
 const gl=R.gl;
 function pixels(y,l,d){R.draw(y,l,d);const a=new Uint8Array(c.width*c.height*4);gl.readPixels(0,0,c.width,c.height,gl.RGBA,gl.UNSIGNED_BYTE,a);let hash=2166136261,visible=0;for(let i=0;i<a.length;i++){hash=Math.imul(hash^a[i],16777619);if(i%4===3&&a[i])visible++}return [hash,visible]}
 const f=pixels(-.58,{},false),side=pixels(1.1,{},false),lights=pixels(-.58,{head_low:true,head_high:true},false),day=pixels(-.58,{},true);
 check(f[1]>1000,'visible 3D geometry rasterized');check(f[0]!==side[0],'different yaw rasterizes different pixels');check(f[0]!==lights[0],'confirmed shader lights change pixels');check(f[0]!==day[0],'day/night shading changes pixels');check(gl.getError()===gl.NO_ERROR,'WebGL no error');R.dispose();
 el('rush3DOpen').click();check(panel.hidden,'unknown speed denies viewer');
 window.stationary=true;el('rush3DOpen').click();await sleep(350);
 check(!panel.hidden,'stopped opens viewer');check(!canvas.hidden&&canvas.parentNode===el('rush3DStage'),'canvas rendered in dedicated stage');
 check(canvas.width*canvas.height<=220000,'bounded render resolution');
 document.documentElement.classList.add('rush-perf-economy');await sleep(350);check(canvas.hidden&&!el('rush3DFallback').hidden,'economy uses photo fallback');
 document.documentElement.classList.remove('rush-perf-economy');await sleep(350);check(!canvas.hidden,'3D resumes outside economy');
 window.stationary=false;await sleep(350);check(panel.hidden,'movement immediately closes viewer within poll');check(canvas.parentNode===el('rushCarArea'),'canvas returned to card');
 window.stationary=true;el('rush3DOpenObd').click();await sleep(350);check(!panel.hidden,'OBD opens same viewer');
 canvas.dispatchEvent(new Event('webglcontextlost',{cancelable:true}));await sleep(280);check(canvas.hidden&&!el('rush3DFallback').hidden,'context loss uses photo');
 const result=document.createElement('pre');result.id='rush3d-result';result.textContent='PASS '+checks.length+' checks';document.body.appendChild(result);
}catch(e){const result=document.createElement('pre');result.id='rush3d-result';result.textContent='FAIL '+String(e);document.body.appendChild(result)}
})();
</script></body></html>'''
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp)/'viewer.html';p.write_text(source)
 args=[chrome,'--headless','--no-sandbox','--disable-dev-shm-usage','--use-gl=angle','--use-angle=swiftshader','--enable-unsafe-swiftshader','--allow-file-access-from-files','--window-size=800,480','--virtual-time-budget=7000','--dump-dom',p.as_uri()]
 r=subprocess.run(args,capture_output=True,text=True,timeout=60)
 result=re.search(r'<pre id="rush3d-result">(.*?)</pre>',r.stdout,re.S)
 assert r.returncode==0 and result, f'Chrome exit={r.returncode}: {r.stderr[-1000:]}'
 assert re.fullmatch(r'PASS [1-9][0-9]* checks',result.group(1)),html.unescape(result.group(1))
 print('Rush 3D Chrome: '+result.group(1))
