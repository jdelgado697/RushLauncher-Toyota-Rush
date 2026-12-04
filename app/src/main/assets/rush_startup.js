(function(){
'use strict';
var R=window.Rush,$=function(id){return document.getElementById(id)};
if(!R)return;
window.rushStartupSettings=function(s){if(!s)return;$('startupProjection').checked=!!s.projection;$('startupMusic').checked=!!s.music;};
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
$('startupSpotifyList').onclick=function(){R.listStartupSpotify()};
$('startupSpotifyDevice').onchange=function(){R.selectStartupSpotify(this.value)};
$('startupSpotifyTest').onclick=function(){R.testStartupSpotify()};
})();