(function(root){
'use strict';
var keys=['rush_weather','rush_weather_4154','rush_drive_ui','rush_traffic_enabled_420','rush_home_voice','rush_save_osm_route','rush_nav_avoid_tolls','rush_nav_avoid_motorways','rush_nav_avoid_unpaved','rush_map_3d_4203','rush_os_lite','rush_os_prev3d','rush_voice_read','rush_theme','rush_map_style','rush_map_provider_420','rush_ui_style_v1','rush_ui_accent_v1','rush_user_name','rush_vehicle_tank_l','rush_vehicle_tire_history_v2','rush_performance_v1','rush_smart_dock_a','rush_smart_dock_b','rush_smart_widget','rush_traffic_quote_v1','rush_nav_voice_mode','rush_nav_voice_volume','rush_nav_voice_frequency','rush_nav_voice_duck','rush_nav_map_theme','rush_safety_speed','rush_safety_tolerance','rush_safety_curve','rush_safety_rest'];
var careKey='rush_vehicle_tire_history_v2',legacyKey='rush_vehicle_manual_tires_v1';
function normalizeCare(raw){
 if(typeof raw!=='string'||raw.length>4096)throw Error('invalid history size');
 var data=JSON.parse(raw),ks=['FL','FR','RL','RR'];
 if(!data||!Number.isInteger(data.days)||data.days<7||data.days>90||!Array.isArray(data.records)||data.records.length>24)throw Error('invalid history');
 var seen=new Set(),rows=data.records.map(function(r){
  if(!r||!Number.isInteger(r.at)||r.at<946684800000||r.at>4102444800000||seen.has(r.at)||!r.psi)throw Error('invalid record');
  seen.add(r.at);var psi={};ks.forEach(function(k){var p=r.psi[k];if(typeof p!=='number'||!Number.isFinite(p)||p<5||p>100)throw Error('invalid PSI');psi[k]=p});
  return {at:r.at,psi:psi};
 }).sort(function(a,b){return b.at-a.at});
 return JSON.stringify({days:data.days,records:rows});
}
function snapshot(storage){
 var out={};keys.forEach(function(k){var v=storage.getItem(k);if(v!==null)out[k]=v});
 if(!Object.prototype.hasOwnProperty.call(out,careKey)){
  var legacy=storage.getItem(legacyKey);
  out[careKey]=JSON.stringify({days:30,records:legacy===null?[]:[JSON.parse(legacy)]});
 }
 out[careKey]=normalizeCare(out[careKey]);return out;
}
function restore(storage,input){
 var previous={},changed=[];
 function write(k,v){if(!Object.prototype.hasOwnProperty.call(previous,k))previous[k]=storage.getItem(k);changed.push(k);storage.setItem(k,v);if(storage.getItem(k)!==v)throw Error('write failed')}
 try{
  keys.forEach(function(k){
   if(!Object.prototype.hasOwnProperty.call(input,k))return;
   if(typeof input[k]!=='string')throw Error('invalid type');
   write(k,k===careKey?normalizeCare(input[k]):input[k]);
  });
  if(input.rush_theme)write('rush_theme_auto_4171','yes');
  if(input.rush_weather)write('rush_weather_4154','yes');
  return true;
 }catch(e){
  changed.reverse().forEach(function(k){try{if(previous[k]!==null)storage.setItem(k,previous[k]);else storage.removeItem(k)}catch(ignored){}});
  return false;
 }
}
var api={snapshot:snapshot,restore:restore,normalizeCare:normalizeCare};
if(typeof module!=='undefined'&&module.exports){module.exports=api;return}
root.RushBackupWeb=api;
try{
 var R=root.Rush,raw=R&&R.backupPendingWeb?R.backupPendingWeb():'';
 if(raw){var ok=restore(localStorage,JSON.parse(raw));root.rushBackupEarlyResult=ok&&R.backupWebApplied()?'Preferencias restauradas.':'Restauración de pantalla no confirmada; conserva tu respaldo.'}
}catch(e){root.rushBackupEarlyResult='Restauración de pantalla no confirmada.'}
})(typeof window!=='undefined'?window:this);
