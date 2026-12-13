(function(root){
'use strict';
var TTL=15000;
var checks=[
 ['network','Internet','navigation','rushCoreHealth'],['gps','GPS','navigation','requestGps'],['ecu','OBD2 / ECU','navigation','requestGps'],['can','Luces y CAN','vehicle','vehicleLightsSettings'],['map','Mapa local Chile','navigation','rushOfflineCoverage'],['router','Rutas offline BRouter','navigation','rushNavRoutingSettings'],['memory','Memoria y temperatura','system','rushOSPerformance'],['storage','Almacenamiento','system','rushOSPerformance'],['voice','Voz de navegación','navigation','rushHumanVoiceImport'],['spotify','Spotify','media','rushStartupCenter'],['ota','Actualización OTA','system','rushUpdateCenter'],['projection','Android Auto','media','rushStartupCenter'],['home','Inicio Android','system','chooseDefaultHome']
];
var manual=['GPS en movimiento y giro fluido','Ruta urbana y carretera: indicaciones y avance','Pérdida de internet: mapa y recálculo local','Voz grabada: idioma, giros y volumen','Spotify: carátulas, controles y arranque','OBD2 y luces CAN: comprobar con tablero original','Ocho diseños: sin elementos superpuestos','Reinicio, recuperación y sesión prolongada','Actualización OTA: conserva configuración'];
function fresh(now,at){return Number.isFinite(now)&&Number.isFinite(at)&&now>=at&&now-at<=TTL}
function classify(s,now,at,extra){
 var r=s&&s.readiness||{},d=s&&s.device||{},live=fresh(now,at),e=extra||{};
 var deviceLive=live&&Number.isFinite(s.deviceAgeMs)&&s.deviceAgeMs>=0&&s.deviceAgeMs+now-at<=45000;
 function row(k,state,detail){return {id:k,state:state,detail:detail}}
 function bool(k,v,yes,no){return !live||typeof v!=='boolean'?row(k,'unknown','Sin lectura reciente'):row(k,v?'ready':'attention',v?yes:no)}
 var result=[
 bool('network',r.internet,(r.wifi===true?'Wi-Fi':'Red')+' · internet validado','Sin internet validado; mapa local si está preparado'),
 bool('gps',r.gps,'Posición reciente · '+String(r.gpsSource||'GPS')+(Number.isFinite(r.gpsAgeMs)?' · '+Math.floor(r.gpsAgeMs/1000)+' s en la muestra':''),'Sin posición reciente'),
 bool('ecu',r.ecu,'Datos ECU recientes','Sin datos ECU recientes'),
 !live||!Number.isInteger(r.canProfiles)?row('can','unknown','Sin lectura reciente'):row('can',r.canRecent===true&&r.canProfiles===5&&e.canVerified===5&&e.canKnown===5?'ready':'attention',r.canProfiles+'/5 guardados · '+(Number.isInteger(e.canVerified)?e.canVerified:'—')+'/5 verificados · '+(Number.isInteger(e.canKnown)?e.canKnown:'—')+'/5 estados confirmados; comprueba el tablero original'),
 bool('map',r.mapReady,'Base cartográfica preparada; cobertura no demostrada',r.mapIncluded===true?'Base incluida; aún no preparada':'Base no disponible'),
 !live||typeof r.routerInstalled!=='boolean'?row('router','unknown','Sin lectura reciente'):row('router','attention',r.routerInstalled?(r.routerMode>0?'Motor habilitado; verifica segmentos con una ruta':'Instalado, motor deshabilitado'):'Motor opcional no instalado'),
 !deviceLive||typeof d.lowMemory!=='boolean'?row('memory','unknown','Sin muestra de memoria'):row('memory',d.lowMemory||d.memoryTrim===true||Number.isFinite(d.ramAvailableMiB)&&d.ramAvailableMiB<384||Number.isFinite(d.thermalStatus)&&d.thermalStatus>=3?'attention':'ready','RAM '+(Number.isFinite(d.ramAvailableMiB)?d.ramAvailableMiB+' MiB libres':'sin lectura')+' · estado térmico '+(Number.isInteger(d.thermalStatus)&&d.thermalStatus>=0?d.thermalStatus:'sin lectura')+'; muestra periódica'),
 !deviceLive||!Number.isFinite(d.storageFreeMiB)?row('storage','unknown','Sin muestra de almacenamiento'):row('storage',d.storageFreeMiB>=256?'ready':'attention',d.storageFreeMiB+' MiB libres; una OTA puede requerir más'),
 typeof e.voice!=='string'?row('voice','unknown','Pulsa actualizar para comprobar paquete'):row('voice','attention',e.voice+'; escucha una prueba'),
 row('spotify','unknown',live&&s.spotify?String(s.spotify)+' · requiere prueba de reproducción':'Sin estado reciente; requiere prueba'),
 !fresh(now,e.otaAt)||!e.ota?row('ota','unknown','Sin estado OTA reciente'):row('ota',e.ota.canInstall?'ready':'attention',e.ota.canInstall?'APK verificada; instala estacionado':String(e.ota.message||'Consulta OTA pendiente')),
 row('projection','unknown','Gestionado por firmware; prueba el enlace físicamente'),
 bool('home',r.defaultHome,'Rush seleccionado como inicio Android','Rush no confirmado como inicio Android')
 ];return result;
}
function manualState(raw){return manual.map(function(_,i){return !!(Array.isArray(raw)&&raw[i]===true)})}
if(typeof module!=='undefined'&&module.exports){module.exports={fresh:fresh,classify:classify,manualState:manualState,checks:checks,manual:manual};return}
var $=function(id){return document.getElementById(id)},R=root.Rush,host=$('ultimateChecks'),panel=$('settingsPanel'),section=$('rushUltimateSetup');if(!host||!section)return;
var state=null,at=null,extra={},key='rush_ultimate_manual_1000',saved=manualState([]),nodes={},lastSignature='';
try{saved=manualState(JSON.parse(localStorage.getItem(key)||'[]'))}catch(e){}
function stopped(){try{return !!(R&&R.voiceIsStopped&&R.voiceIsStopped())}catch(e){return false}}
function text(id,value){var n=$(id);if(n&&n.textContent!==value)n.textContent=value}
function go(c){if(root.RushOS){root.RushOS.select(c[2]);var n=$(c[3]);if(n){var box=n.closest('.set-line')||n;box.scrollIntoView({block:'start',behavior:'auto'})}}}
checks.forEach(function(c){var card=document.createElement('div');card.className='rush-ultimate-check';var title=document.createElement('strong');title.textContent=c[1];var badge=document.createElement('small');var detail=document.createElement('small');var b=document.createElement('button');b.type='button';b.className='actionbtn';b.textContent='Ver módulo';b.onclick=function(){go(c)};card.append(title,badge,detail,b);host.appendChild(card);nodes[c[0]]={badge:badge,detail:detail}});
function render(){if(document.hidden||panel.hidden||section.classList.contains('rush-os-filtered'))return;var lights=root.RushVehicleLights;
 try{extra.canVerified=lights&&lights.verifiedCount?lights.verifiedCount():null;var values=lights&&lights.realStatus?lights.realStatus():null;extra.canKnown=values?Object.keys(values).filter(k=>typeof values[k]==='boolean').length:null}catch(e){extra.canVerified=null;extra.canKnown=null}
 var items=classify(state,performance.now(),at,extra),signature=JSON.stringify(items);if(signature!==lastSignature){lastSignature=signature;items.forEach(function(item){var n=nodes[item.id];n.badge.dataset.state=item.state;n.badge.textContent=item.state==='ready'?'Comprobación disponible':item.state==='attention'?'Revisar / probar':'Sin verificar';n.detail.textContent=item.detail});var count=items.filter(function(x){return x.state==='ready'}).length;text('ultimateSummary',count+' comprobaciones observadas de '+items.length+' módulos. No es certificación de funcionamiento completo.')}}
function refreshVoice(){try{if(R){var h=R.humanVoicePackReady(),w=R.wazeVoicePackReady();extra.voice=h?'Paquete humano presente':w?'Paquete Waze presente':'No hay paquete humano confirmado'}}catch(e){delete extra.voice}}
function refresh(){refreshVoice();try{if(R&&R.refreshCoreHealth)R.refreshCoreHealth()}catch(e){}render()}
function wrap(name,fn){var old=root[name];root[name]=function(){try{if(typeof old==='function')old.apply(this,arguments)}finally{fn.apply(this,arguments)}}}
wrap('rushCoreHealth',function(s){state=s||null;at=performance.now();render()});
wrap('rushUpdateState',function(s){extra.ota=s||null;extra.otaAt=performance.now();render()});
var manualHost=$('ultimateManual'),inputs=[];
function save(next){try{var data=JSON.stringify(next);localStorage.setItem(key,data);if(localStorage.getItem(key)!==data)throw Error('write');saved=next;text('ultimateManualStatus',saved.filter(Boolean).length+'/'+manual.length+' pruebas declaradas por ti.')}catch(e){text('ultimateManualStatus','No se confirmó el guardado.')}inputs.forEach(function(n,i){n.checked=saved[i]})}
manual.forEach(function(label,i){var l=document.createElement('label'),input=document.createElement('input');input.type='checkbox';input.checked=saved[i];var span=document.createElement('span');span.textContent=label;l.append(input,span);manualHost.appendChild(l);inputs.push(input);input.onchange=function(){if(!stopped()){input.checked=saved[i];text('ultimateManualStatus','Estaciona con velocidad reciente antes de confirmar.');return}var next=saved.slice();next[i]=input.checked;save(next)}});
text('ultimateManualStatus',saved.filter(Boolean).length+'/'+manual.length+' pruebas declaradas por ti.');
$('ultimateRefresh').onclick=refresh;
$('ultimateReset').onclick=function(){if(stopped()&&root.confirm('¿Reiniciar solo estas comprobaciones manuales?')&&stopped())save(manualState([]))};
$('ultimateTest').onclick=function(){if(!stopped()){text('ultimateTestStatus','Estaciona con velocidad reciente.');return}var b=$('rushStabilityTest');if(b){b.click();text('ultimateTestStatus','Prueba solicitada. Consulta el resultado en diagnóstico de navegación.');go(['','', 'system','rushNavDiagnostic'])}};
if(typeof MutationObserver==='function'){new MutationObserver(function(){if(!panel.hidden&&!section.classList.contains('rush-os-filtered')){refreshVoice();render()}}).observe(section,{attributes:true,attributeFilter:['class']});new MutationObserver(function(){if(!panel.hidden&&!section.classList.contains('rush-os-filtered')){refreshVoice();render()}}).observe(panel,{attributes:true,attributeFilter:['hidden']})}
document.addEventListener('visibilitychange',function(){if(!document.hidden)render()});setInterval(render,2000);render();
})(typeof window!=='undefined'?window:this);
