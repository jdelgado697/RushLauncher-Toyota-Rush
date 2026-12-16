(function(root){
'use strict';
function age(now,at,base){return Number.isFinite(now)&&Number.isFinite(at)&&now>=at&&Number.isFinite(base)&&base>=0?now-at+base:Infinity}
function gps(readiness,now,at){
 var r=readiness||{},a=age(now,at,r.gpsAgeMs);
 if(a===Infinity)return {kind:'unknown',short:'GPS —',label:r.gpsSource?r.gpsSource+' · sin posición':'Sin posición'};
 if(r.gps===true&&a<10000)return {kind:'ready',short:'GPS activo',label:(r.gpsSource||'GPS')+' · '+Math.floor(a/1000)+' s'};
 return {kind:'stale',short:'GPS espera',label:(r.gpsSource||'GPS')+' · '+Math.floor(a/1000)+' s · sin guía fiable'};
}
function voicePhase(msg,previous){
 msg=String(msg||'');previous=previous||'idle';
 if(/^Odín (?:desactivado|detenido)|^Odín: micrófono cerrado/i.test(msg))return 'idle';
 if(/^IA protegida: escuchando turno local/i.test(msg))return 'listening';
 if(/^Aislamiento: (?:error|referencia no disponible)|^IA protegida:.*(?:no disponible|rechazad|sin progreso)|^Resultado:.*(?:vencid|cancelad)/i.test(msg))return 'blocked';
 if(/^Odín:.*(?:recuperando|captura sin respuesta)/i.test(msg))return 'recovering';
 if(/^Etapa:.*(?:bloqueada|rechazada|insuficiente|no coincide|no disponible|demasiado corta|faltan tiempos|voz insuficiente)/i.test(msg)||/^Resultado:.*(?:no se aceptó|no se pudo ejecutar|no está disponible|frase no reconocida)/i.test(msg))return 'blocked';
 if(/^Etapa: propietario verificado/i.test(msg))return 'verified';
 if(/^Etapa:.*(?:orden autorizada|instrucción reconocida)/i.test(msg)||/^Comando: /i.test(msg))return 'dispatch';
 if(/^Odín conectando conversación IA/i.test(msg))return 'connecting';
 if(/^Odín respondiendo/i.test(msg))return 'speaking';
 if(/^Odín escuchando/i.test(msg)||/^Etapa: nombre aceptado/i.test(msg))return 'listening';
 if(/^Odín atento/i.test(msg)||/^Odín: micrófono cerrado/i.test(msg)||/^Odín detenido/i.test(msg))return 'idle';
 if(/^Resultado: /i.test(msg)&&['dispatch','verified','listening'].indexOf(previous)>=0)return 'result';
 return previous;
}
function media(now,at,info){return !!(info&&info.source==='local'&&Number.isFinite(now)&&Number.isFinite(at)&&at>0&&now>=at&&now-at<15000)}
var api={age:age,gps:gps,voicePhase:voicePhase,media:media};
if(typeof module!=='undefined'&&module.exports){module.exports=api;return}
var $=function(id){return document.getElementById(id)},panel=$('rushCockpitHealth'),settings=$('settingsPanel'),snapshot=null,received=0,phase='idle',phaseAt=0;
var labels={connecting:'Conectando',starting:'Preparando',waiting:'En espera',recovering:'Recuperando',enrolling:'Registrando',confirming:'Confirmación',navigation:'Guía GPS',idle:'Odín',listening:'Escucha',verified:'Voz verificada',dispatch:'Enviando',speaking:'Responde',blocked:'Revisar',result:'Resultado'};
function setText(el,value){if(el&&el.textContent!==value)el.textContent=value}
function paintPhase(){var mic=$('rushVoiceMic');if(mic){mic.setAttribute('data-phase',phase);setText($('rushOdinBrief'),labels[phase]||'Odín')}}
function tile(id,value,kind){var el=$(id);if(!el)return;el.setAttribute('data-state',kind||'unknown');setText(el.querySelector('strong'),value)}
function paint(){
 var now=performance.now(),r=snapshot&&snapshot.readiness||{},d=snapshot&&snapshot.device||{},fresh=snapshot!==null&&age(now,received,0)<15000;
 var g=fresh?gps(r,now,received):{kind:'unknown',short:'GPS —',label:'Datos sin actualizar'};
 var badge=$('rushGpsBrief');if(badge){badge.setAttribute('data-state',g.kind);setText(badge,g.short)}
 if(phase!=='idle'&&now-phaseAt>22000){phase=fresh&&r.odinEnabled===true&&labels[r.odinPhase]?r.odinPhase:'idle';phaseAt=now;paintPhase()}
 setText($('odinCaptureStatus'),fresh?'Captura: '+(r.odinListening===true?'micrófono activo':'micrófono cerrado')+' · '+(labels[r.odinPhase]||'Sin etapa'):'Captura: sin lectura reciente de Android');
 if(!panel||!settings||settings.hidden||panel.classList.contains('rush-os-filtered'))return;
 setText($('rushHealthFreshness'),fresh?'Datos de Android · hace '+Math.floor((now-received)/1000)+' s':'Sin datos recientes de Android');
 if(!fresh){['healthGps','healthNetwork','healthMap','healthVoice','healthIdentity','healthSpotify','healthRam','healthObd'].forEach(function(id){tile(id,'Sin datos recientes','unknown')});return}
 tile('healthGps',g.label,g.kind);
 tile('healthNetwork',snapshot.network||'Sin lectura',r.internet===true?'ready':'stale');
 tile('healthMap',r.mapReady===true?'Cartografía offline lista':r.mapIncluded===true?'Incluida · preparando':'Sin mapa local confirmado',r.mapReady===true?'ready':'stale');
 tile('healthVoice',r.microphonePermission!==true?'Permiso pendiente':r.odinEnabled!==true?'Desactivado':r.odinListening===true?'Captura activa':((labels[r.odinPhase]||'Habilitado')+' · sin captura'),r.microphonePermission===true&&r.odinListening===true?'ready':r.odinPhase==='blocked'?'stale':'unknown');
 tile('healthIdentity',(r.voiceIdEnabled===true?'Voice ID activo':'Voice ID no activo')+' · '+(r.voiceHiFi===true?'Hi-Fi activo':'Hi-Fi no activo')+' · '+(r.odinIsolationReady===true?'VoxLock listo':'VoxLock no preparado'),r.voiceIdEnabled===true&&r.voiceHiFi===true?'ready':'unknown');
 tile('healthSpotify',r.spotifyLocalEnabled===true?(r.spotifyLocalConnected===true?'Local conectado':'Local · conexión pendiente'):(snapshot.spotify||'Sin sesión'),r.spotifyLocalConnected===true?'ready':'unknown');
 var ramAge=age(now,received,snapshot.deviceAgeMs);
 var ram=Number.isFinite(d.ramAvailableMiB)&&Number.isFinite(d.ramTotalMiB)&&d.ramTotalMiB>0&&ramAge<45000;
 tile('healthRam',ram?d.ramAvailableMiB+' / '+d.ramTotalMiB+' MiB'+(d.lowMemory?' · presión':''):'Sin muestra reciente',ram?(d.lowMemory?'stale':'ready'):'unknown');
 tile('healthObd',snapshot.obd||'Sin lectura',r.ecu===true?'ready':'unknown');
}
api.voice=function(msg){var next=voicePhase(msg,phase);if(next!==phase||/^Odín atento|^Odín escuchando|^IA protegida: escuchando|^Micrófono:|^Etapa: propietario/i.test(msg)){phase=next;phaseAt=performance.now();paintPhase()}};
root.RushCockpitHealth=api;
var old=root.rushCoreHealth;root.rushCoreHealth=function(data){try{if(typeof old==='function')old.apply(this,arguments)}finally{if(data&&typeof data==='object'){snapshot=data;received=performance.now();paint()}}};
var refresh=$('rushHealthRefresh');if(refresh)refresh.onclick=function(){try{if(root.Rush&&root.Rush.refreshCockpitHealth){setText($('rushHealthFreshness'),'Consultando Android…');root.Rush.refreshCockpitHealth()}}catch(e){setText($('rushHealthFreshness'),'Lectura no disponible')}};
setInterval(function(){if(!document.hidden)paint()},2000);
document.addEventListener('visibilitychange',function(){if(!document.hidden)paint()});
})(typeof window!=='undefined'?window:this);
