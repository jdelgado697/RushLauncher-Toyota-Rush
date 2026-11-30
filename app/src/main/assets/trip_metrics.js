/* Trip metrics: independent from navigation, no simulated telemetry. */
(function(){
'use strict';
var $=function(id){return document.getElementById(id)};
var finite=function(n){return typeof n==='number'&&Number.isFinite(n)};
var validSpeed=function(n){return finite(n)&&n>=0&&n<=250};
var storage='rush_trip_42015',trip={km:0,liters:0,fuelKm:0,seconds:0,estimated:false};
try{var old=JSON.parse(localStorage.getItem(storage)||'null');if(old&&['km','liters','fuelKm','seconds'].every(function(k){return finite(old[k])&&old[k]>=0})){trip=old}}catch(e){}
var lastDistance=null,lastGpsAt=0,gpsSpeed=null,lastFuel=null,liveFuel=null,odo=null,odoAt=0,cabin=null,cabinAvailable=null,source='Esperando GPS Metrics / ECU';
function put(id,s){var e=$(id);if(e&&e.textContent!==s)e.textContent=s}
function fmt(n,d,unit){return finite(n)?n.toFixed(d)+' '+unit:'—'}
function save(){try{localStorage.setItem(storage,JSON.stringify(trip))}catch(e){}}
function distance(speed,at,kind){
 if(!validSpeed(speed)){lastDistance=null;return}
 if(lastDistance&&lastDistance.kind===kind){
  var dt=(at-lastDistance.at)/1000;
  if(dt>0&&dt<=(kind==='GPS'?5:12))trip.km+=(lastDistance.speed+speed)*.5*dt/3600;
 }
 lastDistance={speed:speed,at:at,kind:kind};source=kind==='GPS'?'GPS Metrics / Android':'Velocidad ECU';
}
function gps(speed){var now=Date.now();lastGpsAt=validSpeed(speed)?now:0;gpsSpeed=validSpeed(speed)?speed:null;if(validSpeed(speed))distance(speed,now,'GPS');else if(lastDistance&&lastDistance.kind==='GPS')lastDistance=null}
function obd(data){
 var now=Date.now();
 if(!data||typeof data!=='object'||!Object.keys(data).length){lastFuel=null;liveFuel=null;odo=null;return}
 var v=data.speed;
 if(now-lastGpsAt>5000&&validSpeed(v))distance(v,now,'ECU');
 if(finite(data.odometer)&&data.odometer>=0){odo=data.odometer;odoAt=now}else odo=null;
 var rate=null,kind='';
 if(finite(data.fuelRate)&&data.fuelRate>=0&&data.fuelRate<=150){rate=data.fuelRate;kind='ECU'}
 else if(finite(data.maf)&&data.maf>=0&&data.maf<=200&&finite(data.rpm)&&data.rpm>0){
  rate=data.maf*3600/(14.7*745);kind='MAF estimado';
 }
 var at=data.fuelSampleAt;
 if(rate===null||!finite(at)||Math.abs(now-at)>15000){lastFuel=null;liveFuel=null;return}
 if(lastFuel&&at===lastFuel.at)return;
 var speed=validSpeed(v)?v:(now-lastGpsAt<5000?gpsSpeed:null);
 if(lastFuel&&kind===lastFuel.kind){
  var dt=(at-lastFuel.at)/1000;
  if(dt>0&&dt<=12&&validSpeed(speed)&&validSpeed(lastFuel.speed)){
   trip.liters+=(lastFuel.rate+rate)*.5*dt/3600;
   trip.fuelKm+=(lastFuel.speed+speed)*.5*dt/3600;
   trip.seconds+=dt;if(kind!=='ECU')trip.estimated=true;
  }
 }
 lastFuel={rate:rate,kind:kind,at:at,speed:speed};liveFuel=lastFuel;
}
function render(){
 var now=Date.now(),f=liveFuel&&now-liveFuel.at<=12000?liveFuel:null;
 var avg=trip.liters>.001&&trip.fuelKm>.01?trip.fuelKm/trip.liters:null;
 var current=f&&f.rate>.02&&validSpeed(f.speed)&&f.speed>2?f.speed/f.rate:null;
 var cabinText=fmt(cabin,1,'°C');
 put('tripHomeKm',fmt(trip.km,1,'km'));put('tripKm',fmt(trip.km,2,'km'));put('tripKmSource',source);
 put('tripHomeEconomy',fmt(avg,1,'km/L'));put('tripEconomy',fmt(avg,1,'km/L'));
 put('tripRate',fmt(f?f.rate:null,2,'L/h'));put('tripFuelSource',f?(f.kind==='ECU'?'Lectura ECU · PID 5E':'Estimación MAF · gasolina'):'Sin lectura reciente');
 put('tripLiters',fmt(trip.seconds>0?trip.liters:null,2,'L'));put('tripInstant',fmt(current,1,'km/L'));
 put('tripCoverage',trip.seconds>0?fmt(trip.fuelKm,1,'km')+' registrados'+(trip.estimated?' · incluye estimación':''):'Esperando datos simultáneos');
 put('tripOdo',fmt(odo!==null&&now-odoAt<40000?odo:null,1,'km'));
 put('tripHomeCabin',cabinText);put('tripCabin',cabinText);
 put('tripCabinStatus',cabinAvailable===false?'Sin sensor ambiental en el TBox':cabin===null?'Esperando sensor ambiental':'Sensor ambiental del TBox · zona del dispositivo');
}
function wrap(name,fn){var prior=window[name];window[name]=function(){if(typeof prior==='function')prior.apply(this,arguments);fn.apply(this,arguments)}}
wrap('rushGpsData',gps);wrap('rushObdData',obd);
wrap('rushObdStatus',function(s){if(/desconectado|no disponible|no conectado|error/i.test(String(s))){lastFuel=null;liveFuel=null;odo=null;if(lastDistance&&lastDistance.kind==='ECU')lastDistance=null}});
window.rushCabinTemperature=function(c,available){cabinAvailable=!!available;cabin=finite(c)?c:null;render()};
var reset=$('tripReset');if(reset)reset.addEventListener('click',function(){
 if(lastDistance&&Date.now()-lastDistance.at<12000&&lastDistance.speed>2)return;
 if(!window.confirm('¿Reiniciar distancia y consumo del viaje?'))return;
 trip={km:0,liters:0,fuelKm:0,seconds:0,estimated:false};lastDistance=null;lastFuel=null;save();render();
});
document.addEventListener('visibilitychange',function(){if(document.hidden){save();lastDistance=null;lastFuel=null;liveFuel=null;lastGpsAt=0;cabin=null}});
window.addEventListener('pagehide',save);
setInterval(render,1000);setInterval(save,5000);render();
})();
