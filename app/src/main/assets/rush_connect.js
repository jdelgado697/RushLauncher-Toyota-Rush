(function(){
'use strict';
var R=window.Rush,$=function(id){return document.getElementById(id)},enabled=$('rushConnectEnabled'),badge=$('rushConnectBadge'),pending=$('rushConnectPending'),pair=$('rushConnectPair');
if(!R||!enabled||!badge)return;
function write(id,value){var el=$(id);if(el&&el.textContent!==value)el.textContent=value}
window.rushConnectState=function(s){
 if(!s)return;
 enabled.checked=s.enabled===true;pair.disabled=!s.ready;
 var has=!!(s.pending&&s.pending.id);
 badge.hidden=!has;pending.hidden=!has;
 $('rushScreen').classList.toggle('rush-connect-pending',has);
 write('rushConnectStatus',String(s.status||'Sin datos')+(s.address?' · '+s.address:''));
 write('rushConnectMessage',has?'Pendiente: '+String(s.pending.label||'Destino')+' · '+String(s.pending.source||'Teléfono')+'. Confirma estacionado.':String(s.message||''));
 var history=Array.isArray(s.history)?s.history:[];
 write('rushConnectHistory',history.length?'Últimas entregas: '+history.map(function(item){return String(item.label||'Destino')}).join(' · '):'Sin historial de entregas');
};
enabled.onchange=function(){R.setRushConnectEnabled(!!enabled.checked)};
pair.onclick=function(){R.rushConnectPair()};
$('rushConnectRefresh').onclick=function(){R.rushConnectRefresh()};
badge.onclick=pending.onclick=function(){R.rushConnectOpenInbox()};
$('rushConnectClear').onclick=function(){if(window.confirm('¿Borrar el historial local de destinos entregados?'))R.rushConnectClearHistory()};
})();