/* Rush Launcher 4.20.10 — iluminación visual y CAN pasivo rápido.
   Estado real únicamente de señales CAN calibradas. No inferir intermitentes
   por el GPS o por estar doblando. Sin señal, indicar respaldo/diagnóstico.
*/
(function(){
'use strict';
var el=function(id){return document.getElementById(id)};
var car=el('rushCarArea'),status=el('vehicleLightStatus'),detail=el('vehicleLightDetail'),
    badge=el('vehicleLightBadge'),selectType=el('vehicleLightsTarget'),
    steps=el('vehicleLightsLearnStep'),learn=el('vehicleLightsLearn'),
    profileStatus=el('vehicleLightsProfile'),signalSelect=el('vehicleLightsSignals'),
    saveSignal=el('vehicleLightsSaveSignal'),clearSignal=el('vehicleLightsClearSignal'),
    latency=el('vehicleLightsResponse');
if(!car||!status)return;
var MODES={obd:true,night:true,on:true,off:true};
var TYPES={low:'luces bajas',high:'luces altas',left:'direccional izquierda',
           right:'direccional derecha',hazard:'balizas'};
var SIGNALS=['low','high','left','right','hazard'];
var mode='obd',target='low',phase=1,candidates=[],lastMessage='';
var native=!!(window.Rush&&typeof window.Rush.calibrateObdSignal==='function');
var profiles={low:null,high:null,left:null,right:null,hazard:null};
var readings={},lastValidAt={},indicatorHighAt={},gates={},verified={},review={type:null,step:0},lastSample=-1;
var policy=window.RushLightPolicy,verifyKey='rush_can_verified_901';
try{verified=JSON.parse(localStorage.getItem(verifyKey)||'{}')||{}}catch(e){}
SIGNALS.forEach(function(k){gates[k]=new policy.Gate(k==='left'||k==='right'||k==='hazard')});
function clock(){return performance.now()}
function persistVerified(){try{localStorage.setItem(verifyKey,JSON.stringify(verified));return localStorage.getItem(verifyKey)===JSON.stringify(verified)}catch(e){return false}}
function resetSignal(k){gates[k].reset();delete readings[k];delete lastValidAt[k];delete indicatorHighAt[k]}
function resetAll(){SIGNALS.forEach(resetSignal);review={type:null,step:0}}
function usable(k){var sig=policy.signature(profiles[k]);return !!(sig&&verified[k]===sig&&!policy.conflict(k,profiles))}
function stopped(){try{return native&&window.Rush.voiceIsStopped()===true}catch(e){return false}}
function isSettings(){var panel=el('settingsPanel'),section=el('vehicleLightsSettings');return !!(panel&&!panel.hidden&&section&&!section.classList.contains('rush-os-filtered')&&!document.hidden)}
function verificationText(){var node=el('vehicleLightsVerifyStatus');if(!node)return;
 var current=recent(target,2200)?readings[target]:null;
 node.textContent=!profiles[target]?'Sin perfil guardado':policy.conflict(target,profiles)?'Conflicto: mismo bit CAN en varios circuitos. Recalibra los afectados.':(usable(target)?'Perfil verificado':'Perfil pendiente de verificación')+' · lectura filtrada: '+(current===null?'sin confirmar':current?'ON':'OFF');
 var btn=el('vehicleLightsVerify');if(btn)btn.textContent=usable(target)?'Suspender / verificar de nuevo':'Confirmar '+(review.type===target&&review.step%2===1?'ENCENDIDA':'APAGADA')+' ('+(review.type===target?review.step+1:1)+'/4)';
}
var startedAt=0,observedDelay=null,preview='',previewUntil=0;
try{
 var saved=localStorage.getItem('rush_vehicle_light_mode_4209');
 if(localStorage.getItem('rush_vehicle_light_mode_901')&&MODES[saved])mode=saved;
 else {mode='obd';localStorage.setItem('rush_vehicle_light_mode_4209','obd');localStorage.setItem('rush_vehicle_light_mode_901','yes');}
}catch(e){}
function store(key,val){try{localStorage.setItem(key,val)}catch(e){}}
function night(){return document.documentElement.getAttribute('data-theme')==='dark'}
function recent(type,ms){
 return typeof readings[type]==='boolean'&&Number.isFinite(lastValidAt[type])&&clock()>=lastValidAt[type]&&clock()-lastValidAt[type]<ms;
}
function real(type){return usable(type)&&recent(type,2200)?readings[type]:null}
function primary(){
 if(mode==='on')return {on:true,source:'Manual ON',note:'Imagen encendida manualmente'};
 if(mode==='off')return {on:false,source:'Manual OFF',note:'Imagen apagada manualmente'};
 if(mode==='night')return {on:night(),source:'Modo noche',
   note:'No es una lectura real de las luces del vehículo'};
 if(real('low')!==null)return {on:real('low'),source:'OBD CAN',note:'Luces bajas obtenidas de señal CAN calibrada'};
 return {on:false,source:'CAN sin datos',unknown:true,
   note:profiles.low&&!usable('low')?'Perfil pendiente de verificar o en conflicto. Imagen apagada.':profiles.low?'Sin lectura CAN reciente. Comprueba ELM327 y perfil.':
         'Calibración necesaria: registra las cuatro fases de luces bajas.'};
}
function busyPreview(type){return preview===type&&clock()<previewUntil}
function indicatorActive(type){
 if(busyPreview(type)||busyPreview('hazard'))return true;
 if(mode!=='obd')return false;
 // En indicadores intermitentes, mantener el estado visual entre pulsos
 // CAN separados hasta 1.5 s y destellar con CSS. Nunca activar con GPS.
 // Timestamp comes from a real received pulse, never a render tick.
 return real(type)===true;
}
function render(){
 if(preview&&!isSettings()){preview='';previewUntil=0}
 verificationText();
 var chosen=primary(),high=mode!=='off'&&
   (busyPreview('high')||(mode==='obd'&&real('high')===true));
 var h=mode!=='off'&&indicatorActive('hazard');
 var left=mode!=='off'&&(h||indicatorActive('left'));
 var right=mode!=='off'&&(h||indicatorActive('right'));
 var low=chosen.on||busyPreview('low');
 var testing=!!(preview&&clock()<previewUntil),visibleReadings={};SIGNALS.forEach(function(k){if(usable(k))visibleReadings[k]=readings[k]});
 var cockpit=window.RushCockpit.lightState(mode,visibleReadings,lastValidAt,{},clock(),testing);
 var strip=el('rushCockpitLights');if(strip){Array.prototype.forEach.call(strip.querySelectorAll('[data-can-light]'),function(item){var key=item.getAttribute('data-can-light'),state=cockpit.states[key];if(item.getAttribute('data-state')!==state){item.setAttribute('data-state',state);item.setAttribute('aria-label',TYPES[key]+': '+(state==='on'?'encendida':state==='off'?'apagada':'sin lectura'));}});var source=el('rushCockpitLightSource');if(source&&source.textContent!==cockpit.source)source.textContent=cockpit.source;}
 car.classList.toggle('rush-lights-on',!!low);
 car.classList.toggle('rush-lights-high',!!high);
 car.classList.toggle('rush-turn-left-active',!!left);
 car.classList.toggle('rush-turn-right-active',!!right);
 car.classList.toggle('rush-hazard-active',!!h);
 car.setAttribute('data-lights-mode',mode);
 if(car.getAttribute('data-lights-source')!==(testing?'Prueba visual':chosen.source))car.setAttribute('data-lights-source',testing?'Prueba visual':chosen.source);
 status.textContent='Luces: '+(testing?'Prueba visual':chosen.source)+(high?' · ALTAS':'')+
     (h?' · BALIZAS':left?' · IZQUIERDA':right?' · DERECHA':'');
 if(badge)badge.textContent=testing?'PRUEBA VISUAL':h?'⚠ BALIZAS':left&&right?'↔ DIRECCIONALES':
   left?'◀ GIRO':right?'▶ GIRO':high?'✦ ALTAS':low?'✦ BAJAS':chosen.unknown?'Luces ?':'Luces OFF';
 if(detail)detail.textContent=chosen.note+(lastMessage?' · '+lastMessage:'');
 if(latency)latency.textContent=observedDelay===null?
    'CAN adaptativo: ventana de 260 ms; latencia real depende del ELM327':
    'Tiempo observado última transición CAN: '+observedDelay+' ms';
 document.querySelectorAll('[data-vehicle-light-mode]').forEach(function(btn){
  var active=btn.getAttribute('data-vehicle-light-mode')===mode;
  btn.classList.toggle('is-selected',active);
  btn.setAttribute('aria-pressed',String(active));
 });
 document.querySelectorAll('[data-light-preview]').forEach(function(btn){
  var active=busyPreview(btn.getAttribute('data-light-preview'));
  btn.setAttribute('aria-pressed',String(active));
 });
}
function titleFor(type){return TYPES[type]||type}
function syncCalibration(){
 var name=titleFor(target),off=phase===1||phase===3;
 if(steps)steps.textContent=phase<=4?
   phase+'/4 · '+name+' '+(off?'APAGADA':'ENCENDIDA')+
   ' — con el auto detenido, '+(off?'desactívala':'actívala')+
   ' y pulsa Registrar. Para intermitentes, déjalos parpadear durante toda la captura.':
   'Calibración completada: selecciona y verifica una señal CAN';
 if(learn){learn.textContent=phase<=4?'Registrar fase '+phase+'/4':'Repetir calibración';learn.disabled=!native;}
 if(profileStatus)profileStatus.textContent=profiles[target]?
   'Perfil CAN '+name+': '+profiles[target].id+' · byte '+
      profiles[target].byte+' · máscara '+profiles[target].mask+
      (profiles[target].pulse?' (intermitente)':'') :
   'Sin perfil CAN calibrado para '+name;
 if(signalSelect)signalSelect.hidden=!candidates.length;
 if(saveSignal)saveSignal.hidden=!candidates.length;
}
function changeTarget(t){
 if(!TYPES[t])return;
 target=t;phase=1;candidates=[];observedDelay=null;review={type:null,step:0};
 if(signalSelect)signalSelect.innerHTML='';
 if(selectType)selectType.value=t;
 syncCalibration();render();
}
if(selectType)selectType.addEventListener('change',function(){changeTarget(this.value)});
document.querySelectorAll('[data-vehicle-light-mode]').forEach(function(btn){
 btn.addEventListener('click',function(){
  var next=btn.getAttribute('data-vehicle-light-mode');
  if(!MODES[next])return;
  if(!stopped())return;mode=next;preview='';previewUntil=0;store('rush_vehicle_light_mode_4209',next);render();
 });
});
document.querySelectorAll('[data-light-preview]').forEach(function(btn){
 btn.addEventListener('click',function(){
  if(!stopped()||!isSettings())return;
  var t=btn.getAttribute('data-light-preview');
  preview=busyPreview(t)?'':t;
  previewUntil=preview?clock()+8500:0;
  lastMessage=preview?'Simulación de '+titleFor(preview)+' por 8 s; no acciona el vehículo':
     'Prueba visual finalizada';
  render();
 });
});
if(learn)learn.addEventListener('click',function(){
 if(!native){lastMessage='Calibración solo disponible dentro del APK Android';render();return;}
 if(phase>4){phase=1;candidates=[];if(signalSelect)signalSelect.innerHTML='';}
 if(!stopped())return;delete verified[target];persistVerified();resetSignal(target);review={type:null,step:0};
 lastMessage='Capturando '+titleFor(target)+' · fase '+phase+'/4';
 render();
 window.Rush.calibrateObdSignal(target,phase);
});
if(saveSignal)saveSignal.addEventListener('click',function(){
 var idx=signalSelect?Number(signalSelect.value):-1;
 if(!native||!stopped()||idx<0||idx>=candidates.length)return;
 delete verified[target];persistVerified();resetSignal(target);
 var p=candidates[idx];
 window.Rush.selectObdSignal(target,p.id,Number(p.byte),
    Number(p.mask),Number(p.onBit),p.pulse===true);
 lastMessage='Guardando perfil en almacenamiento permanente…';
 render();
});
if(clearSignal)clearSignal.addEventListener('click',function(){
 if(!stopped())return;delete verified[target];persistVerified();resetSignal(target);
 if(native&&typeof window.Rush.clearObdSignal==='function')
  window.Rush.clearObdSignal(target);
 lastMessage='Eliminando perfil guardado…';
 syncCalibration();render();
});
window.rushLightSaveResult=function(type,ok,msg){
 lastMessage=String(msg||'');
 var output=el('vehicleLightsSaveStatus');
 if(output)output.textContent=(ok?'✓ ':'Error: ')+lastMessage;
 if(ok&&type===target&&!profiles[type]){
  readings[type]=null;lastValidAt[type]=0;candidates=[];phase=1;
 }
 syncCalibration();render();
};
window.rushLightCanProfiles=function(saved){
 if(!saved||typeof saved!=='object')return;
 SIGNALS.forEach(function(type){
  var next=saved[type]&&typeof saved[type].id==='string'?saved[type]:null;
  if(policy.signature(next)!==policy.signature(profiles[type])){resetSignal(type);gates[type]=new policy.Gate(!!(next&&next.pulse===true));review={type:null,step:0};}profiles[type]=next;
  if(verified[type]&&verified[type]!==policy.signature(next)){delete verified[type];persistVerified();}
 });
 syncCalibration();render();
};
// Mantener compatibilidad con callback de 4.20.9 para luces bajas.
window.rushLightCanProfile=function(saved){
 // The full profile callback handles invalidation.
 syncCalibration();render();
};
window.rushLightCanEvent=function(event){
 if(!event||typeof event!=='object')return;
 lastMessage=String(event.message||'').slice(0,135);
 var type=event.target||'low',now=clock();
 if(event.kind==='readings'){
  var seq=Number(event.sampleElapsedMs);
  if(!Number.isFinite(seq)||seq<=lastSample)return;
  lastSample=seq;
  SIGNALS.forEach(function(signal){
   var hasValue=event.valid&&event.valid[signal]===true&&event.values&&typeof event.values[signal]==='boolean';
   if(!hasValue)return;
   if(!profiles[signal]||policy.conflict(signal,profiles)){resetSignal(signal);return}
   var filtered=gates[signal].sample(event.values[signal],seq);
   if(filtered===null){delete readings[signal];delete lastValidAt[signal];return}
   readings[signal]=filtered;lastValidAt[signal]=now;
  });
 }else if(event.kind==='phase'){
  if(type===target&&event.step===phase){
   phase++;
   if(phase>4){
    candidates=Array.isArray(event.candidates)?event.candidates:[];
    if(signalSelect){
     signalSelect.innerHTML='';
     candidates.forEach(function(p,i){
      var opt=document.createElement('option');
      opt.value=String(i);
      opt.textContent=(i+1)+'. '+p.id+' · byte '+p.byte+
        ' · bit '+p.mask+(p.pulse?' (pulso)':'');
      signalSelect.appendChild(opt);
     });
    }
   }
   syncCalibration();
  }
 }else if(event.kind==='unavailable'||event.kind==='offline'){
  resetAll();
 }
 render();
};
var verifyButton=el('vehicleLightsVerify');
if(verifyButton)verifyButton.onclick=function(){
 if(!stopped()||!isSettings()||mode!=='obd'||preview){lastMessage='Estaciona y selecciona Auto OBD sin pruebas visuales.';render();return}
 if(!profiles[target]||policy.conflict(target,profiles)){lastMessage='Recalibra este circuito antes de verificar.';render();return}
 if(usable(target)){delete verified[target];persistVerified();resetSignal(target);review={type:target,step:0};render();return}
 if(review.type!==target)review={type:target,step:0};
 var expected=review.step%2===1;
 if(!recent(target,2200)||readings[target]!==expected){lastMessage='Ajusta la luz física a '+(expected?'ON':'OFF')+' y espera lectura estable.';render();return}
 review.step++;
 if(review.step===4){
  verified[target]=policy.signature(profiles[target]);
  if(!persistVerified()){delete verified[target];lastMessage='No se guardó la verificación.'}else lastMessage='Perfil verificado. Comprueba con otras luces y motor.';
  review={type:null,step:0};
 }else lastMessage='Fase confirmada. Cambia físicamente el mando para la siguiente fase.';
 render();
};
window.RushVehicleLights={
 realStatus:function(){var out={};SIGNALS.forEach(function(k){out[k]=real(k)});return out;},
 verifiedCount:function(){return SIGNALS.filter(usable).length;},
 refresh:render,
 onObdDisconnected:function(){
  resetAll();
  lastMessage='OBD desconectado; sin lectura de iluminación real';render();
 },
 getMode:function(){return mode}
};
syncCalibration();render();
if(native&&typeof window.Rush.getObdSignals==='function')window.Rush.getObdSignals();
// La recepción CAN actualiza inmediatamente; este timer solo caduca datos.
// Evitar refrescos DOM innecesarios que reduzcan fluidez del mapa TBox.
setInterval(function(){if(!document.hidden)render()},500);
document.addEventListener('visibilitychange',function(){if(document.hidden){preview='';previewUntil=0;review={type:null,step:0};}else render()});
})();