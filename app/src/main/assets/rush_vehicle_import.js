/* Toyota Rush photo or imported GLB. The modern online viewer is isolated by Android. */
(function(root){
'use strict';
const d=root.document,R=root.Rush;
if(!d||!R||typeof R.rushModelInfo!=='function')return;
const $=id=>d.getElementById(id);
const card=$('rushCarArea'), panel=$('rush3DPanel'), stage=$('rush3DStage'), fallback=$('rush3DFallback'), enabled=$('rush3DEnabled'), rotate=$('rush3DRotate'), note=$('rush3DSettingsStatus'), status=$('rush3DStatus'), turn=$('rush3DRotatePanel');
const controls=[$('rush3DImport'),$('rush3DImportPanel'),$('rush3DRemove')];
const online=$('rush3DModernOnline');
if(!card||!panel||!stage||!fallback||!enabled||!rotate||!note||!status||!turn)return;
const MAX=12*1024*1024, CHUNK=192*1024;
function read(k){try{return root.localStorage.getItem(k)!=='0'}catch(e){return true}}
function save(k,v){try{root.localStorage.setItem(k,v?'1':'0')}catch(e){}}
enabled.checked=read('rush3d-enabled');rotate.checked=read('rush3d-rotate');
let viewer=null, url=null, revision='', failed='', generation=0, start=null, loading=false, loaded=false, timer=0, modelStatus='';
function setText(e,t){if(e&&e.textContent!==t)e.textContent=t}
function stopped(){try{return R.voiceIsStopped()===true}catch(e){return false}}
function info(){try{let v=R.rushModelInfo();return /^\d{2,8}:\d{1,17}$/.test(v)&&Number(v.split(':')[0])<=MAX?v:''}catch(e){return ''}}
function visible(n){return n.getClientRects().length>0&&n.clientWidth>4&&n.clientHeight>4}
function economy(){let c=d.documentElement.classList;return c.contains('rush-os-lite')||c.contains('rush-perf-economy')||(root.RushPerformance&&typeof root.RushPerformance.effective==='function'&&root.RushPerformance.effective()==='economy')}
function reduced(){return root.matchMedia&&root.matchMedia('(prefers-reduced-motion: reduce)').matches}
let enginePromise=null;
function engine(){
 if(root.customElements&&root.customElements.get('model-viewer'))return Promise.resolve(true);
 if(!root.customElements)return Promise.resolve(false);
 if(!enginePromise)enginePromise=new Promise(resolve=>{
  const script=d.createElement('script');script.src='rush_model_viewer.js';
  script.onload=()=>resolve(!!root.customElements.get('model-viewer'));script.onerror=()=>resolve(false);
  d.head.appendChild(script);root.setTimeout(()=>resolve(false),10000);
 });
 return enginePromise;
}
function fallbackActive(){card.classList.remove('has-rush-3d');fallback.hidden=false}
function release(){generation++;loading=false;loaded=false;fallbackActive();if(viewer){viewer.removeAttribute('auto-rotate');viewer.src=null;viewer.remove();viewer=null}if(url){URL.revokeObjectURL(url);url=null}}
function close(){if(!panel.hidden)panel.hidden=true;release();start=null}
function ensure(g){return g===generation&&stopped()&&!d.hidden&&!economy()&&enabled.checked}
async function load(rev,host){
 if(loading||viewer||failed===rev)return;
 const g=++generation; loading=true;
 try{
  if(!await engine())throw Error('Visor no compatible');
  if(!ensure(g))return;
  const M=root.customElements.get('model-viewer');M.modelCacheSize=0;M.minimumRenderScale=.5;
  let total=Number(rev.split(':')[0]),chunks=[];
  for(let off=0;off<total;){
   if(!ensure(g))return;
   const s=root.atob(R.rushModelChunk(rev,off)),n=Math.min(CHUNK,total-off);
   if(s.length!==n)throw Error('Lectura incompleta');
   const b=new Uint8Array(n);for(let i=0;i<n;i++)b[i]=s.charCodeAt(i);
   chunks.push(b);off+=n;
   await new Promise(resolve=>root.setTimeout(resolve,0));
  }
  if(!ensure(g)||info()!==rev)return;
  url=URL.createObjectURL(new Blob(chunks,{type:'model/gltf-binary'}));
  const v=d.createElement('model-viewer');viewer=v;
  v.id='rushImportedVehicle';v.setAttribute('alt','Modelo 3D importado del vehículo');
  v.setAttribute('camera-orbit','-45deg 75deg auto');v.setAttribute('loading','eager');v.setAttribute('reveal','auto');v.setAttribute('environment-image','neutral');
  v.setAttribute('shadow-intensity','.45');v.setAttribute('exposure','1.05');v.setAttribute('interaction-prompt','none');v.setAttribute('disable-zoom','');
  v.setAttribute('rotation-per-second','18deg');v.setAttribute('auto-rotate-delay','0');v.classList.add('rush-model-loading');
  v.addEventListener('load',()=>{if(g===generation&&viewer===v){loaded=true;v.classList.remove('rush-model-loading');wake()}});
  v.addEventListener('error',()=>{if(g===generation){failed=rev;release();wake()}});
  v.addEventListener('webglcontextlost',()=>{if(g===generation){failed=rev;release();wake()}});
  host.appendChild(v);v.src=url;
  root.setTimeout(()=>{if(g===generation&&!loaded){failed=rev;release();wake()}},22000);
 }catch(e){if(g===generation){failed=rev;release();wake()}}
 finally{if(g===generation)loading=false}
}
function wake(){if(timer)root.clearTimeout(timer);timer=root.setTimeout(update,0)}
function update(){
 timer=0;let t=root.performance.now(),ok=stopped(),inPanel=!panel.hidden;
 if(d.hidden){release();start=null;return}
 if(!ok){start=null;if(inPanel){close();inPanel=false}}
 else if(start===null)start=t;
 const stationary=ok&&t-start>=2000;
 let rev=info();
 if(revision!==rev){release();revision=rev;failed=''}
 const host=inPanel?stage:card;
 const allow=stationary&&enabled.checked&&!economy()&&visible(host)&&!!rev&&failed!==rev;
 if(!allow){if(viewer||loading)release()}
 else if(viewer&&viewer.parentNode!==host){host.appendChild(viewer)}
 else if(!viewer&&!loading)load(rev,host);
 // A loaded, visible model is render-ready even if the load event was deferred by WebView.
 if(viewer&&allow&&!loaded&&viewer.loaded===true&&viewer.modelIsVisible===true){loaded=true;viewer.classList.remove('rush-model-loading')}
 if(viewer&&loaded&&allow){
  const spinning=stationary&&rotate.checked&&!reduced();
  viewer.toggleAttribute('auto-rotate',spinning);
  viewer.toggleAttribute('camera-controls',inPanel&&stationary);
  card.classList.toggle('has-rush-3d',!inPanel);
  fallback.hidden=inPanel;
 }else fallbackActive();
 turn.setAttribute('aria-pressed',String(rotate.checked));turn.disabled=!stationary||!enabled.checked||economy();
 if(online)online.disabled=!stationary||!enabled.checked||economy()||typeof R.rushOpenModernModel!=='function';
 controls.forEach((c,i)=>{if(c)c.disabled=!ok||(i===2&&!rev)});
 setText(note,modelStatus||(!rev?'Foto del Toyota Rush · abre el modelo moderno en línea o importa un GLB.':failed===rev?'No se pudo mostrar el GLB. Importa otro modelo.':'Modelo importado · luces del GLB no vinculadas al CAN.'));
 if(inPanel)setText(status,!rev?'Fotografía local · visor moderno disponible con internet.':economy()?'Foto de respaldo · ahorro gráfico':!enabled.checked?'3D desactivado':failed===rev?'No se pudo mostrar el modelo · foto de respaldo':!stationary?'Confirmando vehículo detenido…':!loaded?'Cargando modelo local…':rotate.checked&&!reduced()?'Modelo importado · giro automático':'Modelo importado · arrastra para explorar');
 timer=root.setTimeout(update,230);
}
function open(){if(!stopped()){setText(note,'Estaciona y espera una lectura de velocidad reciente.');const toast=$('rush3DToast');if(toast){toast.textContent=note.textContent;toast.hidden=false;root.clearTimeout(toast._timer);toast._timer=root.setTimeout(()=>{toast.hidden=true},3500)}return}panel.hidden=false;if(failed){failed='';modelStatus=''}wake()}
['rush3DOpen','rush3DOpenObd','rush3DOpenCard'].forEach(id=>{let e=$(id);if(e)e.addEventListener('click',open)});
controls.forEach((e,i)=>{if(e)e.addEventListener('click',()=>{if(!stopped())return;modelStatus='';if(i===2)R.rushRemoveModel();else R.rushPickModel()})});
enabled.addEventListener('change',()=>{save('rush3d-enabled',enabled.checked);wake()});
rotate.addEventListener('change',()=>{save('rush3d-rotate',rotate.checked);wake()});
turn.addEventListener('click',()=>{if(!stopped())return;rotate.checked=!rotate.checked;save('rush3d-rotate',rotate.checked);wake()});
if(online)online.addEventListener('click',()=>{if(panel.hidden||!stopped()||start===null||root.performance.now()-start<2000||!enabled.checked||economy()||typeof R.rushOpenModernModel!=='function')return;R.rushOpenModernModel(rotate.checked&&!reduced())});
root.rushModelChanged=function(message){modelStatus=String(message||'');release();failed='';wake()};
new MutationObserver(wake).observe(panel,{attributes:true,attributeFilter:['hidden']});
d.addEventListener('visibilitychange',()=>{if(d.hidden){if(timer)clearTimeout(timer);timer=0;release();start=null}else{failed='';wake()}});
root.addEventListener('resize',wake);wake();
})(window);
