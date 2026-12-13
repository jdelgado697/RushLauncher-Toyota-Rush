(function(root){
'use strict';
// Deterministic limit: three layer retries per sustained incident, 45 s apart.
function Gate(grace,cooldown,limit){this.grace=grace;this.cooldown=cooldown;this.limit=limit;this.reset()}
Gate.prototype.reset=function(){this.badSince=null;this.goodSince=null;this.last=null;this.attempts=0;this.clock=null};
Gate.prototype.update=function(now,bad){
 if(!Number.isFinite(now))return false;
 if(this.clock!==null&&now<this.clock){this.badSince=null;this.goodSince=null;this.last=now}
 this.clock=now;
 if(!bad){this.badSince=null;if(this.goodSince===null)this.goodSince=now;if(now-this.goodSince>=this.cooldown){this.attempts=0;this.last=null}return false}
 this.goodSince=null;if(this.badSince===null)this.badSince=now;
 if(now-this.badSince<this.grace||this.attempts>=this.limit||(this.last!==null&&now-this.last<this.cooldown))return false;
 this.last=now;this.attempts++;return true;
};
if(typeof module!=='undefined'&&module.exports){module.exports=Gate;return}
var $=function(id){return document.getElementById(id)},R=root.Rush;
if(!$('rushRecoverySettings')||!R)return;
var toggle=$('recoveryEnabled'),gate=new Gate(15000,45000,3),lastMap='',lastRows='',enabled=false,hasState=false;
function event(code,value){try{if(typeof R.recoveryEvent==='function')R.recoveryEvent(code,value||0)}catch(e){}}
root.RushRecovery={event:event};
var labels={session_start:'Inicio de sesión',page_ready:'Interfaz cargada',network_ok:'Internet validado',network_unavailable:'Internet sin validar',nmea_ok:'GPS iPhone recuperado',nmea_unavailable:'GPS iPhone sin posición reciente',nmea_reconnect:'Reconexión GPS adicional',obd_ok:'Datos ECU recientes',obd_unavailable:'Sin datos ECU recientes',obd_reconnect:'Comprobar reconexión OBD',ui_ok:'Interfaz responde',ui_unavailable:'Sin pulso de interfaz reciente',memory_ok:'Sin presión de memoria',memory_unavailable:'Presión de memoria Android',storage_ok:'Espacio disponible suficiente',storage_unavailable:'Menos de 256 MiB libres',map_no_tiles:'Sin teselas cargadas',map_partial:'Mapa parcialmente cargado',map_recovered:'Teselas recuperadas',map_retry:'Recuperación de capa cartográfica',map_render_error:'Excepción de renderizado',map_manual:'Recuperación manual de mapa',route_request:'Solicitud de ruta',route_reroute:'Recálculo de ruta',route_failed:'Proveedor no devolvió ruta válida',route_rejected:'Ruta incompatible con posición/rumbo',route_ready:'Ruta aceptada',js_error:'Error de JavaScript',renderer_gone:'Proceso gráfico detenido',renderer_manual_reopen:'Reapertura manual',recovery_enabled:'Recuperación habilitada',recovery_disabled:'Recuperación adicional deshabilitada',spotify_check:'Consulta de Spotify'};
root.rushRecoveryState=function(s){
 if(!s)return;enabled=!!s.enabled;hasState=true;toggle.checked=enabled;
 var tiles=s.mapTotal<0?'Mapa no visible':s.mapReady+'/'+s.mapTotal+' teselas cargadas';
 $('recoveryHealth').textContent=tiles+' · '+(s.heartbeatAge==null?'Sin pulso reciente':s.heartbeatAge+' s desde último pulso')+' · '+s.count+' eventos'+(s.writeOk?'':' · Error guardando registro');
 var rows=JSON.stringify(s.recent||[]);if(rows===lastRows)return;lastRows=rows;
 var host=$('recoveryEvents');host.textContent='';
 (s.recent||[]).forEach(function(item){var p=document.createElement('p');p.textContent=new Date(Number(item.at)).toLocaleString('es-CL')+' · '+(labels[item.code]||item.code)+(item.value>0?' ('+item.value+')':'');host.appendChild(p)});
 if(!host.children.length)host.textContent='Sin eventos registrados.';
};
function monitor(){
 if(document.hidden){gate.badSince=null;gate.goodSince=null;return}
 var m=root.RushHomeMap,stats=m&&m.recoveryStats?m.recoveryStats():{visible:false,ready:-1,total:-1};
 try{R.recoveryHeartbeat(stats.ready,stats.total)}catch(e){}
 if(!stats.visible){gate.badSince=null;gate.goodSince=null;return}
 var covered=Number.isFinite(stats.covered)?stats.covered:stats.ready;
 var bad=stats.fault||(stats.total>0&&covered/stats.total<.55);
 var state=covered===0?'map_no_tiles':stats.ready<stats.total?'map_partial':'map_recovered';
 if(state!==lastMap){event(state,Math.max(0,stats.total-stats.ready));lastMap=state}
 if(hasState&&enabled&&gate.update(performance.now(),bad)&&m&&m.recoverLayer){event('map_retry',gate.attempts);m.recoverLayer()}
}
var lastJsError=null;
function reportJsError(){var now=performance.now();if(lastJsError!==null&&now-lastJsError<5000)return;lastJsError=now;event('js_error',0)}
root.addEventListener('error',function(e){if(e&&typeof e.message==='string')reportJsError()});
root.addEventListener('unhandledrejection',reportJsError);
toggle.onchange=function(){enabled=toggle.checked;gate.reset();R.recoveryEnable(enabled)};
$('recoveryMap').onclick=function(){if(root.RushHomeMap&&root.RushHomeMap.recoverLayer){event('map_manual',0);root.RushHomeMap.recoverLayer();gate.reset()}};
$('recoveryServices').onclick=function(){if(R.refreshCoreHealth)R.refreshCoreHealth()};
$('recoverySpotify').onclick=function(){R.recoverySpotify()};
$('recoveryExport').onclick=function(){R.recoveryExport()};
$('recoveryClear').onclick=function(){if(root.confirm('¿Borrar solo el registro técnico? Los viajes y configuraciones se conservan.'))R.recoveryClear()};
R.recoveryRefresh();monitor();setInterval(monitor,5000);
})(typeof window!=='undefined'?window:this);
