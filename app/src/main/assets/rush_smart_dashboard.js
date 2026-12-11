(function(root){
'use strict';
var actions={map:['Mapa','pin'],route:['Destino','pin'],obdDashboard:['Tablero OBD','locate'],spotify:['Spotify','music'],autokit:['Android Auto','auto']};
function action(v,fallback){return Object.prototype.hasOwnProperty.call(actions,v)?v:fallback}
function slots(a,b){a=action(a,'map');b=action(b,'obdDashboard');if(a===b)b=a==='obdDashboard'?'map':'obdDashboard';return [a,b]}
function widget(v){return ['auto','trip','vehicle','navigation','music'].indexOf(v)>=0?v:'auto'}
function speed(v){return typeof v==='number'&&Number.isFinite(v)&&v>=0&&v<=250?v:null}
function Motion(){this.value=null;this.at=null;this.started=null;this.pending=null;this.moving=false}
Motion.prototype.sample=function(v,now){
 v=speed(v);if(v===null||!Number.isFinite(now)){this.at=null;this.started=null;this.pending=null;this.moving=false;return}
 if(this.at===null||now<this.at||now-this.at>10000){this.started=null;this.pending=null;this.moving=false}
 this.value=v;this.at=now;
 var candidate=v>=5?true:v<=1?false:null;
 if(candidate===null||candidate===this.moving){this.pending=null;this.started=null;return}
 if(candidate!==this.pending){this.pending=candidate;this.started=now;return}
 if(now-this.started>=(candidate?1500:12000)){this.moving=candidate;this.pending=null;this.started=null}
};
Motion.prototype.fresh=function(now){return this.at!==null&&now>=this.at&&now-this.at<=10000};
Motion.prototype.active=function(now){return this.fresh(now)&&this.moving};
function choose(mode,route,moving,music,alert){mode=widget(mode);return mode==='auto'?(alert?'guardian':route?'navigation':moving?'vehicle':music?'music':'trip'):mode}
function guardianFresh(g,now,at){return !!(g&&g.fresh===true&&Array.isArray(g.alerts)&&g.alerts.length&&Number.isFinite(at)&&now>=at&&now-at<=15000)}
function recent(frame,key,now,at,ttl,lo,hi){
 var v=frame&&frame[key];return typeof v==='number'&&Number.isFinite(v)&&v>=lo&&v<=hi&&at!==null&&now>=at&&now-at<=ttl?v:null;
}
if(typeof module!=='undefined'&&module.exports){module.exports={slots:slots,widget:widget,Motion:Motion,choose:choose,recent:recent,guardianFresh:guardianFresh};return}
var $=function(id){return document.getElementById(id)},strip=$('rushSmartWidget'),R=root.Rush;
if(!strip||!$('smartDockA')||!$('smartDockB'))return;
var config={a:'rush_smart_dock_a',b:'rush_smart_dock_b',w:'rush_smart_widget'},motion=new Motion(),frame=null,frameAt=null,positionAt=null,guardian=null,guardianAt=null;
function get(k){try{return localStorage.getItem(k)}catch(e){return null}}
var pair=slots(get(config.a),get(config.b)),mode=widget(get(config.w)),playback=null,playbackAt=null;
root.rushCockpitMusic=function(info){playback=info&&info.hasData===true?{hasData:true,playing:info.playing===true,track:String(info.track||'Reproducción activa').slice(0,100)}:null;playbackAt=performance.now();render()};
var selectA=$('smartDockASelect'),selectB=$('smartDockBSelect'),selectW=$('smartWidgetSelect');
function text(id,v){var el=$(id);if(el&&el.textContent!==v)el.textContent=v}
function stopped(){try{return !!(R&&R.voiceIsStopped&&R.voiceIsStopped())}catch(e){return false}}
function dock(id,v){
 var el=$(id),item=actions[v];
 el.setAttribute('data-action',v);el.setAttribute('aria-label',item[0]);
 el.querySelector('.dock-label').textContent=item[0];
 var use=el.querySelector('use');use.setAttribute('href','#i-'+item[1]);
}
function apply(){
 dock('smartDockA',pair[0]);dock('smartDockB',pair[1]);
 selectA.value=pair[0];selectB.value=pair[1];selectW.value=mode;
 render();
}
function render(){
 if(document.hidden)return;
 var now=performance.now(),map=document.querySelector('.home-map'),route=!!(map&&map.classList.contains('has-active-route'));
 var playing=root.RushCockpit.musicFresh(playback,now,playbackAt),type=choose(mode,route,motion.active(now),playing&&motion.fresh(now)&&motion.value<=1,guardianFresh(guardian,now,guardianAt));
 if(strip.getAttribute('data-smart-widget')!==type){strip.setAttribute('data-smart-widget',type);strip.setAttribute('data-action',type==='navigation'?'map':type==='music'?'spotify':'obdDashboard');strip.setAttribute('aria-label',type==='navigation'?'Abrir mapa':type==='music'?'Abrir Spotify':type==='guardian'?'Ver diagnóstico del vehículo':type==='vehicle'?'Ver datos del vehículo':'Ver consumo y recorrido');}
 if(type==='guardian'){
  text('smartGuardianCount',guardian.alerts.length+' aviso(s)');text('smartGuardianHint','Revisa tablero original');
 }else if(type==='vehicle'){
  var cool=recent(frame,'coolant',now,frameAt,15000,-40,150);
  var fuel=recent(frame,'fuelLevelPct',now,frameAt,65000,0,100);
  if(fuel!==null&&(!Number.isFinite(frame.fuelLevelAgeMs)||frame.fuelLevelAgeMs<0||frame.fuelLevelAgeMs+now-frameAt>65000))fuel=null;
  var volt=recent(frame,'voltage',now,frameAt,30000,0,20);
  if(volt!==null&&(!Number.isFinite(frame.voltageAgeMs)||frame.voltageAgeMs<0||frame.voltageAgeMs+now-frameAt>30000))volt=null;
  text('smartCoolant',cool===null?'—':Math.round(cool)+' °C');text('smartFuel',fuel===null?'—':Math.round(fuel)+' %');text('smartVoltage',volt===null?'—':volt.toFixed(1)+' V');
 }else if(type==='music'){
  text('smartMusicTrack',playing?playback.track:'Sin reproducción reciente');
 }else if(type==='navigation'){
  text('smartRoute',route?'Ruta activa':'Sin ruta');
  text('smartGps',positionAt!==null&&now>=positionAt&&now-positionAt<10000?'GPS reciente':'Sin posición reciente');
 }
 text('smartWidgetStatus','Widget activo: '+({trip:'Viaje',vehicle:'Vehículo',navigation:'Navegación',music:'Música',guardian:'Guardian'}[type])+(mode==='auto'?' · automático':''));
}
function wrap(name,fn){var old=root[name];root[name]=function(){if(typeof old==='function')old.apply(this,arguments);fn.apply(this,arguments)}}
wrap('rushGuardianState',function(s){guardian=s||null;guardianAt=performance.now();render()});
wrap('rushGpsData',function(v){motion.sample(v,performance.now());render()});
wrap('rushGpsFixMeta',function(){positionAt=performance.now();render()});
wrap('rushGpsStatus',function(s){if(/desactivado|sin permiso|no disponible|sin proveedor|requerido/i.test(String(s))){motion.sample(null,performance.now());positionAt=null;}render()});
wrap('rushObdData',function(s){frame=s&&typeof s==='object'?s:null;frameAt=frame?performance.now():null;render()});
wrap('rushObdStatus',function(s){if(/desconectado|no conectado|sin conexión/i.test(String(s))){frame=null;frameAt=null;render()}});
$('smartDashboardSave').onclick=function(){
 if(!stopped()){text('smartDashboardStatus','Estaciona con una lectura reciente de velocidad.');return}
 if(selectA.value===selectB.value){text('smartDashboardStatus','Selecciona dos accesos diferentes.');return}
 var next=slots(selectA.value,selectB.value),nextMode=widget(selectW.value);
 try{
  var old=[get(config.a),get(config.b),get(config.w)],keys=[config.a,config.b,config.w],values=[next[0],next[1],nextMode];
  try{keys.forEach(function(k,i){localStorage.setItem(k,values[i]);if(localStorage.getItem(k)!==values[i])throw Error('write')})}
  catch(e){keys.forEach(function(k,i){try{if(old[i]===null)localStorage.removeItem(k);else localStorage.setItem(k,old[i])}catch(ignored){}});throw e}
  pair=next;mode=nextMode;apply();text('smartDashboardStatus','Configuración guardada.');
 }catch(e){text('smartDashboardStatus','No se confirmó el guardado.');apply()}
};
$('smartDashboardReset').onclick=function(){if(!stopped()){text('smartDashboardStatus','Estaciona con una lectura reciente de velocidad.');return}selectA.value='map';selectB.value='obdDashboard';selectW.value='auto';$('smartDashboardSave').click()};
document.addEventListener('visibilitychange',function(){if(!document.hidden)render()});
if(typeof MutationObserver==='function'){var map=document.querySelector('.home-map');if(map)new MutationObserver(render).observe(map,{attributes:true,attributeFilter:['class']})}
apply();setInterval(render,2000);
})(typeof window!=='undefined'?window:this);
