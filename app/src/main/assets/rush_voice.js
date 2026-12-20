(function(){
'use strict';
var $=function(id){return document.getElementById(id)},R=window.Rush;
if(!$('rushVoiceMic'))return;
var toast=$('rushVoiceToast'),settings=$('rushVoiceSettingsStatus'),read=$('rushVoiceRead');
var timer=null,lastFix=null,lastFixMeta=null,guardian=null,guardianAt=0,trip=null,tripAt=0;
try{read.checked=R&&R.odinReadReplies?R.odinReadReplies():localStorage.getItem('rush_voice_read')!=='no'}catch(e){read.checked=true}
read.onchange=function(){try{localStorage.setItem('rush_voice_read',read.checked?'yes':'no');if(R&&R.odinSetReadReplies)R.odinSetReadReplies(read.checked)}catch(e){}};
function status(msg){
 msg=String(msg||'').slice(0,280);
 if(window.RushCockpitHealth)window.RushCockpitHealth.voice(msg);
 if(msg.indexOf('Etapa: ')===0){if($('odinStage'))$('odinStage').textContent=msg;return}
 if(msg.indexOf('Transcripción: ')===0){if($('odinTranscript'))$('odinTranscript').textContent=msg;[['odinHeard','Escuché: pendiente'],['odinCommand','Comando: pendiente'],['odinResult','Resultado: pendiente'],['odinConfidence','Confianza: pendiente'],['odinStage','Etapa: verificando frase']].forEach(function(x){if($(x[0]))$(x[0]).textContent=x[1]});return}
 if(msg.indexOf('IA protegida: ')===0){if($('odinProtectedCloudStatus'))$('odinProtectedCloudStatus').textContent=msg;return}
 if(msg.indexOf('Brain: ')===0){if($('odinBrainStatus'))$('odinBrainStatus').textContent=msg;return}
 if(msg.indexOf('Micrófono filtrado: ')===0){if($('odinFilteredLevel'))$('odinFilteredLevel').textContent=msg;return}
 if(msg.indexOf('Micrófono: ')===0){if($('odinMicLevel'))$('odinMicLevel').textContent=msg;return}
 if(msg.indexOf('Entrada: ')===0){if($('odinAudioInput'))$('odinAudioInput').textContent=msg;return}
 if(msg.indexOf('Audio: ')===0){if($('odinAudioRoute'))$('odinAudioRoute').textContent=msg;return}
 if(msg.indexOf('Aislamiento: ')===0){if($('odinIsolationStatus'))$('odinIsolationStatus').textContent=msg;if(!/VoxLock activo/i.test(msg)&&$('odinFilteredLevel'))$('odinFilteredLevel').textContent='Micrófono filtrado: sin lectura';return}
 if(msg.indexOf('Perfil vocal: ')===0){if($('odinVoiceIdStatus'))$('odinVoiceIdStatus').textContent=msg;syncVoiceId();return}
 if(msg.indexOf('Confianza: ')===0){if($('odinConfidence'))$('odinConfidence').textContent=msg;return}
 if(msg.indexOf('Escuché: ')===0){if($('odinHeard'))$('odinHeard').textContent=msg;return}
 if(msg.indexOf('Comando: ')===0){if($('odinCommand'))$('odinCommand').textContent=msg;return}
 if(msg.indexOf('Resultado: ')===0&&$('odinResult'))$('odinResult').textContent=msg;
 var mic=$('rushVoiceMic');mic.classList.remove('odin-brain-ready','odin-brain-listening','odin-brain-speaking');if(/Odín respondiendo|conversación IA/i.test(msg))mic.classList.add('odin-brain-speaking');else if(/escuchando/i.test(msg))mic.classList.add('odin-brain-listening');else if(/Odín atento/i.test(msg))mic.classList.add('odin-brain-ready');
 settings.textContent=msg;toast.textContent=msg;toast.hidden=false; $('rushVoiceMic').setAttribute('aria-label',msg); $('rushVoiceMic').title=msg; $('rushVoiceMic').style.color=/desactivado|cerrado|no disponible|permiso/i.test(msg)?'':'#36d5a0';
 if(timer)clearTimeout(timer);timer=setTimeout(function(){toast.hidden=true},8500);
}
window.rushVoiceStatus=status;
window.rushVoiceSpotifyResult=function(s){if(!s||!R||!R.voiceSpotifyCurrent||!R.voiceSpotifyCurrent(s.ticket))return;var msg=s&&s.message||'Sin respuesta de Spotify';status('Resultado: '+msg);if(R&&typeof R.voiceReadAsync==='function')R.voiceReadAsync(msg.slice(0,280))};
function wrap(name,fn){var old=window[name];window[name]=function(){if(typeof old==='function')old.apply(this,arguments);fn.apply(this,arguments)}}
wrap('rushPosition',function(lat,lon,acc){if(Number.isFinite(lat)&&Number.isFinite(lon)){lastFix={lat:lat,lon:lon,acc:acc,at:performance.now()};lastFixMeta=null;}});
wrap('rushGpsFixMeta',function(source){if(lastFix)lastFixMeta=String(source)});
wrap('rushGuardianState',function(s){guardian=s;guardianAt=performance.now()});
wrap('rushTripHistoryState',function(s){trip=s;tripAt=performance.now()});
function freshFix(){return lastFix&&performance.now()-lastFix.at<6000&&((lastFixMeta==='GPS'&&Number.isFinite(lastFix.acc)&&lastFix.acc>=0&&lastFix.acc<=80)||lastFixMeta==='iPhone NMEA')}
function stop(){try{return R&&typeof R.voiceIsStopped==='function'&&R.voiceIsStopped()}catch(e){return false}}
function place(kind){try{return JSON.parse(R.voicePlace(kind)||'null')}catch(e){return null}}
function places(){var home=place('home'),work=place('work');$('rushVoicePlaces').textContent='Casa: '+(home?'guardada':'sin configurar')+' · Trabajo: '+(work?'guardado':'sin configurar')}
function respond(msg,token){
 status('Resultado: '+msg);
 var active=window.RushHomeNavigation&&window.RushHomeNavigation.isActive();
 if(token){if(R&&typeof R.voiceReadFor==='function')R.voiceReadFor(token,msg.slice(0,280));}else if(R&&typeof R.voiceRead==='function')R.voiceRead(msg.slice(0,280));
}
function format(n,d,unit){return typeof n==='number'&&Number.isFinite(n)?n.toFixed(d)+' '+unit:'sin lectura'}
window.rushVoiceAction=function(action,token){
 var reply=function(msg){respond(msg,token)};
 if(typeof action==='string'&&action.startsWith('destination:')){
  if(!stop()){status('Estaciona para buscar y confirmar el destino.');return}
  var q=action.slice(12);
  if(window.rushOpenEmbeddedMap)window.rushOpenEmbeddedMap('');
  if(window.RushHomeNavigation&&window.RushHomeNavigation.searchVoice&&window.RushHomeNavigation.searchVoice(q))status('Busca y selecciona el destino correcto: '+q);
  else status('No se pudo abrir la búsqueda de destino.');return;
 }
 switch(action){
 case 'night':case 'day':case 'auto':case 'amoled':
  var theme=action==='amoled'?'amoled':action==='night'?'dark':action==='day'?'light':'auto',b=document.querySelector('[data-theme-choice="'+theme+'"]');
  if(!b){reply('No se encontró el selector de apariencia.');return}b.click();reply('Apariencia '+(action==='amoled'?'AMOLED':action==='night'?'noche':action==='day'?'día':'automática'));return;
 case 'nowplaying':
  var current=window.RushCockpitMedia&&window.RushCockpitMedia.nowPlaying();reply(current||'No hay una canción local confirmada recientemente.');return;
 case 'openmap':
  if(window.rushOpenEmbeddedMap){window.rushOpenEmbeddedMap('');reply('Mapa abierto.');}else reply('Mapa no disponible.');return;
 case 'health':
  if(!guardian||performance.now()-guardianAt>15000||!guardian.fresh){reply('Sin datos OBD recientes. No se puede evaluar el vehículo.');return}
  var alerts=Array.isArray(guardian.alerts)?guardian.alerts:[];
  reply('Refrigerante: '+format(guardian.temperature,0,'grados')+'. Voltaje ELM: '+format(guardian.voltage,1,'voltios')+'. '+(alerts.length?alerts[0]: 'Sin avisos activos en lecturas disponibles.'));return;
 case 'eta':
   reply(window.RushHomeNavigation&&window.RushHomeNavigation.etaMessage?window.RushHomeNavigation.etaMessage():'Sin estimación de llegada disponible.');return;
  case 'range':
  reply(window.RushVehiclePro?window.RushVehiclePro.rangeMessage():'Autonomía sin datos recientes.');return;
 case 'trip':
  if(!trip||performance.now()-tripAt>15000||!trip.active){reply('Sin viaje automático activo.');return}
  var t=trip.active,l=Number(t.liters||0),ok=Number(t.fuelSeconds)>0;
  reply('Viaje: '+format(t.km,1,'kilómetros')+'. '+(ok?'Combustible registrado: '+format(l,2,'litros')+(l>.001?', rendimiento parcial '+format(t.fuelKm/l,1,'kilómetros por litro'):'')+(t.estimated?', incluye estimación':''):'Sin lectura de combustible'));return;
 case 'home':case 'work':
  if(!stop()||!freshFix()){status('Estaciona y espera GPS reciente.');return}
  var saved=place(action);if(!saved){status('Guarda primero la ubicación de '+(action==='home'?'Casa':'Trabajo')+' en Ajustes.');return}
  if(!window.confirm('¿Iniciar ruta hacia '+saved.name+'? Confirma vehículo estacionado.'))return;
  if(!stop()||!freshFix()){status('Velocidad o GPS dejaron de estar disponibles.');return}
  if(window.rushOpenEmbeddedMap)window.rushOpenEmbeddedMap('');
  if(window.RushHomeNavigation)window.RushHomeNavigation.choose(saved.lat,saved.lon,saved.name);
  status('Solicitando ruta a '+saved.name+'.');return;
 case 'fuelstop':
  if(!stop()||!freshFix()){status('Estaciona y espera GPS reciente.');return}
  if(window.rushOpenEmbeddedMap){window.rushOpenEmbeddedMap('estación de servicio');status('Selecciona un resultado de estación de servicio estando estacionado.');}return;
 case 'cancelroute':
  if(stop()&&window.confirm('¿Finalizar la ruta?')&&stop()&&window.RushHomeNavigation){window.RushHomeNavigation.clearRoute();status('Ruta finalizada.');}return;
 case 'help':reply('Te escucho. Puedes decir baja el volumen, abre Spotify, modo noche, modo AMOLED, qué canción está sonando, estado del vehículo o busca destino seguido del lugar.');return;
 default:status('Comando no admitido.');
 }
};
function listen(){if($('odinStage'))$('odinStage').textContent='Etapa: iniciando prueba de micrófono';if($('odinTranscript'))$('odinTranscript').textContent='Transcripción: esperando';if($('odinHeard'))$('odinHeard').textContent='Escuché: esperando frase';if($('odinCommand'))$('odinCommand').textContent='Comando: pendiente';if($('odinResult'))$('odinResult').textContent='Resultado: pendiente';if(!R||typeof R.voiceListen!=='function'){status('El asistente requiere la APK Android.');return}R.voiceListen()}
$('rushVoiceMic').onclick=listen;$('rushVoiceTest').onclick=listen;
$('rushVoiceCancel').onclick=function(){if(R)R.voiceCancel()};
if($('odinConfigure'))$('odinConfigure').onclick=function(){if(R&&R.odinConfigure)R.odinConfigure()};
window.rushOdinContinuity=function(enabled,active){if($('odinBackground'))$('odinBackground').checked=!!enabled;if($('odinContinuityState'))$('odinContinuityState').textContent=active?'Continuidad activa · notificación Odín':enabled?'Continuidad solicitada · permisos o servicio pendientes':'Continuidad desactivada'};
if($('odinBackground')){try{window.rushOdinContinuity(R.odinBackground(),R.odinBackgroundActive())}catch(e){}$('odinBackground').onchange=function(){if(R&&R.odinSetBackground)R.odinSetBackground(this.checked)};}
function syncVoiceId(){try{if($('odinVoiceIdEnabled'))$('odinVoiceIdEnabled').checked=R.odinVoiceIdEnabled();if($('odinEraseVoiceId'))$('odinEraseVoiceId').disabled=!R.odinVoiceIdExists();}catch(e){}}
if($('odinVoiceIdEnabled')){syncVoiceId();try{$('odinVoiceIdStatus').textContent=R.odinVoiceIdExists()?'Perfil vocal registrado':'Perfil vocal sin registrar'}catch(e){}$('odinVoiceIdEnabled').onchange=function(){R.odinSetVoiceId(this.checked)};}
if($('odinPrepareIsolation'))$('odinPrepareIsolation').onclick=function(){R.odinPrepareIsolation()};
if($('odinStopIsolation'))$('odinStopIsolation').onclick=function(){R.odinStopIsolation()};
if($('odinEnrollVoiceId'))$('odinEnrollVoiceId').onclick=function(){R.odinEnrollVoiceId()};
if($('odinEraseVoiceId'))$('odinEraseVoiceId').onclick=function(){R.odinEraseVoiceId()};
if($('odinHiFi')){try{$('odinHiFi').checked=R.odinHiFi()}catch(e){}$('odinHiFi').onchange=function(){R.odinSetHiFi(this.checked)};}
if($('odinMusicPriority')){try{$('odinMusicPriority').checked=R.odinMusicPriority()}catch(e){}$('odinMusicPriority').onchange=function(){if(R&&R.odinSetMusicPriority)R.odinSetMusicPriority(this.checked)};}
window.rushSyncProtectedCloud=function(){try{if($('odinProtectedCloud'))$('odinProtectedCloud').checked=R.odinProtectedCloud()}catch(e){}};window.rushSyncProtectedCloud();
if($('odinProtectedCloud'))$('odinProtectedCloud').onchange=function(){R.odinSetProtectedCloud(this.checked)};
window.rushSyncBrain=function(){try{if($('odinBrainEnabled'))$('odinBrainEnabled').checked=R.odinBrainEnabled()}catch(e){}};window.rushSyncBrain();
if($('odinBrainEnabled'))$('odinBrainEnabled').onchange=function(){R.odinSetBrain(this.checked)};
if($('odinBrainTest'))$('odinBrainTest').onclick=function(){try{$('odinBrainPreview').textContent=R.odinBrainPreview($('odinBrainText').value)}catch(e){$('odinBrainPreview').textContent='No disponible'}};
if($('odinStrictWake')&&$('odinWindowSeconds')){try{$('odinStrictWake').checked=R.odinStrictWake();$('odinWindowSeconds').value=String(R.odinWindowSeconds())}catch(e){}var applyPolicy=function(){if(R&&R.odinSetVoicePolicy)R.odinSetVoicePolicy($('odinStrictWake').checked,Number($('odinWindowSeconds').value))};$('odinStrictWake').onchange=applyPolicy;$('odinWindowSeconds').onchange=applyPolicy;}
if($('odinDuckPercent')){try{$('odinDuckPercent').value=String(R.odinDuckPercent())}catch(e){}$('odinDuckPercent').onchange=function(){if(R&&R.odinSetDuckPercent)R.odinSetDuckPercent(Number(this.value))};}
if($('odinAudioDiagnosis'))$('odinAudioDiagnosis').onclick=function(){if(R&&R.odinAudioDiagnosis)R.odinAudioDiagnosis()};
if($('odinMusicDuck')){try{$('odinMusicDuck').checked=R&&R.odinMusicDuck?R.odinMusicDuck():true}catch(e){$('odinMusicDuck').checked=true}
$('odinMusicDuck').onchange=function(){if(R&&R.odinSetMusicDuck)R.odinSetMusicDuck(this.checked)};}
function save(kind){
 if(!stop()||!freshFix()){status('Necesitas estar estacionado con posición GPS reciente.');return}
 if(!window.confirm('¿Guardar la ubicación actual como '+(kind==='home'?'Casa':'Trabajo')+'?'))return;
 if(!stop()||!freshFix()){status('GPS o velocidad no disponibles.');return}
 R.voiceSavePlace(kind,lastFix.lat,lastFix.lon);setTimeout(places,500);
}
$('rushVoiceSaveHome').onclick=function(){save('home')};$('rushVoiceSaveWork').onclick=function(){save('work')};
places();
})();