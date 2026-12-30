(function(){
'use strict';
var $=function(id){return document.getElementById(id)},R=window.Rush;
var panel=$('settingsPanel'),nav=$('rushOSNav');if(!panel||!nav)return;
var sheet=panel.querySelector('.sheet'),overview=$('rushOSOverview'),sections=[],lastCore=0,obdAt=0,obdOk=false,profile=$('osLite'),map3d=$('homeMap3d');
var original3d=true,perf=window.RushPerformance,perfSelect=$('osPerformanceMode');
function perfStatus(){if(perf)text('osPerformanceActive','Perfil activo: '+(perf.effective()==='economy'?'Ahorro gráfico · animación 2D hasta 15 Hz':'Fluido · animación 2D hasta 30 Hz')+(perf.getMode()==='auto'?' · automático':''));}
if(perf&&perfSelect){perfSelect.value=perf.getMode();perfSelect.onchange=function(){perf.setMode(perfSelect.value);perfStatus()};perfStatus()}
function get(k){try{return localStorage.getItem(k)}catch(e){return null}}
function save(k,v){try{localStorage.setItem(k,v)}catch(e){}}
function text(id,v){var e=$(id),s=String(v==null?'Sin lectura':v);if(e&&e.textContent!==s)e.textContent=s}
function category(el){
 var id=el.id,h=el.querySelector('h3'),t=h?h.textContent:'';
 if(id==='rushUltimateSetup'||id==='rushCockpitHealth')return 'setup';
 if(id==='rushSmartDashboardSettings'||id==='rushStyleSettings'||t==='Apariencia')return 'appearance';
 if(id==='rushVehiclePro'||id==='rushGuardian'||id==='vehicleLightsSettings'||id==='rush3DSettings')return 'vehicle';
 if(id==='rushStartupCenter'||id==='rushVoiceSettings')return 'media';
 if(id==='rushConnectSettings'||id==='rushDriveIntelligence'||id==='rushNavRoutingSettings'||/GPS del iPhone|Ubicación y datos|Chile sin internet|Cartografía|Voz de navegación|Vista del mapa|Mapa ligero/.test(t))return 'navigation';
 return 'system';
}
Array.prototype.forEach.call(sheet.children,function(el){
 if(el.classList.contains('set-line'))sections.push({el:el,kind:category(el)});
});
function select(kind){
 if(['overview','vehicle','navigation','media','appearance','system','setup','all'].indexOf(kind)<0)kind='overview';
 overview.classList.toggle('rush-os-filtered',kind!=='overview'&&kind!=='all');
 sections.forEach(function(s){s.el.classList.toggle('rush-os-filtered',kind!=='all'&&kind!==s.kind)});
 Array.prototype.forEach.call(nav.querySelectorAll('[data-os-section]'),function(b){b.setAttribute('aria-pressed',String(b.getAttribute('data-os-section')===kind))});
 sheet.scrollTop=0;
}
Array.prototype.forEach.call(panel.querySelectorAll('[data-os-section]'),function(b){b.addEventListener('click',function(){select(b.getAttribute('data-os-section'))})});
$('osTripOpen').addEventListener('click',function(){panel.hidden=true});
$('osRefresh').onclick=function(){if(R&&typeof R.refreshCoreHealth==='function')R.refreshCoreHealth()};
function wrap(name,fn){var old=window[name];window[name]=function(){if(typeof old==='function')old.apply(this,arguments);fn.apply(this,arguments)}}
function num(v){return typeof v==='number'&&Number.isFinite(v)&&v>=0}
function gib(a,b){return num(a)&&num(b)&&b>0?(a/1024).toFixed(2)+' / '+(b/1024).toFixed(2)+' GiB':'Sin lectura'}
function obd(ready){obdOk=!!ready;obdAt=Date.now();renderHeader()}
function renderHeader(){
 var now=Date.now(),recent=obdOk&&now>=obdAt&&now-obdAt<20000;
 $('headerObd').setAttribute('data-os-obd',recent?'ready':obdAt?'partial':'unknown');
 if(!lastCore||now<lastCore||now-lastCore>15000)$('rushOSStatusButton').setAttribute('data-os-health','unknown');
}
wrap('rushCoreHealth',function(s){
 if(!s)return;lastCore=Date.now();
 text('osNetwork',s.network);text('osGps',s.gps);text('osObd',s.obd);text('osCan',s.can);text('osSpotify',s.spotify);
 var r=s.readiness||{},ready=r.internet===true&&r.gps===true&&r.ecu===true&&r.mapReady===true;
 $('rushOSStatusButton').setAttribute('data-os-health',ready?'ready':'partial');
 text('osFreshness','Última comprobación '+new Date(lastCore).toLocaleTimeString('es-CL')+' · Android Auto gestionado por firmware.');
 var d=s.device||{};if(perf){perf.sampleDevice(d);perfStatus();var budget=perf.systemStatus();text('osSystemBudget',budget.pressure?'Presión detectada · '+budget.reason+(perf.getMode()==='auto'?' · ahorro gráfico':' · perfil manual conservado'):'Sin presión sostenida en las muestras disponibles');}text('osProcessCpu',num(d.processCpuPct)?d.processCpuPct.toFixed(0)+'% de un núcleo':'Sin lectura');text('osProcessHeap',num(d.javaHeapMiB)?d.javaHeapMiB+' MiB':'Sin lectura');text('osThermal',window.RushSystemPerformance.thermalLabel(d.thermalStatus));text('osRasterCache',num(d.rasterCacheMiB)&&num(d.rasterCacheLimitMiB)?d.rasterCacheMiB.toFixed(1)+' / '+d.rasterCacheLimitMiB+' MiB':'Sin lectura');text('osRam',gib(d.ramAvailableMiB,d.ramTotalMiB));text('osStorage',gib(d.storageFreeMiB,d.storageTotalMiB));
 text('osMemoryStatus',typeof d.lowMemory==='boolean'?(d.lowMemory||d.memoryTrim?'Android informa presión de memoria.':'Android no informa presión de memoria.'):'Sin diagnóstico de memoria.');
 renderHeader();
});
wrap('rushGuardianState',function(s){
 if(!s)return;var count=Array.isArray(s.alerts)?s.alerts.length:0;
 text('osGuardian',count?count+' aviso(s) activo(s)':s.fresh?'Sin avisos en datos disponibles':'Sin datos recientes');
});
wrap('rushTripHistoryState',function(s){
 if(!s)return;var m=s.month||{};
 text('osTrip',num(m.km)?m.km.toFixed(1)+' km · '+Number(m.count||0)+' viajes':'Sin historial recibido');
});
wrap('rushUpdateState',function(s){if(s)text('osUpdate',s.canInstall?'APK lista para instalar':s.downloading?'Descargando '+Number(s.progress||0)+'%':s.canDownload?'Actualización disponible':String(s.message||'Sin lectura'))});
function applyLite(on,initial){
 document.documentElement.classList.toggle('rush-os-lite',on);
 if(window.Rush3D){
  if(on){if(!initial){original3d=window.Rush3D.isEnabled();save('rush_os_prev3d',original3d?'yes':'no')}window.Rush3D.setEnabled(false)}
  else if(!initial)window.Rush3D.setEnabled(original3d);
 }
 if(map3d)map3d.disabled=on;
 if(window.RushHomeMap)window.RushHomeMap.refresh();
}
original3d=get('rush_os_prev3d')!=='no';profile.checked=get('rush_os_lite')==='yes';
if(profile.checked)applyLite(true,true);
profile.onchange=function(){save('rush_os_lite',profile.checked?'yes':'no');applyLite(profile.checked,false)};
window.RushOS={select:select,obd:obd};
select('overview');
setInterval(function(){if(document.hidden)return;renderHeader();if(!panel.hidden&&window.RushHomeMap&&window.RushHomeMap.performanceStats){var s=window.RushHomeMap.performanceStats();text('osMapPerformance','Sesión · '+s.visual+' cuadros ligeros / '+s.full+' redibujados · '+s.meanRenderMs.toFixed(1)+' ms JS por redibujado · '+s.reused+' teselas reutilizadas (no FPS).');text('rushUltraStatus','Cadencia objetivo '+s.intervalMs+' ms · '+(s.adaptiveSlow?'carga gráfica sostenida detectada':'sin reducción adaptativa')+' · '+s.parentReady+' teselas locales de respaldo.')}if(lastCore&&Date.now()-lastCore>15000)text('osFreshness','Última comprobación antigua. Pulsa Comprobar servicios.');},5000);
})();
