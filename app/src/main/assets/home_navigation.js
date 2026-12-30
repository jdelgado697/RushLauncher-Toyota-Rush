/* Rush Launcher 4.17 — guiado giro a giro en el Inicio del vehículo.
   Consume el motor de rutas NATIVO existente de Rush (OSRM/Valhalla).
   Servicios comunitarios: requieren internet; nunca simula una ruta o GPS.
   No calcula rutas hasta que el conductor seleccione un destino estando detenido.
 */
(function(){
'use strict';
var $=function(id){return document.getElementById(id)};
var host=document.querySelector('.home-map');
var query=$('homeNavInput'),find=$('homeNavSearchButton'),results=$('homeNavResults');
var guide=$('homeNavGuide'),title=$('homeNavInstruction'),arrow=$('homeNavTurnIcon');
var nextDistance=$('homeNavDistance'),summary=$('homeNavSummary');
var status=$('homeNavStatus'),finish=$('homeNavFinish'),voiceButton=$('homeNavVoice');
if(!host||!query||!find||!results||!guide||!finish||!voiceButton)return;
var nativeApp=!!(window.Rush&&typeof window.Rush.routeHomeNav==='function');
var stability=window.RushNavigationStability,health=new stability.Health();
var destination=null,route=null,routeBusy=false,requestSeq=30,routeRequest=0,pendingDestination=null,previousRouteOrigin=null;
var stopQueue=new window.RushStopQueue.Queue(),queueMode=false,pendingStopId=null,nextStop=$('homeNavNextStop');
var searchPoll=null,searchRevision=0;
var searchSeq=100+Math.floor(Date.now()%1000000000),searchTimer=null,lastSearchAt=0,lastRouteAt=0,lastReroute=0;
var searchPolicy=window.RushSearchPolicy,searchCache=new searchPolicy.Cache(),searchWatch=new searchPolicy.Watchdog(),searchRows=[],passenger=false,searchOpen=false;
var passengerToggle=$('rushPassengerSearch'),passengerStatus=$('rushPassengerSearchStatus'),changeDest=$('homeNavChangeDestination'),closeSearch=$('homeNavCloseSearch');
var fix=null,accuracy=Infinity,speed=NaN,lastBearing=0,lastPositionAt=0,lastBearingAt=0,routeOrigin=null,speedAt=0,progressAt=0,progressSeed=null,requestTimer=null;
var currentStep=0,lastStepDistance=Infinity,offRouteCount=0,voiceStage='';
var driving=window.RushSmartDriving,drivingSignature="";
function drivingDetails(step,d,ok){var detail=driving.details(step,d,speed,ok),box=$('rushDrivingDetail'),row=$('rushDrivingLanes');if(!box||!row)return;var signature=JSON.stringify(detail);if(signature===drivingSignature)return;drivingSignature=signature;box.hidden=!detail.label&&!detail.lanes.length;host.classList.toggle("rush-driving-has-detail",!box.hidden);write($('rushDrivingExit'),detail.label);while(row.firstChild)row.removeChild(row.firstChild);detail.lanes.forEach(function(l){var el=document.createElement("span");el.className=l.valid?"rush-lane-valid":"";el.textContent=l.arrows;el.setAttribute("aria-label",(l.valid?"Carril válido: ":"Otro carril: ")+l.label);row.appendChild(el)});$('rushDrivingLaneSource').hidden=!detail.lanes.length;row.setAttribute("aria-label",detail.lanes.map(l=>(l.valid?"Válido: ":"Otro: ")+l.label).join("; "));}
function clearDriving(){drivingDetails(null,Infinity,false)}
var voiceEnabled=true,heldStatusTimer=null;
var voicePro=window.RushNavigationVoice,voiceGate=new voicePro.Gate(),voiceMode=$('rushNavVoiceMode'),voiceVolume=$('rushNavVoiceVolume'),voiceFrequency=$('rushNavVoiceFrequency'),voiceDuck=$('rushNavVoiceDuck');
var voiceConfig={mode:'human',volume:'100',frequency:'normal',duck:true};
try{if(localStorage.getItem('rush_human_voice_migrated')!=='yes'){localStorage.setItem('rush_nav_voice_mode','human');localStorage.setItem('rush_human_voice_migrated','yes')}voiceConfig.mode=voicePro.choice(localStorage.getItem('rush_nav_voice_mode'),['human','waze','piper','android'],'human');voiceConfig.volume=voicePro.choice(localStorage.getItem('rush_nav_voice_volume'),['50','75','100'],'100');voiceConfig.frequency=voicePro.choice(localStorage.getItem('rush_nav_voice_frequency'),['normal','short'],'normal');voiceConfig.duck=localStorage.getItem('rush_nav_voice_duck')!=='no'}catch(e){}
window.rushHumanVoiceState=function(status,ready){write($('rushHumanVoiceStatus'),status+(ready?' · paquete disponible':' · sin paquete'));};
if($('rushHumanVoiceImport')){$('rushHumanVoiceImport').onclick=function(){if(stopped()&&nativeApp&&window.Rush.importHumanVoicePack)window.Rush.importHumanVoicePack();else write($('rushHumanVoiceStatus'),'Estaciona para importar la voz.')};try{if(nativeApp&&window.Rush.humanVoicePackReady())write($('rushHumanVoiceStatus'),'57 locuciones locales instaladas.')}catch(e){}}
window.rushWazeVoiceState=function(status,ready){write($('rushWazeVoiceStatus'),status+(ready?' · paquete disponible':' · sin paquete'));};
if($('rushWazeVoiceImport')){$('rushWazeVoiceImport').onclick=function(){if(stopped()&&nativeApp&&window.Rush.importWazeVoicePack)window.Rush.importWazeVoicePack($('rushWazeVoiceCatalog').value);else write($('rushWazeVoiceStatus'),'Estaciona para importar.');};try{if(nativeApp&&window.Rush.wazeVoicePackReady())write($('rushWazeVoiceStatus'),'Paquete MP3 instalado.')}catch(e){}}
if($('rushWazeActivate'))$('rushWazeActivate').onclick=function(){if(!stopped()||!nativeApp||!window.Rush.wazeVoicePackReady||!window.Rush.wazeVoicePackReady()){write($('rushWazeVoiceStatus'),'Instala un paquete y estaciona antes de activarlo.');return}if(!window.confirm('¿Escuchaste las seis locuciones esenciales y comprobaste idioma, izquierda, derecha, recto y llegada?'))return;voiceMode.value='waze';voiceMode.onchange();write($('rushWazeVoiceStatus'),'Paquete Waze seleccionado. Sin respaldo sintético.');};
if($('rushWazePreview'))$('rushWazePreview').onclick=function(){if(stopped()&&nativeApp&&window.Rush.previewWazeVoice)window.Rush.previewWazeVoice($('rushWazePreviewClip').value);};
var wazeEarly=$('rushWazeEarly'),wazeEarlyStatus=$('rushWazeEarlyStatus'),wazeEarlyOn=false;
window.rushWazeEarlyState=function(enabled,ready){wazeEarlyOn=!!enabled;if(wazeEarly){wazeEarly.checked=wazeEarlyOn;wazeEarly.disabled=!ready}write(wazeEarlyStatus,enabled?'Avisos 200/400 m activados para este paquete.':ready?'Escucha ambas secuencias antes de activar.':'Faltan clips 200/400 m en el paquete.')};
if(wazeEarly){wazeEarly.disabled=true;wazeEarly.onchange=function(){if(!stopped()||!nativeApp||!window.Rush.setWazeEarly){wazeEarly.checked=wazeEarlyOn;return}if(this.checked&&!window.confirm('¿Escuchaste las dos secuencias? Confirma distancias, idioma y giros correctos.')){wazeEarly.checked=wazeEarlyOn;return}window.Rush.setWazeEarly(this.checked)};if(nativeApp&&window.Rush.refreshWazeEarly)window.Rush.refreshWazeEarly()}
if($('rushWazeEarlyTest'))$('rushWazeEarlyTest').onclick=function(){if(stopped()&&nativeApp&&window.Rush.previewWazeEarly)window.Rush.previewWazeEarly(false)};
if($('rushWazeEarlyTest400'))$('rushWazeEarlyTest400').onclick=function(){if(stopped()&&nativeApp&&window.Rush.previewWazeEarly)window.Rush.previewWazeEarly(true)};
function syncVoiceControls(){if(!voiceMode)return;voiceMode.value=voiceConfig.mode;voiceVolume.value=voiceConfig.volume;voiceFrequency.value=voiceConfig.frequency;voiceDuck.checked=voiceConfig.duck}
function applyVoiceConfig(){if(nativeApp&&window.Rush.configureNavigationVoice)window.Rush.configureNavigationVoice(voiceConfig.mode,Number(voiceConfig.volume),voiceConfig.duck)}
if(voiceMode){syncVoiceControls();[voiceMode,voiceVolume,voiceFrequency,voiceDuck].forEach(function(el){el.onchange=function(){if(!stopped()){syncVoiceControls();return}voiceConfig={mode:voiceMode.value,volume:voiceVolume.value,frequency:voiceFrequency.value,duck:voiceDuck.checked};try{localStorage.setItem('rush_nav_voice_mode',voiceConfig.mode);localStorage.setItem('rush_nav_voice_volume',voiceConfig.volume);localStorage.setItem('rush_nav_voice_frequency',voiceConfig.frequency);localStorage.setItem('rush_nav_voice_duck',voiceConfig.duck?'yes':'no')}catch(e){}applyVoiceConfig()}});applyVoiceConfig()}
var peek=$('homeNavPeek'),guideTimer=null,lastGuideStep=-1,lastGuideStage='';
var compact=$('rushNavCompact')||peek,ui=window.RushNavigationInterface;
var safety=window.RushNavigationSafety,tracker=new safety.Tracker(),safetyRows=[],safetyLast='',safetyRoute=null,safetyRest=false;
var safetyControls=[$('rushSafetySpeed'),$('rushSafetyTolerance'),$('rushSafetyCurve'),$('rushSafetyRest')],safetyKeys=['rush_safety_speed','rush_safety_tolerance','rush_safety_curve','rush_safety_rest'],safetyDefaults=['yes','5','no','120'],safetyAllowed=[['yes','no'],['0','5','10'],['yes','no'],['0','60','90','120']],safetyConfig=safetyDefaults.slice();
function syncSafety(){safetyControls.forEach(function(el,i){if(el){if(el.type==='checkbox')el.checked=safetyConfig[i]==='yes';else el.value=safetyConfig[i]}})}
safetyControls.forEach(function(el,i){try{var v=localStorage.getItem(safetyKeys[i]);if(safetyAllowed[i].includes(v))safetyConfig[i]=v}catch(e){}if(el)el.onchange=function(){if(!stopped()){syncSafety();return}var v=el.type==='checkbox'?(el.checked?'yes':'no'):el.value;if(!safetyAllowed[i].includes(v)){syncSafety();return}try{localStorage.setItem(safetyKeys[i],v);safetyConfig[i]=v}catch(e){}syncSafety()}});syncSafety();
function safetyEvent(code){safetyRows=safety.logEvent(safetyRows,code,Date.now());write($('rushSafetyLog'),safetyRows.slice(-8).map(function(r){return new Date(r.at).toLocaleTimeString('es-CL')+' · '+r.code}).join(' | '))}
if($('rushSafetyClear'))$('rushSafetyClear').onclick=function(){if(stopped()){safetyRows=[];write($('rushSafetyLog'),'Sin incidencias en esta sesión.')}};
function safetyUpdate(prog,validFix){
 var now=Date.now(),fresh=!!(validFix&&Number.isFinite(speed)&&now-speedAt<6000),confidence=fresh&&prog&&prog.matched&&prog.offset<=15&&prog.turn<=35&&accuracy<=25&&Number.isFinite(accuracy)&&speed>=8&&now-lastBearingAt<5000;
 var limit=confidence&&route&&route.provider==='TomTom Traffic'&&now-optionsAt<=1800000?safety.limitAt(route.speedLimits,routeCumulative,prog.actualAlong,Math.max(25,accuracy+10)):null;
 if(safetyRoute!==route){safetyRoute=route;tracker.overSince=null;tracker.over=false;tracker.lastLimit=null}
 var state=tracker.sample(now,speed,fresh,safetyConfig[0]==='yes'?limit:null,Number(safetyConfig[1]));
 var rest=Number(safetyConfig[3]);if(rest>0&&tracker.restDue(rest)){tracker.warned=true;safetyRest=true;safetyEvent('Pausa sugerida')}
 if(!tracker.warned)safetyRest=false;
 var turn=confidence&&route&&safetyConfig[2]==='yes'?safety.curve(route.geometry,routeCumulative,prog.actualAlong,speed,lastStepDistance):null;
 var message=!validFix?'GPS sin actualizar':state.over?'Revisa tu velocidad':safetyRest?'Considera una pausa segura':turn!==null?'Cambio de dirección aprox. '+turn+' m':'';
 var code=!validFix?'GPS sin actualizar':state.over?'Exceso sobre límite cartográfico':turn!==null?'Cambio de dirección próximo':'';if(code&&code!==safetyLast)safetyEvent(code);safetyLast=code;
 var badge=$('rushNavSafety');if(badge){badge.hidden=!route;badge.classList.toggle('rush-speed-over',state.over);write($('rushNavLimit'),safetyConfig[0]==='yes'?(limit===null?'Límite —':'Límite '+limit+' km/h'):'Avisos Rush');write($('rushNavSafetyMessage'),message)}
 write($('rushSafetyTrip'),'Sesión con ruta · '+(state.distance/1000).toFixed(1)+' km estimados por velocidad · '+Math.floor(state.moving/60)+' min de movimiento observado');
}
function hud(eta,state,online,local){var v=ui.metric(eta,state,online,local);write($('rushNavRemain'),v.distance);write($('rushNavMinutes'),v.minutes);write($('rushNavArrival'),v.time);write($('rushNavMetricState'),v.status)}
var routeCumulative=[],routeGeometryMeters=0,bestProgressMeters=0;
var cachedProgressFix=null,cachedProgressRoute=null,cachedProgress=null;
var lastOffRouteSampleAt=0,ultra=window.RushNavigationUltra,snapGate=new ultra.Snap(),deviationGate=new ultra.Deviation(),snapFix=null;
/* Rush 4.20.11 · Alternativas TomTom, preferencias y Waze externo.
   Nunca se afirman alertas comunitarias exclusivas de Waze. */
var routeOptions=[],selectedOption=0,lastTrafficRefresh=0,etaProfile=null,etaQuote=null,quotePending=null,quoteSeq=0,lastQuoteAttempt=0,optionsAt=0;
var traffic=window.RushSmartTraffic,trafficOffer=null,trafficSnapshot=null,initialTrafficAt=0,quoteMatchCache=null;
var smart=window.RushSmartRouting,quoteToggle=$('rushTrafficQuote'),quoteStatus=$('rushTrafficQuoteStatus');
var navOffline=false,networkChecked=null,lastNet=false,stepAlong=[],resumePending=null;
var routeRetry=new RushOfflinePolicy.Retry(),retryNetwork=new RushOfflinePolicy.RetryNetwork(),retryStatus=$('rushOfflineRetryStatus');
function retryKey(){var mode=0;try{mode=Number(window.Rush.offlineRouteMode())||0}catch(e){}return retryNetwork.key(internet(),performance.now(),mode,offlineAvailable())}
function abandonDestinationSwitch(){
 if(!pendingDestination)return false;
 pendingDestination=null;pendingStopId=null;routeOrigin=previousRouteOrigin;previousRouteOrigin=null;
 if(destination)query.value=destination.name;
 routeRetry.reset();write(retryStatus,'Cambio no confirmado. Se conserva la ruta activa.');return true
}
function routeFailure(){if(abandonDestinationSwitch())return;routeRetry.fail(performance.now());write(retryStatus,'Cálculo no confirmado. Reintento limitado para proteger conexión y batería.')}
function routeSuccess(){routeRetry.reset();write(retryStatus,'Ruta confirmada. Sin reintento pendiente.')}
var coreSession=window.RushCoreSession,lastSavedAt=0,lastSavedProgress=0;
function backgroundSession(active){try{if(nativeApp&&window.Rush.setNavigationSessionActive)window.Rush.setNavigationSessionActive(active)}catch(e){}}
window.rushBackgroundNavState=function(text){write($('rushBackgroundNavStatus'),String(text||''))};
var savedKey='rush_active_osm_route_424',saveToggle=$('rushSaveOfflineRoute'),resumeButton=$('rushResumeOfflineRoute'),routeState=$('rushOfflineRouteState');
function internet(){
 var netNow=performance.now();
 if(networkChecked!==null&&netNow>=networkChecked&&netNow-networkChecked<3000)return lastNet;
 networkChecked=netNow;
 try{lastNet=nativeApp&&typeof window.Rush.hasValidatedInternet==='function'?!!window.Rush.hasValidatedInternet():navigator.onLine!==false}catch(e){lastNet=false}
 return lastNet;
}
function offlineAvailable(){try{return nativeApp&&typeof window.Rush.offlineRouteAvailable==='function'&&window.Rush.offlineRouteAvailable()}catch(e){return false}}
function clearSaved(){try{localStorage.removeItem(savedKey)}catch(e){}if(resumeButton)resumeButton.hidden=true}
function readSaved(){
 try{var r=JSON.parse(localStorage.getItem(savedKey)||'null');
  if(!r||!r.destination||!valid(r.destination.lat,r.destination.lon)||!routeResultValid(r.route)||!/^(OSRM|Valhalla|BRouter offline)/.test(r.route.provider)||!RushOfflinePolicy.checkpointValid(Date.now(),Number.isFinite(r.created)?r.created:r.at,r.at)){clearSaved();return null}
  return r;
 }catch(e){clearSaved();return null}
}
function saveRoute(confirmedProgress){
 if(!saveToggle||!saveToggle.checked||!route||!destination||voiceStage==='arrived')return;
 if(!/^(OSRM|Valhalla|BRouter offline)/.test(route.provider||'')){clearSaved();if(routeState)write(routeState,'TomTom: guiado offline durante la sesión, sin respaldo persistente.');return}
 try{
  var now=Date.now(),created=Number.isFinite(route._rushSavedOriginAt)?route._rushSavedOriginAt:now;
  route._rushSavedOriginAt=created;
  if(!RushOfflinePolicy.checkpointValid(now,created,now)){clearSaved();write(routeState,'Respaldo expirado: calcula una nueva ruta para guardarla.');return}
  var matched=Number.isFinite(confirmedProgress)?confirmedProgress:progressOnRoute(fix);
  var safe=typeof matched==='number'?matched:matched&&matched.matched&&!matched.ambiguous&&matched.offset<=35?Math.min(matched.along,matched.actualAlong):NaN;
  if(!Number.isFinite(safe)){write(routeState,'Esperando posición confirmada para guardar ruta.');return}
  var data={created:created,at:now,progress:Math.max(0,safe),destination:destination,route:{ok:true,provider:route.provider,meters:route.meters,seconds:route.seconds,geometry:route.geometry,steps:route.steps,traffic:false}};
  var encoded=JSON.stringify(data);if(encoded.length>500000)throw Error('size');
  localStorage.setItem(savedKey,encoded);lastSavedAt=data.at;lastSavedProgress=data.progress;
  if(resumeButton)resumeButton.hidden=false;if(routeState)write(routeState,'Ruta OSM guardada localmente por hasta 24 horas.');
 }catch(e){if(routeState)write(routeState,'No se pudo guardar la ruta local.')}
}
if(saveToggle){
 saveToggle.checked=storedBool('rush_save_osm_route');
 saveToggle.addEventListener('change',function(){
  try{localStorage.setItem('rush_save_osm_route',saveToggle.checked?'yes':'no')}catch(e){}
  if(saveToggle.checked)saveRoute();else clearSaved();
 });
}
if(resumeButton){
 resumeButton.hidden=!readSaved()||!saveToggle||!saveToggle.checked;
 resumeButton.addEventListener('click',function(){
  if(!stopped()||!freshGps()){if(routeState)write(routeState,'Detente y espera GPS reciente.');return}
  var saved=readSaved();if(!saved){if(routeState)write(routeState,'No hay respaldo válido.');return}
  // Check proximity before offering restored guidance, not a new route.
  var entry=coreSession.resumeMatch(fix,saved.route.geometry,saved.progress,RushNavGeometry);
  if(!entry){if(routeState)write(routeState,'No se pudo confirmar el tramo guardado. Calcula una nueva ruta desde tu posición.');return}
  saved.route._rushEntry=entry;saved.route._rushSavedOriginAt=Number.isFinite(saved.created)?saved.created:saved.at;
  if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'cancelled');++routeRequest;clearRequestTimer();routeBusy=false;destination=saved.destination;routeOptions=[saved.route];selectedOption=0;
  optionsAt=Date.now();routeOptions[0].restored=true;routeOrigin=null;query.value=destination.name;
  chooseAlternative(0);host.classList.add('has-active-route');if(peek)showing(peek,true);
  if(wazeButton)wazeButton.hidden=false;
  if(routeState)write(routeState,'Ruta guardada restaurada. Sin tráfico actualizado; verifica restricciones vigentes.');
  showStatus('Ruta guardada: no es un nuevo cálculo offline.',false);
 });
}

var altPanel=$('homeNavAlternatives'),optionsButton=$('homeNavOptions'),
    wazeButton=$('homeNavWaze'),avoidTolls=$('rushAvoidTolls'),
    avoidMotorways=$('rushAvoidMotorways'),avoidUnpaved=$('rushAvoidUnpaved');
function storedBool(key){try{return localStorage.getItem(key)==='yes'}catch(e){return false}}
[[avoidTolls,'rush_nav_avoid_tolls'],
 [avoidMotorways,'rush_nav_avoid_motorways'],
 [avoidUnpaved,'rush_nav_avoid_unpaved']].forEach(function(pair){
 var input=pair[0];if(!input)return;
 input.checked=storedBool(pair[1]);
 input.addEventListener('change',function(){
  try{localStorage.setItem(pair[1],input.checked?'yes':'no')}catch(e){}
  if(destination&&route&&stopped()){
   lastRouteAt=0;requestRoute(false);
  }else if(destination)showStatus('Se aplicará al próximo recálculo detenido',true);
 });
});
function preferences(){
 return {tolls:!!(avoidTolls&&avoidTolls.checked),
   motorways:!!(avoidMotorways&&avoidMotorways.checked),
   unpaved:!!(avoidUnpaved&&avoidUnpaved.checked)};
}
function ttKey(){
 try{var v=localStorage.getItem('rush_tomtom_key_420')||'';
  return /^[A-Za-z0-9_-]{12,128}$/.test(v)?v:''}
 catch(e){return ''}
}
function minLabel(s){return Math.max(1,Math.ceil(Number(s||0)/60))+' min'}
function clearTrafficDetail(){var e=$('rushTrafficDetail'),i=$('rushTrafficIncident');if(e)e.hidden=true;if(i)i.removeAttribute('data-incident');write(i,'');write($('rushTrafficSuggestion'),'');if(window.RushHomeMap&&window.RushHomeMap.setTrafficEvent)window.RushHomeMap.setTrafficEvent(null)}
function invalidateQuote(){etaQuote=null;quotePending=null;trafficOffer=null;trafficSnapshot=null;quoteMatchCache=null;clearTrafficDetail();++quoteSeq;refreshTrafficOffer()}
function prefsSignature(){var p=preferences();return [p.tolls,p.motorways,p.unpaved].join(':')}
function quotePosition(prog,now){var q=trafficSnapshot;if(!q||!traffic.fresh(q.at,now,360000)||!prog||!prog.matched||!fix)return null;var heading=now-lastBearingAt<5000&&speed>=8?lastBearing:-1;if(quoteMatchCache&&quoteMatchCache.fix===fix&&quoteMatchCache.q===q&&quoteMatchCache.heading===heading)return quoteMatchCache.pos;var pos=traffic.quotePosition(q,prog.along,routeGeometryMeters,fix,heading,RushNavGeometry);quoteMatchCache={fix:fix,q:q,heading:heading,pos:pos};return pos}
function offerValid(now){if(!trafficOffer||trafficOffer.active!==route||trafficOffer.prefs!==prefsSignature()||!freshGps()||!internet()||routeBusy||!quoteToggle||!quoteToggle.checked)return false;var p=progressOnRoute(fix);return !!(p&&p.matched&&!p.ambiguous&&traffic.offerFresh(trafficOffer,now,p.along-trafficOffer.from,meters(fix,trafficOffer.origin)))}
function refreshTrafficOffer(){var valid=offerValid(Date.now()),btn=$('rushTrafficAccept');if(btn)btn.disabled=!valid||!stopped();write($('rushTrafficOfferStatus'),valid?'Alternativa estimada '+minLabel(trafficOffer.saved)+' más rápida · requiere detenerse y confirmar.':'Sin alternativa reciente comprobada.');return valid}
function updateTrafficDetail(prog,online){
 var el=$('rushTrafficDetail');if(!el)return;
 if(!route||!route.traffic||!online||!freshGps()||!prog||!prog.matched||prog.ambiguous){clearTrafficDetail();return}
 var now=Date.now(),q=trafficSnapshot,ev=null,sourceRoute=route,sourceAt=initialTrafficAt;
 if(q&&traffic.fresh(q.at,now,360000)){
  var pos=quotePosition(prog,now);
  if(pos!==null){ev=traffic.incident(q.route.trafficSections,q.cum,pos,speed,q.at,now);sourceRoute=q.route;sourceAt=q.at}
 }else ev=traffic.incident(route.trafficSections,routeCumulative,prog.actualAlong,speed,initialTrafficAt,now);
 var icon=window.RushMapSocial,mark=ev&&icon?icon.eventPoint(ev,sourceRoute.geometry,sourceAt,now):null;
 if(window.RushHomeMap&&window.RushHomeMap.setTrafficEvent)window.RushHomeMap.setTrafficEvent(mark);
 var label=$('rushTrafficIncident');if(label){if(ev&&icon&&icon.icon(ev.category))label.setAttribute('data-incident',ev.category);else label.removeAttribute('data-incident')}
 var offer=refreshTrafficOffer(),incident=ev?ev.label+(ev.inside?' · en este tramo':' · a aprox. '+distanceLabel(ev.distance))+(ev.delay!==null&&ev.delay>=60?' · demora del tramo '+minLabel(ev.delay):''):'';
 write($('rushTrafficIncident'),incident);write($('rushTrafficSuggestion'),offer?'Otra ruta: ahorro estimado '+minLabel(trafficOffer.saved)+' · detenerse para cambiar':'');el.hidden=!incident&&!offer;
}
if($('rushTrafficAccept'))$('rushTrafficAccept').onclick=function(){
 if(!stopped()||!offerValid(Date.now())){refreshTrafficOffer();return}
 var offer=trafficOffer,entry=RushNavGeometry.entry(fix,offer.candidate.geometry,-1,offer.origin,speed,(Date.now()-offer.at)/1000);
 if(!entry||entry.offset>35||entry.along>150){trafficOffer=null;refreshTrafficOffer();return}
 if(!window.confirm('Cambiar a la alternativa con ahorro estimado de '+minLabel(offer.saved)+'?'))return;
 if(!stopped()||!offerValid(Date.now())){refreshTrafficOffer();return}
 entry=RushNavGeometry.entry(fix,offer.candidate.geometry,-1,offer.origin,speed,(Date.now()-offer.at)/1000);
 if(!entry||entry.offset>35||entry.along>150){trafficOffer=null;refreshTrafficOffer();return}
 offer.candidate._rushEntry=entry;routeOptions=[offer.candidate];routeOrigin=offer.origin;optionsAt=offer.at;chooseAlternative(0);quoteMessage('Alternativa seleccionada manualmente.');showStatus('Ruta alternativa seleccionada',true);
};
function quoteMessage(s){write(quoteStatus,s)}
if(quoteToggle){quoteToggle.checked=storedBool('rush_traffic_quote_v1');quoteToggle.onchange=function(){if(!stopped()){quoteToggle.checked=storedBool('rush_traffic_quote_v1');return}try{localStorage.setItem('rush_traffic_quote_v1',quoteToggle.checked?'yes':'no')}catch(e){}invalidateQuote();quoteMessage(quoteToggle.checked?'Consultas habilitadas.':'Actualización automática desactivada.')}}
function optionsFresh(){return !!(route&&freshGps()&&Date.now()-optionsAt<=120000&&bestProgressMeters<=150)}
function renderAltButtons(){
 if(!altPanel)return;
 altPanel.textContent='';
 if(routeOptions.length<=1){
  altPanel.hidden=true;if(optionsButton)optionsButton.hidden=true;return;
 }
 var caption=document.createElement('strong');
 caption.textContent='Rutas · selección con vehículo detenido';
 altPanel.appendChild(caption);
 routeOptions.forEach(function(item,i){
  var button=document.createElement('button');button.type='button';
  button.disabled=!stopped()||!optionsFresh();
  button.className=i===selectedOption?'rush-alt-selected':'';
  button.textContent=(i===0?'Menor tiempo estimado':'Alternativa '+(i+1))+
    ' · '+minLabel(item.seconds)+' · '+distanceLabel(item.meters);
  if(item.traffic&&Number(item.trafficDelaySeconds)>30)
   button.textContent+=' · +'+minLabel(item.trafficDelaySeconds)+' tráfico';
  button.addEventListener('click',function(){
   if(!stopped()){showStatus('Detén el vehículo para seleccionar otra ruta',true);return;}
   if(!optionsFresh()){showStatus('Alternativas antiguas. Solicita rutas nuevas estando detenido.',true);return}
   if(i!==selectedOption){var entry=RushNavGeometry.entry(fix,item.geometry,-1,routeOrigin,speed,Math.max(1,(Date.now()-optionsAt)/1000));if(!entry){showStatus('Alternativa no compatible con posición actual.',true);return}item._rushEntry=entry;chooseAlternative(i)}
  });
  altPanel.appendChild(button);
 });
 if(optionsButton)optionsButton.hidden=false;
}
function chooseAlternative(index){
 if(!routeOptions[index]||!routeResultValid(routeOptions[index]))return;
 invalidateQuote();route=routeOptions[index];selectedOption=index;lastTrafficRefresh=optionsAt||Date.now();initialTrafficAt=route.traffic?(route._rushTrafficAt||optionsAt||0):0;
 progressSeed=route._rushEntry||null;
 currentStep=(route.steps[0]&&route.steps[0].type==='depart'&&
   route.steps.length>1)?1:0;
 lastStepDistance=Infinity;voiceStage='';offRouteCount=0;
 indexRoute();
 saveRoute();backgroundSession(true);
 if(window.RushHomeMap){
  window.RushHomeMap.setRoute(route.geometry);
  // Options remain selectable from the panel; do not leave unselected
  // overlapping polylines on the driving map.
  if(window.RushHomeMap.setAlternates)window.RushHomeMap.setAlternates([]);
  if(!window.RushHomeMap.isFollowing())window.RushHomeMap.follow();
 }
 renderAltButtons();
 if(altPanel)altPanel.hidden=true;
 updateGuidance();showGuideBriefly();
}
if(optionsButton)optionsButton.addEventListener('click',function(){
 if(!stopped()){showStatus('Detén el vehículo para cambiar ruta',true);return;}
 renderAltButtons();
 if(!optionsFresh()){showStatus("Alternativas antiguas. Usa Smart Traffic Pro para una comparación reciente o selecciona de nuevo el destino.",true);return}
 if(altPanel&&routeOptions.length>1)altPanel.hidden=!altPanel.hidden;
});
if(wazeButton)wazeButton.addEventListener('click',function(){
 if(!destination){showStatus('Selecciona primero un destino',true);return;}
 if(!stopped()){showStatus('Detén el vehículo antes de abrir Waze',true);return;}
 if(window.Rush&&typeof window.Rush.openWazeDestination==='function')
  window.Rush.openWazeDestination(destination.lat,destination.lon);
 else showStatus('Waze externo requiere aplicación Android instalada',true);
});

// ETA según distancia realmente recorrida sobre la polilínea OSRM.
function measureSegment(a,b){
 var dx=(Number(b[0])-Number(a[0]))*111320*
     Math.cos((Number(a[1])+Number(b[1]))*Math.PI/360);
 var dy=(Number(b[1])-Number(a[1]))*111320;
 return Math.hypot(dx,dy);
}
function indexRoute(){
 clearDriving();stepAlong=[];
 routeCumulative=[0];routeGeometryMeters=0;bestProgressMeters=progressSeed?progressSeed.along:0;progressAt=progressSeed?Date.now():0;
 cachedProgressFix=null;cachedProgressRoute=null;cachedProgress=null;lastOffRouteSampleAt=0;snapGate.reset();deviationGate.reset();snapFix=null;
 var coords=route&&route.geometry||[];
 for(var i=1;i<coords.length;i++){
  var d=measureSegment(coords[i-1],coords[i]);
  routeGeometryMeters+=Number.isFinite(d)?d:0;
  routeCumulative.push(routeGeometryMeters);
 }
 stepAlong=RushNavGeometry.steps(route.steps||[],coords,routeCumulative);
 etaProfile=smart.profile(route,stepAlong,routeGeometryMeters);
}
function progressOnRoute(point){
 if(!point||!route||routeGeometryMeters<1||!freshGps())return null;
 if(point===cachedProgressFix&&route===cachedProgressRoute)return cachedProgress;
 var now=Date.now(),heading=speed>=8&&now-lastBearingAt<5000?lastBearing:-1;
 var elapsed=progressAt?Math.max(1,(now-progressAt)/1000):1;
 var limit=RushNavGeometry.advanceLimit(speed,elapsed);
 var lo=progressAt?Math.max(0,bestProgressMeters-45):0;
 var hi=progressAt?Math.min(routeGeometryMeters,bestProgressMeters+limit):(route.restored?routeGeometryMeters:Math.min(routeGeometryMeters,250));
 var expected=progressAt?bestProgressMeters+Math.max(0,Number.isFinite(speed)?speed:0)/3.6*Math.min(5,elapsed):null;
 var matched=RushNavGeometry.match(point,route.geometry,routeCumulative,lo,hi,heading,expected);
 var b=matched.best,threshold=RushNavGeometry.deviation(accuracy,externalGpsFresh());
 var usable=b&&b.offset<=Math.min(65,threshold)&&(heading<0||b.turn<=100)&&!matched.ambiguous;
 if(usable){bestProgressMeters=Math.max(bestProgressMeters,b.along);progressAt=now}
 cachedProgressFix=point;cachedProgressRoute=route;
 cachedProgress={offset:usable?b.offset:Math.max(threshold+1,matched.nearest),along:bestProgressMeters,actualAlong:usable?b.along:NaN,matched:!!usable,ambiguous:!!matched.ambiguous,index:usable?b.index:-1,turn:usable?b.turn:Infinity};return cachedProgress;
}
function etaForCurrentFix(){
 if(!route||!fix||!(Number(route.seconds)>0)||routeGeometryMeters<1)return null;
 var prog=progressOnRoute(fix);
 if(!prog||!prog.matched||prog.ambiguous)return null;
 var fraction=Math.max(0,Math.min(1,1-prog.along/routeGeometryMeters));
 var metersLeft=Math.max(0,(Number(route.meters)||0)*fraction);
 var now=Date.now(),secondsLeft=smart.remaining(etaProfile,prog.along);
 if(secondsLeft===null)secondsLeft=Number(route.seconds)*fraction;
 if(internet()&&trafficSnapshot&&traffic.fresh(trafficSnapshot.at,now,360000)){
  var pos=quotePosition(prog,now);
  if(pos!==null)secondsLeft=traffic.timeLeft(secondsLeft,trafficSnapshot.profile,pos,smart);
 }
 var minutesLeft=Math.ceil(secondsLeft/60);
 var eta=new Date(now+secondsLeft*1000);
 var hh=String(eta.getHours()).padStart(2,'0');
 var mm=String(eta.getMinutes()).padStart(2,'0');
 return {meters:metersLeft,minutes:minutesLeft,time:hh+':'+mm,offset:prog.offset};
}

function maybeQuote(){
 if(!quoteToggle||!quoteToggle.checked||!route||route.provider!=='TomTom Traffic'||!route.traffic||routeBusy||!freshGps()||!internet()||!ttKey()||!nativeApp||typeof window.Rush.quoteHomeTraffic!=='function')return;
 var now=Date.now();if(quotePending){if(now-quotePending.at<=60000)return;quotePending=null;quoteMessage("Consulta agotada · se conserva la ruta.")}if(now-lastTrafficRefresh<300000||now-lastQuoteAttempt<300000)return;
 var prog=progressOnRoute(fix);if(!prog||!prog.matched||prog.offset>35||routeGeometryMeters-prog.along<500)return;
 lastQuoteAttempt=now;var token=++quoteSeq;quotePending={id:token,route:route,from:prog.along,at:now,prefs:prefsSignature(),origin:{lat:fix.lat,lon:fix.lon,at:now}};
 quoteMessage('Consultando tráfico para el recorrido restante…');
 var flags=preferences(),heading=speed>=8&&now-lastBearingAt<5000?Math.round((lastBearing+360)%360)%360:-1;
 try{window.Rush.quoteHomeTraffic(fix.lat,fix.lon,destination.lat,destination.lon,ttKey(),flags.tolls,flags.motorways,flags.unpaved,token,heading)}catch(e){quotePending=null;quoteMessage('No se pudo consultar; se conserva ETA anterior.')}
}
window.rushHomeTrafficQuote=function(reply){
 var q=quotePending;if(!q||!reply||reply.requestId!==q.id)return;quotePending=null;
 if(q.route!==route||q.prefs!==prefsSignature()||!quoteToggle.checked||!freshGps()||!internet()||!traffic.fresh(q.at,Date.now(),60000))return;
 var progress=progressOnRoute(fix);if(!progress||!progress.matched||progress.ambiguous)return;
 var candidates=[reply].concat(Array.isArray(reply.alternatives)?reply.alternatives.slice(0,2):[]).filter(function(c){return routeResultValid(c)&&c.traffic&&c.provider==='TomTom Traffic'});
 var equivalent=[],different=[];
 candidates.forEach(function(c){if(smart.agrees(route.geometry,routeCumulative,q.from,c.geometry,RushNavGeometry))equivalent.push(c);else different.push(c)});
 if(!equivalent.length){trafficOffer=null;refreshTrafficOffer();quoteMessage('Sin recorrido equivalente confirmado; se conserva la ruta y ETA anteriores.');return}
 var best=smart.rank(equivalent)[0],cum=RushNavGeometry.cumulative(best.geometry),along=RushNavGeometry.steps(best.steps,best.geometry,cum);
 trafficSnapshot={route:best,cum:cum,from:q.from,at:q.at,profile:smart.profile(best,along,cum[cum.length-1])};etaQuote={from:q.from,seconds:best.seconds,at:q.at};lastTrafficRefresh=q.at;
 var offer=traffic.suggestion(best,different);trafficOffer=null;
 if(offer){var entry=RushNavGeometry.entry(fix,offer.route.geometry,-1,q.origin,speed,(Date.now()-q.at)/1000);if(entry&&entry.offset<=35&&entry.along<=150){offer.route._rushTrafficAt=q.at;trafficOffer={active:route,candidate:offer.route,saved:offer.saved,at:q.at,from:q.from,origin:q.origin,prefs:q.prefs}}}
 quoteMessage('Consulta TomTom · '+new Date(q.at).toLocaleTimeString('es-CL'));refreshTrafficOffer();updateGuidance();
};
function showGuideBriefly(){
 if(!route)return;
 refreshNextStop();
 if(guideTimer!==null){clearTimeout(guideTimer);guideTimer=null}
 showing(guide,true);
 // No dejar un recuadro permanente sobre las calles ni tapar el giro.
 if(!host.classList.contains('rush-map-fullscreen'))guideTimer=setTimeout(function(){if(!host.classList.contains('rush-map-fullscreen'))showing(guide,false);guideTimer=null},4500);
}
function closeGuide(){
 if(guideTimer!==null)clearTimeout(guideTimer);
 guideTimer=null;showing(guide,false);
}
if(peek)peek.addEventListener('click',showGuideBriefly);
if(typeof MutationObserver==='function'){var wasFull=host.classList.contains('rush-map-fullscreen');new MutationObserver(function(){var full=host.classList.contains('rush-map-fullscreen');if(full!==wasFull){wasFull=full;if(route)showGuideBriefly()}}).observe(host,{attributes:true,attributeFilter:['class']})}

try{voiceEnabled=localStorage.getItem('rush_home_voice')!=='no'}catch(e){}
function syncVoiceButton(){
 voiceButton.textContent=voiceEnabled?'🔊':'🔇';
 voiceButton.title=voiceEnabled?'Desactivar voz':'Activar voz y probar audio';
 voiceButton.setAttribute('aria-label',voiceEnabled?'Desactivar indicaciones por voz':'Activar y probar indicaciones por voz');
 voiceButton.setAttribute('aria-pressed',String(voiceEnabled));
}
syncVoiceButton();
function write(el,text){if(el&&el.textContent!==String(text))el.textContent=String(text)}
function showing(element,yes){if(element)element.hidden=!yes}
function valid(lat,lon){return Number.isFinite(lat)&&Number.isFinite(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180}
function meters(a,b){
 if(!a||!b)return Infinity;
 var dx=(a.lon-b.lon)*111320*Math.cos(a.lat*Math.PI/180);
 var dy=(a.lat-b.lat)*111320;return Math.hypot(dx,dy);
}
function distanceLabel(m){
 if(!Number.isFinite(m))return '—';
 return m<950?Math.max(0,Math.round(m/10)*10)+' m':(m/1000).toFixed(1)+' km';
}
function freshGps(){
 // iPhone RMC provee fix válido pero NO información de precisión (GGA/GST).
 // Permitir cálculo manual de ruta, sin habilitar voz ni reruteo automático
 // basado en precisión no informada.
 var external=window.RushExternalGps &&
     window.RushExternalGps.active && window.RushExternalGps.recent &&
     window.RushExternalGps.hasFix;
 return !!fix&&stability.routeGps(Date.now(),lastPositionAt,accuracy,fix.source,!!external);
}
function stopped(){try{return !!(nativeApp&&window.Rush.voiceIsStopped&&window.Rush.voiceIsStopped())}catch(e){return false}}
function searchAllowed(){return searchPolicy.allowed(stopped(),passenger,!!nativeApp)}
function bias(){return freshGps()?{lat:fix.lat,lon:fix.lon}:null}
function nextStopReady(){
 if(!route||!destination||!fix||!stopQueue.peek()||!freshGps()||voiceStage!=='arrived')return false;
 var prog=progressOnRoute(fix);
 return !!(prog&&window.RushStopQueue.ready(stopped(),true,prog.matched&&!prog.ambiguous,prog.offset,routeGeometryMeters-prog.actualAlong,meters(fix,destination),routeBusy));
}
function refreshNextStop(){if(nextStop){nextStop.hidden=!nextStopReady();nextStop.disabled=nextStop.hidden;nextStop.title='Siguiente parada ('+stopQueue.count()+')'}}
if(nextStop)nextStop.onclick=function(){
 if(!nextStopReady())return;
 var next=stopQueue.peek();if(!next||!window.confirm('¿Continuar hacia '+next.name+'?'))return;
 if(!nextStopReady()||stopQueue.peek()!==next)return;
 selectDestination(next.lat,next.lon,next.name,false,next.id);refreshNextStop();
};
function refreshSearchLock(){
 refreshNextStop();
 if(!stopped())queueMode=false;
 var allowed=searchAllowed();query.disabled=!allowed;find.disabled=!allowed;
 if(changeDest){changeDest.hidden=!route;changeDest.disabled=!allowed}
 if(!allowed&&(searchOpen||!results.hidden||document.activeElement===query))dismissSearch();
}
function stopSearchPoll(){if(searchPoll!==null){clearInterval(searchPoll);searchPoll=null}}
function cancelSearchWork(){
 stopSearchPoll();searchRevision=0;
 if(searchTimer!==null){clearTimeout(searchTimer);searchTimer=null}
 searchWatch.cancel();searchCache.request=null;searchRows=[];
 try{if(nativeApp&&window.Rush.cancelHomeSearch)window.Rush.cancelHomeSearch(searchSeq)}catch(e){}
}
function dismissSearch(){
 cancelSearchWork();
 ++searchSeq;searchOpen=false;queueMode=false;query.blur();clearResults();
 if(route&&destination)query.value=destination.name;
}
if(passengerToggle){passengerToggle.checked=false;passengerToggle.onchange=function(){
 if(this.checked&&(!stopped()||!window.confirm('¿Hay un acompañante que utilizará la pantalla durante la marcha? El conductor no debe escribir mientras conduce.'))){this.checked=false;return}
 if(this.checked&&!stopped()){this.checked=false;return}
 passenger=this.checked;write(passengerStatus,passenger?'Modo acompañante activo hasta cerrar Rush. Solo desbloquea búsqueda y selección de destinos.':'Modo acompañante desactivado.');refreshSearchLock();
}}
if(changeDest)changeDest.onclick=function(){if(!searchAllowed())return;queueMode=false;searchOpen=true;query.value='';syncSearchOverlay();query.focus();scheduleSuggestions()};
if(closeSearch)closeSearch.onclick=dismissSearch;
function clearRequestTimer(){if(requestTimer!==null){clearTimeout(requestTimer);requestTimer=null}}
function showStatus(text,temporary){
 if(!status)return;
 write(status,text);showing(status,true);
 if(heldStatusTimer!==null)clearTimeout(heldStatusTimer);
 if(temporary)heldStatusTimer=setTimeout(function(){showing(status,false)},5500);
}
function recent(){
 try{
  var data=JSON.parse(localStorage.getItem('rush_nav_recent')||'[]');
  return Array.isArray(data)?data.filter(function(item){
   return item&&valid(Number(item.lat),Number(item.lon))&&typeof item.name==='string';
  }).slice(0,7):[];
 }catch(e){return []}
}
function remember(hit){
 var list=recent().filter(function(x){
  return x.name!==hit.name&&meters(x,hit)>8;
 });
 list.unshift({name:String(hit.name).slice(0,110),
  detail:String(hit.detail||'').slice(0,140),lat:hit.lat,lon:hit.lon,
  street:String(hit.street||'').slice(0,120),locality:String(hit.locality||'').slice(0,180),houseNumber:String(hit.houseNumber||'').slice(0,20),precision:String(hit.precision||'place').slice(0,20),source:String(hit.source||'').slice(0,40)});
 try{localStorage.setItem('rush_nav_recent',JSON.stringify(list.slice(0,8)))}catch(e){}
}
function syncSearchOverlay(){
 // Evita texto de GPS/mapa debajo del input cuando el teclado ocupa pantalla.
 host.classList.toggle('search-keyboard',
   searchOpen||document.activeElement===query || !results.hidden);
 host.classList.toggle('rush-destination-edit',searchOpen);
 if(closeSearch)closeSearch.hidden=!searchOpen;
}
function clearResults(){
 results.textContent='';
 showing(results,false);
 host.classList.remove('is-searching');
 syncSearchOverlay();
}
function addResults(items,caption){
 results.textContent='';
 if(!items.length){
  clearResults();return;
 }
 var heading=document.createElement('div');
 heading.className='home-nav-msg';heading.textContent=caption;
 results.appendChild(heading);
 if(route&&destination&&stopped()&&!routeBusy){
  var modeBtn=document.createElement('button');modeBtn.type='button';modeBtn.textContent=queueMode?'✓ Añadir parada · '+stopQueue.count()+'/5 (toca para cambiar destino)':'Añadir como parada siguiente · '+stopQueue.count()+'/5';modeBtn.setAttribute('aria-pressed',String(queueMode));
  modeBtn.onclick=function(){if(!stopped()||routeBusy)return;queueMode=!queueMode;addResults(items,caption)};
  results.appendChild(modeBtn);
  if(stopQueue.count()){var clear=document.createElement('button');clear.type='button';clear.textContent='Vaciar paradas pendientes ('+stopQueue.count()+')';clear.onclick=function(){if(stopped()&&!routeBusy&&window.confirm('¿Borrar solo las paradas pendientes?')&&stopped()&&!routeBusy){stopQueue.clear();refreshNextStop();addResults(items,caption)}};results.appendChild(clear)}
 }
 searchPolicy.prioritize(items,query.value).slice(0,5).forEach(function(item){
  var lat=Number(item.lat),lon=Number(item.lon);
  if(!valid(lat,lon))return;
  var btn=document.createElement('button');btn.type='button';
  // Capture mode for each rendered result; never turn a queued tap into a
  // destination replacement if the vehicle starts moving.
  var addStop=queueMode;
  var name=document.createElement('strong');name.textContent=String(item.name||'Destino').slice(0,100);
  var sub=document.createElement('small'),near=bias(),km=near?searchPolicy.distance(near,{lat:lat,lon:lon}):null;
  var precision=searchPolicy.precision(item,query.value);
  sub.textContent=[precision,item.source,Number.isFinite(km)?(km<1?Math.round(km*1000)+' m':km.toFixed(1)+' km'):'',String(item.detail||'Toca para iniciar ruta').slice(0,140)].filter(Boolean).join(' · ');
  btn.appendChild(name);btn.appendChild(sub);
  btn.addEventListener('click',function(){
   if(!searchAllowed())return;
   if(!stopped()&&!passenger)return;
   if(searchPolicy.isStreet(item)||(item.precision==='area'||item.precision==='interpolated')||searchPolicy.rank(item,query.value)>0&&query.value.trim()){
    if(!window.confirm(precision+'. ¿Usar este punto igualmente? Comprueba la dirección antes de salir.'))return;
   }
   if(item.intelligent&&!window.confirm('¿Calcular ruta hacia '+String(item.name||'Destino')+'?'))return;
   if(!searchAllowed())return;
   if(addStop){
    if(!stopped()||!route||routeBusy)return;
    var queued=stopQueue.add({lat:lat,lon:lon,name:searchPolicy.destinationName(item)},destination);
    if(!queued){searchFeedback('Parada duplicada, inválida o límite de cinco alcanzado.');return}
    dismissSearch();refreshNextStop();
    showStatus('Parada añadida: '+queued.name+' · '+stopQueue.count()+' pendientes.',true);return;
   }
   cancelSearchWork();++searchSeq;searchOpen=false;queueMode=false;
   clearResults();
   query.value=searchPolicy.destinationName(item);
   query.blur();
   if(item.source!=='TomTom')remember({name:query.value,detail:item.detail||'',lat:lat,lon:lon,street:item.street,locality:item.locality,houseNumber:item.houseNumber,precision:item.precision,source:item.source});
   selectDestination(lat,lon,query.value,true);
  });
  results.appendChild(btn);
 });
 if(results.querySelectorAll('button').length){
  showing(results,true);host.classList.add('is-searching');
 }
 syncSearchOverlay();
}
function pending(text){write(status,text);showing(status,true)}
function localSuggestions(q){
 var intel=window.RushDriveIntelligence,local=intel?intel.suggestions(q):[];
 var matches=recent().filter(function(x){return searchPolicy.matches(x,q)});
 var towns=searchPolicy.towns(window.RushChileCities,q,bias());
 return searchPolicy.rankedMerge(towns,searchPolicy.merge(local,matches,bias()),bias(),q);
}
function searchFeedback(message){
 results.textContent='';var line=document.createElement('div');line.className='home-nav-msg';line.textContent=message;results.appendChild(line);showing(results,true);syncSearchOverlay();
}
function startSearchRequest(ticket,q,predictive){
 try{
  var loc=bias(),online=internet();searchCache.request={id:ticket,q:q,origin:loc,online:online};
  // Timer setup belongs inside the same failure boundary as the native call.
  searchWatch.start(ticket,predictive?18000:32000,function(id){
   stopSearchPoll();
   if(id!==searchSeq||!searchAllowed())return;
   try{if(nativeApp&&window.Rush.cancelHomeSearch)window.Rush.cancelHomeSearch(id)}catch(e){}
   searchCache.request=null;
   if(searchRows.length)addResults(searchRows,'Resultados locales disponibles · servicio lento');
   else searchFeedback('Sin respuesta del buscador. Comprueba la conexión y pulsa Buscar.');
  });
  if(typeof window.Rush.searchHomePro==='function')window.Rush.searchHomePro(q,loc?loc.lat:0,loc?loc.lon:0,ttKey(),ticket,predictive);
  else if(predictive&&typeof window.Rush.suggestHomeNav==='function')window.Rush.suggestHomeNav(q,loc?loc.lat:0,loc?loc.lon:0,ticket);
  else if(!predictive&&typeof window.Rush.searchHomeNav==='function')window.Rush.searchHomeNav(q,loc?loc.lat:0,loc?loc.lon:0,ticket);
  else throw Error('Puente de búsqueda no disponible');
  // Pull the latest reply even if the native evaluateJavascript callback is lost.
  if(typeof window.Rush.pollHomeSearch==='function'&&searchCache.request)searchPoll=setInterval(function(){
   if(ticket!==searchSeq||!searchAllowed()){stopSearchPoll();return}
   try{var raw=window.Rush.pollHomeSearch(ticket);if(raw)receiveSearch(JSON.parse(raw),!predictive)}catch(e){}
  },750);
 }catch(e){
  stopSearchPoll();try{searchWatch.cancel()}catch(ignored){}searchCache.request=null;
  if(searchRows.length)addResults(searchRows,'Resultados locales · servicio no disponible');
  else searchFeedback('No se pudo iniciar la búsqueda. Pulsa Buscar para reintentar.');
 }
}
function scheduleSuggestions(){
 syncSearchOverlay();cancelSearchWork();
 var ticket=++searchSeq,q=query.value.trim();
 if(!searchAllowed()){dismissSearch();return}
 var origin=bias(),online=internet(),local=localSuggestions(q),cached=searchCache.get(q,origin,performance.now(),online);
 var provisional=cached||searchCache.prefix(q,origin,performance.now(),online);
 searchRows=searchPolicy.rankedMerge(local,provisional||[],origin,q);
 if(searchRows.length)addResults(searchRows,cached?'Coincidencias recientes · zona actual':provisional?'Coincidencias preliminares · buscando…':'Coincidencias locales');
 else if(q.length>=3)searchFeedback('Buscando lugares cerca de tu posición…');
 else clearResults();
 if(q.length<3||cached)return;
 if(!nativeApp){if(!searchRows.length)searchFeedback('Búsqueda disponible en el APK Android');return}
 var delay=Math.max(300,1300-(performance.now()-lastSearchAt));
 searchTimer=setTimeout(function(){
  searchTimer=null;if(ticket!==searchSeq||!searchAllowed())return;
  lastSearchAt=performance.now();startSearchRequest(ticket,q,true);
 },delay);
}
function receiveSearch(reply,explicit){
 if(!searchAllowed()||!reply||reply.requestId!==searchSeq||searchPolicy.norm(query.value)!==searchPolicy.norm(reply.query||query.value))return;
 var revision=Number(reply.revision)||0;if(revision&&revision<=searchRevision)return;
 if(!searchWatch.accept(reply.requestId,reply.partial===true))return;
 if(revision)searchRevision=revision;
 var q=query.value.trim(),items=reply.ok&&Array.isArray(reply.items)?reply.items:[];
 var req=searchCache.request,partial=reply.partial===true;
 // Cache complete provider data, never an unfinished/failed query.
 if(!partial&&req&&req.id===reply.requestId&&items.length&&!items.some(function(x){return x.source==='TomTom'})&&!reply.offline)searchCache.put(req.q,req.origin,performance.now(),req.online,items);
 searchRows=searchPolicy.rankedMerge(localSuggestions(q),items.length?items:searchRows,bias(),q);
 if(!partial){stopSearchPoll();searchCache.request=null;}
 if(searchRows.length){
  var caption=partial?'Coincidencias disponibles · buscando más…':reply.offline?'Lugares y calles del mapa offline':items.length?'Coincidencias · distancia desde GPS':'Resultados guardados · '+(reply.message||'sin más coincidencias');
  addResults(searchRows,caption);
  if(explicit&&!partial)showStatus('Selecciona el destino para calcular la ruta',true);
 }else searchFeedback(reply.message|| (partial?'Buscando lugares…':'Sin coincidencias. Agrega número, comuna o ciudad.'));
}
window.rushHomeSuggest=function(reply){receiveSearch(reply,false)};
function explicitSearch(){
 if(!searchAllowed()){showStatus('Detén el vehículo o utiliza el modo acompañante habilitado previamente.',true);return}
 query.blur();
 var q=query.value.trim();
 if(q.length<3){showStatus('Escribe al menos tres letras',true);return}
 cancelSearchWork();var ticket=++searchSeq;searchRows=localSuggestions(q);
 if(searchRows.length)addResults(searchRows,'Coincidencias locales · buscando más…');else searchFeedback('Buscando '+q+' en Chile…');
 if(!nativeApp){searchFeedback('Búsqueda disponible al instalar el APK Android');return;}
 startSearchRequest(ticket,q,false);
}
window.rushHomeSearch=function(reply){receiveSearch(reply,true)};
function selectDestination(lat,lon,name,fromSearch,stopId){
 if(!stopped()&&!(fromSearch===true&&searchAllowed())){showStatus('Detén el vehículo antes de fijar destino',true);return}
 if(!valid(lat,lon))return;
 if(route&&destination){
  if(!freshGps()||(!internet()&&!offlineAvailable())||!nativeApp){
   query.value=destination.name;showStatus('No se puede cambiar destino ahora. Se conserva la ruta activa.',true);return;
  }
  if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'cancelled');
  ++routeRequest;clearRequestTimer();routeBusy=false;
  abandonDestinationSwitch();previousRouteOrigin=routeOrigin;
  pendingDestination={lat:lat,lon:lon,name:name||'Destino seleccionado'};
  pendingStopId=Number.isInteger(stopId)?stopId:null;
  lastRouteAt=0;routeRetry.reset();clearResults();requestRoute(false);
  if(!routeBusy){abandonDestinationSwitch();showStatus('Cambio no iniciado. Se conserva la ruta activa.',true)}
  return;
 }
 // Ignorar cualquier respuesta antigua cuando cambia el destino.
 if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'cancelled');++routeRequest;clearRequestTimer();clearSaved();
 backgroundSession(false);clearDriving();routeBusy=false;route=null;offRouteCount=0;currentStep=0;voiceStage='';
 lastGuideStage='';lastGuideStep=-1;closeGuide();
 routeCumulative=[];routeGeometryMeters=0;bestProgressMeters=0;
 routeOptions=[];selectedOption=0;lastTrafficRefresh=0;
 if(altPanel)altPanel.hidden=true;
 if(optionsButton)optionsButton.hidden=true;if(wazeButton)wazeButton.hidden=true;
 hud(null,'pending');if($('rushNavSafety'))$('rushNavSafety').hidden=true;tracker.last=null;if(peek)showing(peek,false);
 host.classList.remove('has-active-route');
 lastRouteAt=0;lastReroute=0;routeOrigin=null;voiceGate=new voicePro.Gate();invalidateQuote();optionsAt=0;routeRetry.reset();
 destination={lat:lat,lon:lon,name:name||'Destino seleccionado'};
 if(window.RushDriveIntelligence)window.RushDriveIntelligence.selected(destination);
 if(window.RushHomeMap)window.RushHomeMap.clearRoute();
 showing(guide,false);
 clearResults();
 showStatus('Destino: '+destination.name+'. Calculando ruta…',false);
 if(freshGps())requestRoute(false);
 else showStatus('Destino listo. Esperando señal GPS reciente para calcular ruta.',false);
}
function routeResultValid(reply){
 return RushNavGeometry.validRoute(reply);
}
function requestRoute(rerouting){
 var target=pendingDestination||destination;
 if(!target||routeBusy||!freshGps())return;
 if(!internet()&&!offlineAvailable()){showStatus(route?'Sin internet: se conserva la ruta calculada.':'Sin internet: configura BRouter y sus segmentos o recupera una ruta guardada.',false);return;}
 if(!nativeApp){showStatus('Cálculo de rutas disponible solo en el APK Android',false);return}
 var now=Date.now();
 if(!routeRetry.ready(retryKey(),performance.now()))return;
 // Límites conservadores de uso para APIs externas; no consultar cada GPS.
 if(now-lastRouteAt<(rerouting?10000:9000))return;
 routeBusy=true;lastRouteAt=now;
 if(window.RushRecovery)window.RushRecovery.event(rerouting?'route_reroute':'route_request',0);
 var token=++routeRequest;if(window.RushNavDiagnostic)window.RushNavDiagnostic.begin(token,!!rerouting);
 clearRequestTimer();requestTimer=setTimeout(function(){if(routeBusy&&routeRequest===token){routeBusy=false;if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(token,'timeout');++routeRequest;routeFailure();showStatus('Proveedor sin respuesta. '+(route?'Se conserva la ruta anterior.':'Reintenta con GPS e internet disponibles.'),false)}},120000);
 showStatus(pendingDestination?'Calculando nuevo destino; se conserva la ruta actual.':rerouting?'Fuera de ruta: recalculando…':'Calculando ruta hacia '+target.name+'…',false);
 var key=ttKey(),flags=preferences();
 var heading=speed>=8&&Date.now()-lastBearingAt<5000?Math.round((lastBearing+360)%360)%360:-1;
 routeOrigin={lat:fix.lat,lon:fix.lon,heading:heading,rerouting:!!rerouting,at:now};
 if(typeof window.Rush.routeHomeDirected==='function'){
  window.Rush.routeHomeDirected(fix.lat,fix.lon,target.lat,target.lon,key||'',flags.tolls,flags.motorways,flags.unpaved,token,heading);
 }else if(key&&typeof window.Rush.routeHomeNavAdvanced==='function'){
  window.Rush.routeHomeNavAdvanced(fix.lat,fix.lon,target.lat,target.lon,
    key,flags.tolls,flags.motorways,flags.unpaved,token);
 }else {
  if((flags.tolls||flags.motorways||flags.unpaved)&&!key)
   showStatus('Sin clave TomTom: restricciones de peajes/autopistas no se aplican a OSRM',true);
  window.Rush.routeHomeNav(fix.lat,fix.lon,target.lat,target.lon,token);
 }
}
window.rushHomeRouteProgress=function(reply){
 if(!reply||reply.requestId!==routeRequest||!routeBusy)return;
 if(reply.message)showStatus(String(reply.message).slice(0,145),false);
};
window.rushHomeRoute=function(reply){
 if(!reply||reply.requestId!==routeRequest||!routeBusy)return;
 clearRequestTimer();routeBusy=false;
 if(!destination)return;
 if(!routeResultValid(reply)){
  if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'failed');routeFailure();
  if(window.RushRecovery)window.RushRecovery.event('route_failed',0);
  showStatus((reply.message||'No se pudo calcular ruta')+
    '. '+(!internet()?'Comprueba BRouter, sus segmentos o recupera una ruta guardada.':'Comprueba conexión y proveedor de rutas.'),false);
  return;
 }
 if(!freshGps()){if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'stale');routeFailure();showStatus('GPS sin actualizar. Se verificará una nueva ruta al recuperar señal.',false);return}
 var candidates=[reply];
 if(Array.isArray(reply.alternatives))reply.alternatives.forEach(function(a){if(routeResultValid(a))candidates.push(a)});
 var expectedDestination=pendingDestination||destination;
 candidates=candidates.filter(function(candidate){return window.RushRouteSwitch.endpointMatches(candidate.geometry,expectedDestination,150)});
 if(!candidates.length){if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'rejected');routeFailure();showStatus('El destino devuelto no coincide. Se conserva la ruta anterior.',true);return}
 if(routeOrigin&&fix){
  var heading=speed>=8&&Date.now()-lastBearingAt<5000?lastBearing:-1;
  candidates=candidates.filter(function(candidate){
   var entry=RushNavGeometry.entry(fix,candidate.geometry,heading,routeOrigin,speed,(Date.now()-routeOrigin.at)/1000);
   if(!entry)return false;candidate._rushEntry=entry;return true;
  });
  if(!candidates.length){if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'rejected');routeFailure();if(window.RushRecovery)window.RushRecovery.event('route_rejected',0);showStatus('Respuesta incompatible con la posición o rumbo actual. Conservando ruta anterior; se reintentará si continúa el desvío.',false);return;}
 }
 if(pendingDestination){
  destination=pendingDestination;pendingDestination=null;previousRouteOrigin=null;
  if(pendingStopId!==null)stopQueue.accept(pendingStopId);pendingStopId=null;refreshNextStop();clearSaved();
  lastSavedAt=0;lastSavedProgress=0;voiceGate=new voicePro.Gate();lastGuideStep=-1;lastGuideStage='';
  query.value=destination.name;
  if(nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech();
  if(window.RushDriveIntelligence)window.RushDriveIntelligence.selected(destination);
 }
 if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'success');routeSuccess();candidates=smart.rank(candidates);optionsAt=Date.now();reply=candidates[0];routeOptions=[reply];
 candidates.slice(1).forEach(function(alt){if(routeOptions.length<3&&routeResultValid(alt))routeOptions.push(alt)});
 routeOptions.forEach(function(item){if(item.traffic)item._rushTrafficAt=routeOrigin&&routeOrigin.at||optionsAt});
 chooseAlternative(0);
 if(window.RushDriveIntelligence)window.RushDriveIntelligence.accepted(destination);
 if(window.RushRecovery)window.RushRecovery.event('route_ready',routeOptions.length);
 host.classList.add('has-active-route');
 showing(status,false);
 if(peek)showing(peek,true);
 if(wazeButton)wazeButton.hidden=false;
 if(reply.warning)showStatus(reply.warning,true);
 if(routeOptions.length>1&&stopped()){
  renderAltButtons();altPanel.hidden=false;
  setTimeout(function(){if(altPanel)altPanel.hidden=true},10500);
 }
 // Do not flush a maneuver already announced by chooseAlternative/updateGuidance.
 if(!voiceStage)speak('Ruta calculada. Comienza la navegación.',true);
};
function describeStep(step){
 if(!step)return {text:'Sigue tu ruta',icon:'↑'};
 var type=String(step.type||'').toLowerCase();
 var m=String(step.modifier||'').toLowerCase();
 var road=String(step.road||'').trim();
 var right=m.indexOf('right')>=0,left=m.indexOf('left')>=0;
 var text=type==='arrive'?'Llegaste a tu destino':
  type==='depart'?'Inicia el recorrido':
  type==='roundabout'||type==='rotary'?'Entra a la rotonda':
  type==='uturn'||m.indexOf('uturn')>=0?'Realiza cambio de sentido':
  left?'Gira a la izquierda':right?'Gira a la derecha':'Continúa por la vía';
 var icon=type==='arrive'?'●':left?'↰':right?'↱':
  type==='roundabout'||type==='rotary'?'⟳':type==='uturn'?'↶':'↑';
 var actual=String(step.text||'').trim();
 return {text:actual||text+(road&&type!=='arrive'?' · '+road:''),icon:icon};
}
function nearestToRoute(point){
 var progress=progressOnRoute(point);
 return progress?progress.offset:Infinity;
}
function externalGpsFresh(){
 return !!(window.RushExternalGps&&window.RushExternalGps.active&&
   window.RushExternalGps.recent&&window.RushExternalGps.hasFix&&
   fix&&fix.source==='iPhone NMEA'&&stability.recent(Date.now(),lastPositionAt,10000));
}
function speak(text,force){
 if(!voiceEnabled||!nativeApp||!window.Rush.speakNavigation)return;
 // El iPhone transmite NMEA RMC sin precisión informada.
 if(!force&&(Date.now()-lastPositionAt>10000||
   !(accuracy<=80||externalGpsFresh())))return;
 window.Rush.speakNavigation(String(text).slice(0,190));
}
function testSpeech(){
 if(!stopped()){showStatus('Estaciona para probar la voz.',true);return}
 if(!nativeApp||typeof window.Rush.speakNavigation!=='function'){
  showStatus('La voz necesita el APK Android',true);return;
 }
 if(window.Rush.testNavigationVoicePro)window.Rush.testNavigationVoicePro();else window.Rush.speakNavigation('Prueba de voz de Rush Launcher. En doscientos metros, gira a la derecha.');
}
window.rushTtsStatus=function(state,message){
 var text=String(message||'').slice(0,140);
 var output=document.getElementById('navTtsStatus');
 if(output)output.textContent=text;
 if(state==='error'){
  host.classList.add('rush-tts-error');
  showStatus(text,true);
  setTimeout(function(){host.classList.remove('rush-tts-error')},6500);
 }else host.classList.remove('rush-tts-error');
};
var testButton=document.getElementById('navTestSpeech');
if(testButton)testButton.addEventListener('click',testSpeech);
var soundButton=document.getElementById('navTestSound');
if(soundButton)soundButton.addEventListener('click',function(){
 if(nativeApp&&typeof window.Rush.testAudioBeep==='function')window.Rush.testAudioBeep();
 else showStatus('Prueba de sonido disponible en Android',true);
});
var diagButton=document.getElementById('navAudioDiag');
if(diagButton)diagButton.addEventListener('click',function(){
 if(nativeApp&&typeof window.Rush.diagnoseAudio==='function')window.Rush.diagnoseAudio();
 else showStatus('Diagnóstico de audio disponible en Android',true);
});
window.rushAudioDiagnostics=function(state,message){
 var diag=document.getElementById('navAudioDiagStatus');
 if(diag)diag.textContent=String(message||'').slice(0,280);
 if(state==='error')showStatus(String(message||'').slice(0,130),true);
};
var androidVoiceTest=document.getElementById('navAndroidVoiceTest');
if(androidVoiceTest)androidVoiceTest.addEventListener('click',function(){
 if(nativeApp&&typeof window.Rush.testAndroidTts==='function')window.Rush.testAndroidTts();
});
var openTtsSettings=document.getElementById('navTtsSettings');
if(openTtsSettings)openTtsSettings.addEventListener('click',function(){
 if(nativeApp&&typeof window.Rush.openTtsSettings==='function')window.Rush.openTtsSettings();
 else showStatus('Ajustes de voz disponibles en Android',true);
});
function updateGuidance(){
 if(!route||!destination||!fix)return;
 if(!freshGps()){
  clearTrafficDetail();refreshTrafficOffer();clearDriving();
  if(voiceStage!=='gps-stale'){voiceStage='gps-stale';if(nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech()}
  hud(null,'gps');write(title,'GPS sin actualizar');write(arrow,'!');
  write(nextDistance,'GPS sin actualizar · última posición');
  if(peek)write(compact,'GPS sin actualizar · ETA pendiente');
  return;
 }
 var prog=progressOnRoute(fix),online=internet(),local=route.provider==='BRouter offline';
 if(prog&&prog.ambiguous){clearTrafficDetail();refreshTrafficOffer();clearDriving();hud(null,'gps');write(arrow,'!');write(title,'Confirmando posición en cruce');write(nextDistance,'Espera nueva lectura GPS');if(peek)write(compact,'Confirmando posición');if(voiceStage!=='ambiguous'){voiceStage='ambiguous';if(nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech();showGuideBriefly()}return;}
 if(prog&&(!prog.matched||prog.offset>RushNavGeometry.deviation(accuracy,externalGpsFresh()))){
  clearTrafficDetail();refreshTrafficOffer();clearDriving();
  hud(null,'offroute');write(arrow,'↯');write(title,'Fuera de la ruta');write(nextDistance,online||offlineAvailable()?'Esperando recálculo':'Sin internet · recálculo no disponible');
  if(peek)write(compact,'↯ Fuera de ruta');
  if(window.RushHomeMap&&window.RushHomeMap.setManeuverDistance)window.RushHomeMap.setManeuverDistance(Infinity);
  if(voiceStage!=='offroute'){voiceStage='offroute';if(nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech();showGuideBriefly()}
  return;
 }
 if(voiceStage==='offroute'||voiceStage==='gps-stale'||voiceStage==='ambiguous')voiceStage='';
 if(prog&&prog.matched&&prog.offset<=35&&Number.isFinite(prog.actualAlong)&&window.RushHomeMap&&window.RushHomeMap.setRouteProgress)
  window.RushHomeMap.setRouteProgress(routeCumulative,Math.min(prog.along,prog.actualAlong));
 if(voiceStage!=='arrived'&&saveToggle&&saveToggle.checked&&prog&&prog.matched&&prog.offset<=35&&coreSession.shouldSave(Date.now(),lastSavedAt,Math.min(prog.along,prog.actualAlong),lastSavedProgress))saveRoute(Math.min(prog.along,prog.actualAlong));
 var destDistance=meters(fix,destination);
 if(destDistance<35&&prog&&routeGeometryMeters-prog.along<100){
  if(window.RushHomeMap&&window.RushHomeMap.setRouteProgress)window.RushHomeMap.setRouteProgress(routeCumulative,routeGeometryMeters);
  trafficOffer=null;clearTrafficDetail();refreshTrafficOffer();clearDriving();if(window.RushHomeMap)window.RushHomeMap.setManeuverDistance(Infinity);hud(null,'arrived');if(peek)write(compact,'● Llegada');
  if(lastGuideStage!=='arrived'){lastGuideStage='arrived';showGuideBriefly()}
  write(arrow,'●');write(title,'Llegaste al destino');
  write(nextDistance,stopQueue.count()?'Llegada · '+stopQueue.count()+' parada(s) pendientes':'Destino alcanzado');
  write(summary,stopQueue.count()?'Estaciona y pulsa → para continuar.':'Finaliza la ruta para continuar sin destino');
  if(voiceStage!=='arrived'){voiceStage='arrived';if(prog.matched&&!prog.ambiguous&&prog.offset<=35&&Number.isFinite(prog.actualAlong)&&routeGeometryMeters-prog.actualAlong<100&&window.RushDriveIntelligence)window.RushDriveIntelligence.arrived(destination);speak('Llegaste a tu destino');clearSaved();backgroundSession(false)}
  refreshNextStop();
  return;
 }
 updateTrafficDetail(prog,online);
 var steps=route.steps||[],peekIcon='↑';
 if(!steps.length){
  clearDriving();write(arrow,'↑');write(title,'Sigue la ruta señalada');
  write(nextDistance,distanceLabel(destDistance)+' hasta destino');
  if(peek)write(compact,'↑ '+distanceLabel(destDistance));
 }else{
  var turn=steps[Math.min(currentStep,steps.length-1)];
  var along=prog?prog.along:0;
  while(currentStep<steps.length-1&&Number.isFinite(stepAlong[currentStep])&&along>stepAlong[currentStep]+22){currentStep++;voiceStage='';}
  // A missing step must not permanently block the remaining instructions.
  // Advance past it only after a later located maneuver is already passed.
  if(!Number.isFinite(stepAlong[currentStep])){var nextLocated=currentStep+1;while(nextLocated<steps.length&&!Number.isFinite(stepAlong[nextLocated]))nextLocated++;if(nextLocated<steps.length-1&&along>stepAlong[nextLocated]+22){currentStep=nextLocated+1;voiceStage='';while(currentStep<steps.length-1&&Number.isFinite(stepAlong[currentStep])&&along>stepAlong[currentStep]+22)currentStep++;}}
  // Do not speak or present lane guidance for a maneuver that cannot be located.
  if(!Number.isFinite(stepAlong[currentStep])){clearDriving();write(arrow,'↑');write(title,'Sigue la ruta señalada');write(nextDistance,'Posición de maniobra sin confirmar');if(peek)write(compact,'Sigue la ruta');hud(etaForCurrentFix(),'active',online,local);if(window.RushHomeMap)window.RushHomeMap.setManeuverDistance(Infinity);if(voiceStage!=='unlocated'){voiceStage='unlocated';if(nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech()}return;}
  turn=steps[currentStep];
  var d=Number.isFinite(stepAlong[currentStep])?Math.max(0,stepAlong[currentStep]-along):meters(fix,turn);
  if(window.RushHomeMap&&window.RushHomeMap.setManeuverDistance)window.RushHomeMap.setManeuverDistance(d,turn.type);
  drivingDetails(turn,d,!!(prog&&prog.matched&&prog.offset<=20&&prog.turn<=45&&Number.isFinite(speed)&&speed>=5&&Date.now()-speedAt<6000&&Date.now()-lastBearingAt<5000&&(accuracy<=25||externalGpsFresh())));
  lastStepDistance=d;
  var message=describeStep(turn);
  write(arrow,message.icon);write(title,message.text);
  write(nextDistance,distanceLabel(d)+' para maniobra');
  peekIcon=message.icon;
  var guideStage=d<=50?'imminent':d<=160?'near':d<=440?'upcoming':'cruise';
  // Mostrar indicación solo cuando cambia el giro o se entra en un tramo
  // próximo: no volver a abrir el cartel con cada lectura GPS (1Hz).
  if(currentStep!==lastGuideStep||
     (guideStage!==lastGuideStage&&guideStage!=='cruise')){
   lastGuideStep=currentStep;lastGuideStage=guideStage;
   showGuideBriefly();
  }else{lastGuideStep=currentStep;lastGuideStage=guideStage}

  if(voiceEnabled && speed>1 && Date.now()-speedAt<6000 && (accuracy<=70||externalGpsFresh())){
   var stage=voicePro.adaptiveStage(d,speed,voiceStage,voiceConfig.mode,voiceConfig.frequency,wazeEarlyOn);
   if(stage&&voiceGate.accept(turn,stage,Date.now(),d)){
    voiceStage=stage;
    if(voiceConfig.mode==='waze'&&stage==='near'){if(nativeApp&&window.Rush.speakWazeEarly&&Date.now()-lastPositionAt<=10000)window.Rush.speakWazeEarly(String(turn.type||''),String(turn.modifier||''),d);}
     else if(nativeApp&&typeof window.Rush.speakRushPro==='function'&&Date.now()-lastPositionAt<=10000)
     window.Rush.speakRushPro(String(turn.type||''),String(turn.modifier||''),d,voicePro.phrase(turn,d));
    else if(nativeApp&&typeof window.Rush.speakRushManeuver==='function'&&Date.now()-lastPositionAt<=10000)
     window.Rush.speakRushManeuver(String(turn.type||''),String(turn.modifier||''),d);
    else speak((stage==='short'?'En '+distanceLabel(d)+', ':'En aproximadamente '+distanceLabel(d)+', ')
      +message.text);
   }
  }
 }
 var eta=etaForCurrentFix();
 if(eta){
  hud(eta,'active',online,local);
  var now=Date.now(),quoteUsable=online&&quotePosition(prog,now)!==null,initialUsable=online&&traffic.fresh(initialTrafficAt,now,360000);
  if(route.traffic&&online)write($('rushNavMetricState'),quoteUsable?'ETA TomTom · consulta reciente':initialUsable?'ETA TomTom · inicial':'ETA estimada · sin tráfico reciente');
  var remaining=distanceLabel(eta.meters);
  if(peek)write(compact,peekIcon+' '+remaining+' · '+(online?'ETA ':'aprox. ')+eta.time+(!online?' · OFFLINE':'')+(local&&online?' · LOCAL':''));
  write(summary,'Restan '+remaining+' · '+eta.minutes+
    ' min · llegada estimada '+eta.time+
    (route.traffic&&quoteUsable?' · ETA tráfico actualizada':route.traffic&&initialUsable?' · tráfico TomTom inicial':' · sin tráfico actualizado')+
    (!quoteUsable&&route.traffic&&initialUsable&&Number(route.trafficDelaySeconds)>30?' · demora inicial +'+minLabel(route.trafficDelaySeconds):''));
 }else{
  hud(null,'pending');
  var km=(Number(route.meters)||0)/1000;
  var minutes=Math.round((Number(route.seconds)||0)/60);
  if(peek)write(compact,peekIcon+' '+km.toFixed(1)+' km');
  write(summary,km.toFixed(1)+' km · '+minutes+' min estimados');
 }
}
function refreshHealth(){
 var gps=freshGps(),online=internet(),change=health.sample(gps,online);
 if(change.lost){snapGate.reset();deviationGate.reset();snapFix=null;offRouteCount=0;lastOffRouteSampleAt=0;invalidateQuote();}
 if(change.netLost){invalidateQuote();quoteMessage('Internet no disponible · cotización descartada.');}
 if(change.netReturned){quoteMessage('Internet recuperado · ruta conservada.');}
 write($('rushStabilityLive'),'GPS '+(gps?'reciente':'sin actualizar')+' · cortes '+health.gaps+' · recuperaciones '+health.recoveries+' · pérdidas de internet '+health.netLosses);
 return {gps:gps,online:online};
}
function updateFix(lat,lon,acc,source){
 if(!valid(lat,lon))return;
 var nowFix=Date.now();if(lastPositionAt&&!stability.recent(nowFix,lastPositionAt,10000)){refreshHealth();snapGate.reset();deviationGate.reset();snapFix=null;offRouteCount=0;}
 if(fix&&fix.source!==source){snapGate.reset();deviationGate.reset();snapFix=null;offRouteCount=0;lastOffRouteSampleAt=0;invalidateQuote();}
 fix={lat:lat,lon:lon,source:source};accuracy=RushNavGeometry.knownAccuracy(acc);lastPositionAt=nowFix;refreshHealth();
 if(destination&&!route&&!routeBusy){
  requestRoute(false);
 }
 if(route){
  updateGuidance();var progress=progressOnRoute(fix),now=Date.now(),headingFresh=now-lastBearingAt<5000&&now-speedAt<6000;
  snapFix=freshGps()&&snapGate.sample(progress,now,speed,accuracy,externalGpsFresh()&&!Number.isFinite(accuracy),headingFresh)?fix:null;
  safetyUpdate(progress,freshGps());
  if(!(progress&&progress.ambiguous)&&freshGps()&&(accuracy<=65||externalGpsFresh())&&Number.isFinite(speed)&&Date.now()-speedAt<6000&&speed>=5){
   var off=nearestToRoute(fix);
   // Un fix NMEA RMC reciente basta para detectar desvío. Cuatro
   // lecturas consecutivas evitan rerutas por un único salto de GPS.
   if(Date.now()-lastOffRouteSampleAt>=650){
     if(Date.now()-lastOffRouteSampleAt>4000)offRouteCount=0;
     offRouteCount=off>RushNavGeometry.deviation(accuracy,externalGpsFresh())?offRouteCount+1:0;lastOffRouteSampleAt=Date.now();
    }
   var sustained=deviationGate.sample(now,fix,off>RushNavGeometry.deviation(accuracy,externalGpsFresh()),speed,headingFresh);
   if(offRouteCount>=4&&sustained&&(internet()||offlineAvailable())&&!routeBusy&&Date.now()-lastReroute>12000){
    if(routeRetry.ready(retryKey(),performance.now())){offRouteCount=0;deviationGate.reset();lastReroute=Date.now();requestRoute(true);}
   }
  }else {offRouteCount=0;deviationGate.reset();}
  // Traffic quotes never replace the active route.
  if(!document.hidden)maybeQuote();
 }
}
function updateSpeed(kmh,bearing){
 speed=Number.isFinite(kmh)&&kmh>=0?kmh:NaN;speedAt=Date.now();
 if(Number.isFinite(bearing)&&speed>=8){lastBearing=bearing;lastBearingAt=Date.now();}
 var locked=!stopped();
 if(locked&&altPanel)altPanel.hidden=true;
 refreshTrafficOffer();
 refreshSearchLock();
}
function cancelRoute(){
 pendingDestination=null;previousRouteOrigin=null;pendingStopId=null;queueMode=false;stopQueue.clear();if(nextStop)nextStop.hidden=true;
 backgroundSession(false);clearDriving(); if(window.RushDriveIntelligence)window.RushDriveIntelligence.cancelled();
 if(window.RushNavDiagnostic)window.RushNavDiagnostic.finish(routeRequest,'cancelled');++routeRequest;voiceGate=new voicePro.Gate();invalidateQuote();optionsAt=0;routeRetry.reset();write(retryStatus,'Sin cálculo pendiente.');clearRequestTimer();clearSaved();destination=null;route=null;routeBusy=false;
 currentStep=0;voiceStage='';offRouteCount=0;
 routeCumulative=[];routeGeometryMeters=0;bestProgressMeters=0;
 routeOptions=[];selectedOption=0;lastTrafficRefresh=0;
 if(altPanel)altPanel.hidden=true;
 if(optionsButton)optionsButton.hidden=true;
 if(window.RushHomeMap)window.RushHomeMap.clearRoute();
 closeGuide();if(peek)showing(peek,false);
 lastGuideStage='';lastGuideStep=-1;
 cancelSearchWork();++searchSeq;searchOpen=false;host.classList.remove('has-active-route');if($('rushNavSafety'))$('rushNavSafety').hidden=true;tracker.last=null;hud(null,'pending');clearResults();query.value='';if(wazeButton)wazeButton.hidden=true;
 showStatus('Modo conducción sin destino · mapa y GPS activos',true);
 if(nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech();
}
function pickCoordinate(lat,lon){
 if(!stopped()){showStatus('Selecciona destinos únicamente con el vehículo detenido',true);return}
 selectDestination(lat,lon,'Punto seleccionado');
}
voiceButton.addEventListener('click',function(){
 voiceEnabled=!voiceEnabled;
 syncVoiceButton();
 try{localStorage.setItem('rush_home_voice',voiceEnabled?'yes':'no')}catch(e){}
 if(!voiceEnabled&&nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech();
 if(voiceEnabled)testSpeech();
});
finish.addEventListener('click',cancelRoute);
query.addEventListener('input',scheduleSuggestions);
query.addEventListener('focus',function(){
 searchOpen=true;syncSearchOverlay();
 scheduleSuggestions();
});
query.addEventListener('blur',function(){
 // Pequeño margen para que el toque sobre un resultado no cambie el layout
 // antes de procesarse el click.
 setTimeout(syncSearchOverlay,250);
});
query.addEventListener('keydown',function(e){
 if(e.key==='Enter'){e.preventDefault();explicitSearch()}
 if(e.key==='Escape')dismissSearch()
});
find.addEventListener('click',explicitSearch);
document.addEventListener('click',function(event){
 if(!query.contains(event.target)&&!results.contains(event.target)&&!find.contains(event.target)&&
    !(changeDest&&changeDest.contains(event.target))&&!(closeSearch&&closeSearch.contains(event.target))&&
    (searchOpen||!results.hidden))dismissSearch();
});
var originalPos=window.rushPosition;
window.rushPosition=function(lat,lon,acc,source){
 updateFix(lat,lon,acc,source);
 if(typeof originalPos==='function')originalPos(lat,lon,acc,source);
};
var originalSpeed=window.rushGpsData;
window.rushGpsData=function(kmh,bearing){
 if(typeof originalSpeed==='function')originalSpeed(kmh,bearing);
 updateSpeed(kmh,bearing);
};
window.RushHomeNavigation={
 showGuide:showGuideBriefly,
 pickCoordinate:pickCoordinate,clearRoute:cancelRoute,
 choose:selectDestination,getDestination:function(){return destination},
 acceptShared:function(d){
  if(!stopped()||!d||typeof d.label!=='string'||d.label.length<3||d.label.length>100)return false;
  if(d.coordinates===true){
   if(!valid(d.lat,d.lon)||(d.lat===0&&d.lon===0))return false;
   if(route&&destination&&(!freshGps()||(!internet()&&!offlineAvailable())||!nativeApp))return false;
   if(window.rushExternalNav)window.rushExternalNav('home');
   dismissSearch();selectDestination(d.lat,d.lon,d.label,false);return true;
  }
  if(d.coordinates!==false)return false;
  if(window.rushExternalNav)window.rushExternalNav('home');
  dismissSearch();queueMode=false;searchOpen=true;query.value=d.label;syncSearchOverlay();explicitSearch();return true;
 },
 visualPosition:function(lat,lon,acc){
  if(!route||!fix||snapFix!==fix||fix.lat!==lat||fix.lon!==lon||!freshGps()||!Number.isFinite(speed)||speed<8||Date.now()-speedAt>6000||Date.now()-lastBearingAt>5000)return null;
  var p=progressOnRoute(fix);if(!p||!p.matched||p.index<1||p.offset>12||p.turn>30)return null;
  var a=route.geometry[p.index-1],b=route.geometry[p.index],q=RushNavGeometry.project(fix,a,b);
  if(q.fraction<.03||q.fraction>.97)return null;
  return {lat:a[1]+(b[1]-a[1])*q.fraction,lon:a[0]+(b[0]-a[0])*q.fraction};
 },
 searchVoice:function(q){if(!stopped()||typeof q!=='string'||q.trim().length<3||q.length>100)return false;queueMode=false;searchOpen=true;query.value=q.trim();syncSearchOverlay();explicitSearch();return true;},
 etaMessage:function(){if(!route||!freshGps())return 'Sin ruta o posición reciente para estimar la llegada.';var e=etaForCurrentFix();return e&&e.offset<=35?'Quedan aproximadamente '+distanceLabel(e.meters)+' y '+Math.max(0,e.minutes)+' minutos.':'Posición en ruta no confirmada; tiempo pendiente.';},
 isActive:function(){return !!route}
};
if($('rushStabilityTest'))$('rushStabilityTest').onclick=function(){if(!stopped()){write($('rushStabilityResult'),'Estaciona con velocidad confirmada para la autoprueba.');return}var results=stability.simulation();write($('rushStabilityResult'),results.filter(function(r){return r.ok}).length+'/'+results.length+' pruebas aisladas aprobadas · '+results.map(function(r){return (r.ok?'✓ ':'✕ ')+r.name}).join(' · '));};
setInterval(function(){var h=refreshHealth();refreshSearchLock();if(destination&&!route&&!routeBusy&&freshGps())requestRoute(false);if(!route)return;var offline=!h.online;if(offline!==navOffline){navOffline=offline;if(offline)showStatus(offlineAvailable()?'Modo offline: BRouter disponible si tiene segmentos; sin tráfico actualizado.':'Modo offline: conserva la ruta calculada, sin tráfico ni recálculo.',false);else showStatus('Internet recuperado · ruta activa conservada',true);}refreshTrafficOffer();if(!h.gps||offline)clearTrafficDetail();else updateTrafficDetail(progressOnRoute(fix),true);if(h.gps&&offline){var p=progressOnRoute(fix);if(p&&p.matched&&!p.ambiguous)hud(etaForCurrentFix(),'active',false,route.provider==='BRouter offline');}if(!h.gps){clearDriving();safetyUpdate(null,false);if(voiceStage!=='gps-stale'){voiceStage='gps-stale';if(nativeApp&&window.Rush.stopNavigationSpeech)window.Rush.stopNavigationSpeech()}hud(null,'gps');write(title,'GPS sin actualizar');write(arrow,'!');write(nextDistance,'GPS sin actualizar · última posición');if(peek)write(compact,'GPS sin actualizar');}},4000);
if(typeof MutationObserver==='function')new MutationObserver(function(){if(changeDest)changeDest.hidden=!host.classList.contains('has-active-route')}).observe(host,{attributes:true,attributeFilter:['class']});
document.addEventListener('visibilitychange',function(){if(document.hidden){passenger=false;if(passengerToggle)passengerToggle.checked=false;dismissSearch();write(passengerStatus,'Modo acompañante desactivado al salir de Rush.')}else refreshSearchLock()});
refreshSearchLock();
if(!nativeApp)showStatus('La búsqueda y rutas requieren instalar Rush Launcher en el Carlinkit',false);
})();
