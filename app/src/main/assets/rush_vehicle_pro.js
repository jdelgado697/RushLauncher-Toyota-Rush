(function(root){
'use strict';
function num(v,lo,hi){return typeof v==='number'&&Number.isFinite(v)&&v>=lo&&v<=hi}
function recent(frame,key,ageKey,elapsed,lo,hi,maxAge){
 if(!frame||!num(elapsed,0,maxAge)||!num(frame[key],lo,hi)||!num(frame[ageKey],0,maxAge)||frame[ageKey]+elapsed>maxAge)return null;
 return frame[key];
}
function economy(trips){
 var km=0,liters=0,estimated=false,count=0;
 (Array.isArray(trips)?trips:[]).slice(0,30).forEach(function(t){
  if(!t||!num(t.km,1,100000)||!num(t.fuelKm,1,t.km*1.3)||!num(t.liters,.05,100000)||!num(t.observedSeconds,1,31536000)||!num(t.fuelSeconds,t.observedSeconds*.7,t.observedSeconds*1.3))return;
  var e=t.fuelKm/t.liters;
  if(!num(e,2,35)||t.fuelKm<t.km*.65||(!t.direct&&!t.estimated))return;
  km+=t.fuelKm;liters+=t.liters;estimated=estimated||!!t.estimated;count++;
 });
 return km>=30&&liters>=2&&count>=2?{kmL:km/liters,estimated:estimated,count:count,km:km}:null;
}
function range(pct,tank,eff){
 if(!num(pct,0,100)||!num(tank,20,100)||!eff||!num(eff.kmL,2,35))return null;
 return Math.floor(pct*tank/100*eff.kmL/10)*10;
}
function manual(raw){
 if(!raw||!num(raw.at,946684800000,4102444800000)||!raw.psi)return null;
 for(var i=0;i<4;i++)if(!num(raw.psi[['FL','FR','RL','RR'][i]],5,100))return null;
 return raw;
}
// All pressures are user-entered cold measurements, never live TPMS.
function history(raw){
 var rows=(Array.isArray(raw)?raw:[]).filter(manual).map(function(r){
  return {at:r.at,psi:{FL:r.psi.FL,FR:r.psi.FR,RL:r.psi.RL,RR:r.psi.RR}};
 }).sort(function(a,b){return b.at-a.at});
 return rows.filter(function(r,i){return i===0||r.at!==rows[i-1].at}).slice(0,24);
}
function reviewDays(raw){return num(raw,7,90)&&Math.floor(raw)===raw?raw:30}
function reviewState(record,now,days){
 if(!manual(record)||!num(now,946684800000,4102444800000)||now<record.at)return null;
 var age=Math.floor((now-record.at)/86400000);
 return {age:age,due:age>=reviewDays(days),remaining:Math.max(0,reviewDays(days)-age)};
}
function delta(current,previous,key){
 if(!manual(current)||!manual(previous)||['FL','FR','RL','RR'].indexOf(key)<0)return null;
 return Math.round((current.psi[key]-previous.psi[key])*10)/10;
}
var model={recent:recent,economy:economy,range:range,manual:manual,history:history,reviewDays:reviewDays,reviewState:reviewState,delta:delta};
if(typeof module!=='undefined'&&module.exports){module.exports=model;return}
var $=function(id){return document.getElementById(id)},R=root.Rush;if(!$('rushVehiclePro'))return;
var frame=null,frameAt=0,eff=null,tank=null,tires=null,keys=['FL','FR','RL','RR'];
var tankKey='rush_vehicle_tank_l',tireKey='rush_vehicle_manual_tires_v1';
var careKey='rush_vehicle_tire_history_v2',care=[],days=30;
function store(k,v){try{localStorage.setItem(k,v);return localStorage.getItem(k)===v}catch(e){return false}}
function put(id,v){var e=$(id);if(e&&e.textContent!==v)e.textContent=v}
function stopped(){try{return !!(R&&R.voiceIsStopped())}catch(e){return false}}
try{var raw=localStorage.getItem(tankKey);if(raw!==null&&num(Number(raw),20,100))tank=Number(raw);tires=manual(JSON.parse(localStorage.getItem(tireKey)||'null'))}catch(e){}
try{
 var savedCare=localStorage.getItem(careKey);
 if(savedCare!==null){
  var parsed=JSON.parse(savedCare);
  care=history(parsed&&parsed.records);days=reviewDays(parsed&&parsed.days);
 }else if(tires){care=history([tires]);store(careKey,JSON.stringify({records:care,days:days}));}
}catch(e){care=history(tires?[tires]:[])}
tires=care[0]||null;
$('vpReviewDays').value=String(days);
$('vpTank').value=tank===null?'':String(tank);
function saveCare(records,nextDays){
 var cleaned=history(records),interval=reviewDays(nextDays);
 if(!store(careKey,JSON.stringify({records:cleaned,days:interval})))return false;
 care=cleaned;days=interval;tires=care[0]||null;return true;
}
function renderCare(){
 var status=reviewState(tires,Date.now(),days);
 put('vpReviewStatus',!status?'Sin fecha de revisión válida.':status.due?'Revisión manual programada pendiente · '+status.age+' días desde la medición.':'Próxima revisión manual en '+status.remaining+' día(s).');
 var labels={FL:'DI',FR:'DD',RL:'TI',RR:'TD'};
 put('vpTireDelta',care.length<2?'Se necesitan dos registros para comparar.':keys.map(function(k){var d=delta(care[0],care[1],k);return labels[k]+' '+(d>0?'+':'')+d.toFixed(1)+' PSI'}).join(' · '));
 var list=$('vpTireHistory');
 var signature=JSON.stringify(care);
 if(list.dataset.signature!==signature){
  list.dataset.signature=signature;list.textContent='';
  care.forEach(function(r){
   var row=document.createElement('p');row.className='muted';
   row.textContent=new Date(r.at).toLocaleString('es-CL')+' · '+keys.map(function(k){return labels[k]+' '+r.psi[k].toFixed(1)}).join(' / ')+' PSI';
   list.appendChild(row);
  });
  if(!care.length)list.textContent='Sin historial manual.';
 }
}
function wrap(name,fn){var old=root[name];root[name]=function(){if(typeof old==='function')old.apply(this,arguments);fn.apply(this,arguments)}}
wrap('rushObdData',function(s){frame=s;frameAt=performance.now();render()});
wrap('rushTripHistoryState',function(s){eff=economy(s&&s.recent);render()});
function fuel(){return recent(frame,'fuelLevelPct','fuelLevelAgeMs',performance.now()-frameAt,0,100,65000)}
function fmt(v,d,unit){return v===null?'—':v.toFixed(d)+' '+unit}
function reading(key,age,lo,hi,ttl){return recent(frame,key,age,performance.now()-frameAt,lo,hi,ttl)}
function rangeMessage(){
 var f=fuel(),r=range(f,tank,eff);
 if(f===null)return 'Nivel de combustible sin lectura OBD reciente. Autonomía no disponible.';
 if(r===null)return 'Combustible '+f.toFixed(0)+' por ciento. Autonomía pendiente de capacidad confirmada e historial suficiente.';
 return 'Combustible '+f.toFixed(0)+' por ciento. Autonomía orientativa '+r+' kilómetros. Reposta antes de reserva.';
}
function render(force){
 var panel=$('settingsPanel'),section=$('rushVehiclePro');
 if(!force&&(document.hidden||!panel||panel.hidden||section.classList.contains('rush-os-filtered')))return;
 var f=fuel(),r=range(f,tank,eff),elapsed=performance.now()-frameAt;
 put('vpFuel',fmt(f,0,'%'));put('vpLiters',fmt(f!==null&&tank!==null?f*tank/100:null,1,'L'));
 put('vpRange',r===null?'—':'≈ '+r+' km');
 put('vpAmbient',fmt(reading('ambientC','ambientAgeMs',-40,85,65000),0,'°C'));
 put('vpCoolant',fmt(frame&&num(elapsed,0,15000)&&num(frame.coolant,-40,150)?frame.coolant:null,0,'°C'));
 put('vpVoltage',fmt(reading('voltage','voltageAgeMs',0,20,30000),1,'V'));
 put('vpEconomy',eff?eff.kmL.toFixed(1)+' km/L':'—');
 put('vpSource',f!==null?'ECU PID 2F':'Sin nivel ECU');
 put('vpFuelStatus',f===null?(frame&&frame.supportedKnown&&Array.isArray(frame.supported)&&frame.supported.indexOf('2F')<0?'La ECU no anuncia PID 2F.':'Sin nivel reciente; comprobando OBD.'):(tank===null?'Confirma la capacidad nominal.':!eff?'Se requieren al menos 2 viajes con 30 km y 2 L medidos en total y cobertura suficiente.':'Historial: '+eff.count+' viajes · '+eff.km.toFixed(0)+' km con consumo'+(eff.estimated?' · incluye estimación MAF.':'.')));
 var a=root.RushVehicleLights&&root.RushVehicleLights.realStatus?root.RushVehicleLights.realStatus():{};
 put('vpLights',[['low','Bajas'],['high','Altas'],['left','Izq.'],['right','Der.'],['hazard','Emergencia']].map(function(p){return p[1]+': '+(a[p[0]]===true?'ON':a[p[0]]===false?'OFF':'—')}).join(' · '));
 keys.forEach(function(k){put('vp'+k,tires?tires.psi[k].toFixed(1)+' PSI · manual':'—')});
 put('vpTireStatus',tires?'Registro manual: '+new Date(tires.at).toLocaleString('es-CL')+' · No es presión actual.':'Sin registro manual.');
 renderCare();
}
$('vpSaveTank').onclick=function(){
 if(!stopped()){put('vpStatus','Estaciona con velocidad reciente.');return}
 var v=Number($('vpTank').value);
 if(!num(v,20,100)||!root.confirm('¿Confirmas '+v+' L según la ficha de tu vehículo?'))return;
 if(!stopped())return;
 v=Math.round(v*10)/10;if(store(tankKey,String(v))){tank=v;put('vpStatus','Capacidad nominal guardada.');render()}else put('vpStatus','No se confirmó el guardado.');
};
$('vpSaveTires').onclick=function(){
 if(!stopped()){put('vpStatus','Estaciona con velocidad reciente.');return}
 var psi={};keys.forEach(function(k){psi[k]=Number($('vpInput'+k).value)});
 var record=manual({at:Date.now(),psi:psi});
 if(!record){put('vpStatus','Introduce las cuatro presiones medidas, en PSI.');return}
 if(!root.confirm('¿Son cuatro mediciones manuales reales en frío?')||!stopped())return;
 if(saveCare([record].concat(care),days)){put('vpStatus','Registro manual guardado en historial.');render()}else put('vpStatus','No se confirmó el guardado.');
};
$('vpClearTires').onclick=function(){
 if(!stopped()){put('vpStatus','Estaciona con velocidad reciente.');return}
 if(!root.confirm('¿Borrar todo el historial manual de neumáticos?')||!stopped())return;
 if(saveCare([],days)){try{localStorage.removeItem(tireKey)}catch(e){}keys.forEach(function(k){$('vpInput'+k).value=''});put('vpStatus','Historial borrado.');render()}else put('vpStatus','No se pudo borrar.');
};
$('vpSaveReview').onclick=function(){
 if(!stopped()){put('vpStatus','Estaciona con velocidad reciente.');return}
 var n=Number($('vpReviewDays').value);
 if(!num(n,7,90)||Math.floor(n)!==n){put('vpStatus','Introduce un intervalo entero de 7 a 90 días.');return}
 if(saveCare(care,n)){put('vpStatus','Intervalo personal guardado.');render()}else put('vpStatus','No se confirmó el guardado.');
};
root.RushVehiclePro={rangeMessage:rangeMessage};render(true);
if(typeof MutationObserver==='function'){
 var observer=new MutationObserver(function(){render()});
 observer.observe($('settingsPanel'),{attributes:true,attributeFilter:['hidden']});
 observer.observe($('rushVehiclePro'),{attributes:true,attributeFilter:['class']});
}
document.addEventListener('visibilitychange',function(){if(!document.hidden)render()});
setInterval(function(){render()},5000);
})(typeof window!=='undefined'?window:this);
