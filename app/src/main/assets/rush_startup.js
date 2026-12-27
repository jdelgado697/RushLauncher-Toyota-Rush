(function(){
'use strict';
var R=window.Rush,$=function(id){return document.getElementById(id)};
if(!R)return;
window.rushFastBootState=function(s){
 var el=$('rushFastBootStatus');if(!el||!s)return;
 var time=s.visualConfirmed?'Vista preparada: '+(s.visualMs/1000).toFixed(2)+' s':s.pageMs>=0?'Página lista: '+(s.pageMs/1000).toFixed(2)+' s (vista sin confirmar)':'Midiendo…';
 el.textContent='Fast Boot · '+time+' · servicios '+(s.services?'activados':'pendientes')+' · destinos '+(s.destinations?'listos':'preparando')+' · mapa '+(s.map?'listo':'preparando')+'. Desde apertura de Rush, no desde encendido.';
};
window.rushStartupSettings=function(s){if(!s)return;if($('startupHomeStatus'))$('startupHomeStatus').textContent=s.homeSelected?'Rush es la pantalla de inicio de Android':'Rush aún no es el inicio predeterminado';if($('startupHomeConfigure'))$('startupHomeConfigure').textContent=s.homeSelected?'Rush ya configurado como inicio':'Elegir Rush como inicio predeterminado';$('startupProjection').checked=!!s.projection;$('startupMusic').checked=!!s.music;$('startupWake').checked=!!s.wake;if($('startupOpenSpotify'))$('startupOpenSpotify').checked=!!s.openSpotify;if($('spotifyTransferLocal'))$('spotifyTransferLocal').checked=!!s.spotifyTransferLocal;if($('spotifyFallback')&&document.activeElement!==$('spotifyFallback'))$('spotifyFallback').value=s.spotifyFallback||'';if($('startupOpenStatus'))$('startupOpenStatus').textContent=s.openStatus||'Pendiente';if($('spotifyLocalState'))$('spotifyLocalState').textContent=s.spotifyLocal?'Spotify Local activado':'Spotify Connect / Local no autorizado';if($('spotifyLocalFingerprint'))$('spotifyLocalFingerprint').textContent=(s.spotifyPackage||'cl.rush.launcher.ota')+' · SHA-1: '+(s.spotifySha1||'no disponible');if($('startupMediaAccessState'))$('startupMediaAccessState').textContent=s.mediaAccess?'Acceso multimedia autorizado':'Acceso multimedia opcional · autoriza para recuperar carátulas y sesiones locales';var state=$('startupMultimediaState');if(state)state.textContent='Sesión · Spotify '+(s.musicDispatched?'solicitud registrada':'pendiente')+' · AutoKit '+(s.projectionDispatched?'solicitud registrada':s.projection?'pendiente':'adicional desactivado')+'. No confirma conexión del firmware.';};
window.rushStartupSpotifyState=function(s){
 if(!s)return;var select=$('startupSpotifyDevice');
 $('startupSpotifyStatus').textContent=String(s.message||'');
 if(Array.isArray(s.devices)){
  select.textContent='';var none=document.createElement('option');none.value='';none.textContent='Seleccionar dispositivo';select.appendChild(none);
  s.devices.forEach(function(d){var option=document.createElement('option');option.value=String(d.id);option.textContent=String(d.name);select.appendChild(option)});
 }
 if(s.selected&&!Array.from(select.options).some(function(o){return o.value===s.selected})){
  var saved=document.createElement('option');saved.value=s.selected;saved.textContent=(s.selectedName||'Dispositivo guardado')+' (guardado)';select.appendChild(saved);
 }
 select.value=s.selected||'';
};
$('startupProjection').onchange=function(){R.setStartupOption('projection',this.checked)};
$('startupMusic').onchange=function(){R.setStartupOption('music',this.checked)};
$('startupWake').onchange=function(){R.setStartupOption('wake',this.checked)};
if($('startupOpenSpotify'))$('startupOpenSpotify').onchange=function(){R.setStartupOption('openSpotify',this.checked)};
if($('spotifyTransferLocal'))$('spotifyTransferLocal').onchange=function(){R.setStartupOption('spotifyTransferLocal',this.checked)};
if($('spotifyFallbackSave'))$('spotifyFallbackSave').onclick=function(){R.setSpotifyFallback($('spotifyFallback').value)};
if($('startupHomeConfigure'))$('startupHomeConfigure').onclick=function(){R.open('enableHome')};
if($('startupMediaAccess'))$('startupMediaAccess').onclick=function(){if(R.requestSpotifySessionAccess)R.requestSpotifySessionAccess()};
if($('startupSpotifyAutoTest'))$('startupSpotifyAutoTest').onclick=function(){R.testSpotifyAutoOpen()};
window.rushCoreHealth=function(s){if(!s)return;[['coreNetwork','Red',s.network],['coreGps','GPS',s.gps],['coreObd','OBD',s.obd],['coreCan','CAN',s.can],['coreSpotify','Spotify',s.spotify],['coreProjection','Proyección',s.projection]].forEach(function(a){$(a[0]).textContent=a[1]+': '+(a[2]||'Sin datos')})};
$('coreRefresh').onclick=function(){R.refreshCoreHealth()};$('coreExportCan').onclick=function(){R.exportCoreCan()};$('coreImportCan').onclick=function(){R.importCoreCan()};
$('startupSpotifyList').onclick=function(){R.listStartupSpotify()};
$('startupSpotifyDevice').onchange=function(){R.selectStartupSpotify(this.value)};
$('startupSpotifyTest').onclick=function(){R.testStartupSpotify()};
if($('spotifyLocalAuthorize'))$('spotifyLocalAuthorize').onclick=function(){R.authorizeSpotifyLocal()};
if($('spotifyLocalDisable'))$('spotifyLocalDisable').onclick=function(){R.disableSpotifyLocal()};
})();
