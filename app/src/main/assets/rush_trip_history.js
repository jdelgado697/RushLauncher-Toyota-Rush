(function(){
'use strict';
var $=function(id){return document.getElementById(id)},R=window.Rush;
if(!$('rushTripHistory'))return;
var lastPrice=null,lastRows='',fmt=function(v,d){return Number(v||0).toLocaleString('es-CL',{minimumFractionDigits:d,maximumFractionDigits:d})};
function duration(s){var m=Math.round(Number(s||0)/60);return Math.floor(m/60)+' h '+m%60+' min'}
function summary(t){
 if(!t)return 'Sin viajes registrados';
 var measured=Number(t.fuelSeconds||0)>0,liters=Number(t.liters||0),price=Number(t.price||0);
 var cost=Object.prototype.hasOwnProperty.call(t,'price')?(measured&&price>0?liters*price:null):(Number(t.pricedLiters)>0?Number(t.cost):null);
 return fmt(t.km,2)+' km · '+duration(t.observedSeconds)+' observados · '+(measured?fmt(liters,2)+' L registrados':'combustible sin datos')+
 (measured&&liters>.001?' · '+fmt(Number(t.fuelKm||0)/liters,1)+' km/L (parcial)':'')+
 (cost!==null?' · $'+fmt(cost,0)+' CLP (parcial)':' · costo sin datos')+(t.estimated?' · MAF estimado':'');
}
window.rushTripHistoryState=function(s){
 if(!s)return;
 $('tripHistoryActive').textContent=s.active?'En viaje · '+summary(s.active):'Sin viaje activo. Se inicia al confirmar movimiento.';
 $('tripHistoryCost').textContent=s.active&&s.active.price>0?'Precio fijado: $'+fmt(s.active.price,0)+' CLP/L':'Precio se fija al iniciar un viaje.';
 if(s.price!==lastPrice){lastPrice=s.price;$('tripHistoryPrice').value=s.price||''}
 $('tripHistoryStatus').textContent=s.status||'';
 $('tripHistoryWeek').textContent=(s.week&&s.week.count||0)+' viajes · '+summary(s.week);
 $('tripHistoryMonth').textContent=(s.month&&s.month.count||0)+' viajes · '+summary(s.month);
 $('tripHistoryCount').textContent=String(s.count||0);
 var rows=JSON.stringify(s.recent||[]);if(rows===lastRows)return;lastRows=rows;
 var host=$('tripHistoryRows');host.textContent='';
 (s.recent||[]).forEach(function(t){
  var box=document.createElement('div');box.className='set-line';
  var p=document.createElement('strong');p.textContent=new Date(Number(t.start)).toLocaleString('es-CL');box.appendChild(p);
  var details=document.createElement('p');details.className='muted';details.textContent=summary(t);box.appendChild(details);
  var reason=document.createElement('small');reason.textContent=String(t.reason||'')+' · Máx observada '+fmt(t.maxSpeed,0)+' km/h';box.appendChild(reason);host.appendChild(box);
 });
 if(!host.children.length)host.textContent='Sin viajes registrados.';
};
$('tripHistorySavePrice').onclick=function(){if(R)R.tripHistoryPrice(Number($('tripHistoryPrice').value||0))};
$('tripHistoryFinish').onclick=function(){if(R&&window.confirm('¿Finalizar el viaje actual? Vehículo estacionado.'))R.tripHistoryFinish()};
$('tripHistoryExport').onclick=function(){if(R)R.tripHistoryExport()};
if(R&&typeof R.tripHistoryRefresh==='function')R.tripHistoryRefresh();
})();