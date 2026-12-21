#!/usr/bin/env python3
"""Actual Google model-viewer with imported GLB fixture and real-time browser/bridge smoke tests."""
import base64, html, re, shutil, subprocess, tempfile
from pathlib import Path
assets=Path('app/src/main/assets').resolve()
chrome=shutil.which('google-chrome') or shutil.which('google-chrome-stable') or shutil.which('chromium')
assert chrome
raw=base64.b64encode(Path('scripts/fixtures/rush_model_fixture.glb').read_bytes()).decode()
source=re.sub(r'<script\b[^>]*>.*?</script>','',(assets/'index.html').read_text(),flags=re.S)
source=re.sub(r'</body>|</html>','',source)
source=source.replace('<head>',"<head><base href='"+assets.as_uri()+"/'>",1)
source+=f'''<script>
window.fixture=atob("{raw}");window.modelInstalled=false;window.stationary=false;window.pick=0;window.rm=0;window.chunks=0;window.online=[];
window.Rush={{voiceIsStopped:()=>window.stationary,rushModelInfo:()=>window.modelInstalled?fixture.length+":42":"",rushModelChunk:(rev,off)=>{{window.chunks++;return btoa(fixture.slice(off,off+192*1024))}},rushPickModel:()=>window.pick++,rushRemoveModel:()=>window.rm++,rushOpenModernModel:spin=>window.online.push(spin)}};
</script>'''
source+='<script src="rush_model_viewer.js"></script><script src="rush_vehicle_import.js"></script>'
source+=r'''<script>
(async function(){
 const checks=[],el=id=>document.getElementById(id),panel=el('rush3DPanel');
 function check(ok,msg){if(!ok)throw Error(msg);checks.push(msg)}
 function sleep(ms){return new Promise(r=>setTimeout(r,ms))}
 async function waitFor(test,msg,max=10000){for(let i=0;i<max/200;i++){if(test())return;await sleep(200)}throw Error(msg+' · '+JSON.stringify({loaded:viewer()?.loaded,visible:viewer()?.modelIsVisible,chunks,status:el('rush3DStatus').textContent}))}
 function viewer(){return el('rushImportedVehicle')}
 try{
 await sleep(300);
 check(!!customElements.get('model-viewer'),'Google model-viewer registered');
 check(!viewer()&&!el('rushCarArea').classList.contains('has-rush-3d'),'no generic model by default');
 el('rush3DOpen').click();el('rush3DModernOnline').click();check(panel.hidden&&online.length===0,'unknown speed blocks both viewers');
 window.stationary=true;el('rush3DOpen').click();await sleep(300);
 check(!panel.hidden&&!el('rush3DFallback').hidden,'photo fallback visible without model');
 el('rush3DModernOnline').click();check(online.length===0,'stationary stabilization gate');
 await waitFor(()=>!el('rush3DModernOnline').disabled,'online button not enabled');
 el('rush3DModernOnline').click();check(online.length===1&&online[0]===true,'modern online viewer receives rotation preference');
 check(!viewer()&&!el('rush3DFallback').hidden,'online reference preserves local photo');
 el('rush3DImportPanel').click();check(pick===1,'import button calls native bridge');
 window.modelInstalled=true;window.rushModelChanged('Imported fixture');
 await waitFor(()=>viewer()&&viewer().loaded&&el('rush3DFallback').hidden,'GLB did not load',24000);
 check(chunks>1,'imported GLB read in multiple native chunks');check(el('rush3DFallback').hidden,'loaded model replaces fallback');
 check(viewer().getBoundingBoxCenter()!=null,'GLB rendered by actual viewer');
 check(viewer().hasAttribute('auto-rotate'),'stationary rotation enabled');
 el('rush3DRotatePanel').click();await sleep(400);check(!viewer().hasAttribute('auto-rotate'),'rotation toggle works');
 window.stationary=false;await sleep(500);
 check(panel.hidden&&!viewer(),'motion releases real 3D viewer');
 window.stationary=true;el('rush3DOpen').click();await waitFor(()=>viewer()&&viewer().loaded&&el('rush3DFallback').hidden,'reload did not load',16000);
 check(viewer().getBoundingBoxCenter()!=null,'reopened model ready');
 document.documentElement.classList.add('rush-perf-economy');await sleep(400);
 check(!viewer()&&!el('rush3DFallback').hidden,'economy restores photo');
 el('rush3DModernOnline').click();check(online.length===1,'economy blocks online viewer');
 const result=document.createElement('pre');result.id='rush-import-result';result.textContent='PASS '+checks.length+' checks';document.body.appendChild(result);
 }catch(e){const result=document.createElement('pre');result.id='rush-import-result';result.textContent='FAIL '+String(e)+' · '+el('rush3DStatus').textContent;document.body.appendChild(result)}
})();
</script></body></html>'''
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp)/'viewer.html';p.write_text(source)
 runner=Path('scripts/browser_vehicle_import_runner.cjs').resolve()
 r=subprocess.run(['node',str(runner),chrome,p.as_uri()],capture_output=True,text=True,timeout=105)
 result=re.search(r'^(PASS [1-9][0-9]* checks)$',r.stdout,re.M)
 assert r.returncode==0 and result, f'Chrome exit={r.returncode}: {r.stdout[-1500:]} {r.stderr[-1500:]}'
 print('Rush imported GLB: '+result.group(1))
