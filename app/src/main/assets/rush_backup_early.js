(function(root){
'use strict';
var keys=['rush_weather','rush_weather_4154','rush_drive_ui','rush_traffic_enabled_420','rush_home_voice','rush_save_osm_route','rush_nav_avoid_tolls','rush_nav_avoid_motorways','rush_nav_avoid_unpaved','rush_map_3d_4203','rush_os_lite','rush_os_prev3d','rush_voice_read','rush_theme','rush_map_style','rush_map_provider_420','rush_ui_style_v1','rush_ui_accent_v1','rush_user_name','rush_vehicle_tank_l'];
function snapshot(storage){var out={};keys.forEach(function(k){var v=storage.getItem(k);if(v!==null)out[k]=v});return out}
function restore(storage,input){
 var previous=snapshot(storage),changed=[];
 try{
  keys.forEach(function(k){
   if(!Object.prototype.hasOwnProperty.call(input,k))return;
   if(typeof input[k]!=='string')throw Error('invalid type');
   changed.push(k);storage.setItem(k,input[k]);if(storage.getItem(k)!==input[k])throw Error('write failed');
  });
  if(input.rush_theme){changed.push('rush_theme_auto_4171');storage.setItem('rush_theme_auto_4171','yes')}
  if(input.rush_weather){changed.push('rush_weather_4154');storage.setItem('rush_weather_4154','yes')}
  return true;
 }catch(e){
  changed.forEach(function(k){try{if(Object.prototype.hasOwnProperty.call(previous,k))storage.setItem(k,previous[k]);else storage.removeItem(k)}catch(ignored){}});
  return false;
 }
}
var api={snapshot:snapshot,restore:restore};
if(typeof module!=='undefined'&&module.exports){module.exports=api;return}
root.RushBackupWeb=api;
try{
 var R=root.Rush,raw=R&&R.backupPendingWeb?R.backupPendingWeb():'';
 if(raw){var ok=restore(localStorage,JSON.parse(raw));root.rushBackupEarlyResult=ok&&R.backupWebApplied()?'Preferencias restauradas.':'Restauración de pantalla no confirmada; conserva tu respaldo.'}
}catch(e){root.rushBackupEarlyResult='Restauración de pantalla no confirmada.'}
})(typeof window!=='undefined'?window:this);
